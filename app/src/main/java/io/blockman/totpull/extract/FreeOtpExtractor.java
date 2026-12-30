package io.blockman.totpull.extract;


import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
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

public final class FreeOtpExtractor implements TargetExtractor {

    public static final FreeOtpExtractor INSTANCE = new FreeOtpExtractor();

    private FreeOtpExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE_FREEOTP.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleFreeOtpProbe(context);
    }


        public static final String PACKAGE_FREEOTP = io.blockman.totpull.format.FreeOtpStore.PACKAGE_FREEOTP;
        private static volatile org.json.JSONArray _freeOtpUris = new org.json.JSONArray();
        private static long _lastFreeOtpAnnounce;
        private static volatile byte[] _freeOtpBackupMasterAes;
    

    /**
     * FreeOTP 2.x stores TOTP HMAC keys in AndroidKeyStore ({@code PURPOSE_SIGN}); after
     * {@code KeyStore.setEntry} {@code SecretKey.getEncoded()} is null. Capture import-time
     * {@link javax.crypto.SecretKeySpec} bytes and {@code EncryptedKey#decrypt} plaintext instead.
     */
    /**
     * Observes {@code EncryptedKey#decrypt} returning the per-token HMAC {@link SecretKey}.
     */
    public static void captureFreeOtpDecryptedHmacKey(Object secretKey) {
        if (secretKey == null) {
            return;
        }
        captureFreeOtpImport(secretKey, null);
    }

    /**
     * FreeOTP backup rows decrypt with the software AES from {@code MasterKey#decrypt}, not via
     * {@code AndroidKeyStore} {@code PURPOSE_ENCRYPT} handles ({@code InvalidKeyException}).
     */

    /**
     * FreeOTP backup rows decrypt with the software AES from {@code MasterKey#decrypt}, not via
     * {@code AndroidKeyStore} {@code PURPOSE_ENCRYPT} handles ({@code InvalidKeyException}).
     */
    public static void captureFreeOtpBackupMasterAes(Object secretKey) {
        if (secretKey == null) {
            return;
        }
        try {
            java.lang.reflect.Method encoded = secretKey.getClass().getMethod("getEncoded");
            byte[] raw = (byte[]) encoded.invoke(secretKey);
            if (raw == null || raw.length == 0) {
                return;
            }
            if (!"AES".equalsIgnoreCase(String.valueOf(
                    secretKey.getClass().getMethod("getAlgorithm").invoke(secretKey)))) {
                return;
            }
            _freeOtpBackupMasterAes = raw.clone();
            ExtractContext.log("captured FreeOTP backup AES master len=" + raw.length);
        } catch (Throwable t) {
            ExtractContext.log("freeotp backup master capture failed: " + t);
        }
    }


    public static javax.crypto.SecretKey backupMasterAesKey() {
        byte[] raw = _freeOtpBackupMasterAes;
        if (raw == null || raw.length == 0) {
            return null;
        }
        return new javax.crypto.spec.SecretKeySpec(raw, "AES");
    }


    private static String findFreeOtpTokenJsonForCapturedSecret() {
        Application app = ExtractContext.application();
        if (app == null) {
            return null;
        }
        try {
            SharedPreferences store = app.getSharedPreferences("tokenStore", Context.MODE_PRIVATE);
            String order = store.getString("tokenOrder", "[]");
            org.json.JSONArray uuids = new org.json.JSONArray(order);
            for (int i = 0; i < uuids.length(); i++) {
                String uuid = uuids.optString(i, "");
                if (uuid.isEmpty()) {
                    continue;
                }
                String tokenJson = store.getString(uuid, null);
                if (tokenJson != null && !tokenJson.isEmpty()) {
                    return tokenJson;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }


    public static void captureFreeOtpImport(Object secretKey, Object token) {
        if (secretKey == null) {
            return;
        }
        try {
            java.lang.reflect.Method encoded = secretKey.getClass().getMethod("getEncoded");
            byte[] raw = (byte[]) encoded.invoke(secretKey);
            if (raw == null || raw.length == 0) {
                return;
            }
            String secret = TotpGenerator.base32Encode(raw);
            if (!TotpGenerator.isValidBase32(secret)) {
                return;
            }
            String tokenJson = null;
            if (token != null) {
                java.lang.reflect.Method serialize = token.getClass().getMethod("serialize");
                tokenJson = String.valueOf(serialize.invoke(token));
            } else {
                tokenJson = findFreeOtpTokenJsonForCapturedSecret();
            }
            if (tokenJson == null || tokenJson.isEmpty()) {
                return;
            }
            TotpEntry entry = FreeOtpStore.entryFromSerializedTokenJson(
                    tokenJson, secret, ExtractContext.packageName(), ExtractContext.label());
            if (entry == null) {
                return;
            }
            String uri = OtpAuth.fromEntry(entry);
            if (uri == null) {
                return;
            }
            org.json.JSONArray uris = new org.json.JSONArray(_freeOtpUris.toString());
            if (ExtractContext.hasUri(uris, uri)) {
                return;
            }
            uris.put(uri);
            _freeOtpUris = uris;
            Application app = ExtractContext.application();
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (ExtractContext.writeSnapshot(app, body)) {
                    ExtractContext.setLastSnapshotBody(body);
                }
                announceFreeOtp(app);
            }
            ExtractContext.log("captured FreeOTP account " + entry.issuer + "/" + entry.name);
        } catch (Throwable t) {
            ExtractContext.log("freeotp capture failed: " + t);
        }
    }


    private static void announceFreeOtp(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastFreeOtpAnnounce < 3000L) {
            return;
        }
        _lastFreeOtpAnnounce = now;
        ExtractContext.announce(context);
        ExtractContext.answerOpenRound(context);
    }


    public static void announceFreeOtpIfReady(Context context) {
        if (_freeOtpUris.length() == 0) {
            return;
        }
        announceFreeOtp(context);
    }


    private static void handleFreeOtpProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            if (_freeOtpUris.length() > 0) {
                uris = new org.json.JSONArray(_freeOtpUris.toString());
            }
            ExtractContext.mergeProbeUris(uris, ExtractContext.urisFromSnapshotFile(context));
            java.util.List<TotpEntry> entries = new java.util.ArrayList<>();
            java.util.List<TotpEntry> fromBackup = FreeOtpStore.entriesFromProvisionedBackup(
                    context, backupMasterAesKey(), context.getClassLoader(),
                    ExtractContext.packageName(), ExtractContext.label());
            ExtractContext.log("freeotp provisioned backup parsed " + fromBackup.size() + " entries");
            entries.addAll(fromBackup);
            entries.addAll(readFreeOtpPlusDatabase(context));
            android.content.SharedPreferences legacy =
                    context.getSharedPreferences("tokens", Context.MODE_PRIVATE);
            entries.addAll(FreeOtpStore.parsePrefs(legacy.getAll(), ExtractContext.packageName(), ExtractContext.label()));
            android.content.SharedPreferences store =
                    context.getSharedPreferences("tokenStore", Context.MODE_PRIVATE);
            entries.addAll(FreeOtpStore.parsePrefs(store.getAll(), ExtractContext.packageName(), ExtractContext.label()));
            for (TotpEntry entry : entries) {
                String uri = OtpAuth.fromEntry(entry);
                if (uri != null && !ExtractContext.hasUri(uris, uri)) {
                    uris.put(uri);
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("freeotp read failed: " + t);
        }
        ExtractContext.finishBulkProbe(context, uris, "hook_freeotp_no_accounts");
    }

    /** Replays URIs from a prior {@link #writeSnapshot} in this app process (survives cold start). */

    private static java.util.List<TotpEntry> readFreeOtpPlusDatabase(Context context) {
        java.util.List<TotpEntry> out = new java.util.ArrayList<>();
        File db = context.getDatabasePath(FreeOtpStore.PLUS_DATABASE);
        if (db == null || !db.isFile()) {
            return out;
        }
        SQLiteDatabase database = null;
        Cursor rows = null;
        try {
            database = SQLiteDatabase.openDatabase(
                    db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
            rows = database.rawQuery("select * from " + FreeOtpStore.PLUS_TABLE, null);
            while (rows.moveToNext()) {
                TotpEntry entry = FreeOtpStore.fromOtpTokenRow(
                        ExtractContext.cursorString(rows, "secret"),
                        ExtractContext.cursorString(rows, "issuer"),
                        ExtractContext.cursorString(rows, "label"),
                        ExtractContext.firstCursor(rows, "tokenType", "type"),
                        ExtractContext.firstCursor(rows, "algorithm", "algo"),
                        ExtractContext.cursorInt(rows, "digits", 6),
                        ExtractContext.cursorInt(rows, "period", 30),
                        ExtractContext.cursorLong(rows, "counter", 0),
                        ExtractContext.cursorString(rows, "encryptionType"),
                        ExtractContext.cursorString(rows, "categories"),
                        ExtractContext.packageName(), ExtractContext.label());
                if (entry != null) {
                    out.add(entry);
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("freeotp+ database read failed: " + t);
        } finally {
            if (rows != null) {
                rows.close();
            }
            if (database != null) {
                database.close();
            }
        }
        return out;
    }


}
