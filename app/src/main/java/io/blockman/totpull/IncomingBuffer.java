package io.blockman.totpull;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Seals the probe-round incoming OTP buffer so plaintext {@code otpauth://} URIs are not left
 * indefinitely in {@code probe_state}. AES-GCM when a 16/24/32-byte key is available; otherwise a
 * timestamped plaintext envelope that unit tests can round-trip without AndroidKeyStore.
 */
final class IncomingBuffer {
    static final long TTL_MS = 5 * 60 * 1000L;
    private static final String PREFIX_PLAIN = "v1p:";
    private static final String PREFIX_SEALED = "v1s:";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private IncomingBuffer() {
    }

    static boolean expired(long storedAt, long now) {
        return storedAt <= 0L || now < storedAt || now - storedAt > TTL_MS;
    }

    static String seal(String plaintext, byte[] key, long now) {
        if (plaintext == null) {
            plaintext = "";
        }
        String envelope = now + "\n" + plaintext;
        if (usableKey(key)) {
            try {
                return PREFIX_SEALED + encrypt(envelope, key);
            } catch (Throwable ignored) {
                // Fall through to the unit-testable plaintext envelope.
            }
        }
        return PREFIX_PLAIN + envelope;
    }

    /**
     * @return plaintext JSON array, or null when missing, corrupt, or older than {@link #TTL_MS}
     */
    static String open(String stored, byte[] key, long now) {
        if (stored == null || stored.isEmpty()) {
            return null;
        }
        try {
            String envelope;
            if (stored.startsWith(PREFIX_SEALED)) {
                if (!usableKey(key)) {
                    return null;
                }
                envelope = decrypt(stored.substring(PREFIX_SEALED.length()), key);
            } else if (stored.startsWith(PREFIX_PLAIN)) {
                envelope = stored.substring(PREFIX_PLAIN.length());
            } else {
                // Legacy unstamped buffers are treated as already stale.
                return null;
            }
            int split = envelope.indexOf('\n');
            if (split <= 0) {
                return null;
            }
            long storedAt = Long.parseLong(envelope.substring(0, split));
            if (expired(storedAt, now)) {
                return null;
            }
            return envelope.substring(split + 1);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean usableKey(byte[] key) {
        return key != null && (key.length == 16 || key.length == 24 || key.length == 32);
    }

    private static String encrypt(String plaintext, byte[] key) throws Exception {
        byte[] iv = new byte[GCM_IV_BYTES];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        byte[] packed = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(ct, 0, packed, iv.length, ct.length);
        return Base64.getEncoder().encodeToString(packed);
    }

    private static String decrypt(String packedB64, byte[] key) throws Exception {
        byte[] packed = Base64.getDecoder().decode(packedB64);
        if (packed.length <= GCM_IV_BYTES) {
            throw new IllegalArgumentException("short ciphertext");
        }
        byte[] iv = new byte[GCM_IV_BYTES];
        System.arraycopy(packed, 0, iv, 0, GCM_IV_BYTES);
        byte[] ct = new byte[packed.length - GCM_IV_BYTES];
        System.arraycopy(packed, GCM_IV_BYTES, ct, 0, ct.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
    }
}
