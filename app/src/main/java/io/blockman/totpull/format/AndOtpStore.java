package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * andOTP storage.
 *
 * <p>andOTP 0.9 stores the live vault as encrypted {@code files/secrets.dat}, not
 * {@code files/otp.json}. Plaintext backups remain a JSON array and are what
 * {@link #parse(String)} understands. Encrypted stores are binary and cannot be
 * imported without the vault password / PIN.
 */
public final class AndOtpStore {
    public static final String PACKAGE = "org.shadowice.flocke.andotp";
    public static final String LEGACY_VAULT = "otp.json";
    public static final String ENCRYPTED_VAULT = "secrets.dat";

    private AndOtpStore() {
    }

    public static boolean looksEncrypted(String text) {
        if (text == null) {
            return false;
        }
        String t = text.trim();
        if (t.isEmpty()) {
            return false;
        }
        if (t.startsWith("[") || t.startsWith("{")) {
            return false;
        }
        return true;
    }

    public static List<TotpEntry> parse(String text) {
        List<TotpEntry> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        String t = text.trim();
        if (t.startsWith("\uFEFF")) {
            t = t.substring(1).trim();
        }
        try {
            JSONArray array;
            if (t.startsWith("[")) {
                array = new JSONArray(t);
            } else if (t.startsWith("{")) {
                JSONObject root = new JSONObject(t);
                array = root.optJSONArray("entries");
                if (array == null) {
                    array = root.optJSONArray("tokens");
                }
            } else {
                return out;
            }
            if (array == null) {
                return out;
            }
            for (int i = 0; i < array.length(); i++) {
                TotpEntry entry = fromObject(array.optJSONObject(i));
                if (entry != null) {
                    out.add(entry);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static List<String> urisFromJson(String text) {
        List<String> uris = new ArrayList<>();
        for (TotpEntry entry : parse(text)) {
            String uri = OtpAuth.fromEntry(entry);
            if (uri != null) {
                uris.add(uri);
            }
        }
        return uris;
    }

    /** True when {@code plain} looks like decrypted vault JSON (array or wrapped object). */
    public static boolean looksLikeDecryptedVault(byte[] plain) {
        if (plain == null || plain.length < 8) {
            return false;
        }
        int start = 0;
        if (plain.length >= 3 && plain[0] == (byte) 0xEF && plain[1] == (byte) 0xBB
                && plain[2] == (byte) 0xBF) {
            start = 3;
        }
        while (start < plain.length && plain[start] <= ' ') {
            start++;
        }
        if (start >= plain.length) {
            return false;
        }
        byte lead = plain[start];
        return lead == '[' || lead == '{';
    }

    public static org.json.JSONArray urisFromDecryptedVault(byte[] plain) {
        org.json.JSONArray uris = new org.json.JSONArray();
        if (!looksLikeDecryptedVault(plain)) {
            return uris;
        }
        String text;
        try {
            text = new String(plain, "UTF-8");
        } catch (Throwable ignored) {
            return uris;
        }
        for (TotpEntry entry : parse(text)) {
            String uri = OtpAuth.fromEntry(entry);
            if (uri != null) {
                uris.put(uri);
            }
        }
        return uris;
    }

    private static TotpEntry fromObject(JSONObject o) {
        if (o == null) {
            return null;
        }
        String secret = ParserFields.extractSecretField(o);
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        entry.name = ParserFields.firstString(o, "label", "name", "account");
        entry.issuer = ParserFields.firstString(o, "issuer", "issuerExt", "service");
        entry.algorithm = OtpAuth.normalizeAlgo(ParserFields.firstString(o, "algorithm", "algo"));
        entry.digits = ParserFields.flexibleInt(o, 6, "digits");
        entry.period = ParserFields.flexibleInt(o, 30, "period");
        entry.counter = ParserFields.flexibleLong(o, 0, "counter");
        String type = ParserFields.firstString(o, "type", "tokenType", "otpType");
        if (type.isEmpty()) {
            type = "TOTP";
        }
        type = type.toUpperCase(Locale.ROOT);
        entry.type = type.contains("HOTP") ? TotpEntry.TYPE_HOTP : TotpEntry.TYPE_TOTP;
        if (!entry.isSupported()) {
            return null;
        }
        JSONArray tags = o.optJSONArray("tags");
        if (tags != null && tags.length() > 0) {
            entry.group = tags.optString(0);
        }
        entry.sourceLabel = "andOTP";
        entry.sourcePackage = PACKAGE;
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        return entry;
    }
}
