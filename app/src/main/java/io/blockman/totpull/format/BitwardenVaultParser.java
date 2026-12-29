package io.blockman.totpull.format;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * Normalizes Bitwarden vault {@code LoginView.totp} and {@code LoginListView.totp} values
 * captured after SDK decryption.
 */
public final class BitwardenVaultParser {
    public static final String PACKAGE = "com.x8bit.bitwarden";

    private BitwardenVaultParser() {
    }

    /** One parsed vault item together with its stable dedupe key. */
    public static final class CapturedEntry {
        public final String dedupeKey;
        public final TotpEntry entry;
        public final int rawTotpLength;

        public CapturedEntry(String dedupeKey, TotpEntry entry, int rawTotpLength) {
            this.dedupeKey = dedupeKey;
            this.entry = entry;
            this.rawTotpLength = rawTotpLength;
        }
    }

    /**
     * @param totp raw decrypted totp field (otpauth URI, steam:// secret, or bare Base32)
     * @param cipherName {@code CipherView#getName()} or {@code CipherListView#getName()}
     * @param username {@code LoginView#getUsername()} or {@code LoginListView#getUsername()}
     */
    public static TotpEntry parseLoginTotp(String totp, String cipherName, String username) {
        if (totp == null) {
            return null;
        }
        String raw = totp.trim();
        if (raw.isEmpty()) {
            return null;
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        TotpEntry entry;
        if (lower.startsWith("otpauth://")) {
            String normalizedUri = "otpauth://" + raw.substring("otpauth://".length());
            entry = TotpEntry.fromOtpauth(normalizedUri);
            if (entry == null) {
                return null;
            }
            if (hasSteamEncoderParam(lower)) {
                entry.type = TotpEntry.TYPE_STEAM;
                entry.digits = 5;
                entry.algorithm = "SHA1";
                entry.period = 30;
            }
        } else if (lower.startsWith("steam://")) {
            String secret = TotpGenerator.normalizeAnySecret(raw.substring("steam://".length()));
            if (!TotpGenerator.isValidBase32(secret)) {
                return null;
            }
            entry = new TotpEntry();
            entry.secret = secret;
            entry.type = TotpEntry.TYPE_STEAM;
            entry.digits = 5;
            entry.algorithm = "SHA1";
            entry.period = 30;
        } else {
            String secret = TotpGenerator.normalizeAnySecret(raw);
            if (!TotpGenerator.isValidBase32(secret)) {
                return null;
            }
            entry = new TotpEntry();
            entry.secret = secret;
            entry.type = TotpEntry.TYPE_TOTP;
            entry.algorithm = "SHA1";
            entry.digits = 6;
            entry.period = 30;
        }
        if (entry.name == null || entry.name.isEmpty()) {
            entry.name = username == null ? "" : username;
        }
        if (entry.issuer == null || entry.issuer.isEmpty()) {
            entry.issuer = cipherName == null ? "" : cipherName;
        }
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        entry.sourceLabel = "Bitwarden";
        entry.sourcePackage = PACKAGE;
        if (!entry.isSupported()) {
            return null;
        }
        return entry;
    }

    private static boolean hasSteamEncoderParam(String lowerUri) {
        int q = lowerUri.indexOf('?');
        if (q < 0 || q + 1 >= lowerUri.length()) {
            return false;
        }
        String[] parts = lowerUri.substring(q + 1).split("&");
        for (String part : parts) {
            if ("encoder=steam".equals(part)) {
                return true;
            }
        }
        return false;
    }

    /** Stable dedupe key: prefer cipher id when present, otherwise normalized secret. */
    public static String dedupeKey(String cipherId, TotpEntry entry) {
        if (cipherId != null && !cipherId.isEmpty()) {
            return "id:" + cipherId;
        }
        return entry == null ? "" : "secret:" + TotpGenerator.canonicalSecret(entry.secret);
    }

    /**
     * Extracts a TOTP entry from either a {@code com.bitwarden.vault.CipherView} or a
     * {@code com.bitwarden.vault.CipherListView} (via reflection so we do not depend on SDK
     * classes at compile time).
     */
    public static CapturedEntry extractFromCipherObject(Object cipher) {
        if (cipher == null) {
            return null;
        }
        String className = cipher.getClass().getName();
        if ("com.bitwarden.vault.CipherView".equals(className)) {
            return extractFromCipherView(cipher);
        }
        if ("com.bitwarden.vault.CipherListView".equals(className)) {
            return extractFromCipherListView(cipher);
        }
        // Duck-type fallback for unit tests or renamed wrappers.
        CapturedEntry fromView = extractFromCipherView(cipher);
        if (fromView != null) {
            return fromView;
        }
        return extractFromCipherListView(cipher);
    }

    /**
     * Extracts all TOTP entries from a {@code DecryptCipherListResult} or
     * {@code DecryptCipherResult} (objects exposing {@code getSuccesses(): List}).
     */
    public static List<CapturedEntry> extractFromDecryptResult(Object decryptResult) {
        List<CapturedEntry> out = new ArrayList<>();
        if (decryptResult == null) {
            return out;
        }
        Object successes = invokeZeroArg(decryptResult, "getSuccesses");
        if (!(successes instanceof List<?>)) {
            return out;
        }
        for (Object item : (List<?>) successes) {
            CapturedEntry entry = extractFromCipherObject(item);
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }

    private static CapturedEntry extractFromCipherView(Object cipherView) {
        Object login = invokeZeroArg(cipherView, "getLogin");
        if (login == null) {
            return null;
        }
        String totp = asString(invokeZeroArg(login, "getTotp"));
        if (totp == null || totp.trim().isEmpty()) {
            return null;
        }
        String cipherId = asString(invokeZeroArg(cipherView, "getId"));
        String cipherName = asString(invokeZeroArg(cipherView, "getName"));
        String username = asString(invokeZeroArg(login, "getUsername"));
        TotpEntry entry = parseLoginTotp(totp, cipherName, username);
        if (entry == null) {
            return null;
        }
        return new CapturedEntry(dedupeKey(cipherId, entry), entry, totp.length());
    }

    private static CapturedEntry extractFromCipherListView(Object cipherListView) {
        Object type = invokeZeroArg(cipherListView, "getType");
        if (type == null) {
            return null;
        }
        // CipherListViewType$Login wraps LoginListView via getV1().
        Object login = invokeZeroArg(type, "getV1");
        if (login == null) {
            return null;
        }
        String totp = asString(invokeZeroArg(login, "getTotp"));
        if (totp == null || totp.trim().isEmpty()) {
            return null;
        }
        String cipherId = asString(invokeZeroArg(cipherListView, "getId"));
        String cipherName = asString(invokeZeroArg(cipherListView, "getName"));
        String username = asString(invokeZeroArg(login, "getUsername"));
        if (username == null || username.isEmpty()) {
            username = asString(invokeZeroArg(cipherListView, "getSubtitle"));
        }
        TotpEntry entry = parseLoginTotp(totp, cipherName, username);
        if (entry == null) {
            return null;
        }
        return new CapturedEntry(dedupeKey(cipherId, entry), entry, totp.length());
    }

    private static Object invokeZeroArg(Object target, String methodName) {
        if (target == null) {
            return null;
        }
        try {
            Method m = target.getClass().getMethod(methodName);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String asString(Object value) {
        return value instanceof String ? (String) value : null;
    }
}