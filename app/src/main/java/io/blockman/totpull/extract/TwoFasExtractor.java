package io.blockman.totpull.extract;


import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.UnsupportedEncodingException;
import java.lang.ref.WeakReference;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;
import io.blockman.totpull.format.OtpAuth;

import io.blockman.totpull.format.*;

public final class TwoFasExtractor implements TargetExtractor {

    public static final TwoFasExtractor INSTANCE = new TwoFasExtractor();

    private TwoFasExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleTwoFasProbe(context);
    }


        public static final String PACKAGE = io.blockman.totpull.format.TwoFasStore.PACKAGE;
        private static volatile org.json.JSONArray _twoFasUris = new org.json.JSONArray();
        private static long _lastTwoFasAnnounce;
        private static volatile String _twoFasPassphrase;
        private static volatile byte[] _twoFasPassphraseBytes;
        private static volatile java.lang.ref.WeakReference<Object> _twoFasSqlCipherDb;
        private static final ThreadLocal<Boolean> TWO_FAS_BUSY = new ThreadLocal<>();
        private static volatile boolean _twoFasDbEncrypted;
    

    public static void setTwoFasPassphrase(String passphrase) {
        if (passphrase == null || passphrase.isEmpty()) {
            return;
        }
        _twoFasPassphrase = passphrase;
        ExtractContext.log("captured 2FAS database passphrase (" + passphrase.length() + " chars)");
    }


    public static void setTwoFasPassphraseBytes(byte[] passphrase) {
        if (passphrase == null || passphrase.length == 0) {
            return;
        }
        _twoFasPassphraseBytes = passphrase;
        ExtractContext.log("captured 2FAS SupportOpenHelperFactory key (" + passphrase.length + " bytes)");
    }


    public static void rememberTwoFasSqlCipherDb(Object db) {
        if (!TwoFasSqlCipher.isSqlCipherDatabaseClass(db)) {
            return;
        }
        _twoFasSqlCipherDb = new WeakReference<>(db);
    }


    public static boolean isTwoFasSqlCipherReadBusy() {
        return Boolean.TRUE.equals(TWO_FAS_BUSY.get());
    }


    private static org.json.JSONArray urisFromSqlCipherDb(Object sqlCipherDb) {
        TWO_FAS_BUSY.set(Boolean.TRUE);
        try {
            return TwoFasSqlCipher.urisFromDatabase(sqlCipherDb);
        } finally {
            TWO_FAS_BUSY.remove();
        }
    }

    /**
     * Observes queries against SQLCipher once Room has opened {@code database-2fas}.
     */

    /**
     * Observes queries against SQLCipher once Room has opened {@code database-2fas}.
     */
    public static void captureTwoFasFromSqlCipherDb(Object sqlCipherDb) {
        if (isTwoFasSqlCipherReadBusy()
                || !TwoFasSqlCipher.isSqlCipherDatabaseClass(sqlCipherDb)) {
            return;
        }
        rememberTwoFasSqlCipherDb(sqlCipherDb);
        try {
            org.json.JSONArray uris = urisFromSqlCipherDb(sqlCipherDb);
            if (uris.length() == 0) {
                return;
            }
            String next = uris.toString();
            if (next.equals(_twoFasUris.toString())) {
                return;
            }
            _twoFasUris = uris;
            Application app = ExtractContext.application();
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (ExtractContext.writeSnapshot(app, body)) {
                    ExtractContext.setLastSnapshotBody(body);
                }
                announceTwoFas(app);
            }
            ExtractContext.log("captured " + uris.length() + " 2FAS accounts from SQLCipher");
        } catch (Throwable t) {
            ExtractContext.log("2FAS SQLCipher parse failed: " + t);
        }
    }


    public static void announceTwoFasIfReady(Context context) {
        if (_twoFasUris.length() > 0) {
            announceTwoFas(context);
        }
    }


    private static void announceTwoFas(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastTwoFasAnnounce < 3000L) {
            return;
        }
        _lastTwoFasAnnounce = now;
        ExtractContext.announce(context);
        ExtractContext.answerOpenRound(context);
    }

    /**
     * Drops stale snapshot and announce throttles, re-reads live handles where possible, and
     * re-announces readiness to TOTPull.
     */

    private static void handleTwoFasProbe(Context context) {
        if (_twoFasUris.length() > 0) {
            try {
                ExtractContext.replyEntries(context, new org.json.JSONArray(_twoFasUris.toString()));
            } catch (Throwable t) {
                ExtractContext.log("2FAS reply failed: " + t);
                ExtractContext.finishBulkProbe(context, new org.json.JSONArray(), "hook_twofas_no_accounts");
            }
            return;
        }
        org.json.JSONArray uris = readTwoFasFromSqlCipher(context);
        if (uris.length() > 0) {
            ExtractContext.finishBulkProbe(context, uris, "hook_twofas_no_accounts");
            return;
        }
        org.json.JSONArray legacy = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath(TwoFasStore.DATABASE);
            if (db.isFile()) {
                byte[] header = ExtractContext.readFileBytes(db);
                if (header != null && header.length >= 16 && !TwoFasStore.isPlainSqlite(header)) {
                    _twoFasDbEncrypted = true;
                    ExtractContext.log("2fas database is SQLCipher-encrypted and no in-process handle yet");
                    ExtractContext.finishBulkProbe(context, legacy, "hook_twofas_no_accounts");
                    return;
                }
                _twoFasDbEncrypted = false;
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try {
                    java.util.Map<String, String> groups = readTwoFasGroups(database);
                    Cursor rows = queryTwoFasServices(database);
                    try {
                        while (rows != null && rows.moveToNext()) {
                            TotpEntry entry = twoFasEntryFromCursor(rows, groups);
                            if (entry == null) {
                                continue;
                            }
                            String uri = OtpAuth.fromEntry(entry);
                            if (uri != null && !ExtractContext.hasUri(legacy, uri)) {
                                legacy.put(uri);
                            }
                        }
                    } finally {
                        if (rows != null) {
                            rows.close();
                        }
                    }
                } finally {
                    database.close();
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("2fas read failed: " + t);
        }
        ExtractContext.finishBulkProbe(context, legacy, "hook_twofas_no_accounts");
    }


    private static org.json.JSONArray readTwoFasFromSqlCipher(Context context) {
        WeakReference<Object> ref = _twoFasSqlCipherDb;
        Object live = ref == null ? null : ref.get();
        if (live != null) {
            org.json.JSONArray uris = urisFromSqlCipherDb(live);
            if (uris.length() > 0) {
                return uris;
            }
        }
        ClassLoader cl = context.getClassLoader();
        Object opened = TwoFasSqlCipher.openReadOnly(
                context, cl, _twoFasPassphrase, _twoFasPassphraseBytes);
        if (opened == null) {
            return new org.json.JSONArray();
        }
        try {
            rememberTwoFasSqlCipherDb(opened);
            return urisFromSqlCipherDb(opened);
        } finally {
            TwoFasSqlCipher.closeQuietly(opened);
        }
    }


    private static java.util.Map<String, String> readTwoFasGroups(SQLiteDatabase database) {
        java.util.Map<String, String> groups = new java.util.HashMap<>();
        Cursor cursor = null;
        try {
            cursor = database.rawQuery("select id, name from groups", null);
            int idIdx = cursor.getColumnIndex("id");
            int nameIdx = cursor.getColumnIndex("name");
            while (cursor.moveToNext()) {
                if (idIdx >= 0 && nameIdx >= 0) {
                    groups.put(cursor.getString(idIdx), cursor.getString(nameIdx));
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


    private static Cursor queryTwoFasServices(SQLiteDatabase database) {
        try {
            return database.rawQuery("select * from local_services", null);
        } catch (Throwable t) {
            ExtractContext.log("2fas local_services query failed: " + t);
            return null;
        }
    }


    public static TotpEntry twoFasEntryFromCursor(Cursor rows, java.util.Map<String, String> groups) {
        return TwoFasStore.fromServiceCursor(rows, groups);
    }


}
