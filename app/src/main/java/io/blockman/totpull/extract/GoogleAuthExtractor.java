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

public final class GoogleAuthExtractor implements TargetExtractor {

    public static final GoogleAuthExtractor INSTANCE = new GoogleAuthExtractor();

    private GoogleAuthExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleGaProbe(context);
    }


        public static final String PACKAGE = "com.google.android.apps.authenticator2";
    

    /**
     * Reads every account out of the current profile's encrypted OTP databases.
     *
     * <p>Google Authenticator keeps one database per signed-in Google account under
     * {@code files/accounts/<id>/otp_database.db}. Its {@code secret} column is base64 over an
     * AES/GCM blob whose key is a keystore entry bound to this uid, so we can only unwrap it from
     * inside this process. Unlike Riot there is no single "current" secret — a whole list comes
     * back, carried in one {@code entries} extra rather than one answer per account.
     */
    private static void handleGaProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            File[] profiles = new File(context.getFilesDir(), "accounts").listFiles();
            if (profiles != null) {
                for (File profile : profiles) {
                    File db = new File(profile, "otp_database.db");
                    if (!db.isFile()) {
                        continue;
                    }
                    SQLiteDatabase database = SQLiteDatabase.openDatabase(
                            db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                    try {
                        Cursor rows = database.rawQuery(
                                "select name,issuer,secret,otp_type,algorithm_deleted,digits_deleted,"
                                        + "counter from otp_table where is_deleted=0", null);
                        try {
                            while (rows.moveToNext()) {
                                byte[] secret = decryptGaSecret(rows.getString(2));
                                if (secret == null || secret.length == 0) {
                                    continue;
                                }
                                String name = rows.getString(0);
                                String issuer = rows.getString(1);
                                String uri = buildGaUri(name, issuer, secret,
                                        rows.getString(3), rows.getString(4),
                                        rows.getInt(5), rows.getLong(6));
                                if (uri != null && !ExtractContext.hasUri(uris, uri)) {
                                    uris.put(uri);
                                }
                            }
                        } finally {
                            rows.close();
                        }
                    } finally {
                        database.close();
                    }
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("google authenticator read failed: " + t);
        }
        if (uris.length() == 0) {
            ExtractContext.replyError(context, "hook_ga_no_accounts");
            return;
        }
        Application app = ExtractContext.application();
        if (app != null) {
            String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                    + System.currentTimeMillis() + "}";
            if (ExtractContext.writeSnapshot(app, body)) {
                ExtractContext.setLastSnapshotBody(body);
            }
        }
        ExtractContext.replyEntries(context, uris);
    }

    /**
     * Reads OATH accounts straight out of Microsoft Authenticator's own PhoneFactor database.
     *
     * <p>Unlike the other sources there is nothing to decrypt: {@code oath_secret_key} is plain
     * Base64 of the HMAC key. Running inside the app process means we can open its private
     * database directly with no root and no keystore access — this is the hook/flavour-free route
     * that works under LSPatch as well as LSPosed.
     */

    private static String buildGaUri(String name, String issuer, byte[] secret, String type,
                                     String algorithm, int digits, long counter) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        String scheme = "totp";
        long counterValue = 0;
        if ("hotp".equalsIgnoreCase(type)) {
            scheme = "hotp";
            counterValue = counter;
        }
        if (digits < 6 || digits > 8) {
            digits = 6;
        }
        String mac = algorithm == null ? "SHA1" : algorithm.toUpperCase();
        mac = mac.replace("HMAC", "").replace("-", "");
        if (!"SHA1".equals(mac) && !"SHA256".equals(mac) && !"SHA512".equals(mac)) {
            mac = "SHA1";
        }
        String who = (issuer == null || issuer.isEmpty())
                ? name : issuer + ":" + name;
        StringBuilder uri = new StringBuilder("otpauth://").append(scheme).append('/')
                .append(ExtractContext.encode(who)).append("?secret=").append(gaSecretText(secret));
        if (issuer != null && !issuer.isEmpty()) {
            uri.append("&issuer=").append(ExtractContext.encode(issuer));
        }
        uri.append("&algorithm=").append(mac).append("&digits=").append(digits);
        if ("hotp".equals(scheme)) {
            uri.append("&counter=").append(counterValue);
        } else {
            uri.append("&period=30");
        }
        return uri.toString();
    }

    /**
     * The AES payload of a Google Authenticator secret is itself an ASCII base32 string, sometimes
     * '=' padded - not raw key bytes. Re-encoding it would produce a secret that looks perfectly
     * valid but generates completely different codes, so keep the text that is already there.
     */

    /**
     * The AES payload of a Google Authenticator secret is itself an ASCII base32 string, sometimes
     * '=' padded - not raw key bytes. Re-encoding it would produce a secret that looks perfectly
     * valid but generates completely different codes, so keep the text that is already there.
     */
    private static String gaSecretText(byte[] decrypted) {
        if (decrypted == null || decrypted.length == 0) {
            return "";
        }
        String text = new String(decrypted, java.nio.charset.StandardCharsets.US_ASCII).trim();
        if (text.matches("[A-Za-z2-7=]+")
                && TotpGenerator.isValidBase32(text.replace("=", ""))) {
            return text.replace("=", "").toUpperCase(java.util.Locale.ROOT);
        }
        return ExtractContext.base32Encode(decrypted);
    }


    private static byte[] decryptGaSecret(String encoded) {
        byte[] blob = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT);
        if (blob == null || blob.length < 28) {
            return null;
        }
        byte[] iv = new byte[12];
        byte[] ct = new byte[blob.length - 12];
        System.arraycopy(blob, 0, iv, 0, 12);
        System.arraycopy(blob, 12, ct, 0, ct.length);
        try {
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            Enumeration<String> aliases = ks.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                try {
                    javax.crypto.SecretKey key = (javax.crypto.SecretKey) ks.getKey(alias, null);
                    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.DECRYPT_MODE, key,
                            new javax.crypto.spec.GCMParameterSpec(128, iv));
                    return cipher.doFinal(ct);
                } catch (Throwable ignored) {
                    // Not the key this account was sealed with.
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("google authenticator keystore failed: " + t);
        }
        return null;
    }


}
