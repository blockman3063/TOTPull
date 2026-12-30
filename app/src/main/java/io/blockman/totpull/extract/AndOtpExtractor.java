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

public final class AndOtpExtractor implements TargetExtractor {

    public static final AndOtpExtractor INSTANCE = new AndOtpExtractor();

    private AndOtpExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleAndOtpProbe(context);
    }


        public static final String PACKAGE = io.blockman.totpull.format.AndOtpStore.PACKAGE;
        private static volatile org.json.JSONArray _andOtpUris = new org.json.JSONArray();
        private static long _lastAndOtpAnnounce;
    

    /**
     * Observes plaintext produced when andOTP unwraps or decrypts {@code secrets.dat}
     * inside {@link org.shadowice.flocke.andotp.Utilities.EncryptionHelper#decrypt}.
     */
    /**
     * Observes decrypted vault rows returned from {@code DatabaseHelper#loadDatabase}.
     */
    public static void captureAndOtpLoadedEntries(Object entries) {
        if (!(entries instanceof java.util.List)) {
            return;
        }
        java.util.List<?> list = (java.util.List<?>) entries;
        if (list.isEmpty()) {
            return;
        }
        try {
            org.json.JSONArray json = new org.json.JSONArray();
            for (Object item : list) {
                if (item == null) {
                    continue;
                }
                java.lang.reflect.Method toJson = item.getClass().getMethod("toJSON");
                Object row = toJson.invoke(item);
                if (row instanceof org.json.JSONObject) {
                    json.put(row);
                }
            }
            if (json.length() == 0) {
                return;
            }
            captureAndOtpVaultBytes(json.toString().getBytes("UTF-8"));
        } catch (Throwable t) {
            ExtractContext.log("andOTP loadDatabase capture failed: " + t);
        }
    }


    public static void captureAndOtpVaultBytes(byte[] plain) {
        if (plain == null || !AndOtpStore.looksLikeDecryptedVault(plain)) {
            return;
        }
        try {
            org.json.JSONArray uris = AndOtpStore.urisFromDecryptedVault(plain);
            if (uris.length() == 0) {
                return;
            }
            String next = uris.toString();
            if (next.equals(_andOtpUris.toString())) {
                return;
            }
            _andOtpUris = uris;
            Application app = ExtractContext.application();
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (ExtractContext.writeSnapshot(app, body)) {
                    ExtractContext.setLastSnapshotBody(body);
                }
                announceAndOtp(app);
            }
            ExtractContext.log("captured " + uris.length() + " andOTP accounts");
        } catch (Throwable t) {
            ExtractContext.log("andOTP vault parse failed: " + t);
        }
    }


    private static void announceAndOtp(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastAndOtpAnnounce < 3000L) {
            return;
        }
        _lastAndOtpAnnounce = now;
        ExtractContext.announce(context);
        ExtractContext.answerOpenRound(context);
    }

    /**
     * FreeOTP 2.x stores TOTP HMAC keys in AndroidKeyStore ({@code PURPOSE_SIGN}); after
     * {@code KeyStore.setEntry} {@code SecretKey.getEncoded()} is null. Capture import-time
     * {@link javax.crypto.SecretKeySpec} bytes and {@code EncryptedKey#decrypt} plaintext instead.
     */
    /**
     * Observes {@code EncryptedKey#decrypt} returning the per-token HMAC {@link SecretKey}.
     */

    private static void handleAndOtpProbe(Context context) {
        if (_andOtpUris.length() > 0) {
            try {
                ExtractContext.replyEntries(context, new org.json.JSONArray(_andOtpUris.toString()));
            } catch (Throwable t) {
                ExtractContext.log("andOTP reply failed: " + t);
                ExtractContext.replyError(context, "hook_andotp_no_accounts");
            }
            return;
        }
        org.json.JSONArray uris = new org.json.JSONArray();
        String errorKey = "hook_andotp_no_accounts";
        try {
            File legacy = new File(context.getFilesDir(), AndOtpStore.LEGACY_VAULT);
            File encrypted = new File(context.getFilesDir(), AndOtpStore.ENCRYPTED_VAULT);
            if (!legacy.isFile() && !encrypted.isFile()) {
                errorKey = "hook_andotp_missing";
            } else if (legacy.isFile()) {
                byte[] raw = ExtractContext.readFileBytes(legacy);
                String text = raw == null ? "" : new String(raw, "UTF-8");
                if (!AndOtpStore.looksEncrypted(text)) {
                    for (TotpEntry entry : AndOtpStore.parse(text)) {
                        String uri = OtpAuth.fromEntry(entry);
                        if (uri != null && !ExtractContext.hasUri(uris, uri)) {
                            uris.put(uri);
                        }
                    }
                } else {
                    errorKey = "hook_andotp_encrypted";
                }
            } else {
                errorKey = "hook_andotp_encrypted";
            }
        } catch (Throwable t) {
            ExtractContext.log("andotp read failed: " + t);
        }
        ExtractContext.finishBulkProbe(context, uris, errorKey);
    }


    public static void announceAndOtpIfReady(Context context) {
        if (_andOtpUris.length() > 0) {
            announceAndOtp(context);
        }
    }


}
