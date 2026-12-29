package io.blockman.totpull.format;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.blockman.totpull.AppStrings;
import io.blockman.totpull.R;
import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * Bitwarden Authenticator on-device vault: plaintext SQLite
 * {@code databases/authenticator_database} (table {@code items}).
 */
public final class BitwardenAuthStore {
    public static final String PACKAGE = "com.bitwarden.authenticator";
    public static final String DATABASE = "authenticator_database";
    public static final String TABLE_ITEMS = "items";

    public static final String TYPE_TOTP = "TOTP";
    public static final String TYPE_STEAM = "STEAM";

    public static final class ParseResult {
        public final List<TotpEntry> entries = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
    }

    private BitwardenAuthStore() {
    }

    public static ParseResult parse(File dbFile, String sourcePackage, String sourceLabel) {
        ParseResult result = new ParseResult();
        if (dbFile == null || !dbFile.isFile()) {
            return result;
        }
        if (!isPlainDatabaseFile(dbFile)) {
            result.warnings.add(AppStrings.get(R.string.bitwarden_auth_db_encrypted));
            return result;
        }
        SQLiteDatabase sql = null;
        try {
            sql = SQLiteDatabase.openDatabase(
                    dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
            return parseOpenDatabase(sql, sourcePackage, sourceLabel);
        } catch (Exception e) {
            return result;
        } finally {
            if (sql != null) {
                sql.close();
            }
        }
    }

    public static ParseResult parseOpenDatabase(SQLiteDatabase sql, String sourcePackage,
                                                String sourceLabel) {
        ParseResult result = new ParseResult();
        if (sql == null) {
            return result;
        }
        Cursor rows = null;
        try {
            rows = sql.rawQuery("SELECT * FROM " + TABLE_ITEMS, null);
            while (rows.moveToNext()) {
                TotpEntry entry = fromItemsRow(rows, sourcePackage, sourceLabel);
                if (entry != null) {
                    result.entries.add(entry);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (rows != null) {
                rows.close();
            }
        }
        return result;
    }

    public static TotpEntry fromItemsRow(Cursor rows, String sourcePackage, String sourceLabel) {
        return fromValues(
                cursorString(rows, "type"),
                cursorString(rows, "issuer"),
                cursorString(rows, "accountName"),
                cursorString(rows, "key"),
                cursorString(rows, "algorithm"),
                cursorInt(rows, "digits", 6),
                cursorInt(rows, "period", 30),
                sourcePackage,
                sourceLabel);
    }

    public static TotpEntry fromValues(String typeRaw, String issuer, String accountName,
                                       String secretRaw, String algorithmRaw, int digits,
                                       int period, String sourcePackage, String sourceLabel) {
        String type = typeRaw == null ? "" : typeRaw.toUpperCase(Locale.ROOT);
        if (!TYPE_TOTP.equals(type) && !TYPE_STEAM.equals(type)) {
            return null;
        }
        String secret = TotpGenerator.normalizeAnySecret(secretRaw);
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        entry.issuer = issuer == null ? "" : issuer;
        entry.name = accountName == null ? "" : accountName;
        entry.algorithm = normalizeAlgorithm(algorithmRaw);
        entry.digits = digits > 0 ? digits : 6;
        entry.period = period > 0 ? period : 30;
        if (TYPE_STEAM.equals(type)) {
            entry.type = TotpEntry.TYPE_STEAM;
            entry.digits = 5;
        } else {
            entry.type = TotpEntry.TYPE_TOTP;
        }
        if (!entry.isSupported()) {
            return null;
        }
        entry.sourceLabel = sourceLabel == null || sourceLabel.isEmpty()
                ? "Bitwarden Authenticator" : sourceLabel;
        entry.sourcePackage = sourcePackage == null || sourcePackage.isEmpty()
                ? PACKAGE : sourcePackage;
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        return entry;
    }

    static String normalizeAlgorithm(String raw) {
        String value = raw == null ? "" : raw.toUpperCase(Locale.ROOT)
                .replace("HMAC", "").replace("-", "");
        if ("SHA256".equals(value)) {
            return "SHA256";
        }
        if ("SHA512".equals(value)) {
            return "SHA512";
        }
        return "SHA1";
    }

    public static boolean isPlainDatabaseFile(File dbFile) {
        if (dbFile == null || !dbFile.isFile()) {
            return false;
        }
        byte[] header = new byte[16];
        try (FileInputStream in = new FileInputStream(dbFile)) {
            return in.read(header) >= 16 && TwoFasStore.isPlainSqlite(header);
        } catch (Exception e) {
            return false;
        }
    }

    private static String cursorString(Cursor c, String column) {
        int idx = c.getColumnIndex(column);
        if (idx < 0 || c.isNull(idx)) {
            return "";
        }
        String v = c.getString(idx);
        return v == null ? "" : v;
    }

    private static int cursorInt(Cursor c, String column, int fallback) {
        int idx = c.getColumnIndex(column);
        if (idx < 0 || c.isNull(idx)) {
            return fallback;
        }
        return c.getInt(idx);
    }
}