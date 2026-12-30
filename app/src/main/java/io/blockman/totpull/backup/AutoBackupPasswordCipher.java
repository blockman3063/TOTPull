package io.blockman.totpull.backup;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Wraps the auto-backup passphrase with a dedicated AndroidKeyStore AES/GCM key so plaintext
 * passwords never land in SharedPreferences.
 */
final class AutoBackupPasswordCipher {

    private static final String KEY_ALIAS = "totpull_auto_backup_pw";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private AutoBackupPasswordCipher() {
    }

    static String wrap(char[] password) throws Exception {
        if (password == null || password.length == 0) {
            return "";
        }
        byte[] plain = new String(password).getBytes(StandardCharsets.UTF_8);
        byte[] blob = encrypt(plain);
        clear(plain);
        return Base64.encodeToString(blob, Base64.NO_WRAP);
    }

    static char[] unwrap(String wrappedB64) throws Exception {
        if (wrappedB64 == null || wrappedB64.isEmpty()) {
            return new char[0];
        }
        byte[] blob = Base64.decode(wrappedB64, Base64.NO_WRAP);
        byte[] plain = decrypt(blob);
        char[] out = new String(plain, StandardCharsets.UTF_8).toCharArray();
        clear(plain);
        return out;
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
            throw new IllegalStateException("wrapped password too short");
        }
        byte[] iv = new byte[IV_LEN];
        System.arraycopy(data, 0, iv, 0, IV_LEN);
        byte[] ct = new byte[data.length - IV_LEN];
        System.arraycopy(data, IV_LEN, ct, 0, ct.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        return cipher.doFinal(ct);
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

    private static SecretKey getExistingKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(KEY_ALIAS)) {
            throw new IllegalStateException("auto-backup key missing");
        }
        SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS, null);
        if (key == null) {
            throw new IllegalStateException("auto-backup key unreadable");
        }
        return key;
    }

    private static void clear(byte[] bytes) {
        if (bytes != null) {
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = 0;
            }
        }
    }
}