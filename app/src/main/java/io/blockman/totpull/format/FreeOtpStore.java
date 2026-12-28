package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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

    private FreeOtpStore() {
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
        entry.digits = o.optInt("digits", 6);
        entry.period = o.optInt("period", 30);
        entry.counter = o.optLong("counter", 0);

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
        if (secret instanceof JSONArray) {
            JSONArray array = (JSONArray) secret;
            if (array.length() == 0) {
                return "";
            }
            byte[] raw = new byte[array.length()];
            for (int i = 0; i < array.length(); i++) {
                raw[i] = (byte) array.optInt(i);
            }
            return TotpGenerator.base32Encode(raw);
        }
        if (secret == null || JSONObject.NULL.equals(secret)) {
            return "";
        }
        return TotpGenerator.normalizeAnySecret(String.valueOf(secret));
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
