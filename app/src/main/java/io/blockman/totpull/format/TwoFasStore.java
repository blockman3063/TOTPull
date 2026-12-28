package io.blockman.totpull.format;

import android.database.Cursor;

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

    /** One {@code local_services} row from an open 2FAS database cursor. */
    public static TotpEntry fromServiceCursor(Cursor rows, Map<String, String> groups) {
        String secret = cursorString(rows, "secret");
        String name = cursorString(rows, "name");
        String account = firstCursor(rows, "otpAccount", "account");
        String issuer = firstCursor(rows, "otpIssuer", "issuer");
        int digits = cursorInt(rows, "otpDigits", cursorInt(rows, "digits", 6));
        int period = cursorInt(rows, "otpPeriod", cursorInt(rows, "period", 30));
        String algorithm = firstCursor(rows, "otpAlgorithm", "algorithm");
        String type = firstCursor(rows, "authType", "type", "tokenType");
        long counter = cursorLong(rows, "hotpCounter", cursorLong(rows, "otpCounter", 0));
        String groupId = cursorString(rows, "groupId");
        int deletedIdx = rows.getColumnIndex("isDeleted");
        if (deletedIdx >= 0 && !rows.isNull(deletedIdx) && rows.getInt(deletedIdx) != 0) {
            return null;
        }
        return fromRow(secret, name, account, issuer, digits, period,
                algorithm, type, counter, groupName(groups, groupId));
    }

    private static String firstCursor(Cursor rows, String... names) {
        for (String name : names) {
            String value = cursorString(rows, name);
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String cursorString(Cursor rows, String column) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return "";
        }
        return rows.getString(idx);
    }

    private static int cursorInt(Cursor rows, String column, int fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getInt(idx);
    }

    private static long cursorLong(Cursor rows, String column, long fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getLong(idx);
    }
}
