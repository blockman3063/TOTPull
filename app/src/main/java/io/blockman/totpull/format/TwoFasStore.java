package io.blockman.totpull.format;

import java.util.Locale;
import java.util.Map;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/** Converts one 2FAS Room {@code local_services} row into a {@link TotpEntry}. */
public final class TwoFasStore {
    public static final String PACKAGE = "com.twofasapp";
    public static final String DATABASE = "database-2fas";
    private static final byte[] SQLITE_MAGIC = new byte[] {
            'S', 'Q', 'L', 'i', 't', 'e', ' ', 'f', 'o', 'r', 'm', 'a', 't', ' ', '3', 0
    };

    private TwoFasStore() {
    }

    /**
     * 2FAS 3.0+ encrypts {@code database-2fas} with SQLCipher, so the file does not
     * start with the SQLite magic header. A copied database that fails this check
     * cannot be opened with Android's platform SQLite.
     */
    public static boolean isPlainSqlite(byte[] header) {
        if (header == null || header.length < SQLITE_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < SQLITE_MAGIC.length; i++) {
            if (header[i] != SQLITE_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    public static TotpEntry fromRow(String secret, String name, String account, String issuer,
                                    int digits, int period, String algorithm, String type,
                                    long counter, String group) {
        String normalized = TotpGenerator.normalizeAnySecret(secret == null ? "" : secret);
        if (!TotpGenerator.isValidBase32(normalized)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = normalized;
        entry.issuer = issuer == null || issuer.isEmpty() ? (name == null ? "" : name) : issuer;
        entry.name = account == null ? "" : account;
        entry.algorithm = OtpAuth.normalizeAlgo(algorithm);
        entry.digits = digits > 0 ? digits : 6;
        entry.period = period > 0 ? period : 30;
        entry.counter = counter;
        String tokenType = type == null ? "TOTP" : type.toUpperCase(Locale.ROOT);
        if (tokenType.contains("HOTP")) {
            entry.type = TotpEntry.TYPE_HOTP;
        } else if (tokenType.contains("STEAM")) {
            entry.type = TotpEntry.TYPE_STEAM;
            entry.digits = 5;
        }
        if (!entry.isSupported()) {
            return null;
        }
        entry.group = group == null ? "" : group;
        entry.sourceLabel = "2FAS";
        entry.sourcePackage = PACKAGE;
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        return entry;
    }

    public static String groupName(Map<String, String> groups, String groupId) {
        if (groups == null || groupId == null || groupId.isEmpty()) {
            return "";
        }
        String name = groups.get(groupId);
        return name == null ? "" : name;
    }
}
