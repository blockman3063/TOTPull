package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Decrypts an encrypted Aegis backup (vault version 1).
 *
 * <p>Aegis wraps a 32-byte master key in one or more slots. Password slots (type 1)
 * scrypt the password into a wrapping key, then AES-256-GCM it into {@code slot.key}.
 * The master key in turn AES-256-GCM decrypts the base64 {@code db} field into the
 * same vault-content JSON a plaintext export carries.
 *
 * <p>This class does no UI work and throws a classified error so the caller can show
 * the right message. Biometric slots (type 2) are bound to Aegis' own AndroidKeyStore
 * entry and cannot be opened here — the user must re-export with a password.
 */
public final class AegisVault {

    public enum Reason {
        WRONG_PASSWORD,
        BIOMETRIC_ONLY,
        BAD_FORMAT,
        UNSUPPORTED
    }

    public static final class AegisException extends Exception {
        public final Reason reason;

        AegisException(Reason reason, String message, Throwable cause) {
            super(message, cause);
            this.reason = reason;
        }
    }

    private static final int SCRYPT_N = 32768;
    private static final int SCRYPT_R = 8;
    private static final int SCRYPT_P = 1;
    private static final int KEY_LEN = 32;
    private static final int NONCE_LEN = 12;
    private static final int TAG_LEN = 16;

    private AegisVault() {
    }

    /**
     * Encrypts an Aegis inner {@code db} JSON string into an Aegis v1 encrypted vault JSON
     * document protected by a single scrypt password slot (N=32768, r=8, p=1, dkLen=32) and
     * AES-256-GCM (128-bit tag).
     */
    public static String encrypt(String dbJson, char[] password) throws AegisException {
        if (dbJson == null || password == null) {
            throw new AegisException(Reason.BAD_FORMAT, "missing db json or password", null);
        }
        SecureRandom rng = new SecureRandom();
        byte[] master = new byte[KEY_LEN];
        byte[] salt = new byte[KEY_LEN];
        byte[] slotNonce = new byte[NONCE_LEN];
        byte[] dbNonce = new byte[NONCE_LEN];
        byte[] wrapping = null;
        try {
            rng.nextBytes(master);
            rng.nextBytes(salt);
            rng.nextBytes(slotNonce);
            rng.nextBytes(dbNonce);

            wrapping = Scrypt.derive(password, salt, SCRYPT_N, SCRYPT_R, SCRYPT_P, KEY_LEN);
            byte[] wrappedMaster = gcmEncrypt(wrapping, slotNonce, master);
            byte[] slotCipher = Arrays.copyOfRange(wrappedMaster, 0, wrappedMaster.length - TAG_LEN);
            byte[] slotTag = Arrays.copyOfRange(wrappedMaster, wrappedMaster.length - TAG_LEN,
                    wrappedMaster.length);

            byte[] dbEncrypted = gcmEncrypt(master, dbNonce, dbJson.getBytes(StandardCharsets.UTF_8));
            byte[] dbCipher = Arrays.copyOfRange(dbEncrypted, 0, dbEncrypted.length - TAG_LEN);
            byte[] dbTag = Arrays.copyOfRange(dbEncrypted, dbEncrypted.length - TAG_LEN,
                    dbEncrypted.length);

            JSONObject keyParams = new JSONObject();
            keyParams.put("nonce", toHex(slotNonce));
            keyParams.put("tag", toHex(slotTag));

            JSONObject slot = new JSONObject();
            slot.put("type", 1);
            slot.put("uuid", UUID.randomUUID().toString());
            slot.put("key", toHex(slotCipher));
            slot.put("key_params", keyParams);
            slot.put("n", SCRYPT_N);
            slot.put("r", SCRYPT_R);
            slot.put("p", SCRYPT_P);
            slot.put("salt", toHex(salt));
            slot.put("repaired", true);

            JSONArray slots = new JSONArray();
            slots.put(slot);

            JSONObject dbParams = new JSONObject();
            dbParams.put("nonce", toHex(dbNonce));
            dbParams.put("tag", toHex(dbTag));

            JSONObject header = new JSONObject();
            header.put("slots", slots);
            header.put("params", dbParams);

            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("header", header);
            root.put("db", toBase64(dbCipher));
            return root.toString(2);
        } catch (AegisException e) {
            throw e;
        } catch (Exception e) {
            throw new AegisException(Reason.BAD_FORMAT, "failed to encrypt Aegis vault", e);
        } finally {
            Arrays.fill(master, (byte) 0);
            if (wrapping != null) {
                Arrays.fill(wrapping, (byte) 0);
            }
        }
    }

    /**
     * A plaintext Aegis export may also carry a {@code header}, so the discriminator
     * must be the type of {@code db}: an object means plaintext, a string means the
     * base64 ciphertext of an encrypted vault.
     */
    public static boolean isEncrypted(String text) {
        if (text == null) {
            return false;
        }
        try {
            JSONObject root = new JSONObject(text.trim());
            return root.opt("db") instanceof String && root.optJSONObject("header") != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * @return the decrypted vault content JSON, i.e. {@code {"version":3,"entries":[...]}}.
     *         Wrap it as {@code {"db": <returned text>}} and feed it to ImportEngine.
     */
    public static String decrypt(String text, char[] password) throws AegisException {
        try {
            JSONObject root = new JSONObject(text.trim());
            if (root.optInt("version", 1) != 1) {
                throw new AegisException(Reason.UNSUPPORTED,
                        "unsupported Aegis vault version", null);
            }
            JSONObject header = root.optJSONObject("header");
            JSONArray slots = header == null ? null : header.optJSONArray("slots");
            String dbBase64 = root.optString("db", "");
            if (slots == null || slots.length() == 0 || dbBase64.isEmpty()) {
                throw new AegisException(Reason.BAD_FORMAT,
                        "missing header slots or db", null);
            }

            byte[] master = null;
            boolean sawBiometric = false;
            int passwordSlots = 0;
            for (int i = 0; i < slots.length(); i++) {
                JSONObject slot = slots.optJSONObject(i);
                if (slot == null) {
                    continue;
                }
                int type = slot.optInt("type", -1);
                if (type == 2) {
                    sawBiometric = true;
                    continue;
                }
                if (type != 1) {
                    continue;
                }
                JSONObject params = slot.optJSONObject("key_params");
                if (params == null) {
                    continue;
                }
                passwordSlots++;
                try {
                    byte[] salt = fromHex(slot.optString("salt", ""));
                    int n = slot.optInt("n", 0);
                    int r = slot.optInt("r", 0);
                    int p = slot.optInt("p", 0);
                    if (n <= 1 || r <= 0 || p <= 0) {
                        continue;
                    }
                    // Java's GCM wants ciphertext||tag; Aegis stores them separately.
                    byte[] input = concat(fromHex(slot.optString("key", "")),
                            fromHex(params.optString("tag", "")));
                    byte[] nonce = fromHex(params.optString("nonce", ""));
                    try {
                        byte[] wrapping = Scrypt.derive(password, salt, n, r, p, 32);
                        try {
                            byte[] keyCandidate = gcmDecrypt(wrapping, nonce, input);
                            if (keyCandidate.length == 32) {
                                master = keyCandidate;
                                break;
                            }
                        } finally {
                            Arrays.fill(wrapping, (byte) 0);
                        }
                    } catch (AEADBadTagException e) {
                        // This slot uses a different password (or is corrupt). Try the next.
                    }
                    // Aegis issue #95: slots created by old builds were wrapped with a key
                    // derived from the legacy, misaligned encoder path. Short passwords
                    // encode identically either way, so only those slots (repaired == false)
                    // need the second attempt; Aegis itself keeps the same legacy function.
                    if (!slot.optBoolean("repaired", false)) {
                        try {
                            byte[] legacy = toBytesOld(password);
                            byte[] wrapping = Scrypt.derive(legacy, salt, n, r, p, 32);
                            Arrays.fill(legacy, (byte) 0);
                            try {
                                byte[] keyCandidate = gcmDecrypt(wrapping, nonce, input);
                                if (keyCandidate.length == 32) {
                                    master = keyCandidate;
                                    break;
                                }
                            } finally {
                                Arrays.fill(wrapping, (byte) 0);
                            }
                        } catch (AEADBadTagException e) {
                            // The legacy derivation does not match this slot either.
                        }
                    }
                } catch (IllegalArgumentException e) {
                    // Hostile scrypt parameters, bad hex/base64. Skip this slot.
                }
            }

            if (master == null) {
                Reason reason;
                if (passwordSlots > 0) {
                    // A password slot exists and refused our password — that is a wrong
                    // password even when a biometric slot is also present. Reporting
                    // biometric-only here used to mislabel perfectly valid backups.
                    reason = Reason.WRONG_PASSWORD;
                } else if (sawBiometric) {
                    reason = Reason.BIOMETRIC_ONLY;
                } else {
                    reason = Reason.BAD_FORMAT;
                }
                throw new AegisException(reason, "no password slot could be opened", null);
            }
            try {
                JSONObject params = header.optJSONObject("params");
                if (params == null) {
                    throw new AegisException(Reason.BAD_FORMAT, "missing header params", null);
                }
                byte[] plain = gcmDecrypt(master,
                        fromHex(params.optString("nonce", "")),
                        concat(fromBase64(dbBase64), fromHex(params.optString("tag", ""))));
                return new String(plain, StandardCharsets.UTF_8);
            } catch (AEADBadTagException e) {
                throw new AegisException(Reason.BAD_FORMAT,
                        "database tag did not verify", e);
            } finally {
                Arrays.fill(master, (byte) 0);
            }
        } catch (AegisException e) {
            throw e;
        } catch (Exception e) {
            throw new AegisException(Reason.BAD_FORMAT,
                    "not a valid encrypted Aegis backup", e);
        }
    }

    /** Java's GCM emits ciphertext||tag; Aegis stores the tag separately. */
    private static byte[] gcmEncrypt(byte[] key, byte[] nonce, byte[] plain) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_LEN * 8, nonce));
        return cipher.doFinal(plain);
    }

    /** Java's GCM takes ciphertext||tag; Aegis stores the tag separately. */
    private static byte[] gcmDecrypt(byte[] key, byte[] nonce, byte[] input) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_LEN * 8, nonce));
        return cipher.doFinal(input);
    }

    /**
     * The legacy byte conversion behind Aegis issue #95: instead of copying the encoded
     * bytes out, it returned the whole backing array of the encoder's buffer, which for
     * passwords whose UTF-8 form crosses a 64-byte block adds trailing bytes — a "misaligned"
     * password, so scrypt produces a different key than the correct conversion would. Kept
     * verbatim and only used for {@code repaired: false} slots, exactly like Aegis does.
     */
    private static byte[] toBytesOld(char[] chars) {
        java.nio.CharBuffer charBuf = java.nio.CharBuffer.wrap(chars);
        java.nio.ByteBuffer byteBuf = StandardCharsets.UTF_8.encode(charBuf);
        return byteBuf.array();
    }

    private static byte[] fromBase64(String value) {
        return Base64.getMimeDecoder().decode(value);
    }

    private static String toBase64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    private static String toHex(byte[] data) {
        char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xff;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0f];
        }
        return new String(out);
    }

    private static byte[] fromHex(String hex) {
        if (hex == null || (hex.length() & 1) != 0) {
            throw new IllegalArgumentException("bad hex");
        }
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int high = Character.digit(hex.charAt(i * 2), 16);
            int low = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) {
                throw new IllegalArgumentException("bad hex");
            }
            out[i] = (byte) ((high << 4) | low);
        }
        return out;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
