package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.Set;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/** Shared resilient field extraction for import parsers and generic JSON fallback. */
public final class ParserFields {
    private static final String[] SECRET_KEYS = {
            "secret", "decryptedSecret", "encryptedSecret", "shared_secret", "sharedSecret",
            "seed", "key", "totp", "otp", "token", "authenticatorSecret", "AuthenticatorSecret",
    };
    private static final String[] NAME_KEYS = {
            "label", "name", "account", "username", "title", "originalName",
    };
    private static final String[] ISSUER_KEYS = {
            "issuer", "issuerExt", "issuerInt", "service", "originalIssuer", "company",
    };
    private static final String[] URI_KEYS = {
            "uri", "otpauth", "link", "url",
    };
    private static final String[] CONTAINER_KEYS = {
            "entries", "items", "tokens", "services", "accounts", "authenticators",
            "Authenticators", "vault", "db", "data", "records", "list",
    };

    private ParserFields() {
    }

    public static String firstString(JSONObject o, String... keys) {
        if (o == null || keys == null) {
            return "";
        }
        for (String key : keys) {
            if (key == null || !o.has(key) || o.isNull(key)) {
                continue;
            }
            Object raw = o.opt(key);
            if (raw instanceof JSONObject || raw instanceof JSONArray) {
                continue;
            }
            String value = String.valueOf(raw).trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) {
                return value;
            }
        }
        return "";
    }

    public static int flexibleInt(JSONObject o, int defaultValue, String... keys) {
        if (o == null || keys == null) {
            return defaultValue;
        }
        for (String key : keys) {
            if (key == null || !o.has(key) || o.isNull(key)) {
                continue;
            }
            Object raw = o.opt(key);
            if (raw instanceof Number) {
                return ((Number) raw).intValue();
            }
            String text = String.valueOf(raw).trim();
            if (text.isEmpty()) {
                continue;
            }
            try {
                if (text.contains(".")) {
                    return (int) Double.parseDouble(text);
                }
                return Integer.parseInt(text);
            } catch (NumberFormatException ignored) {
            }
        }
        return defaultValue;
    }

    public static long flexibleLong(JSONObject o, long defaultValue, String... keys) {
        if (o == null || keys == null) {
            return defaultValue;
        }
        for (String key : keys) {
            if (key == null || !o.has(key) || o.isNull(key)) {
                continue;
            }
            Object raw = o.opt(key);
            if (raw instanceof Number) {
                return ((Number) raw).longValue();
            }
            String text = String.valueOf(raw).trim();
            if (text.isEmpty()) {
                continue;
            }
            try {
                if (text.contains(".")) {
                    return (long) Double.parseDouble(text);
                }
                return Long.parseLong(text);
            } catch (NumberFormatException ignored) {
            }
        }
        return defaultValue;
    }

    /** Base32, hex, base64, or signed/unsigned Java byte arrays. */
    public static String secretFromJsonValue(Object secret) {
        if (secret instanceof JSONArray) {
            JSONArray array = (JSONArray) secret;
            if (array.length() == 0) {
                return "";
            }
            Object first = array.opt(0);
            if (first instanceof JSONArray) {
                return secretFromJsonValue(first);
            }
            byte[] raw = new byte[array.length()];
            for (int i = 0; i < array.length(); i++) {
                int v = array.optInt(i);
                raw[i] = (byte) (v & 0xff);
            }
            return TotpGenerator.base32Encode(raw);
        }
        if (secret == null || JSONObject.NULL.equals(secret)) {
            return "";
        }
        String text = String.valueOf(secret).trim();
        if (text.startsWith("[") && text.endsWith("]")) {
            try {
                return secretFromJsonValue(new JSONArray(text));
            } catch (Exception ignored) {
            }
        }
        return TotpGenerator.normalizeAnySecret(text);
    }

    public static String extractSecretField(JSONObject o) {
        if (o == null) {
            return "";
        }
        for (String key : SECRET_KEYS) {
            if (!o.has(key) || o.isNull(key)) {
                continue;
            }
            Object raw = o.opt(key);
            if (raw instanceof JSONObject) {
                String nested = extractSecretField((JSONObject) raw);
                if (!nested.isEmpty()) {
                    return nested;
                }
                continue;
            }
            String normalized = secretFromJsonValue(raw);
            if (TotpGenerator.isValidBase32(normalized)) {
                return normalized;
            }
        }
        return "";
    }

    public static TotpEntry entryFromGenericObject(JSONObject o) {
        if (o == null) {
            return null;
        }
        for (String key : URI_KEYS) {
            if (!o.has(key)) {
                continue;
            }
            String uri = o.optString(key, "").trim();
            if (uri.toLowerCase(Locale.ROOT).startsWith("otpauth://")) {
                TotpEntry fromUri = TotpEntry.fromOtpauth(uri);
                if (fromUri != null && fromUri.isSupported()) {
                    mergeLabels(fromUri, o);
                    return fromUri;
                }
            }
        }
        String secret = extractSecretField(o);
        if (!TotpGenerator.isValidBase32(secret)) {
            JSONObject otp = o.optJSONObject("otp");
            if (otp != null) {
                secret = extractSecretField(otp);
            }
        }
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        entry.name = firstString(o, NAME_KEYS);
        entry.issuer = firstString(o, ISSUER_KEYS);
        entry.note = firstString(o, "note", "notes", "comment");
        entry.group = firstString(o, "group", "folder", "category");
        JSONObject info = o.optJSONObject("info");
        if (info != null) {
            if (entry.name.isEmpty()) {
                entry.name = firstString(info, NAME_KEYS);
            }
            if (entry.issuer.isEmpty()) {
                entry.issuer = firstString(info, ISSUER_KEYS);
            }
            entry.algorithm = OtpAuth.normalizeAlgo(firstString(info, "algorithm", "algo"));
            entry.digits = flexibleInt(info, entry.digits, "digits");
            entry.period = flexibleInt(info, entry.period, "period");
            entry.counter = flexibleLong(info, entry.counter, "counter");
        } else {
            entry.algorithm = OtpAuth.normalizeAlgo(firstString(o, "algorithm", "algo"));
            entry.digits = flexibleInt(o, 6, "digits");
            entry.period = flexibleInt(o, 30, "period");
            entry.counter = flexibleLong(o, 0, "counter");
        }
        applyTokenType(entry, firstString(o, "tokenType", "type", "otpType", "accountType"));
        if (!entry.isSupported()) {
            return null;
        }
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        return entry;
    }

    public static void walkGenericJson(Object node, Set<String> seenSecrets, java.util.List<TotpEntry> out) {
        if (node == null || JSONObject.NULL.equals(node)) {
            return;
        }
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            TotpEntry entry = entryFromGenericObject(o);
            if (entry != null && seenSecrets.add(entry.secret)) {
                out.add(entry);
            }
            JSONArray names = o.names();
            if (names == null) {
                return;
            }
            for (int i = 0; i < names.length(); i++) {
                String key = names.optString(i, "");
                walkGenericJson(o.opt(key), seenSecrets, out);
            }
            return;
        }
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                walkGenericJson(array.opt(i), seenSecrets, out);
            }
        }
    }

    public static boolean looksLikeTokenContainerKey(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        for (String candidate : CONTAINER_KEYS) {
            if (lower.equals(candidate.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static void mergeLabels(TotpEntry entry, JSONObject o) {
        if (entry.name.isEmpty()) {
            entry.name = firstString(o, NAME_KEYS);
        }
        if (entry.issuer.isEmpty()) {
            entry.issuer = firstString(o, ISSUER_KEYS);
        }
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
    }

    private static void applyTokenType(TotpEntry entry, String typeRaw) {
        String type = typeRaw == null ? "" : typeRaw.toUpperCase(Locale.ROOT);
        if (type.contains("HOTP")) {
            entry.type = TotpEntry.TYPE_HOTP;
        } else if (type.contains("STEAM")) {
            entry.type = TotpEntry.TYPE_STEAM;
            entry.digits = 5;
        } else if (type.contains("YANDEX")) {
            entry.type = TotpEntry.TYPE_YANDEX;
        } else if (type.contains("MOTP")) {
            entry.type = TotpEntry.TYPE_MOTP;
        } else {
            entry.type = TotpEntry.TYPE_TOTP;
        }
    }
}