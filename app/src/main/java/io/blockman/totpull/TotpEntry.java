package io.blockman.totpull;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.UUID;

import io.blockman.totpull.format.OtpAuth;

/**
 * One OTP account. The field set mirrors what Aegis exposes in its editor, so entries can move
 * between the two apps without losing information.
 *
 * <p>{@code sourcePackage} is the package name of the app this entry was extracted from. The list
 * groups on it, and it is the hook for "sync from this app again" later. Hand-added entries have
 * an empty sourcePackage.
 */
public class TotpEntry {
    public static final String TYPE_TOTP = "TOTP";
    public static final String TYPE_HOTP = "HOTP";
    public static final String TYPE_STEAM = "STEAM";
    public static final String TYPE_YANDEX = "YANDEX";
    public static final String TYPE_MOTP = "MOTP";

    public String id = UUID.randomUUID().toString();
    public String name = "";
    public String issuer = "";
    public String group = "";
    public String note = "";
    public String secret = "";
    public String type = TYPE_TOTP;
    public String algorithm = "SHA1";
    public int digits = 6;
    public int period = 30;
    public long counter = 0;
    public String pin = "";
    public int usageCount = 0;
    public long lastUsedAt = 0;
    public boolean pinned = false;
    public String sourcePackage = "";
    public String sourceLabel = "";
    /**
     * Optional custom icon override: trimmed relative filename inside the installed Aegis
     * icon pack (for example {@code SVG/github.svg}). Empty means automatic issuer matching.
     */
    public String iconKey = "";

    public TotpEntry() {
    }

    public boolean isSteam() {
        return TYPE_STEAM.equals(type);
    }

    public boolean isHotp() {
        return TYPE_HOTP.equals(type);
    }

    /** Whether a code can actually be produced for this entry today. */
    public boolean isSupported() {
        return !(TYPE_YANDEX.equals(type) || TYPE_MOTP.equals(type));
    }

    public String getAlgorithmForMac() {
        String a = algorithm == null ? "SHA1" : algorithm.replace("-", "");
        if (a.equals("SHA1") || a.equals("SHA256") || a.equals("SHA512")) {
            return a;
        }
        return "SHA1";
    }

    /** De-duplication key: same issuer + name + secret means the same token. */
    public String key() {
        String n = name == null ? "" : name;
        return (issuer == null ? "" : issuer) + "|" + n + "|"
                + TotpGenerator.canonicalSecret(secret);
    }

    public String displayName() {
        if (issuer != null && issuer.length() > 0) {
            // Older vaults stored the literal Chinese default; show it localized.
            return "未命名".equals(issuer) ? AppStrings.get(R.string.unnamed) : issuer;
        }
        return name == null || name.isEmpty() ? AppStrings.get(R.string.unnamed) : name;
    }

    public String displayAccount() {
        if (name != null && name.length() > 0) {
            return name;
        }
        return issuer == null ? "" : issuer;
    }

    /** App label when known, package name otherwise. */
    public String displaySource() {
        String label = localizedSourceLabel(sourcePackage, sourceLabel);
        if (!label.isEmpty()) {
            return label;
        }
        if (sourcePackage != null && sourcePackage.length() > 0) {
            return sourcePackage;
        }
        return "";
    }

    /**
     * Maps known built-in source labels (including legacy Chinese labels persisted in older
     * vaults) to the active app locale while preserving custom user-renamed labels.
     */
    public static String localizedSourceLabel(String sourcePackage, String sourceLabel) {
        String trimmed = sourceLabel == null ? "" : sourceLabel.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String pkg = sourcePackage == null ? "" : sourcePackage.trim();
        if ("谷歌验证器".equals(trimmed) || "Google 验证器".equals(trimmed)) {
            return "Google Authenticator";
        }
        if ("Bitwarden 验证器".equals(trimmed)
                || ("com.bitwarden.authenticator".equals(pkg)
                        && "Bitwarden Authenticator".equals(trimmed))) {
            String localized = AppStrings.get(R.string.extract_bitwarden_authenticator);
            return localized.isEmpty() ? "Bitwarden Authenticator" : localized;
        }
        if (pkg.isEmpty() && ("本地添加".equals(trimmed) || "Local".equals(trimmed))) {
            String localized = AppStrings.get(R.string.local_source);
            return localized.isEmpty() ? trimmed : localized;
        }
        return trimmed;
    }

    public String toOtpauthUri() {
        String label = (issuer == null ? "" : issuer) + ":" + (name == null ? "" : name);
        StringBuilder sb = new StringBuilder("otpauth://");
        if (isSteam()) {
            sb.append("steam/");
        } else if (isHotp()) {
            sb.append("hotp/");
        } else {
            sb.append("totp/");
        }
        sb.append(encode(label));
        // Export a secret any otpauth consumer can use. Old double-encoded GA secrets must not
        // leak out here - they would generate wrong codes everywhere except inside TOTPull.
        sb.append("?secret=").append(TotpGenerator.canonicalSecret(secret));
        if (issuer != null && issuer.length() > 0) {
            sb.append("&issuer=").append(encode(issuer));
        }
        if (isHotp()) {
            sb.append("&counter=").append(counter);
        }
        sb.append("&algorithm=").append(getAlgorithmForMac());
        sb.append("&digits=").append(digits);
        if (!isHotp()) {
            sb.append("&period=").append(period);
        }
        return sb.toString();
    }

    private static String encode(String s) {
        try {
            // URLEncoder uses '+' for spaces; otpauth consumers treat that as a literal plus.
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name == null ? "" : name);
        o.put("issuer", issuer == null ? "" : issuer);
        o.put("group", group == null ? "" : group);
        o.put("note", note == null ? "" : note);
        o.put("secret", secret);
        o.put("type", type);
        o.put("algorithm", algorithm);
        o.put("digits", digits);
        o.put("period", period);
        o.put("counter", counter);
        o.put("pin", pin == null ? "" : pin);
        o.put("usageCount", usageCount);
        o.put("lastUsedAt", lastUsedAt);
        o.put("pinned", pinned);
        o.put("sourcePackage", sourcePackage == null ? "" : sourcePackage);
        o.put("sourceLabel", sourceLabel == null ? "" : sourceLabel);
        o.put("iconKey", iconKey == null ? "" : iconKey.trim());
        return o;
    }

    public static TotpEntry fromJson(JSONObject o) {
        TotpEntry e = new TotpEntry();
        e.id = o.optString("id", UUID.randomUUID().toString());
        // "account" is the field name used by the first version of the vault file.
        e.name = o.has("name") ? o.optString("name", "") : o.optString("account", "");
        e.issuer = o.optString("issuer", "");
        e.group = o.optString("group", "");
        e.note = o.optString("note", "");
        e.secret = o.optString("secret", "");
        e.type = o.optString("type", TYPE_TOTP);
        e.algorithm = o.optString("algorithm", "SHA1");
        e.digits = o.optInt("digits", 6);
        e.period = o.optInt("period", 30);
        e.counter = o.optLong("counter", 0);
        e.pin = o.optString("pin", "");
        e.usageCount = o.optInt("usageCount", 0);
        e.lastUsedAt = o.optLong("lastUsedAt", 0);
        e.pinned = o.optBoolean("pinned", false);
        e.sourcePackage = o.optString("sourcePackage", "");
        e.sourceLabel = o.optString("sourceLabel", "");
        e.iconKey = o.optString("iconKey", "");
        if (e.iconKey != null) {
            e.iconKey = e.iconKey.trim();
        } else {
            e.iconKey = "";
        }
        // One-time normalization: the old Chinese label was stored verbatim; both locales
        // now use the English product name.
        if ("谷歌验证器".equals(e.sourceLabel)) {
            e.sourceLabel = "Google Authenticator";
        }
        return e;
    }

    /** Parses otpauth:// URIs. Returns null when the URI is not one we can use. */
    public static TotpEntry fromOtpauth(String uriString) {
        if (uriString == null) {
            return null;
        }
        String s = uriString.trim();
        if (!s.startsWith("otpauth://")) {
            return null;
        }

        // Parse without android.net.Uri so JVM unit tests can exercise ImportEngine.
        String rest = s.substring("otpauth://".length());
        int slash = rest.indexOf('/');
        if (slash <= 0) {
            return null;
        }
        String host = rest.substring(0, slash);
        String pathAndQuery = rest.substring(slash + 1);
        int q = pathAndQuery.indexOf('?');
        String rawPath = q < 0 ? pathAndQuery : pathAndQuery.substring(0, q);
        String query = q < 0 ? "" : pathAndQuery.substring(q + 1);

        String hostLower = host.toLowerCase(Locale.ROOT);
        String entryType;
        if ("totp".equals(hostLower)) {
            entryType = TYPE_TOTP;
        } else if ("hotp".equals(hostLower)) {
            entryType = TYPE_HOTP;
        } else if ("steam".equals(hostLower)) {
            entryType = TYPE_STEAM;
        } else if (hostLower.contains("motp") || hostLower.contains("yandex")) {
            return null;
        } else {
            return null;
        }

        String secret = queryParam(query, "secret");
        if (secret == null) {
            return null;
        }
        secret = TotpGenerator.normalizeAnySecret(secret);
        if (secret.isEmpty() || !TotpGenerator.isValidBase32(secret)) {
            return null;
        }

        String label = decodeUri(rawPath);
        if (label != null && label.startsWith("/")) {
            label = label.substring(1);
        }
        String issuer = "";
        String name = label == null ? "" : label;
        if (name.contains(":")) {
            String[] parts = name.split(":", 2);
            issuer = parts[0];
            name = parts.length > 1 ? parts[1] : "";
        }

        String issuerParam = queryParam(query, "issuer");
        if (issuerParam != null && issuerParam.length() > 0 && issuer.isEmpty()) {
            issuer = issuerParam;
        }
        if (issuer.isEmpty() && name.isEmpty() && label != null) {
            name = label;
        }

        String algorithm = OtpAuth.normalizeAlgo(queryParam(query, "algorithm"));
        int digits = TYPE_STEAM.equals(entryType) ? 5 : 6;
        int period = 30;
        long counter = 0;
        digits = parseUriInt(queryParam(query, "digits"), digits);
        period = parseUriInt(queryParam(query, "period"), period);
        counter = parseUriLong(queryParam(query, "counter"), counter);

        if (digits < 5 || digits > 8) {
            digits = TYPE_STEAM.equals(entryType) ? 5 : 6;
        }
        if (period < 10 || period > 300) {
            period = 30;
        }
        if (TYPE_STEAM.equals(entryType)) {
            algorithm = "SHA1";
            digits = 5;
            period = 30;
        }

        TotpEntry e = new TotpEntry();
        e.name = name;
        e.issuer = issuer;
        e.secret = secret;
        e.type = entryType;
        e.algorithm = algorithm == null || algorithm.isEmpty() ? "SHA1" : algorithm;
        e.digits = digits;
        e.period = period;
        e.counter = counter;
        if (e.issuer.isEmpty()) {
            e.issuer = e.name;
        }
        return e;
    }

    private static int parseUriInt(String raw, int defaultValue) {
        if (raw == null || raw.isEmpty()) {
            return defaultValue;
        }
        try {
            if (raw.contains(".")) {
                return (int) Double.parseDouble(raw);
            }
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static long parseUriLong(String raw, long defaultValue) {
        if (raw == null || raw.isEmpty()) {
            return defaultValue;
        }
        try {
            if (raw.contains(".")) {
                return (long) Double.parseDouble(raw);
            }
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static String queryParam(String query, String key) {
        if (query == null || query.isEmpty() || key == null) {
            return null;
        }
        String keyLower = key.toLowerCase(Locale.ROOT);
        String[] parts = query.split("&");
        for (String part : parts) {
            int eq = part.indexOf('=');
            String name = eq < 0 ? part : part.substring(0, eq);
            String decodedName = decodeUri(name);
            if (decodedName == null
                    || !keyLower.equals(decodedName.toLowerCase(Locale.ROOT))) {
                continue;
            }
            return eq < 0 ? "" : decodeUri(part.substring(eq + 1));
        }
        return null;
    }

    private static String decodeUri(String value) {
        if (value == null) {
            return null;
        }
        try {
            return java.net.URLDecoder.decode(value.replace("+", "%2B"), "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }
}
