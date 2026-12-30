package io.blockman.totpull.format;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.blockman.totpull.AppStrings;
import io.blockman.totpull.R;
import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/**
 * Stratum / Authenticator Pro on-device vault: plaintext SQLite
 * {@code databases/authenticator.db3} (table {@code authenticator}, optional
 * {@code category} / {@code authenticatorcategory} for groups).
 *
 * <p>Export JSON field mapping matches {@link io.blockman.totpull.format.ImportEngine}
 * Stratum parser: {@code AuthenticatorType} HOTP=1, TOTP=2, MobileOtp=3, SteamOtp=4,
 * YandexOtp=5; {@code HashAlgorithm} SHA1=0, SHA256=1, SHA512=2.
 */
public final class StratumStore {
    public static final String PACKAGE = "com.stratumauth.app";
    public static final String DATABASE = "authenticator.db3";
    public static final String TABLE_AUTHENTICATOR = "authenticator";
    public static final String TABLE_CATEGORY = "category";
    public static final String TABLE_AUTHENTICATOR_CATEGORY = "authenticatorcategory";

  /** Matches Stratum {@code AuthenticatorType.Hotp}. */
    public static final int TYPE_HOTP = 1;
    public static final int TYPE_TOTP = 2;
    public static final int TYPE_MOBILE_OTP = 3;
    public static final int TYPE_STEAM = 4;
    public static final int TYPE_YANDEX = 5;

    public static final int ALGO_SHA1 = 0;
    public static final int ALGO_SHA256 = 1;
    public static final int ALGO_SHA512 = 2;

    public static final class ParseResult {
        public final List<TotpEntry> entries = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
    }

    private StratumStore() {
    }

    /** Opens a root-copied database file read-only and parses all supported rows. */
    public static ParseResult parse(File dbFile, String sourcePackage, String sourceLabel) {
        ParseResult result = new ParseResult();
        if (dbFile == null || !dbFile.isFile()) {
            return result;
        }
        if (!isPlainDatabaseFile(dbFile)) {
            result.warnings.add(AppStrings.get(R.string.stratum_db_encrypted));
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

    /** In-process read from the host app's private database directory. */
    public static ParseResult parseOpenDatabase(SQLiteDatabase sql, String sourcePackage,
                                                String sourceLabel) {
        ParseResult result = new ParseResult();
        if (sql == null) {
            return result;
        }
        Map<String, String> categoryNames = loadCategoryNames(sql);
        Map<String, String> secretToGroup = loadSecretGroups(sql, categoryNames);
        Cursor rows = null;
        try {
            rows = sql.rawQuery("SELECT * FROM " + TABLE_AUTHENTICATOR, null);
            while (rows.moveToNext()) {
                int typeIdx = rows.getColumnIndex("type");
                int type = typeIdx >= 0 && !rows.isNull(typeIdx) ? rows.getInt(typeIdx) : TYPE_TOTP;
                if (type == TYPE_MOBILE_OTP || type == TYPE_YANDEX) {
                    result.warnings.add(AppStrings.get(R.string.warn_skip_unsupported_type));
                    continue;
                }
                TotpEntry entry = fromAuthenticatorRow(rows, secretToGroup,
                        sourcePackage, sourceLabel);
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

    static Map<String, String> loadCategoryNames(SQLiteDatabase sql) {
        Map<String, String> out = new HashMap<>();
        Cursor c = null;
        try {
            c = sql.rawQuery("SELECT id, name FROM " + TABLE_CATEGORY, null);
            int idIdx = c.getColumnIndex("id");
            int nameIdx = c.getColumnIndex("name");
            while (c.moveToNext()) {
                if (idIdx >= 0 && nameIdx >= 0) {
                    out.put(c.getString(idIdx), c.getString(nameIdx));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return out;
    }

    static Map<String, String> loadSecretGroups(SQLiteDatabase sql,
                                                Map<String, String> categoryNames) {
        Map<String, String> out = new HashMap<>();
        if (categoryNames == null || categoryNames.isEmpty()) {
            return out;
        }
        Cursor c = null;
        try {
            c = sql.rawQuery(
                    "SELECT categoryId, authenticatorSecret FROM " + TABLE_AUTHENTICATOR_CATEGORY,
                    null);
            int catIdx = c.getColumnIndex("categoryId");
            int secretIdx = c.getColumnIndex("authenticatorSecret");
            while (c.moveToNext()) {
                if (catIdx < 0 || secretIdx < 0) {
                    continue;
                }
                String secret = TotpGenerator.normalizeAnySecret(c.getString(secretIdx));
                String name = categoryNames.get(c.getString(catIdx));
                if (!secret.isEmpty() && name != null && !name.isEmpty()
                        && !out.containsKey(secret)) {
                    out.put(secret, name);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return out;
    }

    public static TotpEntry fromAuthenticatorRow(Cursor rows, Map<String, String> secretToGroup,
                                                 String sourcePackage, String sourceLabel) {
        int typeIdx = rows.getColumnIndex("type");
        int type = typeIdx >= 0 && !rows.isNull(typeIdx) ? rows.getInt(typeIdx) : TYPE_TOTP;
        String secretRaw = cursorString(rows, "secret");
        int algoIdx = rows.getColumnIndex("algorithm");
        int algo = algoIdx >= 0 && !rows.isNull(algoIdx) ? rows.getInt(algoIdx) : ALGO_SHA1;
        String group = null;
        String normalized = TotpGenerator.normalizeAnySecret(secretRaw);
        if (secretToGroup != null && !normalized.isEmpty()) {
            group = secretToGroup.get(normalized);
        }
        return fromValues(type, cursorString(rows, "issuer"), cursorString(rows, "username"),
                secretRaw, algo, cursorInt(rows, "digits", 6), cursorInt(rows, "period", 30),
                cursorLong(rows, "counter", 0), group, sourcePackage, sourceLabel);
    }

    public static TotpEntry fromValues(int type, String issuer, String username, String secretRaw,
                                       int algorithm, int digits, int period, long counter,
                                       String group, String sourcePackage, String sourceLabel) {
        if (type == TYPE_MOBILE_OTP || type == TYPE_YANDEX) {
            return null;
        }
        String secret = TotpGenerator.normalizeAnySecret(secretRaw);
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = secret;
        entry.issuer = issuer == null ? "" : issuer;
        entry.name = username == null ? "" : username;
        if (algorithm == ALGO_SHA256) {
            entry.algorithm = "SHA256";
        } else if (algorithm == ALGO_SHA512) {
            entry.algorithm = "SHA512";
        } else {
            entry.algorithm = "SHA1";
        }
        entry.digits = digits > 0 ? digits : 6;
        entry.period = period > 0 ? period : 30;
        entry.counter = counter;
        if (type == TYPE_HOTP) {
            entry.type = TotpEntry.TYPE_HOTP;
        } else if (type == TYPE_STEAM) {
            entry.type = TotpEntry.TYPE_STEAM;
            entry.digits = 5;
        } else {
            entry.type = TotpEntry.TYPE_TOTP;
        }
        if (!entry.isSupported()) {
            return null;
        }
        entry.group = group == null ? "" : group;
        entry.sourceLabel = sourceLabel == null || sourceLabel.isEmpty() ? "Stratum" : sourceLabel;
        entry.sourcePackage = sourcePackage == null || sourcePackage.isEmpty()
                ? PACKAGE : sourcePackage;
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        return entry;
    }

    /** True when the database file header is plaintext SQLite (not SQLCipher). */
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

    private static long cursorLong(Cursor c, String column, long fallback) {
        int idx = c.getColumnIndex(column);
        if (idx < 0 || c.isNull(idx)) {
            return fallback;
        }
        return c.getLong(idx);
    }
}