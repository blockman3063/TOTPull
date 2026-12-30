package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.blockman.totpull.TotpEntry;
/**
 * Ente Auth exports: newline-separated {@code otpauth://} URIs (often with a
 * {@code codeDisplay} query param), JSON arrays of {@code rawData}/{@code display},
 * and password-encrypted JSON ({@code encryptedData} + {@code kdfParams}).
 */
public final class EnteAuthStore {

    public static final String PACKAGE = "io.ente.auth";
    public static final String LABEL = "Ente Auth";

    public static final class ParseResult {
        public final List<TotpEntry> entries = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
        public boolean needPassword;
    }

    private EnteAuthStore() {
    }

    public static boolean looksLikeEncryptedExport(JSONObject root) {
        if (root == null) {
            return false;
        }
        if (!root.has("encryptedData")) {
            return false;
        }
        JSONObject kdf = root.optJSONObject("kdfParams");
        return kdf != null && kdf.has("salt")
                && (root.has("encryptionNonce") || root.has("nonce"));
    }

    /** Plain Ente export: every non-empty line is an otpauth URI (optionally JSON-quoted). */
    public static boolean looksLikePlaintextExport(String text) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        boolean sawOtpauth = false;
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String uri = unwrapJsonString(trimmed);
            if (!uri.regionMatches(true, 0, "otpauth://", 0, "otpauth://".length())) {
                return false;
            }
            sawOtpauth = true;
        }
        return sawOtpauth;
    }

    public static boolean looksLikeCodesJsonArray(JSONArray array) {
        if (array == null || array.length() == 0) {
            return false;
        }
        JSONObject first = array.optJSONObject(0);
        return first != null && first.has("rawData");
    }

    public static boolean looksLikeCodesJsonObject(JSONObject root) {
        if (root == null) {
            return false;
        }
        JSONArray codes = root.optJSONArray("codes");
        if (codes != null && looksLikeCodesJsonArray(codes)) {
            return true;
        }
        JSONArray entries = root.optJSONArray("entries");
        return entries != null && looksLikeCodesJsonArray(entries);
    }

    public static ParseResult parseEncrypted(JSONObject root) {
        ParseResult result = new ParseResult();
        result.needPassword = true;
        result.warnings.add("Ente Auth encrypted export requires the export password");
        return result;
    }

    public static ParseResult parsePlaintext(String text) {
        ParseResult result = new ParseResult();
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            parseUriLine(unwrapJsonString(trimmed), null, result);
        }
        return result;
    }

    public static ParseResult parseCodesArray(JSONArray array) {
        ParseResult result = new ParseResult();
        if (array == null) {
            return result;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row == null) {
                continue;
            }
            String raw = row.optString("rawData", "");
            JSONObject display = row.optJSONObject("display");
            if (raw.isEmpty()) {
                continue;
            }
            parseUriLine(raw, display, result);
        }
        return result;
    }

    public static ParseResult parseCodesObject(JSONObject root) {
        JSONArray codes = root.optJSONArray("codes");
        if (codes == null) {
            codes = root.optJSONArray("entries");
        }
        return parseCodesArray(codes);
    }

    private static void parseUriLine(String uri, JSONObject display, ParseResult result) {
        if (uri == null || uri.isEmpty()) {
            return;
        }
        JSONObject codeDisplay = display;
        if (codeDisplay == null) {
            String rawDisplay = queryParam(uri, "codeDisplay");
            if (rawDisplay != null && !rawDisplay.isEmpty()) {
                try {
                    codeDisplay = new JSONObject(rawDisplay);
                } catch (Exception ignored) {
                    result.warnings.add("Ignored malformed codeDisplay metadata");
                }
            }
        }
        String otpauthUri = stripQueryParam(uri, "codeDisplay");
        if (ImportEngine.isUnsupportedOtpauth(otpauthUri)) {
            result.warnings.add("Skipped unsupported otpauth type");
            return;
        }
        TotpEntry entry = TotpEntry.fromOtpauth(otpauthUri);
        if (entry == null) {
            result.warnings.add("Skipped unparsed Ente Auth line");
            return;
        }
        if (codeDisplay != null) {
            if (codeDisplay.optBoolean("trashed", false)) {
                result.warnings.add("Skipped trashed Ente Auth code");
                return;
            }
            applyDisplay(entry, codeDisplay, result);
        }
        if (!entry.isSupported()) {
            result.warnings.add("Skipped unsupported Ente Auth type");
            return;
        }
        entry.sourceLabel = LABEL;
        entry.sourcePackage = PACKAGE;
        result.entries.add(entry);
    }

    static void applyDisplay(TotpEntry entry, JSONObject display, ParseResult result) {
        String note = display.optString("note", "");
        if (!note.isEmpty() && !"null".equals(note)) {
            entry.note = note;
        }
        JSONArray tags = display.optJSONArray("tags");
        if (tags != null && tags.length() > 0) {
            StringBuilder tagText = new StringBuilder();
            for (int i = 0; i < tags.length(); i++) {
                String tag = tags.optString(i, "").trim();
                if (tag.isEmpty()) {
                    continue;
                }
                if (tagText.length() > 0) {
                    tagText.append(", ");
                }
                tagText.append(tag);
            }
            if (tagText.length() > 0) {
                String combined = entry.note == null ? "" : entry.note;
                if (combined.isEmpty()) {
                    entry.note = tagText.toString();
                } else {
                    entry.note = combined + " | " + tagText;
                }
            }
        }
        entry.pinned = display.optBoolean("pinned", entry.pinned);
        long lastUsed = display.optLong("lastUsedAt", 0L);
        if (lastUsed > 0L) {
            // Ente stores microseconds; TOTPull uses milliseconds.
            entry.lastUsedAt = lastUsed > 1_000_000_000_000_000L
                    ? lastUsed / 1_000L : lastUsed;
        }
    }

    private static String unwrapJsonString(String line) {
        if (line.length() >= 2 && line.startsWith("\"") && line.endsWith("\"")) {
            try {
                return new JSONObject("{\"v\":" + line + "}").optString("v", line);
            } catch (Exception ignored) {
            }
        }
        return line;
    }

    private static String queryParam(String uri, String key) {
        int q = uri.indexOf('?');
        if (q < 0) {
            return null;
        }
        String query = uri.substring(q + 1);
        String keyLower = key.toLowerCase(Locale.ROOT);
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            String name = eq < 0 ? part : part.substring(0, eq);
            if (!keyLower.equals(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            String value = eq < 0 ? "" : part.substring(eq + 1);
            try {
                return java.net.URLDecoder.decode(value, "UTF-8");
            } catch (Exception e) {
                return value;
            }
        }
        return null;
    }

    private static String stripQueryParam(String uri, String key) {
        int q = uri.indexOf('?');
        if (q < 0) {
            return uri;
        }
        String base = uri.substring(0, q + 1);
        String query = uri.substring(q + 1);
        String keyLower = key.toLowerCase(Locale.ROOT);
        StringBuilder rebuilt = new StringBuilder(base);
        boolean first = true;
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            String name = eq < 0 ? part : part.substring(0, eq);
            if (keyLower.equals(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (!first) {
                rebuilt.append('&');
            }
            rebuilt.append(part);
            first = false;
        }
        if (first) {
            return uri.substring(0, q);
        }
        return rebuilt.toString();
    }
}