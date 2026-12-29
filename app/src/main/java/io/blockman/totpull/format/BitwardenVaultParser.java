package io.blockman.totpull.format;

import java.util.Locale;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * Normalizes Bitwarden vault {@code LoginView.totp} values captured after SDK decryption.
 */
public final class BitwardenVaultParser {
    public static final String PACKAGE = "com.x8bit.bitwarden";

    private BitwardenVaultParser() {
    }

    /**
     * @param totp raw decrypted totp field (otpauth URI, steam:// secret, or bare Base32)
     * @param cipherName {@link com.bitwarden.vault.CipherView#getName()}
     * @param username {@link com.bitwarden.vault.LoginView#getUsername()}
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
            entry = TotpEntry.fromOtpauth(raw);
            if (entry == null) {
                return null;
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

    /** Stable dedupe key: prefer cipher id when present, otherwise normalized secret. */
    public static String dedupeKey(String cipherId, TotpEntry entry) {
        if (cipherId != null && !cipherId.isEmpty()) {
            return "id:" + cipherId;
        }
        return entry == null ? "" : "secret:" + TotpGenerator.canonicalSecret(entry.secret);
    }
}