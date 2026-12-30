package io.blockman.totpull.format;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * KeePass 2.x / KeePassXC / KeePassDX XML exports ({@code <KeePassFile>}).
 */
public final class KeePassXmlStore {

    public static final String LABEL = "KeePass";

    private static final Pattern NAME_TAG = Pattern.compile(
            "<Name>(.*?)</Name>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern STRING_BLOCK = Pattern.compile(
            "<String>\\s*<Key>(.*?)</Key>\\s*<Value(?:\\s[^>]*)?>(.*?)</Value>\\s*</String>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    public static final class ParseResult {
        public final List<TotpEntry> entries = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
    }

    private KeePassXmlStore() {
    }

    public static boolean looksLike(String xml) {
        if (xml == null) {
            return false;
        }
        String lower = xml.toLowerCase(Locale.ROOT);
        return lower.contains("<keepassfile") && lower.contains("<root");
    }

    public static ParseResult parse(String xml) {
        ParseResult result = new ParseResult();
        if (xml == null || xml.isEmpty()) {
            return result;
        }
        int rootStart = indexOfIgnoreCase(xml, "<Root");
        if (rootStart < 0) {
            return result;
        }
        int rootOpenEnd = xml.indexOf('>', rootStart);
        int rootClose = indexOfIgnoreCase(xml, "</Root>", rootOpenEnd);
        if (rootOpenEnd < 0 || rootClose < 0) {
            return result;
        }
        parseGroupContent(xml.substring(rootOpenEnd + 1, rootClose), "", result);
        return result;
    }

    private static void parseGroupContent(String content, String parentPath, ParseResult result) {
        int cursor = 0;
        while (cursor < content.length()) {
            cursor = skipWhitespace(content, cursor);
            if (cursor >= content.length()) {
                break;
            }
            if (startsWithTag(content, cursor, "Group")) {
                int end = findClosingGroup(content, cursor);
                if (end < 0) {
                    break;
                }
                String body = extractInner(content, cursor, end, "Group");
                String name = firstName(body);
                parseGroupContent(body, joinPath(parentPath, name), result);
                cursor = end;
            } else if (startsWithTag(content, cursor, "Entry")) {
                int end = findClosingTag(content, cursor, "Entry");
                if (end < 0) {
                    break;
                }
                String body = extractInner(content, cursor, end, "Entry");
                parseEntry(body, parentPath, result);
                cursor = end;
            } else {
                int next = content.indexOf('<', cursor + 1);
                cursor = next < 0 ? content.length() : next;
            }
        }
    }

    private static int skipWhitespace(String text, int index) {
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    private static boolean startsWithTag(String text, int index, String tag) {
        if (index >= text.length() || text.charAt(index) != '<') {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String needle = "<" + tag.toLowerCase(Locale.ROOT);
        if (index + needle.length() > lower.length()) {
            return false;
        }
        String slice = lower.substring(index, index + needle.length());
        if (!slice.equals(needle)) {
            return false;
        }
        int after = index + needle.length();
        return after >= text.length()
                || text.charAt(after) == '>' || text.charAt(after) == ' ' || text.charAt(after) == '/';
    }

    private static int findClosingTag(String text, int openIndex, String tag) {
        String open = "<" + tag;
        String close = "</" + tag + ">";
        int depth = 1;
        int i = text.indexOf('>', openIndex);
        if (i < 0) {
            return -1;
        }
        i++;
        while (i < text.length() && depth > 0) {
            int nextOpen = indexOfIgnoreCase(text, open, i);
            int nextClose = indexOfIgnoreCase(text, close, i);
            if (nextClose < 0) {
                return -1;
            }
            if (nextOpen >= 0 && nextOpen < nextClose) {
                depth++;
                i = text.indexOf('>', nextOpen);
                if (i < 0) {
                    return -1;
                }
                i++;
            } else {
                depth--;
                i = nextClose + close.length();
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int findClosingGroup(String text, int openIndex) {
        return findClosingTag(text, openIndex, "Group");
    }

    private static String extractInner(String text, int openIndex, int closeEndExclusive, String tag) {
        int openEnd = text.indexOf('>', openIndex);
        if (openEnd < 0) {
            return "";
        }
        String close = "</" + tag + ">";
        int closeStart = closeEndExclusive - close.length();
        if (closeStart <= openEnd) {
            return "";
        }
        return text.substring(openEnd + 1, closeStart).trim();
    }

    private static void parseEntry(String entryXml, String groupPath, ParseResult result) {
        Map<String, String> fields = readStringFields(entryXml);
        TotpEntry entry = entryFromOtpField(fields);
        if (entry == null) {
            entry = entryFromNativeOtpFields(fields);
        }
        if (entry == null) {
            return;
        }
        String title = fields.get("title");
        String user = fields.get("username");
        String notes = fields.get("notes");
        if (title != null && !title.isEmpty()) {
            entry.issuer = title;
        }
        if (user != null && !user.isEmpty()) {
            entry.name = user;
        }
        if (notes != null && !notes.isEmpty()) {
            entry.note = notes;
        }
        entry.group = groupPath == null ? "" : groupPath;
        entry.sourceLabel = LABEL;
        entry.sourcePackage = "";
        if (!entry.isSupported()) {
            result.warnings.add("Skipped unsupported KeePass OTP type");
            return;
        }
        result.entries.add(entry);
    }

    private static TotpEntry entryFromOtpField(Map<String, String> fields) {
        String otp = fields.get("otp");
        if (otp == null || otp.isEmpty()) {
            return null;
        }
        String trimmed = otp.trim();
        if (trimmed.toLowerCase(Locale.ROOT).startsWith("otpauth://")) {
            if (ImportEngine.isUnsupportedOtpauth(trimmed)) {
                return null;
            }
            return TotpEntry.fromOtpauth(trimmed);
        }
        String secret = TotpGenerator.normalizeAnySecret(trimmed);
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        return entry;
    }

    private static TotpEntry entryFromNativeOtpFields(Map<String, String> fields) {
        String secret = readSecret(fields);
        if (secret == null || secret.isEmpty()) {
            return null;
        }
        secret = TotpGenerator.normalizeAnySecret(secret);
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        entry.type = TotpEntry.TYPE_TOTP;
        if (fields.containsKey("hmacotp-counter")) {
            entry.type = TotpEntry.TYPE_HOTP;
            entry.counter = parseLong(fields.get("hmacotp-counter"), 0L);
        }
        entry.period = parseInt(fields.get("timeotp-period"), 30);
        entry.digits = parseInt(fields.get("timeotp-length"), 6);
        entry.algorithm = mapKeePassAlgo(fields.get("timeotp-algorithm"));
        return entry;
    }

    private static String readSecret(Map<String, String> fields) {
        String base32 = fields.get("timeotp-secret-base32");
        if (base32 != null && !base32.isEmpty()) {
            return base32;
        }
        base32 = fields.get("hmacotp-secret-base32");
        if (base32 != null && !base32.isEmpty()) {
            return base32;
        }
        String hex = fields.get("timeotp-secret-hex");
        if (hex != null && !hex.isEmpty()) {
            return hex;
        }
        hex = fields.get("hmacotp-secret-hex");
        if (hex != null && !hex.isEmpty()) {
            return hex;
        }
        String b64 = fields.get("timeotp-secret-base64");
        if (b64 != null && !b64.isEmpty()) {
            return b64;
        }
        b64 = fields.get("hmacotp-secret-base64");
        if (b64 != null && !b64.isEmpty()) {
            return b64;
        }
        return fields.get("timeotp-secret-utf8");
    }

    private static Map<String, String> readStringFields(String entryXml) {
        Map<String, String> out = new HashMap<>();
        Matcher matcher = STRING_BLOCK.matcher(entryXml);
        while (matcher.find()) {
            String key = stripXml(matcher.group(1)).trim();
            String value = stripXml(matcher.group(2)).trim();
            if (key.isEmpty()) {
                continue;
            }
            out.put(key.toLowerCase(Locale.ROOT), value);
        }
        return out;
    }

    private static String firstName(String groupXml) {
        Matcher matcher = NAME_TAG.matcher(groupXml);
        if (matcher.find()) {
            return stripXml(matcher.group(1)).trim();
        }
        return "";
    }

    private static String joinPath(String parent, String name) {
        if (name == null || name.isEmpty()) {
            return parent == null ? "" : parent;
        }
        if (parent == null || parent.isEmpty()) {
            return name;
        }
        return parent + "/" + name;
    }

    private static String mapKeePassAlgo(String raw) {
        if (raw == null) {
            return "SHA1";
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        if (upper.contains("256")) {
            return "SHA256";
        }
        if (upper.contains("512")) {
            return "SHA512";
        }
        return "SHA1";
    }

    private static int parseInt(String raw, int defaultValue) {
        if (raw == null || raw.isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static long parseLong(String raw, long defaultValue) {
        if (raw == null || raw.isEmpty()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static String stripXml(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("<![CDATA[", "")
                .replace("]]>", "")
                .replaceAll("<[^>]+>", "")
                .trim();
    }

    private static int indexOfIgnoreCase(String haystack, String needle, int from) {
        return haystack.toLowerCase(Locale.ROOT)
                .indexOf(needle.toLowerCase(Locale.ROOT), from);
    }

    private static int indexOfIgnoreCase(String haystack, String needle) {
        return indexOfIgnoreCase(haystack, needle, 0);
    }
}