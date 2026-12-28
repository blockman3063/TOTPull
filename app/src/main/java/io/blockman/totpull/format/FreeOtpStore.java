package io.blockman.totpull.format;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * FreeOTP / FreeOTP+ token storage.
 *
 * <p>Legacy FreeOTP / FreeOTP+ on-disk format is {@code shared_prefs/tokens.xml}:
 * {@code tokenOrder} is a JSON array of keys, and each remaining {@code <string>}
 * is a token JSON object whose {@code secret} is a signed Java byte array.
 *
 * <p>FreeOTP+ 3.8 migrated tokens into the Room database {@code databases/otp-token-db},
 * table {@code otp_tokens}. Default authentication mode stores {@code secret} as
 * plaintext Base32 with {@code encryptionType=PLAIN_TEXT}.
 *
 * <p>FreeOTP 2.x keeps metadata in {@code shared_prefs/tokenStore.xml} and wraps
 * HMAC keys in Android Keystore; those files do not contain extractable secrets.
 */
public final class FreeOtpStore {
    public static final String PACKAGE_FREEOTP = "org.fedorahosted.freeotp";
    public static final String PACKAGE_FREEOTP_PLUS = "org.liberty.android.freeotpplus";
    public static final String PLUS_DATABASE = "otp-token-db";
    public static final String PLUS_TABLE = "otp_tokens";

    /** FreeOTP 2.x encrypted backup SharedPreferences (not written until {@code provision}). */
    public static final String BACKUP_PREFS = "tokenBackup";
    public static final String BACKUP_MASTER_JSON_KEY = "masterKey";
    /** AndroidKeyStore alias FreeOTP uses for AES/GCM backup wrapping. */
    public static final String KEYSTORE_MASTER_ALIAS = "masterKey";

    private FreeOtpStore() {
    }

    /**
     * True when the user completed backup setup ({@code TokenPersistence#provision}).
     * Only then does {@code Adapter.add} persist {@link #BACKUP_PREFS} ciphertext entries.
     */
    public static boolean isBackupProvisioned(SharedPreferences backupPrefs) {
        return backupPrefs != null
                && backupPrefs.getString(BACKUP_MASTER_JSON_KEY, null) != null;
    }

    public static boolean isFreeOtpPackage(String packageName) {
        return PACKAGE_FREEOTP.equals(packageName) || PACKAGE_FREEOTP_PLUS.equals(packageName);
    }

    public static List<TotpEntry> parsePrefs(Map<String, ?> prefs, String sourcePackage,
                                            String sourceLabel) {
        Map<String, String> strings = new java.util.LinkedHashMap<>();
        if (prefs != null) {
            for (Map.Entry<String, ?> entry : prefs.entrySet()) {
                if (entry.getValue() != null) {
                    strings.put(entry.getKey(), String.valueOf(entry.getValue()));
                }
            }
        }
        return parseStringMap(strings, sourcePackage, sourceLabel);
    }

    public static List<TotpEntry> parseTokensXml(String xml, String sourcePackage, String sourceLabel) {
        return parseStringMap(PrefsXml.readStrings(xml), sourcePackage, sourceLabel);
    }

    private static List<TotpEntry> parseStringMap(Map<String, String> strings,
                                                 String sourcePackage, String sourceLabel) {
        List<String> order = new ArrayList<>();
        String tokenOrder = strings.get("tokenOrder");
        if (tokenOrder != null && !tokenOrder.trim().isEmpty()) {
            try {
                JSONArray array = new JSONArray(tokenOrder);
                for (int i = 0; i < array.length(); i++) {
                    String key = array.optString(i, "");
                    if (!key.isEmpty()) {
                        order.add(key);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        Set<String> seen = new LinkedHashSet<>(order);
        for (String key : strings.keySet()) {
            if (!"tokenOrder".equals(key) && !"masterKey".equals(key)) {
                seen.add(key);
            }
        }

        List<TotpEntry> out = new ArrayList<>();
        for (String key : seen) {
            String raw = strings.get(key);
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            try {
                JSONObject token = new JSONObject(raw);
                TotpEntry entry = fromTokenJson(token, sourcePackage, sourceLabel);
                if (entry != null) {
                    out.add(entry);
                }
            } catch (Exception ignored) {
                // Encrypted FreeOTP 2.x blobs are not JSON objects with a secret.
            }
        }
        return out;
    }

    public static List<String> urisFromTokensXml(String xml, String sourcePackage, String sourceLabel) {
        List<String> uris = new ArrayList<>();
        for (TotpEntry entry : parseTokensXml(xml, sourcePackage, sourceLabel)) {
            String uri = OtpAuth.fromEntry(entry);
            if (uri != null) {
                uris.add(uri);
            }
        }
        return uris;
    }

    public static TotpEntry fromTokenJson(JSONObject o, String sourcePackage, String sourceLabel) {
        if (o == null) {
            return null;
        }
        String secret = secretFromJson(o.opt("secret"));
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        entry.issuer = firstNonEmpty(o.optString("issuer", ""),
                o.optString("issuerExt", ""),
                o.optString("issuerInt", ""),
                o.optString("issuerAlt", ""));
        entry.name = firstNonEmpty(o.optString("label", ""), o.optString("labelAlt", ""));
        entry.algorithm = OtpAuth.normalizeAlgo(o.optString("algo", o.optString("algorithm", "SHA1")));
        entry.digits = ParserFields.flexibleInt(o, 6, "digits");
        entry.period = ParserFields.flexibleInt(o, 30, "period");
        entry.counter = ParserFields.flexibleLong(o, 0, "counter");

        String type = o.optString("type", "TOTP").toUpperCase(Locale.ROOT);
        if (type.contains("HOTP")) {
            entry.type = TotpEntry.TYPE_HOTP;
        } else if (type.contains("STEAM")) {
            entry.type = TotpEntry.TYPE_STEAM;
            entry.digits = 5;
        }
        if (!entry.isSupported()) {
            return null;
        }
        entry.sourceLabel = sourceLabel == null || sourceLabel.isEmpty() ? "FreeOTP" : sourceLabel;
        entry.sourcePackage = sourcePackage == null || sourcePackage.isEmpty()
                ? PACKAGE_FREEOTP : sourcePackage;
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        applyFirstCategory(entry, o.optJSONArray("categories"));
        return entry;
    }

    /**
     * One FreeOTP+ 3.8 {@code otp_tokens} row. Encrypted secrets ({@code encryptionType}
     * other than {@code PLAIN_TEXT}) are skipped because the wrapping key is not on disk
     * in extractable form.
     */
    public static TotpEntry fromOtpTokenRow(String secret, String issuer, String label,
                                           String tokenType, String algorithm, int digits,
                                           int period, long counter, String encryptionType,
                                           String categoriesJson, String sourcePackage,
                                           String sourceLabel) {
        if (encryptionType != null && !encryptionType.isEmpty()
                && !"PLAIN_TEXT".equalsIgnoreCase(encryptionType.trim())) {
            return null;
        }
        JSONObject token = new JSONObject();
        try {
            token.put("secret", secret == null ? "" : secret);
            token.put("issuer", issuer == null ? "" : issuer);
            token.put("label", label == null ? "" : label);
            token.put("type", tokenType == null ? "TOTP" : tokenType);
            token.put("algo", algorithm == null ? "SHA1" : algorithm);
            token.put("digits", digits);
            token.put("period", period);
            token.put("counter", counter);
            if (categoriesJson != null && categoriesJson.trim().startsWith("[")) {
                token.put("categories", new JSONArray(categoriesJson));
            }
        } catch (Exception e) {
            return null;
        }
        return fromTokenJson(token, sourcePackage, sourceLabel);
    }

    /**
     * Builds a {@link TotpEntry} from FreeOTP 2.x {@link org.fedorahosted.freeotp.Token#serialize()}
     * JSON plus a raw HMAC key captured in-process (import, backup decrypt, etc.).
     */
    /**
     * Decrypts FreeOTP 2.x {@code tokenBackup} rows. Backup {@link EncryptedKey} blobs are
     * encrypted with the Keystore {@code masterKey} handle but decrypted in-app with the same
     * software AES bytes returned by {@code MasterKey#decrypt(password)} — using the Keystore key
     * in {@code Cipher.DECRYPT_MODE} throws {@code InvalidKeyException} ({@code PURPOSE_ENCRYPT}).
     */
    public static List<TotpEntry> entriesFromProvisionedBackup(Context context,
                                                               String sourcePackage,
                                                               String sourceLabel) {
        return entriesFromProvisionedBackup(
                context, null, null, sourcePackage, sourceLabel);
    }

    public static List<TotpEntry> entriesFromProvisionedBackup(Context context,
                                                               SecretKey softwareAesMaster,
                                                               ClassLoader appClassLoader,
                                                               String sourcePackage,
                                                               String sourceLabel) {
        if (context == null) {
            return Collections.emptyList();
        }
        SharedPreferences backups = context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE);
        if (!isBackupProvisioned(backups)) {
            return Collections.emptyList();
        }
        SecretKey aesMaster = softwareAesMaster;
        if (aesMaster == null) {
            aesMaster = loadKeystoreMasterAes();
        }
        if (aesMaster == null) {
            return Collections.emptyList();
        }
        List<TotpEntry> out = new ArrayList<>();
        for (Map.Entry<String, ?> row : backups.getAll().entrySet()) {
            String uuid = row.getKey();
            if (BACKUP_MASTER_JSON_KEY.equals(uuid) || uuid.endsWith("-token")) {
                continue;
            }
            if (!(row.getValue() instanceof String)) {
                continue;
            }
            String tokenJson = backups.getString(uuid + "-token", null);
            if (tokenJson == null || tokenJson.trim().isEmpty()) {
                continue;
            }
            try {
                JSONObject wrapper = new JSONObject((String) row.getValue());
                JSONObject enc = new JSONObject(wrapper.getString("key"));
                byte[] raw = decryptBackupHmacKey(enc, aesMaster, appClassLoader);
                if (raw == null || raw.length == 0) {
                    continue;
                }
                String secret = TotpGenerator.base32Encode(raw);
                TotpEntry entry = entryFromSerializedTokenJson(
                        tokenJson, secret, sourcePackage, sourceLabel);
                if (entry != null) {
                    out.add(entry);
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static SecretKey loadKeystoreMasterAes() {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            java.security.Key master = keyStore.getKey(KEYSTORE_MASTER_ALIAS, null);
            if (master instanceof SecretKey) {
                return (SecretKey) master;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static byte[] decryptBackupHmacKey(JSONObject encryptedKeyJson, SecretKey aesMaster,
                                      ClassLoader appClassLoader) throws Exception {
        if (appClassLoader != null) {
            byte[] viaApp = decryptBackupHmacKeyViaApp(encryptedKeyJson, aesMaster, appClassLoader);
            if (viaApp != null && viaApp.length > 0) {
                return viaApp;
            }
        }
        return decryptBackupHmacKeyJava(encryptedKeyJson, aesMaster);
    }

    /** Mirrors {@code org.fedorahosted.freeotp.encryptor.EncryptedKey#decrypt}. */
    static byte[] decryptBackupHmacKeyViaApp(JSONObject encryptedKeyJson, SecretKey aesMaster,
                                             ClassLoader cl) {
        try {
            String keyJson = encryptedKeyJson.toString();
            Class<?> gsonClass = Class.forName("com.google.gson.Gson", false, cl);
            Object gson = gsonClass.getDeclaredConstructor().newInstance();
            Class<?> encClass = Class.forName(
                    "org.fedorahosted.freeotp.encryptor.EncryptedKey", false, cl);
            Object encKey = gsonClass.getMethod("fromJson", String.class, Class.class)
                    .invoke(gson, keyJson, encClass);
            java.lang.reflect.Method decrypt = encClass.getMethod("decrypt", SecretKey.class);
            Object hmacKey = decrypt.invoke(encKey, aesMaster);
            java.lang.reflect.Method encoded = hmacKey.getClass().getMethod("getEncoded");
            return (byte[]) encoded.invoke(hmacKey);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static byte[] decryptBackupHmacKeyJava(JSONObject encryptedKeyJson, SecretKey aesMaster)
            throws Exception {
        String cipherAlg = encryptedKeyJson.getString("mCipher");
        byte[] cipherText = gsonBytes(encryptedKeyJson.get("mCipherText"));
        byte[] parameters = gsonBytes(encryptedKeyJson.get("mParameters"));
        String tokenAlg = encryptedKeyJson.getString("mToken");
        byte[] nonce = parseGcmNonce(parameters);
        int tagBits = parseGcmTagBits(parameters);
        Cipher cipher = Cipher.getInstance(cipherAlg);
        cipher.init(Cipher.DECRYPT_MODE, aesMaster, new GCMParameterSpec(tagBits, nonce));
        cipher.updateAAD(tokenAlg.getBytes(StandardCharsets.UTF_8));
        return cipher.doFinal(cipherText);
    }

    /** Reads trailing tag-length integer from FreeOTP {@code mParameters} (default 128 bits). */
    static int parseGcmTagBits(byte[] parameters) {
        try {
            if (parameters == null || parameters.length < 3) {
                return 128;
            }
            for (int i = parameters.length - 3; i >= 0; i--) {
                if ((parameters[i] & 0xff) == 0x02 && (parameters[i + 1] & 0xff) == 0x01) {
                    return (parameters[i + 2] & 0xff) * 8;
                }
            }
        } catch (Throwable ignored) {
        }
        return 128;
    }

    /**
     * Extracts the GCM IV from FreeOTP's {@code mParameters} ASN.1 blob. Matches Aegis
     * {@code FreeOtpImporter#parseNonce} so decryption works across Conscrypt versions.
     */
    static byte[] parseGcmNonce(byte[] parameters) throws java.io.IOException {
        if (parameters == null || parameters.length < 4) {
            throw new java.io.IOException("empty GCM parameters");
        }
        int index = 0;
        if ((parameters[index] & 0xff) == 0x04) {
            return readDerOctetString(parameters, index);
        }
        if ((parameters[index] & 0xff) == 0x30) {
            int pos = index + 1;
            int child = index + 1 + derLengthBytes(parameters[pos]);
            if (child < parameters.length && (parameters[child] & 0xff) == 0x04) {
                return readDerOctetString(parameters, child);
            }
        }
        throw new java.io.IOException("GCM nonce not found in parameters");
    }

    private static byte[] readDerOctetString(byte[] data, int offset) throws java.io.IOException {
        if ((data[offset] & 0xff) != 0x04) {
            throw new java.io.IOException("expected OCTET STRING");
        }
        int pos = offset + 1;
        int len = readDerLength(data, pos);
        int header = (pos - offset) + derLengthBytes(data[pos]);
        int start = offset + header;
        if (start + len > data.length) {
            throw new java.io.IOException("truncated octets");
        }
        byte[] out = new byte[len];
        System.arraycopy(data, start, out, 0, len);
        return out;
    }

    private static int readDerLength(byte[] data, int offset) throws java.io.IOException {
        if (offset >= data.length) {
            throw new java.io.IOException("truncated length");
        }
        int first = data[offset] & 0xff;
        if (first < 0x80) {
            return first;
        }
        int count = first & 0x7f;
        if (count == 0 || offset + count >= data.length) {
            throw new java.io.IOException("invalid DER length");
        }
        int len = 0;
        for (int i = 1; i <= count; i++) {
            len = (len << 8) | (data[offset + i] & 0xff);
        }
        return len;
    }

    private static int derLengthBytes(int firstLengthByte) {
        int first = firstLengthByte & 0xff;
        if (first < 0x80) {
            return 1;
        }
        return 1 + (first & 0x7f);
    }

    static byte[] gsonBytes(Object value) {
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            byte[] raw = new byte[array.length()];
            for (int i = 0; i < array.length(); i++) {
                raw[i] = (byte) array.optInt(i);
            }
            return raw;
        }
        if (value == null || JSONObject.NULL.equals(value)) {
            return new byte[0];
        }
        String text = String.valueOf(value);
        return Base64.decode(text, Base64.DEFAULT);
    }

    public static TotpEntry entryFromSerializedTokenJson(String tokenJson, String secretBase32,
                                                        String sourcePackage, String sourceLabel) {
        if (tokenJson == null || tokenJson.trim().isEmpty()
                || secretBase32 == null || secretBase32.isEmpty()) {
            return null;
        }
        try {
            JSONObject token = new JSONObject(tokenJson);
            token.put("secret", secretBase32);
            return fromTokenJson(token, sourcePackage, sourceLabel);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** True when {@code xml} is FreeOTP 2.x {@code tokenStore.xml} metadata without secrets. */
    public static boolean looksLikeKeystoreTokenStore(String xml) {
        if (xml == null || xml.isEmpty()) {
            return false;
        }
        Map<String, String> strings = PrefsXml.readStrings(xml);
        if (!strings.containsKey("tokenOrder")) {
            return false;
        }
        boolean sawToken = false;
        for (Map.Entry<String, String> entry : strings.entrySet()) {
            if ("tokenOrder".equals(entry.getKey()) || "masterKey".equals(entry.getKey())) {
                continue;
            }
            String raw = entry.getValue();
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            try {
                JSONObject token = new JSONObject(raw);
                sawToken = true;
                if (token.has("secret")) {
                    return false;
                }
            } catch (Exception ignored) {
                return false;
            }
        }
        return sawToken;
    }

    /** Accepts a Base32/Base64 string or FreeOTP's signed-byte JSON array. */
    public static String secretFromJson(Object secret) {
        return ParserFields.secretFromJsonValue(secret);
    }

    private static void applyFirstCategory(TotpEntry entry, JSONArray categories) {
        if (entry == null || categories == null || categories.length() == 0) {
            return;
        }
        String first = categories.optString(0, "");
        if (first != null && !first.trim().isEmpty()) {
            entry.group = first;
        }
    }

    private static String firstNonEmpty(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return "";
    }
}
