package io.blockman.totpull;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Persists entries as a single AES/GCM blob in the app's private dir. The key lives in the
 * Android keystore, so the file is useless when copied off the device.
 */
public class TotpStore {
    private static final String TAG = "TotpStore";
    private static final String KEY_ALIAS = "totpull_vault_key";
    private static final String FILE_NAME = "vault.bin";
    private static final String TMP_FILE_NAME = "vault.bin.tmp";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private final File _file;
    private final File _tmpFile;

    /**
     * Set when the file exists but could not be read. Kept as state rather than an exception
     * because the alternative — handing callers an empty list — is indistinguishable from "no
     * vault yet", and every caller here then writes its own list straight back, replacing data it
     * merely failed to decrypt.
     */
    private boolean _readFailed;

    public TotpStore(Context context) {
        File dir = context.getFilesDir();
        _file = new File(dir, FILE_NAME);
        _tmpFile = new File(dir, TMP_FILE_NAME);
    }

    public synchronized java.util.List<TotpEntry> load() {
        java.util.List<TotpEntry> result = new java.util.ArrayList<>();
        _readFailed = false;
        if (!_file.exists()) {
            return result;
        }
        byte[] plain = null;
        try {
            byte[] raw = readAll(_file);
            plain = decrypt(raw);
            JSONArray array = new JSONArray(new String(plain, StandardCharsets.UTF_8));
            for (int i = 0; i < array.length(); i++) {
                result.add(TotpEntry.fromJson(array.getJSONObject(i)));
            }
        } catch (Exception e) {
            Log.e(TAG, "failed to load vault", e);
            result.clear();
            _readFailed = true;
            return result;
        } finally {
            if (plain != null) {
                Arrays.fill(plain, (byte) 0);
            }
        }
        // Duplicate ids crash Compose LazyColumn on every launch. Repair in memory first
        // so the list can open even if the rewrite below fails. Persist outside the read
        // catch so a write error cannot turn a readable vault into a failed load.
        int repaired = ensureUniqueIds(result);
        if (repaired > 0) {
            save(result);
        }
        return result;
    }

    /**
     * Assigns a fresh UUID to every entry whose {@code id} is null, empty, or already used
     * earlier in {@code entries}. Returns how many ids were replaced. Safe to call from JVM
     * unit tests: it does not touch the vault file or the Android keystore.
     */
    public static int ensureUniqueIds(List<TotpEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return 0;
        }
        Set<String> seen = new HashSet<>();
        int repaired = 0;
        for (TotpEntry entry : entries) {
            if (entry == null) {
                continue;
            }
            String id = entry.id;
            if (id == null || id.isEmpty() || !seen.add(id)) {
                String fresh;
                do {
                    fresh = UUID.randomUUID().toString();
                } while (!seen.add(fresh));
                entry.id = fresh;
                repaired++;
            }
        }
        return repaired;
    }

    /**
     * Makes every incoming id unique against {@code existing} and against earlier rows in
     * {@code incoming}. Existing vault ids are left unchanged.
     */
    public static void uniquifyIncomingIds(List<TotpEntry> existing, List<TotpEntry> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }
        Set<String> seen = new HashSet<>();
        if (existing != null) {
            for (TotpEntry entry : existing) {
                if (entry != null && entry.id != null && !entry.id.isEmpty()) {
                    seen.add(entry.id);
                }
            }
        }
        for (TotpEntry entry : incoming) {
            if (entry == null) {
                continue;
            }
            String id = entry.id;
            if (id == null || id.isEmpty() || seen.contains(id)) {
                String fresh;
                do {
                    fresh = UUID.randomUUID().toString();
                } while (seen.contains(fresh));
                entry.id = fresh;
            }
            seen.add(entry.id);
        }
    }

    /** True when the vault could not be read; {@link #save} refuses to run while it is set. */
    public boolean readFailed() {
        return _readFailed;
    }

    /**
     * Deletes the vault file and resets the keystore key so the app can start fresh.
     *
     * @return true if the vault file no longer exists after clearing
     */
    public synchronized boolean clear() {
        if (_tmpFile.exists()) {
            _tmpFile.delete();
        }
        boolean deleted = !_file.exists() || _file.delete();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) {
                ks.deleteEntry(KEY_ALIAS);
            }
        } catch (Exception e) {
            Log.w(TAG, "failed to delete keystore key during clear", e);
        }
        if (deleted) {
            _readFailed = false;
        }
        return deleted;
    }

    /**
     * Rewrites legacy secrets into their canonical single-layer form and persists the result.
     *
     * <p>An early Google Authenticator import stored the base32 text base32-encoded a second
     * time. Generation unwraps it on the fly, but export and de-duplication need the real value,
     * so the vault is normalised once. Returns the number of entries changed.
     */
    public synchronized int migrateCanonicalSecrets() {
        if (!_file.exists()) {
            return 0;
        }
        java.util.List<TotpEntry> entries = load();
        if (_readFailed) {
            return 0;
        }
        int changed = 0;
        for (TotpEntry e : entries) {
            String canonical = TotpGenerator.canonicalSecret(e.secret);
            if (!canonical.equals(e.secret)) {
                e.secret = canonical;
                changed++;
            }
        }
        // load() already rewrites duplicate ids; this second pass covers a vault that was
        // opened through another path and keeps startup repair in one place.
        changed += ensureUniqueIds(entries);
        if (changed > 0) {
            save(entries);
        }
        return changed;
    }

    /** @return false when nothing was written, so callers can say so instead of lying. */
    public synchronized boolean save(java.util.List<TotpEntry> entries) {
        if (_readFailed) {
            Log.e(TAG, "refusing to save over a vault that could not be read");
            return false;
        }
        byte[] plain = null;
        try {
            JSONArray array = new JSONArray();
            for (TotpEntry e : entries) {
                array.put(e.toJson());
            }
            plain = array.toString().getBytes(StandardCharsets.UTF_8);
            byte[] enc = encrypt(plain);
            // Write to a sibling temp file and sync before replacing vault.bin so an unexpected
            // process kill or power loss cannot leave a half-written ciphertext behind.
            try (FileOutputStream fos = new FileOutputStream(_tmpFile)) {
                fos.write(enc);
                fos.getFD().sync();
            }
            if (!_tmpFile.renameTo(_file)) {
                try (FileOutputStream fos = new FileOutputStream(_file)) {
                    fos.write(enc);
                    fos.getFD().sync();
                }
                _tmpFile.delete();
            }
            return true;
        } catch (Exception e) {
            Log.e(TAG, "failed to save vault", e);
            return false;
        } finally {
            if (plain != null) {
                Arrays.fill(plain, (byte) 0);
            }
        }
    }

    private static byte[] readAll(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buf = new byte[(int) file.length()];
            int off = 0;
            while (off < buf.length) {
                int n = fis.read(buf, off, buf.length - off);
                if (n <= 0) {
                    break;
                }
                off += n;
            }
            return buf;
        }
    }

    private static SecretKey getExistingKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(KEY_ALIAS)) {
            throw new IOException("vault key missing from AndroidKeyStore");
        }
        SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS, null);
        if (key == null) {
            throw new IOException("vault key unreadable from AndroidKeyStore");
        }
        return key;
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            SecretKey existing = (SecretKey) ks.getKey(KEY_ALIAS, null);
            if (existing != null) {
                return existing;
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    private static byte[] encrypt(byte[] plain) throws Exception {
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(plain);
        byte[] out = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return out;
    }

    private static byte[] decrypt(byte[] data) throws Exception {
        SecretKey key = getExistingKey();
        if (data.length <= IV_LEN) {
            throw new IOException("vault file too short");
        }
        byte[] iv = new byte[IV_LEN];
        System.arraycopy(data, 0, iv, 0, IV_LEN);
        byte[] ct = new byte[data.length - IV_LEN];
        System.arraycopy(data, IV_LEN, ct, 0, ct.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        return cipher.doFinal(ct);
    }

    /** Convenience: base64 of the current blob, handy for backups. */
    public synchronized String exportBase64() {
        try {
            if (!_file.exists()) {
                return "";
            }
            return Base64.encodeToString(readAll(_file), Base64.NO_WRAP);
        } catch (IOException e) {
            return "";
        }
    }
}
