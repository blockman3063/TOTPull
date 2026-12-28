package io.blockman.totpull.format;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;

import io.blockman.totpull.TotpEntry;

/** Builds otpauth URIs without Android APIs so extractors and unit tests can share them. */
public final class OtpAuth {
    private OtpAuth() {
    }

    public static String encode(String value) {
        if (value == null) {
            return "";
        }
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    public static String fromEntry(TotpEntry entry) {
        if (entry == null) {
            return null;
        }
        String type = TotpEntry.TYPE_STEAM.equals(entry.type) ? "steam"
                : TotpEntry.TYPE_HOTP.equals(entry.type) ? "hotp" : "totp";
        String issuer = entry.issuer == null ? "" : entry.issuer;
        String name = entry.name == null ? "" : entry.name;
        String label = issuer.isEmpty() ? name : issuer + ":" + name;
        if (label.isEmpty()) {
            label = "OTP";
        }
        StringBuilder uri = new StringBuilder("otpauth://").append(type).append('/')
                .append(encode(label))
                .append("?secret=").append(entry.secret == null ? "" : entry.secret);
        if (!issuer.isEmpty()) {
            uri.append("&issuer=").append(encode(issuer));
        }
        String algo = entry.algorithm == null ? "SHA1"
                : entry.algorithm.toUpperCase(Locale.ROOT).replace("HMAC", "").replace("-", "");
        if (!"SHA256".equals(algo) && !"SHA512".equals(algo)) {
            algo = "SHA1";
        }
        uri.append("&algorithm=").append(algo)
                .append("&digits=").append(entry.digits > 0 ? entry.digits : 6);
        if (TotpEntry.TYPE_HOTP.equals(entry.type)) {
            uri.append("&counter=").append(entry.counter);
        } else {
            uri.append("&period=").append(entry.period > 0 ? entry.period : 30);
        }
        return uri.toString();
    }

    public static String normalizeAlgo(String raw) {
        String value = raw == null ? "" : raw.toUpperCase(Locale.ROOT)
                .replace("HMAC", "").replace("-", "");
        if ("SHA256".equals(value) || "SHA512".equals(value)) {
            return value;
        }
        return "SHA1";
    }
}
