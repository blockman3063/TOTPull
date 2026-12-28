package io.blockman.totpull.format;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal reader for Android {@code shared_prefs} XML maps.
 *
 * <p>Only {@code <string>} entries are needed for FreeOTP and Authy. The parser is
 * deliberately independent of Android's XmlPullParser so the same helpers can run
 * in JVM unit tests.
 */
public final class PrefsXml {
    private static final Pattern STRING_ENTRY = Pattern.compile(
            "<string\\s+name=\"([^\"]*)\"\\s*>(.*?)</string>",
            Pattern.DOTALL);

    private PrefsXml() {
    }

    public static Map<String, String> readStrings(String xml) {
        Map<String, String> out = new LinkedHashMap<>();
        if (xml == null || xml.isEmpty()) {
            return out;
        }
        Matcher matcher = STRING_ENTRY.matcher(xml);
        while (matcher.find()) {
            out.put(unescape(matcher.group(1)), unescape(matcher.group(2)));
        }
        return out;
    }

    public static String unescape(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '&') {
                sb.append(c);
                continue;
            }
            int semi = value.indexOf(';', i + 1);
            if (semi < 0) {
                sb.append(c);
                continue;
            }
            String entity = value.substring(i + 1, semi);
            if ("quot".equals(entity)) {
                sb.append('"');
            } else if ("amp".equals(entity)) {
                sb.append('&');
            } else if ("lt".equals(entity)) {
                sb.append('<');
            } else if ("gt".equals(entity)) {
                sb.append('>');
            } else if ("apos".equals(entity)) {
                sb.append('\'');
            } else if (entity.startsWith("#x") || entity.startsWith("#X")) {
                try {
                    sb.append((char) Integer.parseInt(entity.substring(2), 16));
                } catch (NumberFormatException e) {
                    sb.append('&').append(entity).append(';');
                }
            } else if (entity.startsWith("#")) {
                try {
                    sb.append((char) Integer.parseInt(entity.substring(1)));
                } catch (NumberFormatException e) {
                    sb.append('&').append(entity).append(';');
                }
            } else {
                sb.append('&').append(entity).append(';');
            }
            i = semi;
        }
        return sb.toString();
    }
}
