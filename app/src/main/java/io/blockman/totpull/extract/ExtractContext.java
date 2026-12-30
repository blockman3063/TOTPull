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



public final class ExtractContext {
    private ExtractContext() {}

    public interface Host {
        void log(String msg);
        Application application();
        String packageName();
        String label();
        long activeRoundId();
        void announce(Context context);
        void answerOpenRound(Context context);
        void replyEntries(Context context, org.json.JSONArray uris);
        void replyWaiting(Context context, String key);
        void replyError(Context context, String key);
        void replyFailure(Context context, String key);
        void reply(Context context, boolean ok, String otpauth, String puuid, String note, String error);
        String getLastSnapshotBody();
        void setLastSnapshotBody(String body);
    }

    private static Host host;

    public static void bind(Host h) { host = h; }

    public static Host host() { return host; }

    public static void log(String msg) { if (host != null) host.log(msg); }
    public static Application application() { return host == null ? null : host.application(); }
    public static String packageName() { return host == null ? "" : host.packageName(); }
    public static String label() { return host == null ? "" : host.label(); }
    public static long activeRoundId() { return host == null ? 0L : host.activeRoundId(); }
    public static void announce(Context c) { if (host != null) host.announce(c); }
    public static void answerOpenRound(Context c) { if (host != null) host.answerOpenRound(c); }
    public static void replyEntries(Context c, org.json.JSONArray u) { if (host != null) host.replyEntries(c, u); }
    public static void replyWaiting(Context c, String k) { if (host != null) host.replyWaiting(c, k); }
    public static void replyError(Context c, String k) { if (host != null) host.replyError(c, k); }
    public static void replyFailure(Context c, String k) { if (host != null) host.replyFailure(c, k); }
    public static void reply(Context c, boolean ok, String o, String p, String n, String e) {
        if (host != null) host.reply(c, ok, o, p, n, e);
    }
    public static String getLastSnapshotBody() { return lastSnapshotBody; }
    public static void setLastSnapshotBody(String b) { lastSnapshotBody = b; }

    public static void finishBulkProbe(Context context, org.json.JSONArray uris, String emptyKey) {
        if (uris.length() == 0) {
            replyFailure(context, emptyKey);
            return;
        }
        Application app = application();
        if (app != null) {
            String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                    + System.currentTimeMillis() + "}";
            if (writeSnapshot(app, body)) {
                setLastSnapshotBody(body);
            }
        }
        replyEntries(context, uris);
    }


        public static final String SNAPSHOT_NAME = ".totp_snapshot";
        private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        private static final String BASE64 =
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        private static volatile String lastSnapshotBody;
    

    public static byte[] decryptBlob(String aliasPrefix, String ivBase64, String ctBase64,
                                      int tagBits) {
        try {
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            Enumeration<String> aliases = ks.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                // The library names its entry "AES/GCM/NoPadding:key_v1:keystoreUnauthenticated",
                // so the configured alias sits in the middle rather than at the start.
                if (!alias.contains(aliasPrefix)) {
                    continue;
                }
                try {
                    javax.crypto.SecretKey key = (javax.crypto.SecretKey) ks.getKey(alias, null);
                    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.DECRYPT_MODE, key,
                            new javax.crypto.spec.GCMParameterSpec(tagBits,
                                    android.util.Base64.decode(ivBase64, android.util.Base64.DEFAULT)));
                    byte[] plain = cipher.doFinal(
                            android.util.Base64.decode(ctBase64, android.util.Base64.DEFAULT));
                    return plain;
                } catch (Throwable t) {
                    ExtractContext.log("alias " + alias + " failed: " + t);
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("keystore access failed: " + t);
        }
        return null;
    }

    /**
     * Registers a no-op observer on every accessor of the wrapper class. The only side effect is
     * remembering the instance; nothing is read, logged or stored until a probe arrives.
     */


    /** Atomic write into the source app's own files dir; returns whether it landed. */
    public static boolean writeSnapshot(Application app, String body) {
        try {
            File target = new File(app.getFilesDir(), SNAPSHOT_NAME);
            File temp = new File(app.getFilesDir(), SNAPSHOT_NAME + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(body.getBytes("UTF-8"));
                out.flush();
                out.getFD().sync();
            }
            if (!temp.renameTo(target)) {
                target.delete();
                temp.renameTo(target);
            }
            return true;
        } catch (Throwable t) {
            ExtractContext.log("snapshot write failed: " + t);
            return false;
        }
    }


    public static String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }


    public static void mergeProbeUris(org.json.JSONArray dest, org.json.JSONArray more) {
        if (dest == null || more == null) {
            return;
        }
        for (int i = 0; i < more.length(); i++) {
            String uri = more.optString(i, "");
            if (!uri.isEmpty() && !ExtractContext.hasUri(dest, uri)) {
                dest.put(uri);
            }
        }
    }


    public static byte[] readFileBytes(File file) {
        java.io.FileInputStream in = null;
        try {
            in = new java.io.FileInputStream(file);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = in.read(chunk)) > 0) {
                out.write(chunk, 0, read);
            }
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }


    public static boolean hasUri(org.json.JSONArray uris, String uri) {
        for (int i = 0; i < uris.length(); i++) {
            if (uri.equals(uris.optString(i))) {
                return true;
            }
        }
        return false;
    }


    public static byte[] base64Decode(String value) {
        int[] map = new int[256];
        java.util.Arrays.fill(map, -1);
        for (int i = 0; i < BASE64.length(); i++) {
            map[BASE64.charAt(i)] = i;
        }
        int len = value.length();
        byte[] out = new byte[len * 3 / 4 + 3];
        int acc = 0;
        int bits = 0;
        int pos = 0;
        for (int i = 0; i < len; i++) {
            char c = value.charAt(i);
            if (c == '=' || c > 255) {
                continue;
            }
            int v = map[c];
            if (v < 0) {
                if (c == '\n' || c == '\r' || c == ' ') {
                    continue;
                }
                return null;
            }
            acc = (acc << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[pos++] = (byte) ((acc >> bits) & 0xff);
            }
        }
        byte[] trimmed = new byte[pos];
        System.arraycopy(out, 0, trimmed, 0, pos);
        return trimmed;
    }


    public static String base32Encode(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int acc = 0;
        int bits = 0;
        for (byte b : data) {
            acc = (acc << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                sb.append(BASE32.charAt((acc >> bits) & 0x1f));
            }
        }
        if (bits > 0) {
            sb.append(BASE32.charAt((acc << (5 - bits)) & 0x1f));
        }
        return sb.toString();
    }

    /** Builds the otpauth URI so the vault app never has to know this app's TOTP parameters. */

    public static String normalizeSecret(String raw) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == ' ' || c == '-' || c == '=') {
                continue;
            }
            sb.append(Character.toUpperCase(c));
        }
        return sb.toString();
    }

    /**
     * Percent-encodes for an otpauth URI. {@link URLEncoder} is form encoding: it turns spaces
     * into '+', which a URI decoder leaves alone, so the label would literally read "Riot+Games".
     */

    /**
     * Percent-encodes for an otpauth URI. {@link URLEncoder} is form encoding: it turns spaces
     * into '+', which a URI decoder leaves alone, so the label would literally read "Riot+Games".
     */
    public static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }


    public static String stringify(Object value) {
        return value == null ? null : String.valueOf(value);
    }


    public static String firstCursor(Cursor rows, String... names) {
        for (String name : names) {
            String value = ExtractContext.cursorString(rows, name);
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return "";
    }


    public static String cursorString(Cursor rows, String column) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return "";
        }
        return rows.getString(idx);
    }


    public static int cursorInt(Cursor rows, String column, int fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getInt(idx);
    }


    public static long cursorLong(Cursor rows, String column, long fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getLong(idx);
    }


    public static org.json.JSONArray urisFromCompleteSnapshotFile(Context context) {
        org.json.JSONArray out = new org.json.JSONArray();
        if (context == null) {
            return out;
        }
        try {
            File snap = new File(context.getFilesDir(), SNAPSHOT_NAME);
            if (!snap.isFile()) {
                return out;
            }
            byte[] raw = java.nio.file.Files.readAllBytes(snap.toPath());
            org.json.JSONObject body = new org.json.JSONObject(new String(raw, "UTF-8"));
            if (!body.optBoolean("complete", false)) {
                return out;
            }
            org.json.JSONArray entries = body.optJSONArray("entries");
            if (entries == null) {
                return out;
            }
            for (int i = 0; i < entries.length(); i++) {
                String uri = entries.optString(i, "");
                if (!uri.isEmpty()) {
                    out.put(uri);
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("bitwarden snapshot read failed: " + t);
        }
        return out;
    }


    /** Replays URIs from a prior {@link #writeSnapshot} in this app process (survives cold start). */
    public static org.json.JSONArray urisFromSnapshotFile(Context context) {
        org.json.JSONArray out = new org.json.JSONArray();
        if (context == null) {
            return out;
        }
        try {
            File snap = new File(context.getFilesDir(), SNAPSHOT_NAME);
            if (!snap.isFile()) {
                return out;
            }
            byte[] raw = java.nio.file.Files.readAllBytes(snap.toPath());
            org.json.JSONObject body = new org.json.JSONObject(new String(raw, "UTF-8"));
            org.json.JSONArray entries = body.optJSONArray("entries");
            if (entries == null) {
                return out;
            }
            for (int i = 0; i < entries.length(); i++) {
                String uri = entries.optString(i, "");
                if (!uri.isEmpty()) {
                    out.put(uri);
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("freeotp snapshot read failed: " + t);
        }
        return out;
    }


}
