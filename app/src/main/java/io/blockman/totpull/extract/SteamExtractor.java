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

public final class SteamExtractor implements TargetExtractor {

    public static final SteamExtractor INSTANCE = new SteamExtractor();

    private SteamExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleSteamProbe(context);
    }


        public static final String PACKAGE = "com.valvesoftware.android.steam.community";
        private static volatile String _steamSecret;
        private static volatile String _steamAccount;
        private static volatile String _steamId;
    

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
    private static boolean readSteamStore(Context context) {
        try {
            SharedPreferences prefs =
                    context.getSharedPreferences("SecureStore", Context.MODE_PRIVATE);
            Map<String, ?> all = prefs.getAll();
            for (Map.Entry<String, ?> entry : all.entrySet()) {
                if (!entry.getKey().contains("SteamGuard")) {
                    continue;
                }
                org.json.JSONObject blob = new org.json.JSONObject(String.valueOf(entry.getValue()));
                String ct = blob.optString("ct", "");
                String iv = blob.optString("iv", "");
                if (ct.isEmpty() || iv.isEmpty()) {
                    continue;
                }
                byte[] plain = ExtractContext.decryptBlob(blob.optString("keystoreAlias", "key_v1"), iv, ct,
                        blob.optInt("tlen", 128));
                if (plain == null) {
                    ExtractContext.log("guard blob could not be decrypted");
                    continue;
                }
                org.json.JSONObject payload =
                        new org.json.JSONObject(new String(plain, "UTF-8"));
                org.json.JSONObject guard = findGuardNode(payload, 0);
                if (guard == null) {
                    ExtractContext.log("no shared_secret under " + payload.names());
                    continue;
                }
                String secret = guard.optString("shared_secret", "");
                if (secret.isEmpty()) {
                    continue;
                }
                _steamSecret = secret;
                _steamAccount = guard.optString("account_name", "");
                _steamId = guard.optString("steamid", "");
                if (_steamAccount.isEmpty() && _steamId.isEmpty()) {
                    _steamAccount = payload.optString("account_name", "");
                    _steamId = payload.optString("steamid", "");
                }
                ExtractContext.log("read the Steam guard secret from the store");
                writeSteamSnapshot();
                return true;
            }
        } catch (Throwable t) {
            ExtractContext.log("steam store read failed: " + t);
        }
        return false;
    }

    /**
     * Finds the object that actually holds {@code shared_secret}.
     *
     * <p>The store keeps one record per signed-in account, wrapped as {@code {"accounts": ...}},
     * and the exact nesting is not part of any contract we control — so walk it instead of
     * assuming a shape.
     */

    /**
     * Finds the object that actually holds {@code shared_secret}.
     *
     * <p>The store keeps one record per signed-in account, wrapped as {@code {"accounts": ...}},
     * and the exact nesting is not part of any contract we control — so walk it instead of
     * assuming a shape.
     */
    private static org.json.JSONObject findGuardNode(org.json.JSONObject object, int depth) {
        if (object == null || depth > 4) {
            return null;
        }
        if (object.optString("shared_secret", "").length() > 0) {
            return object;
        }
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            Object child = object.opt(keys.next());
            if (child instanceof org.json.JSONObject) {
                org.json.JSONObject hit = findGuardNode((org.json.JSONObject) child, depth + 1);
                if (hit != null) {
                    return hit;
                }
            } else if (child instanceof org.json.JSONArray) {
                org.json.JSONArray array = (org.json.JSONArray) child;
                for (int i = 0; i < array.length(); i++) {
                    Object item = array.opt(i);
                    if (item instanceof org.json.JSONObject) {
                        org.json.JSONObject hit =
                                findGuardNode((org.json.JSONObject) item, depth + 1);
                        if (hit != null) {
                            return hit;
                        }
                    }
                }
            }
        }
        return null;
    }


    private static void handleSteamProbe(Context context) {
        if (_steamSecret == null) {
            readSteamStore(context);
        }
        String secret = _steamSecret;
        if (secret == null) {
            ExtractContext.replyError(context, "hook_steam_no_secret");
            return;
        }
        String account = _steamAccount == null ? "" : _steamAccount;
        ExtractContext.reply(context, true, buildSteamUri(secret, account), _steamId, null, null);
    }

    /**
     * Builds the URI the vault already understands for this type.
     *
     * <p>Steam's shared secret is base64 while otpauth secrets are base32, and the code itself is
     * five characters from a custom alphabet rather than six digits — the vault keys all of that
     * off the {@code steam/} prefix, which is why this looks nothing like the Riot one.
     */

    /**
     * Builds the URI the vault already understands for this type.
     *
     * <p>Steam's shared secret is base64 while otpauth secrets are base32, and the code itself is
     * five characters from a custom alphabet rather than six digits — the vault keys all of that
     * off the {@code steam/} prefix, which is why this looks nothing like the Riot one.
     */
    private static String buildSteamUri(String base64Secret, String account) {
        byte[] raw = ExtractContext.base64Decode(base64Secret);
        if (raw == null || raw.length == 0) {
            return null;
        }
        String who = account == null || account.isEmpty() ? "Steam" : account;
        return "otpauth://steam/" + ExtractContext.encode("Steam:" + who)
                + "?secret=" + ExtractContext.base32Encode(raw)
                + "&algorithm=SHA1&digits=5&period=30";
    }

    /** Leaves a Steam snapshot where root can read it, mirroring the Riot path. */

    /** Leaves a Steam snapshot where root can read it, mirroring the Riot path. */
    public static void writeSteamSnapshot() {
        Application app = ExtractContext.application();
        String uri = buildSteamUri(_steamSecret, _steamAccount);
        if (app == null || uri == null) {
            return;
        }
        String body = "{\"v\":1"
                + ",\"otpauth\":" + ExtractContext.quote(uri)
                + ",\"puuid\":" + ExtractContext.quote(_steamId)
                + ",\"ts\":" + System.currentTimeMillis()
                + "}";
        if (body.equals(ExtractContext.getLastSnapshotBody())) {
            return;
        }
        if (ExtractContext.writeSnapshot(app, body)) {
            ExtractContext.setLastSnapshotBody(body);
        }
    }


}
