package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * Authy authenticator tokens stored in
 * {@code shared_prefs/com.authy.storage.tokens.authenticator.xml}.
 *
 * <p>The string key {@code com.authy.storage.tokens.authenticator.key} holds a JSON
 * array. When Authy has already unwrapped a token, {@code decryptedSecret} is the
 * Base32 seed. Tokens that only carry {@code encryptedSecret} are skipped.
 */
public final class AuthyStore {
    public static final String PACKAGE = "com.authy.authy";
    public static final String PREFS_FILE = "com.authy.storage.tokens.authenticator.xml";
    public static final String PREFS_KEY = "com.authy.storage.tokens.authenticator.key";

    private AuthyStore() {
    }

    public static List<TotpEntry> parseXml(String xml) {
        Map<String, String> strings = PrefsXml.readStrings(xml);
        String json = strings.get(PREFS_KEY);
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }
        return parseJsonArray(json);
    }

    public static List<TotpEntry> parseJsonArray(String json) {
        try {
            return parseJsonArray(new JSONArray(json));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static List<TotpEntry> parseJsonArray(JSONArray array) {
        List<TotpEntry> out = new ArrayList<>();
        if (array == null) {
            return out;
        }
        for (int i = 0; i < array.length(); i++) {
            TotpEntry entry = fromToken(array.optJSONObject(i));
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }

    public static List<String> urisFromXml(String xml) {
        List<String> uris = new ArrayList<>();
        for (TotpEntry entry : parseXml(xml)) {
            String uri = OtpAuth.fromEntry(entry);
            if (uri != null) {
                uris.add(uri);
            }
        }
        return uris;
    }

    public static boolean looksEncrypted(String xmlOrJson) {
        if (xmlOrJson == null) {
            return false;
        }
        String text = xmlOrJson.trim();
        JSONArray array = null;
        try {
            if (text.startsWith("[")) {
                array = new JSONArray(text);
            } else {
                Map<String, String> strings = PrefsXml.readStrings(text);
                String json = strings.get(PREFS_KEY);
                if (json != null) {
                    array = new JSONArray(json);
                }
            }
        } catch (Exception e) {
            return false;
        }
        if (array == null || array.length() == 0) {
            return false;
        }
        boolean sawEncrypted = false;
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (o.has("decryptedSecret") && o.optString("decryptedSecret", "").length() > 0) {
                return false;
            }
            if (o.has("encryptedSecret")) {
                sawEncrypted = true;
            }
        }
        return sawEncrypted;
    }

    public static TotpEntry fromToken(JSONObject o) {
        if (o == null) {
            return null;
        }
        String secret = ParserFields.extractSecretField(o);
        if (secret.isEmpty()) {
            secret = TotpGenerator.normalizeAnySecret(o.optString("decryptedSecret", ""));
        }
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        entry.digits = ParserFields.flexibleInt(o, 6, "digits");
        if (entry.digits < 6 || entry.digits > 8) {
            entry.digits = 6;
        }
        entry.period = 30;
        entry.algorithm = "SHA1";
        entry.type = TotpEntry.TYPE_TOTP;

        String originalIssuer = o.optString("originalIssuer", "");
        String originalName = o.optString("originalName", "");
        String name = o.optString("name", "");
        entry.issuer = originalIssuer;
        if (!originalName.isEmpty()) {
            if (originalName.contains(":")) {
                String[] parts = originalName.split(":", 2);
                if (entry.issuer.isEmpty()) {
                    entry.issuer = parts[0].trim();
                }
                entry.name = parts.length > 1 ? parts[1].trim() : originalName;
            } else {
                entry.name = originalName;
            }
        } else if (name.contains(":")) {
            String[] parts = name.split(":", 2);
            if (entry.issuer.isEmpty()) {
                entry.issuer = parts[0].trim();
            }
            entry.name = parts.length > 1 ? parts[1].trim() : name;
        } else {
            entry.name = name;
        }
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        entry.sourceLabel = "Authy";
        entry.sourcePackage = PACKAGE;
        return entry;
    }
}
