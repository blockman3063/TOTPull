package io.blockman.totpull;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Persists soft-deleted {@link TrashEntry} records as a single AES-256-GCM blob in the app's
 * private files directory, mirroring {@link TotpStore}'s encryption and atomic write pattern.
 *
 * <p>Serialization and retention policies are exposed as pure static helpers so JVM unit tests
 * can exercise every boundary without Android Keystore.
 */
public class TrashStore {
    private static final String TAG = "TrashStore";
    private static final String KEY_ALIAS = "totpull_trash_key_v1";
    private static final String FILE_NAME = "trash.bin";
    private static final String TMP_FILE_NAME = "trash.bin.tmp";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private final File _file;
    private final File _tmpFile;
    private boolean _readFailed;

    /** Result of splitting trash items into those matching a target ID set and the remainder. */
    public static final class PartitionResult {
        public final List<TrashEntry> matched;
        public final List<TrashEntry> remaining;

        public PartitionResult(List<TrashEntry> matched, List<TrashEntry> remaining) {
            this.matched = matched;
            this.remaining = remaining;
        }
    }

    public TrashStore(Context context) {
        File dir = context.getFilesDir();
        _file = new File(dir, FILE_NAME);
        _tmpFile = new File(dir, TMP_FILE_NAME);
    }

    /** True when {@code trash.bin} could not be decrypted or read; {@link #save} refuses to overwrite. */
    public boolean readFailed() {
        return _readFailed;
    }

    // -------------------------------------------------------------------------
    // Pure-JVM serialization & retention policy helpers
    // -------------------------------------------------------------------------

    public static String serialize(List<TrashEntry> items) throws JSONException {
        JSONArray array = new JSONArray();
        if (items != null) {
            for (TrashEntry item : items) {
                if (item != null && item.entry != null) {
                    array.put(item.toJson());
                }
            }
        }
        return array.toString();
    }

    /**
     * Parses a serialized trash list. Malformed top-level JSON returns an empty list, and
     * individual corrupt array elements are skipped so healthy items remain recoverable.
     */
    public static List<TrashEntry> deserialize(String json) {
        List<TrashEntry> result = new ArrayList<>();
        if (json == null) {
            return result;
        }
        String trimmed = json.trim();
        if (trimmed.isEmpty()) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(trimmed);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                TrashEntry item = TrashEntry.fromJson(obj);
                if (item != null) {
                    result.add(item);
                }
            }
        } catch (JSONException e) {
            return new ArrayList<>();
        }
        return result;
    }

    /** Returns a new list containing only non-null items that have not expired at {@code nowMs}. */
    public static List<TrashEntry> purgeExpired(List<TrashEntry> items, long nowMs) {
        List<TrashEntry> kept = new ArrayList<>();
        if (items == null || items.isEmpty()) {
            return kept;
        }
        for (TrashEntry item : items) {
            if (item != null && item.entry != null && !item.isExpired(nowMs)) {
                kept.add(item);
            }
        }
        return kept;
    }

    /**
     * Prepends {@code toAdd} at the front of the list (newest first) stamped with {@code nowMs},
     * auto-purges expired existing items, and deduplicates by non-empty {@code entry.id} so
     * newly trashed entries win over older records with the same ID.
     */
    public static List<TrashEntry> addEntries(
            List<TrashEntry> existing,
            List<TotpEntry> toAdd,
            long nowMs
    ) {
        List<TrashEntry> result = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        if (toAdd != null) {
            for (TotpEntry entry : toAdd) {
                if (entry == null) {
                    continue;
                }
                if (isNonEmpty(entry.id) && !seenIds.add(entry.id)) {
                    continue;
                }
                result.add(new TrashEntry(entry, nowMs));
            }
        }

        List<TrashEntry> unexpired = purgeExpired(existing, nowMs);
        for (TrashEntry item : unexpired) {
            String id = item.entry.id;
            if (isNonEmpty(id) && !seenIds.add(id)) {
                continue;
            }
            result.add(item);
        }
        return result;
    }

    /**
     * Splits {@code items} into items whose {@code entry.id} is in {@code ids} ({@link PartitionResult#matched})
     * and all other items ({@link PartitionResult#remaining}), preserving relative order.
     */
    public static PartitionResult partitionByIds(List<TrashEntry> items, Set<String> ids) {
        List<TrashEntry> matched = new ArrayList<>();
        List<TrashEntry> remaining = new ArrayList<>();
        if (items == null || items.isEmpty()) {
            return new PartitionResult(matched, remaining);
        }
        boolean hasIds = ids != null && !ids.isEmpty();
        for (TrashEntry item : items) {
            if (item == null || item.entry == null) {
                continue;
            }
            if (hasIds && item.entry.id != null && ids.contains(item.entry.id)) {
                matched.add(item);
            } else {
                remaining.add(item);
            }
        }
        return new PartitionResult(matched, remaining);
    }

    private static boolean isNonEmpty(String s) {
        return s != null && !s.isEmpty();
    }

    // -------------------------------------------------------------------------
    // Encrypted Android Keystore persistence
    // -------------------------------------------------------------------------

    public synchronized List<TrashEntry> load() {
        _readFailed = false;
        if (!_file.exists()) {
            return new ArrayList<>();
        }
        byte[] plain = null;
        try {
            byte[] raw = readAll(_file);
            plain = decrypt(raw);
            String json = new String(plain, StandardCharsets.UTF_8);
            // Validate top-level array structure so corrupted ciphertext/plaintext triggers
            // readFailed instead of silently presenting an empty trash that would be overwritten.
            new JSONArray(json);
            return deserialize(json);
        } catch (Exception e) {
            Log.e(TAG, "failed to load trash", e);
            _readFailed = true;
            return new ArrayList<>();
        } finally {
            if (plain != null) {
                Arrays.fill(plain, (byte) 0);
            }
        }
    }

    /** @return false when nothing was written (e.g. after a failed read or I/O error). */
    public synchronized boolean save(List<TrashEntry> entries) {
        if (_readFailed) {
            Log.e(TAG, "refusing to save over a trash store that could not be read");
            return false;
        }
        byte[] plain = null;
        try {
            plain = serialize(entries).getBytes(StandardCharsets.UTF_8);
            byte[] enc = encrypt(plain);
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
            Log.e(TAG, "failed to save trash", e);
            return false;
        } finally {
            if (plain != null) {
                Arrays.fill(plain, (byte) 0);
            }
        }
    }

    /** Prepends newly deleted entries (newest first), auto-purges expired items, and saves. */
    public synchronized boolean moveToTrash(List<TotpEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return true;
        }
        List<TrashEntry> current = load();
        if (_readFailed) {
            return false;
        }
        List<TrashEntry> updated = addEntries(current, entries, System.currentTimeMillis());
        return save(updated);
    }

    /**
     * Removes matching entries from trash, persists the remaining list, and returns the restored
     * {@link TotpEntry} objects. Returns an empty list if nothing matched or persistence failed.
     */
    public synchronized List<TotpEntry> restoreByIds(Set<String> ids) {
        List<TotpEntry> restored = new ArrayList<>();
        if (ids == null || ids.isEmpty()) {
            return restored;
        }
        List<TrashEntry> current = load();
        if (_readFailed) {
            return restored;
        }
        long nowMs = System.currentTimeMillis();
        List<TrashEntry> active = purgeExpired(current, nowMs);
        PartitionResult split = partitionByIds(active, ids);
        if (split.matched.isEmpty()) {
            if (active.size() != current.size()) {
                save(active);
            }
            return restored;
        }
        if (!save(split.remaining)) {
            return restored;
        }
        for (TrashEntry item : split.matched) {
            restored.add(item.entry);
        }
        return restored;
    }

    /** Permanently removes matching entries from trash (and auto-purges expired items). */
    public synchronized boolean deletePermanently(Set<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return true;
        }
        List<TrashEntry> current = load();
        if (_readFailed) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        List<TrashEntry> active = purgeExpired(current, nowMs);
        PartitionResult split = partitionByIds(active, ids);
        if (split.remaining.size() == current.size()) {
            return true;
        }
        return save(split.remaining);
    }

    /** Deletes the encrypted trash file and resets its Keystore key. */
    public synchronized boolean clearAll() {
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
            Log.w(TAG, "failed to delete trash keystore key during clearAll", e);
        }
        if (deleted) {
            _readFailed = false;
        }
        return deleted;
    }

    /** Removes expired items from storage and returns how many items were purged. */
    public synchronized int purgeExpired() {
        if (!_file.exists()) {
            return 0;
        }
        List<TrashEntry> current = load();
        if (_readFailed) {
            return 0;
        }
        List<TrashEntry> kept = purgeExpired(current, System.currentTimeMillis());
        int removed = current.size() - kept.size();
        if (removed > 0 && save(kept)) {
            return removed;
        }
        return 0;
    }

    /** Returns the number of unexpired items currently in trash. */
    public synchronized int count() {
        if (!_file.exists()) {
            return 0;
        }
        List<TrashEntry> current = load();
        if (_readFailed) {
            return 0;
        }
        return purgeExpired(current, System.currentTimeMillis()).size();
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
            throw new IOException("trash key missing from AndroidKeyStore");
        }
        SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS, null);
        if (key == null) {
            throw new IOException("trash key unreadable from AndroidKeyStore");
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
            throw new IOException("trash file too short");
        }
        byte[] iv = new byte[IV_LEN];
        System.arraycopy(data, 0, iv, 0, IV_LEN);
        byte[] ct = new byte[data.length - IV_LEN];
        System.arraycopy(data, IV_LEN, ct, 0, ct.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        return cipher.doFinal(ct);
    }
}
