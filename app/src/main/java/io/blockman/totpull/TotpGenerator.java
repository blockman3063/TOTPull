package io.blockman.totpull;

import java.io.ByteArrayOutputStream;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * RFC 6238 (TOTP), RFC 4226 (HOTP) and Steam's 5 character variant, plus RFC 4648 base32.
 * Written from the specs on purpose - no Aegis code is used, Aegis is GPLv3.
 */
public final class TotpGenerator {
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final String BASE64_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    private static final String STEAM_ALPHABET = "23456789BCDFGHJKMNPQRTVWXY";
    private static final int[] POWERS_OF_TEN = {
            1, 10, 100, 1000, 10000, 100000, 1000000, 10000000, 100000000,
    };

    /** Minimum unpadded Base32 length for secrets from structured vaults and otpauth URIs. */
    public static final int MIN_BASE32_CHARS = 4;
    /** Minimum decoded key length for structured secrets (RFC 4226 allows very short test keys). */
    public static final int MIN_BASE32_KEY_BYTES = 1;
    /** Stricter gate for clipboard bare-text import so short English words are not treated as secrets. */
    public static final int BARE_MIN_BASE32_CHARS = 16;
    public static final int BARE_MIN_KEY_BYTES = 10;

    private TotpGenerator() {
    }

    /** Dispatches on entry type. Returns "" for types we cannot generate yet. */
    public static String generate(TotpEntry entry) {
        return generateAt(entry, System.currentTimeMillis());
    }

    /** Generates the code for {@code entry} at the given epoch timestamp in milliseconds. */
    public static String generateAt(TotpEntry entry, long timeMillis) {
        if (entry == null) {
            return "";
        }
        if (entry.isHotp()) {
            return generateHotp(entry, entry.counter);
        }
        if (entry.isSteam()) {
            return generateSteam(entry, timeMillis);
        }
        if (!entry.isSupported()) {
            return "";
        }
        return generateTotp(entry, timeMillis);
    }

    /**
     * Generates the upcoming TOTP/Steam code for the next period after {@code nowMillis}.
     * Returns "" for HOTP or unsupported entries.
     */
    public static String generateNext(TotpEntry entry, long nowMillis) {
        if (entry == null || entry.isHotp() || !entry.isSupported()) {
            return "";
        }
        if (entry.isSteam()) {
            long nextCounter = (nowMillis / 1000L) / 30L + 1L;
            return generateSteamForCounter(entry, nextCounter);
        }
        long period = Math.max(1, entry.period);
        long nextCounter = (nowMillis / 1000L) / period + 1L;
        return generateCode(decodeSecret(entry.secret), nextCounter, entry.getAlgorithmForMac(), entry.digits);
    }

    public static String generateTotp(TotpEntry entry, long timeMillis) {
        long counter = (timeMillis / 1000L) / Math.max(1, entry.period);
        return generateCode(decodeSecret(entry.secret), counter, entry.getAlgorithmForMac(), entry.digits);
    }

    public static String generateHotp(TotpEntry entry, long counter) {
        return generateCode(decodeSecret(entry.secret), counter, entry.getAlgorithmForMac(), entry.digits);
    }

    public static String generateSteam(TotpEntry entry, long timeMillis) {
        long counter = (timeMillis / 1000L) / 30L;
        return generateSteamForCounter(entry, counter);
    }

    private static String generateSteamForCounter(TotpEntry entry, long counter) {
        byte[] hash = hmac(decodeSecret(entry.secret), counter, "SHA1");
        if (hash == null || hash.length < 20) {
            return "";
        }
        int start = hash[19] & 0x0f;
        long code = ((hash[start] & 0x7f) << 24) | ((hash[start + 1] & 0xff) << 16)
                | ((hash[start + 2] & 0xff) << 8) | (hash[start + 3] & 0xff);

        StringBuilder sb = new StringBuilder(5);
        for (int i = 0; i < 5; i++) {
            sb.append(STEAM_ALPHABET.charAt((int) (code % STEAM_ALPHABET.length())));
            code /= STEAM_ALPHABET.length();
        }
        return sb.toString();
    }

    /**
     * Returns the canonical single-layer base32 secret, unwrapping the extra layer left by the
     * early Google Authenticator import. Used by code generation, de-duplication and export so
     * all three agree on what a secret means.
     *
     * <p>That importer base32-encoded the decrypted base32 <i>text</i> a second time. Such a
     * secret decodes to printable base32 instead of key material. A real random key landing
     * entirely in the 32-character base32 alphabet is effectively impossible, so this shape is
     * safe to detect and unwrap.
     */
    public static String canonicalSecret(String secret) {
        String norm = normalizeSecret(secret);
        byte[] raw = base32Decode(norm);
        if (raw.length < 16) {
            return norm;
        }
        for (byte b : raw) {
            int c = b & 0xff;
            if (c > 127 || (BASE32_ALPHABET.indexOf(c) < 0 && c != '=')) {
                return norm;
            }
        }
        String inner = new String(raw, java.nio.charset.StandardCharsets.US_ASCII)
                .replace("=", "").trim();
        if (inner.length() < 16) {
            return norm;
        }
        byte[] decoded = base32Decode(inner);
        return decoded.length >= 10 ? normalizeSecret(inner) : norm;
    }

    /** Decodes a stored secret into HMAC key bytes. */
    public static byte[] decodeSecret(String secret) {
        return base32Decode(canonicalSecret(secret));
    }

    public static String generateCode(byte[] key, long counter, String algorithm, int digits) {
        if (digits < 5 || digits > 8) {
            digits = 6;
        }
        byte[] hash = hmac(key, counter, algorithm);
        if (hash == null || hash.length < 20) {
            return "";
        }

        int offset = hash[hash.length - 1] & 0x0f;
        int binary = ((hash[offset] & 0x7f) << 24)
                | ((hash[offset + 1] & 0xff) << 16)
                | ((hash[offset + 2] & 0xff) << 8)
                | (hash[offset + 3] & 0xff);
        int otp = binary % POWERS_OF_TEN[digits];

        StringBuilder sb = new StringBuilder(Integer.toString(otp));
        while (sb.length() < digits) {
            sb.insert(0, '0');
        }
        return sb.toString();
    }

    private static byte[] hmac(byte[] key, long counter, String algorithm) {
        try {
            byte[] data = new byte[8];
            long value = counter;
            for (int i = 7; i >= 0; i--) {
                data[i] = (byte) (value & 0xff);
                value >>= 8;
            }
            String macAlgorithm = "Hmac" + (algorithm == null ? "SHA1" : algorithm.replace("-", ""));
            Mac mac = Mac.getInstance(macAlgorithm);
            mac.init(new SecretKeySpec(key, "RAW"));
            return mac.doFinal(data);
        } catch (Exception e) {
            return null;
        }
    }

    /** Seconds left in the current period. */
    public static long secondsLeft(int period, long timeMillis) {
        long p = Math.max(1, period);
        return p - ((timeMillis / 1000L) % p);
    }

    /** 0..1000, how much of the current period is left. */
    public static int progressLeft(int period, long timeMillis) {
        long p = Math.max(1, period);
        long left = secondsLeft(period, timeMillis);
        return (int) Math.max(0, Math.min(1000, left * 1000 / p));
    }

    /** Minimum base32 length for structured imports (URI, JSON, XML stores). */
    public static final int MIN_BASE32_LEN = 4;
    /** Maximum base32 length accepted from any import path. */
    public static final int MAX_BASE32_LEN = 128;

    public static boolean isValidBase32(String s) {
        return isValidBase32(s, MIN_BASE32_CHARS, MIN_BASE32_KEY_BYTES);
    }

    /**
     * True when {@code s} is valid RFC 4648 Base32 (A–Z, 2–7), optionally spaced or padded.
     * Used for otpauth URIs, app vault rows, and code generation.
     */
    public static boolean isValidBase32(String s, int minChars, int minKeyBytes) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        String t = normalizeSecret(s);
        if (t.length() < minChars || t.length() > MAX_BASE32_LEN) {
            return false;
        }
        for (int i = 0; i < t.length(); i++) {
            if (BASE32_ALPHABET.indexOf(t.charAt(i)) < 0) {
                return false;
            }
        }
        return base32Decode(t).length >= minKeyBytes;
    }

    /**
     * Stricter check for a lone clipboard secret so prose words are not mistaken for seeds.
     * Structured parsers use {@link #isValidBase32} directly.
     */
    public static boolean isValidBareClipboardSecret(String s) {
        if (isValidBase32(s, BARE_MIN_BASE32_CHARS, BARE_MIN_KEY_BYTES)) {
            return true;
        }
        if (!isValidBase32(s)) {
            return false;
        }
        String t = normalizeSecret(s);
        boolean hasDigit = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '2' && c <= '7') {
                hasDigit = true;
                break;
            }
        }
        return hasDigit && t.length() >= MIN_BASE32_LEN;
    }

    public static byte[] base32Decode(String s) {
        if (s == null) {
            return new byte[0];
        }
        String t = normalizeSecret(s);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0;
        int bitsLeft = 0;
        for (int i = 0; i < t.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(t.charAt(i));
            if (val < 0) {
                continue;
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out.write((buffer >> (bitsLeft - 8)) & 0xff);
                bitsLeft -= 8;
            }
        }
        return out.toByteArray();
    }

    public static String normalizeSecret(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\uFEFF') {
                continue;
            }
            sb.append(c);
        }
        return sb.toString().replace(" ", "").replace("-", "").replace("=", "")
                .toUpperCase(Locale.ROOT);
    }

    /** RFC 4648 base32 without padding. */
    public static String base32Encode(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1f));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1f));
        }
        return sb.toString();
    }

    /**
     * Accepts base32, hex or base64 and returns base32, so everything downstream only
     * has to deal with one shape.
     *
     * <p>Bitwarden / andOTP / Aegis all emit base32, but Steam desktop authenticator
     * {@code .maFile}s and a number of older tools emit base64, and some emit hex.
     */
    public static String normalizeAnySecret(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            try {
                org.json.JSONArray array = new org.json.JSONArray(trimmed);
                return io.blockman.totpull.format.ParserFields.secretFromJsonValue(array);
            } catch (Exception ignored) {
            }
        }
        String cleaned = normalizeSecret(trimmed);
        if (cleaned.isEmpty()) {
            return "";
        }

        boolean allHex = cleaned.length() % 2 == 0;
        for (int i = 0; i < cleaned.length() && allHex; i++) {
            char c = Character.toLowerCase(cleaned.charAt(i));
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                allHex = false;
            }
        }
        if (allHex && cleaned.length() >= 8) {
            byte[] bytes = new byte[cleaned.length() / 2];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) Integer.parseInt(cleaned.substring(i * 2, i * 2 + 2), 16);
            }
            return base32Encode(bytes);
        }

        String base32 = normalizeSecret(cleaned);
        if (isValidBase32(base32)) {
            return base32;
        }

        // Not valid base32 -> try base64. '8' / '9' / '+' / '/' cannot appear in base32,
        // so anything containing them is a strong base64 signal.
        byte[] decoded = base64Decode(raw.trim());
        if (decoded.length >= 10) {
            return base32Encode(decoded);
        }
        return base32;
    }

    /** Lenient base64: standard and URL-safe alphabets, padding optional. */
    public static byte[] base64Decode(String s) {
        if (s == null) {
            return new byte[0];
        }
        String t = s.replace("-", "+").replace("_", "/").replaceAll("[^A-Za-z0-9+/]", "");
        if (t.isEmpty()) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0;
        int bitsLeft = 0;
        for (int i = 0; i < t.length(); i++) {
            int v = BASE64_ALPHABET.indexOf(t.charAt(i));
            if (v < 0) {
                return new byte[0];
            }
            buffer = (buffer << 6) | v;
            bitsLeft += 6;
            if (bitsLeft >= 8) {
                out.write((buffer >> (bitsLeft - 8)) & 0xff);
                bitsLeft -= 8;
            }
        }
        return out.toByteArray();
    }


    /** Pretty prints a code: 123456 -> 123 456. Steam codes are left alone. */
    public static String format(String code, boolean isSteam) {
        if (code == null || code.isEmpty()) {
            return "";
        }
        if (isSteam || code.length() < 6) {
            return code;
        }
        int mid = code.length() / 2;
        return code.substring(0, mid) + " " + code.substring(mid);
    }
}
