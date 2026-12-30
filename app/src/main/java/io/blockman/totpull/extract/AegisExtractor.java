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

public final class AegisExtractor implements TargetExtractor {

    public static final AegisExtractor INSTANCE = new AegisExtractor();

    private AegisExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleAegisProbe(context);
    }


        public static final String PACKAGE = "com.beemdevelopment.aegis";
        private static volatile org.json.JSONArray _aegisUris = new org.json.JSONArray();
        private static long _lastAegisAnnounce;
        private static boolean _aegisCipherHookSeen;
    

    public static void captureAegisVaultBytes(byte[] plain) {
        if (plain == null || plain.length < 64) {
            return;
        }
        String text;
        try {
            text = new String(plain, "UTF-8");
        } catch (Throwable ignored) {
            return;
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return;
        }
        text = text.substring(start, end + 1);
        if (text.charAt(0) != '{' || !text.contains("\"entries\"")
                || !text.contains("\"version\"")) {
            return;
        }
        try {
            org.json.JSONArray entries = new org.json.JSONObject(text)
                    .optJSONArray("entries");
            if (entries == null) {
                return;
            }
            org.json.JSONArray uris = new org.json.JSONArray();
            for (int i = 0; i < entries.length(); i++) {
                String uri = aegisEntryUri(entries.optJSONObject(i));
                if (uri != null && !ExtractContext.hasUri(uris, uri)) {
                    uris.put(uri);
                }
            }
            String next = uris.toString();
            if (next.equals(_aegisUris.toString()) || uris.length() == 0) {
                return;
            }
            _aegisUris = uris;
            Application app = ExtractContext.application();
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (ExtractContext.writeSnapshot(app, body)) {
                    ExtractContext.setLastSnapshotBody(body);
                }
                announceAegis(app);
            }
            ExtractContext.log("captured " + uris.length() + " Aegis accounts");
        } catch (Throwable t) {
            ExtractContext.log("aegis vault parse failed: " + t);
        }
    }

    /** Converts one VaultEntry JSON object into the otpauth URI TOTPull already imports. */

    /** Converts one VaultEntry JSON object into the otpauth URI TOTPull already imports. */
    private static String aegisEntryUri(org.json.JSONObject entry) {
        org.json.JSONObject info = entry.optJSONObject("info");
        if (info == null) {
            return null;
        }
        String type = entry.optString("type", "totp").toLowerCase(Locale.ROOT);
        if (!"totp".equals(type) && !"hotp".equals(type) && !"steam".equals(type)) {
            return null;
        }
        String secret = ExtractContext.normalizeSecret(info.optString("secret", ""));
        if (!TotpGenerator.isValidBase32(secret)) {
            return null;
        }
        String name = entry.optString("name", "");
        String issuer = entry.optString("issuer", "");
        String label = issuer.isEmpty() ? name : issuer + ":" + name;
        if (label.isEmpty()) {
            label = "Aegis";
        }
        int digits = info.optInt("digits", "steam".equals(type) ? 5 : 6);
        if ("steam".equals(type)) {
            if (digits < 5 || digits > 9) {
                digits = 5;
            }
        } else if (digits < 6 || digits > 8) {
            digits = 6;
        }
        StringBuilder uri = new StringBuilder("otpauth://").append(type).append('/')
                .append(ExtractContext.encode(label))
                .append("?secret=").append(secret)
                .append("&algorithm=").append(normalizeAegisAlgo(info.optString("algo", "SHA1")))
                .append("&digits=").append(digits);
        if ("hotp".equals(type)) {
            uri.append("&counter=").append(info.optLong("counter", 0));
        } else {
            int period = info.optInt("period", 30);
            uri.append("&period=").append(period > 0 ? period : 30);
        }
        if (!issuer.isEmpty()) {
            uri.append("&issuer=").append(ExtractContext.encode(issuer));
        }
        return uri.toString();
    }


    private static String normalizeAegisAlgo(String raw) {
        String value = raw == null ? "" : raw.toUpperCase(Locale.ROOT)
                .replace("HMAC", "").replace("-", "");
        if ("SHA256".equals(value) || "SHA512".equals(value)) {
            return value;
        }
        return "SHA1";
    }


    private static void announceAegis(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastAegisAnnounce < 3000L) {
            return;
        }
        _lastAegisAnnounce = now;
        ExtractContext.announce(context);
        ExtractContext.answerOpenRound(context);
    }

    /**
     * Observes plaintext produced when andOTP unwraps or decrypts {@code secrets.dat}
     * inside {@link org.shadowice.flocke.andotp.Utilities.EncryptionHelper#decrypt}.
     */
    /**
     * Observes decrypted vault rows returned from {@code DatabaseHelper#loadDatabase}.
     */

    private static void handleAegisProbe(Context context) {
        if (_aegisUris.length() == 0) {
            ExtractContext.replyWaiting(context, "hook_aegis_locked");
            return;
        }
        try {
            ExtractContext.replyEntries(context, new org.json.JSONArray(_aegisUris.toString()));
        } catch (Throwable t) {
            ExtractContext.log("aegis reply failed: " + t);
            ExtractContext.replyError(context, "hook_aegis_wrap_failed");
        }
    }

    /**
     * Unwraps Steam's SecureStore blob ourselves instead of waiting to catch the app doing it.
     *
     * <p>The file is {@code shared_prefs/SecureStore.xml} holding {@code {ct, iv, tlen, scheme:
     * aes, keystoreAlias: key_v1, usesKeystoreSuffix: true}}, i.e. an AES/GCM value whose key is a
     * keystore entry bound to this app's uid. We are running inside that process, so we can borrow
     * the key — which matters because the app only decrypts the guard data when it needs a code,
     * and there is no reliable way to make it do that on demand.
     *
     * <p>The alias carries a suffix we do not know, so it is matched by prefix.
     */

    /** Aegis is already foreground: wake TOTPull if it has an open import round. */
    public static void announceAegisIfReady(Context context) {
        if (_aegisUris.length() > 0) {
            announceAegis(context);
        }
    }


}
