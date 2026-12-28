package io.blockman.totpull.format;

import android.content.Context;
import android.database.Cursor;

import org.json.JSONArray;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import io.blockman.totpull.TotpEntry;

/**
 * Reads 2FAS Auth 6.1's SQLCipher {@code database-2fas} through the app's own
 * {@code net.zetetic.database.sqlcipher} classes (no SQLCipher dependency in TOTPull).
 */
public final class TwoFasSqlCipher {
    private static volatile Class<?> _sqliteDatabaseClass;
    private static volatile int _openReadonly = -1;

    private TwoFasSqlCipher() {
    }

    public static boolean isSqlCipherDatabaseClass(Object db) {
        if (db == null) {
            return false;
        }
        String name = db.getClass().getName();
        return name.contains("zetetic") && name.contains("SQLiteDatabase");
    }

    public static JSONArray urisFromDatabase(Object sqlCipherDb) {
        if (sqlCipherDb == null) {
            return new JSONArray();
        }
        JSONArray uris = new JSONArray();
        Cursor rows = null;
        try {
            Method rawQuery = sqlCipherDb.getClass().getMethod("rawQuery", String.class, String[].class);
            rows = (Cursor) rawQuery.invoke(sqlCipherDb, "select * from local_services", null);
            Map<String, String> groups = readGroups(sqlCipherDb);
            if (rows != null) {
                while (rows.moveToNext()) {
                    TotpEntry entry = TwoFasStore.fromServiceCursor(rows, groups);
                    if (entry == null) {
                        continue;
                    }
                    String uri = OtpAuth.fromEntry(entry);
                    if (uri != null && !hasUri(uris, uri)) {
                        uris.put(uri);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (rows != null) {
                rows.close();
            }
        }
        return uris;
    }

    private static boolean hasUri(JSONArray uris, String uri) {
        for (int i = 0; i < uris.length(); i++) {
            if (uri.equals(uris.optString(i))) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, String> readGroups(Object sqlCipherDb) {
        Map<String, String> groups = new HashMap<>();
        Cursor cursor = null;
        try {
            Method rawQuery = sqlCipherDb.getClass().getMethod("rawQuery", String.class, String[].class);
            cursor = (Cursor) rawQuery.invoke(sqlCipherDb, "select id, name from groups", null);
            if (cursor != null) {
                int idIdx = cursor.getColumnIndex("id");
                int nameIdx = cursor.getColumnIndex("name");
                while (cursor.moveToNext()) {
                    if (idIdx >= 0 && nameIdx >= 0) {
                        groups.put(cursor.getString(idIdx), cursor.getString(nameIdx));
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return groups;
    }

    public static Object openReadOnly(Context context, ClassLoader cl, String passphrase,
                                      byte[] passphraseBytes) {
        File db = context.getDatabasePath(TwoFasStore.DATABASE);
        if (!db.isFile()) {
            return null;
        }
        String path = db.getPath();
        try {
            Class<?> dbClass = sqlCipherClass(cl);
            if (dbClass == null) {
                return null;
            }
            try {
                Method loadLibs = dbClass.getMethod("loadLibs", Context.class);
                loadLibs.invoke(null, context);
            } catch (Throwable ignored) {
            }
            Class<?> cursorFactory = Class.forName(
                    "net.zetetic.database.sqlcipher.SQLiteDatabase$CursorFactory", false, cl);
            Class<?> hookClass = Class.forName(
                    "net.zetetic.database.sqlcipher.SQLiteDatabaseHook", false, cl);
            Class<?> errHandler = Class.forName(
                    "net.zetetic.database.DatabaseErrorHandler", false, cl);
            int flags = openReadonlyFlag(dbClass);
            if (passphraseBytes != null && passphraseBytes.length > 0) {
                Object opened = openWithBytes(dbClass, path, passphraseBytes, cursorFactory,
                        hookClass, errHandler, flags);
                if (opened != null) {
                    return opened;
                }
            }
            if (passphrase != null && !passphrase.isEmpty()) {
                Object opened = openWithBytes(dbClass, path,
                        passphrase.getBytes("UTF-8"), cursorFactory, hookClass, errHandler, flags);
                if (opened != null) {
                    return opened;
                }
                opened = openWithString(dbClass, path, passphrase, cursorFactory, hookClass,
                        errHandler, flags);
                if (opened != null) {
                    return opened;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object openWithBytes(Class<?> dbClass, String path, byte[] key,
                                        Class<?> cursorFactory, Class<?> hookClass,
                                        Class<?> errHandler, int flags) {
        try {
            Method open = dbClass.getMethod("openDatabase",
                    String.class, byte[].class, cursorFactory, int.class, hookClass);
            return open.invoke(null, path, key, null, flags, null);
        } catch (Throwable ignored) {
        }
        try {
            Method open = dbClass.getMethod("openDatabase",
                    String.class, byte[].class, cursorFactory, int.class, errHandler, hookClass);
            return open.invoke(null, path, key, null, flags, null, null);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object openWithString(Class<?> dbClass, String path, String key,
                                         Class<?> cursorFactory, Class<?> hookClass,
                                         Class<?> errHandler, int flags) {
        try {
            Method open = dbClass.getMethod("openDatabase",
                    String.class, String.class, cursorFactory, int.class, hookClass);
            return open.invoke(null, path, key, null, flags, null);
        } catch (Throwable ignored) {
        }
        try {
            Method open = dbClass.getMethod("openDatabase",
                    String.class, String.class, cursorFactory, int.class, errHandler, hookClass);
            return open.invoke(null, path, key, null, flags, null, null);
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static void closeQuietly(Object sqlCipherDb) {
        if (sqlCipherDb == null) {
            return;
        }
        try {
            Method close = sqlCipherDb.getClass().getMethod("close");
            close.invoke(sqlCipherDb);
        } catch (Throwable ignored) {
        }
    }

    public static boolean pathLooksLikeTwoFas(String path) {
        return path != null && path.contains(TwoFasStore.DATABASE);
    }

    private static Class<?> sqlCipherClass(ClassLoader cl) {
        Class<?> cached = _sqliteDatabaseClass;
        if (cached != null) {
            return cached;
        }
        try {
            cached = Class.forName("net.zetetic.database.sqlcipher.SQLiteDatabase", false, cl);
            _sqliteDatabaseClass = cached;
            return cached;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int openReadonlyFlag(Class<?> dbClass) {
        int cached = _openReadonly;
        if (cached >= 0) {
            return cached;
        }
        try {
            Field field = dbClass.getField("OPEN_READONLY");
            cached = field.getInt(null);
        } catch (Throwable ignored) {
            cached = 1;
        }
        _openReadonly = cached;
        return cached;
    }
}