package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;
import io.blockman.totpull.TotpStore;

/**
 * Lossless TOTPull private backup codec.
 *
 * <p>A plaintext document ({@code .totpull.json}) carries every vault field, the codes-page
 * layout, and optional display preferences. An encrypted document ({@code .totpull}) wraps
 * that same JSON with scrypt + AES-256-GCM: a 256-bit key, a 12-byte IV and a 128-bit tag.
 *
 * <p>This class does no UI work. Callers catch {@link TotpullException} and branch on
 * {@link Reason} so a wrong password, an unknown version and a corrupt file can each show
 * their own message.
 */
public final class TotpullBackup {

    public static final String FORMAT = "totpull-backup";
    public static final int VERSION = 1;

    public enum Reason {
        WRONG_PASSWORD,
        UNSUPPORTED_VERSION,
        BAD_FORMAT
    }

    public static final class TotpullException extends Exception {
        public final Reason reason;

        TotpullException(Reason reason, String message, Throwable cause) {
            super(message, cause);
            this.reason = reason;
        }
    }

    /** Codes-page grouping, sorting and collapsed sections stored with the vault. */
    public static final class LayoutState {
        public String groupMode = "source";
        public String sortMode = "custom";
        public boolean sortDescending = false;
        public final List<String> collapsedSections = new ArrayList<>();
    }

    /** Display and behaviour preferences. Optional in the backup document. */
    public static final class PrefsState {
        public String themeMode = "system";
        public boolean dynamicColor = true;
        public boolean amoledDark = false;
        public boolean hideCodes = false;
        public boolean nextCodePreview = true;
        public boolean secureScreen = false;
        public boolean hapticFeedback = true;
    }

    /** Result of decoding a plaintext TOTPull backup. */
    public static final class Decoded {
        public final List<TotpEntry> entries = new ArrayList<>();
        public LayoutState layout;
        public PrefsState prefs;
        public long exportedAt;
        public String appVersion = "";
    }

    private static final int SCRYPT_N = 32768;
    private static final int SCRYPT_R = 8;
    private static final int SCRYPT_P = 1;
    private static final int KEY_LEN = 32;
    private static final int SALT_LEN = 32;
    private static final int IV_LEN = 12;
    private static final int TAG_LEN = 16;

    private TotpullBackup() {
    }

    /** True when {@code text} is a TOTPull backup envelope, encrypted or plaintext. */
    public static boolean isTotpullBackup(String text) {
        JSONObject root = parseRoot(text);
        return root != null && FORMAT.equals(root.optString("format", ""));
    }

    /** True when {@code text} is an encrypted TOTPull {@code .totpull} envelope. */
    public static boolean isEncrypted(String text) {
        JSONObject root = parseRoot(text);
        return root != null
                && FORMAT.equals(root.optString("format", ""))
                && root.optBoolean("encrypted", false);
    }

    /**
     * Writes a plaintext backup. Secrets are canonicalized; entry order is preserved
     * exactly as given. {@code layout} and {@code prefs} may be null.
     */
    public static String encodePlain(List<TotpEntry> entries, LayoutState layout,
            PrefsState prefs, String appVersion) throws TotpullException {
        try {
            JSONObject root = new JSONObject();
            root.put("format", FORMAT);
            root.put("version", VERSION);
            root.put("encrypted", false);
            root.put("exportedAt", System.currentTimeMillis());
            root.put("appVersion", appVersion == null ? "" : appVersion);
            if (layout != null) {
                root.put("layout", layoutToJson(layout));
            }
            if (prefs != null) {
                root.put("preferences", prefsToJson(prefs));
            }
            JSONArray out = new JSONArray();
            if (entries != null) {
                for (TotpEntry e : entries) {
                    if (e == null) {
                        continue;
                    }
                    // TotpEntry.toJson() writes every vault field, including iconKey.
                    JSONObject o = e.toJson();
                    o.put("secret", TotpGenerator.canonicalSecret(e.secret));
                    out.put(o);
                }
            }
            root.put("entries", out);
            return root.toString(2);
        } catch (Exception e) {
            throw new TotpullException(Reason.BAD_FORMAT, "failed to encode TOTPull backup", e);
        }
    }

    /**
     * Encrypts a plaintext backup with scrypt (N=32768, r=8, p=1) and AES-256-GCM.
     * The returned document is the {@code .totpull} envelope.
     */
    public static String encodeEncrypted(List<TotpEntry> entries, LayoutState layout,
            PrefsState prefs, String appVersion, char[] password) throws TotpullException {
        if (password == null) {
            throw new TotpullException(Reason.BAD_FORMAT, "missing password", null);
        }
        String plain = encodePlain(entries, layout, prefs, appVersion);
        SecureRandom rng = new SecureRandom();
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        byte[] key = null;
        byte[] plainBytes = null;
        try {
            rng.nextBytes(salt);
            rng.nextBytes(iv);
            key = Scrypt.derive(password, salt, SCRYPT_N, SCRYPT_R, SCRYPT_P, KEY_LEN);
            plainBytes = plain.getBytes(StandardCharsets.UTF_8);
            byte[] encrypted = gcmEncrypt(key, iv, plainBytes);
            byte[] cipherText = Arrays.copyOfRange(encrypted, 0, encrypted.length - TAG_LEN);
            byte[] tag = Arrays.copyOfRange(encrypted, encrypted.length - TAG_LEN, encrypted.length);

            JSONObject kdf = new JSONObject();
            kdf.put("name", "scrypt");
            kdf.put("n", SCRYPT_N);
            kdf.put("r", SCRYPT_R);
            kdf.put("p", SCRYPT_P);
            kdf.put("salt", toHex(salt));

            JSONObject cipher = new JSONObject();
            cipher.put("name", "AES-256-GCM");
            cipher.put("iv", toHex(iv));
            cipher.put("tag", toHex(tag));

            JSONObject root = new JSONObject();
            root.put("format", FORMAT);
            root.put("version", VERSION);
            root.put("encrypted", true);
            root.put("kdf", kdf);
            root.put("cipher", cipher);
            root.put("payload", toBase64(cipherText));
            return root.toString(2);
        } catch (TotpullException e) {
            throw e;
        } catch (Exception e) {
            throw new TotpullException(Reason.BAD_FORMAT, "failed to encrypt TOTPull backup", e);
        } finally {
            if (plainBytes != null) {
                Arrays.fill(plainBytes, (byte) 0);
            }
            if (key != null) {
                Arrays.fill(key, (byte) 0);
            }
        }
    }

    /** Parses a plaintext TOTPull backup. Throws when the document is encrypted or invalid. */
    public static Decoded decodePlain(String json) throws TotpullException {
        JSONObject root = requireRoot(json);
        requireFormatAndVersion(root);
        if (root.optBoolean("encrypted", false)) {
            throw new TotpullException(Reason.BAD_FORMAT,
                    "encrypted TOTPull backup must be decrypted first", null);
        }
        return decodeBody(root);
    }

    /**
     * Decrypts an encrypted {@code .totpull} envelope and parses the inner plaintext backup.
     * A GCM tag failure is reported as {@link Reason#WRONG_PASSWORD}; a truncated or
     * structurally invalid envelope is {@link Reason#BAD_FORMAT}.
     */
    public static Decoded decodeEncrypted(String json, char[] password) throws TotpullException {
        if (password == null) {
            throw new TotpullException(Reason.BAD_FORMAT, "missing password", null);
        }
        JSONObject root = requireRoot(json);
        requireFormatAndVersion(root);
        if (!root.optBoolean("encrypted", false)) {
            throw new TotpullException(Reason.BAD_FORMAT, "backup is not encrypted", null);
        }
        JSONObject kdf = root.optJSONObject("kdf");
        JSONObject cipher = root.optJSONObject("cipher");
        String payload = root.optString("payload", "");
        if (kdf == null || cipher == null || payload.isEmpty()) {
            throw new TotpullException(Reason.BAD_FORMAT, "missing kdf, cipher or payload", null);
        }
        if (!"scrypt".equalsIgnoreCase(kdf.optString("name", ""))) {
            throw new TotpullException(Reason.BAD_FORMAT, "unsupported kdf", null);
        }
        if (!"AES-256-GCM".equalsIgnoreCase(cipher.optString("name", ""))) {
            throw new TotpullException(Reason.BAD_FORMAT, "unsupported cipher", null);
        }

        byte[] key = null;
        byte[] plain = null;
        try {
            byte[] salt = fromHex(kdf.optString("salt", ""));
            int n = kdf.optInt("n", 0);
            int r = kdf.optInt("r", 0);
            int p = kdf.optInt("p", 0);
            byte[] iv = fromHex(cipher.optString("iv", ""));
            byte[] tag = fromHex(cipher.optString("tag", ""));
            byte[] cipherText = fromBase64(payload);
            if (salt.length == 0 || iv.length != IV_LEN || tag.length != TAG_LEN
                    || cipherText.length == 0) {
                throw new TotpullException(Reason.BAD_FORMAT, "invalid cipher parameters", null);
            }
            key = Scrypt.derive(password, salt, n, r, p, KEY_LEN);
            plain = gcmDecrypt(key, iv, concat(cipherText, tag));
            return decodePlain(new String(plain, StandardCharsets.UTF_8));
        } catch (TotpullException e) {
            throw e;
        } catch (AEADBadTagException e) {
            throw new TotpullException(Reason.WRONG_PASSWORD, "wrong password or tampered backup", e);
        } catch (IllegalArgumentException e) {
            throw new TotpullException(Reason.BAD_FORMAT, "invalid encrypted TOTPull backup", e);
        } catch (Exception e) {
            throw new TotpullException(Reason.BAD_FORMAT, "failed to decrypt TOTPull backup", e);
        } finally {
            if (plain != null) {
                Arrays.fill(plain, (byte) 0);
            }
            if (key != null) {
                Arrays.fill(key, (byte) 0);
            }
        }
    }

    private static Decoded decodeBody(JSONObject root) throws TotpullException {
        try {
            Decoded decoded = new Decoded();
            decoded.exportedAt = root.optLong("exportedAt", 0);
            decoded.appVersion = root.optString("appVersion", "");

            JSONObject layoutObj = root.optJSONObject("layout");
            decoded.layout = layoutObj == null ? new LayoutState() : layoutFromJson(layoutObj);

            JSONObject prefsObj = root.optJSONObject("preferences");
            decoded.prefs = prefsObj == null ? null : prefsFromJson(prefsObj);

            JSONArray entries = root.optJSONArray("entries");
            if (entries != null) {
                for (int i = 0; i < entries.length(); i++) {
                    JSONObject o = entries.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    // TotpEntry.fromJson() restores iconKey; missing keys stay empty.
                    decoded.entries.add(TotpEntry.fromJson(o));
                }
            }
            // A backup can carry the same id twice; uniquify before the UI or vault sees it.
            TotpStore.ensureUniqueIds(decoded.entries);
            return decoded;
        } catch (Exception e) {
            throw new TotpullException(Reason.BAD_FORMAT, "invalid TOTPull backup body", e);
        }
    }

    private static JSONObject layoutToJson(LayoutState layout) throws Exception {
        JSONObject o = new JSONObject();
        o.put("groupMode", layout.groupMode == null ? "source" : layout.groupMode);
        o.put("sortMode", layout.sortMode == null ? "custom" : layout.sortMode);
        o.put("sortDescending", layout.sortDescending);
        JSONArray collapsed = new JSONArray();
        if (layout.collapsedSections != null) {
            for (String key : layout.collapsedSections) {
                if (key != null) {
                    collapsed.put(key);
                }
            }
        }
        o.put("collapsedSections", collapsed);
        return o;
    }

    private static LayoutState layoutFromJson(JSONObject o) {
        LayoutState layout = new LayoutState();
        layout.groupMode = o.optString("groupMode", "source");
        layout.sortMode = o.optString("sortMode", "custom");
        layout.sortDescending = o.optBoolean("sortDescending", false);
        JSONArray collapsed = o.optJSONArray("collapsedSections");
        if (collapsed != null) {
            for (int i = 0; i < collapsed.length(); i++) {
                String key = collapsed.optString(i, "");
                if (!key.isEmpty()) {
                    layout.collapsedSections.add(key);
                }
            }
        }
        return layout;
    }

    private static JSONObject prefsToJson(PrefsState prefs) throws Exception {
        JSONObject o = new JSONObject();
        o.put("themeMode", prefs.themeMode == null ? "system" : prefs.themeMode);
        o.put("dynamicColor", prefs.dynamicColor);
        o.put("amoledDark", prefs.amoledDark);
        o.put("hideCodes", prefs.hideCodes);
        o.put("nextCodePreview", prefs.nextCodePreview);
        o.put("secureScreen", prefs.secureScreen);
        o.put("hapticFeedback", prefs.hapticFeedback);
        return o;
    }

    private static PrefsState prefsFromJson(JSONObject o) {
        PrefsState prefs = new PrefsState();
        prefs.themeMode = o.optString("themeMode", "system");
        prefs.dynamicColor = o.optBoolean("dynamicColor", true);
        prefs.amoledDark = o.optBoolean("amoledDark", false);
        prefs.hideCodes = o.optBoolean("hideCodes", false);
        prefs.nextCodePreview = o.optBoolean("nextCodePreview", true);
        prefs.secureScreen = o.optBoolean("secureScreen", false);
        prefs.hapticFeedback = o.optBoolean("hapticFeedback", true);
        return prefs;
    }

    private static JSONObject parseRoot(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (!t.isEmpty() && t.charAt(0) == '\uFEFF') {
            t = t.substring(1).trim();
        }
        if (t.isEmpty() || t.charAt(0) != '{') {
            return null;
        }
        try {
            return new JSONObject(t);
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject requireRoot(String text) throws TotpullException {
        JSONObject root = parseRoot(text);
        if (root == null) {
            throw new TotpullException(Reason.BAD_FORMAT, "not a TOTPull backup", null);
        }
        return root;
    }

    private static void requireFormatAndVersion(JSONObject root) throws TotpullException {
        if (!FORMAT.equals(root.optString("format", ""))) {
            throw new TotpullException(Reason.BAD_FORMAT, "not a TOTPull backup", null);
        }
        int version = root.optInt("version", 0);
        if (version != VERSION) {
            throw new TotpullException(Reason.UNSUPPORTED_VERSION,
                    "unsupported TOTPull backup version", null);
        }
    }

    private static byte[] gcmEncrypt(byte[] key, byte[] nonce, byte[] plain) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_LEN * 8, nonce));
        return cipher.doFinal(plain);
    }

    private static byte[] gcmDecrypt(byte[] key, byte[] nonce, byte[] input) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_LEN * 8, nonce));
        return cipher.doFinal(input);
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
