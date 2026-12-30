package io.blockman.totpull;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.UnsupportedEncodingException;
import java.lang.ref.WeakReference;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;

import io.blockman.totpull.format.AndOtpStore;
import io.blockman.totpull.format.AuthyStore;
import io.blockman.totpull.format.BitwardenAuthStore;
import io.blockman.totpull.format.BitwardenVaultParser;
import io.blockman.totpull.format.FreeOtpStore;
import io.blockman.totpull.format.OtpAuth;
import io.blockman.totpull.format.TwoFasSqlCipher;
import io.blockman.totpull.format.StratumStore;
import io.blockman.totpull.format.TwoFasStore;
import io.blockman.totpull.shell.ModuleHotReloadHost;


/**
 * Runs inside Riot Mobile and answers on-demand extraction requests from the vault app.
 *
 * <p><b>Deliberately passive.</b> The hook does not push anything, does not poll and does not
 * write to disk. It only remembers a weak reference to every {@link SharedPreferences} instance
 * the app touches, so that when a probe arrives we already have a handle to the
 * androidx.security-encrypted store. All work happens inside the one request.
 *
 * <p>Why a hook at all: Riot keeps its TOTP seed in
 * {@code shared_prefs/totp_seed_store.xml} wrapped by androidx.security (Tink + AndroidKeyStore).
 * The master key lives in the keystore and is bound to the app uid, so root can read the
 * ciphertext but never decrypt it. Only code running inside the app process can.
 *
 * <p>Transport: a package-targeted broadcast in each direction. Riot's process may be in the
 * background, where starting an activity is blocked, but sending a broadcast is always allowed.
 */
public final class HookCore {
    private static final String TAG = "RiotTotpDump";
    private static final String TARGET = "com.riotgames.mobile.leagueconnect";
    /** Steam's own app. Its guard secret sits in a SecureStore blob too. */
    private static final String STEAM = "com.valvesoftware.android.steam.community";
    /** Google Authenticator; keeps an encrypted OTP database per signed-in account. */
    private static final String GA = "com.google.android.apps.authenticator2";
    /** Aegis; its vault stays encrypted on disk, but entries are plaintext once unlocked. */
    private static final String AEGIS = "com.beemdevelopment.aegis";
    /** Microsoft Authenticator; OATH seeds are plain Base64 in its own SQLite database. */
    private static final String AZURE = "com.azure.authenticator";
    private static final String FREEOTP = FreeOtpStore.PACKAGE_FREEOTP;
    private static final String FREEOTP_PLUS = FreeOtpStore.PACKAGE_FREEOTP_PLUS;
    private static final String TWOFAS = TwoFasStore.PACKAGE;
    private static final String AUTHY = AuthyStore.PACKAGE;
    private static final String ANDOTP = AndOtpStore.PACKAGE;
    private static final String STRATUM = StratumStore.PACKAGE;
    private static final String BITWARDEN_AUTH = BitwardenAuthStore.PACKAGE;
    private static final String BITWARDEN = BitwardenVaultParser.PACKAGE;
    private static final String SELF_PACKAGE = "io.blockman.totpull";

    /** Sent by the vault app when the user taps "import from app". */
    private static final String ACTION_PROBE = "io.blockman.totpull.action.PROBE";
    /** Sent back with the result. */
    private static final String ACTION_RESULT = "io.blockman.totpull.action.RESULT";
    /** Sent unprompted once this process can answer, so the vault need not keep asking. */
    private static final String ACTION_READY = "io.blockman.totpull.action.READY";
    /** Sent by TOTPull once it is back in the foreground and has consumed or cancelled the round. */
    private static final String ACTION_ROUND_DONE = "io.blockman.totpull.action.ROUND_DONE";
    static final String EXTRA_ROUND_ID = "round_id";
    static final String EXTRA_ROUND_TOKEN = "round_token";
    static final String EXTRA_LOCALE = "app_locale";
    private static final String ACTION_HOT_RELOAD = HotReloadManager.ACTION_HOT_RELOAD;

    /** Riot's own TOTP parameters, confirmed by reverse-matching its on-screen code. */
    private static final String ALGORITHM = "SHA256";
    private static final int DIGITS = 6;
    private static final int PERIOD = 30;

    private static final String KEY_SECRET = "totp_seed_key";
    private static final String KEY_PUUID = "totp_seed_puuid";
    private static final String KEY_CREATED = "totp_seed_created_at";

    /**
     * R8 name of the androidx.security wrapper in the analysed build. Only used when runtime
     * enumeration is blocked by hidden-API policy.
     */
    private static final String FALLBACK_WRAPPER = "y43";

    /** Weak, so remembering instances never keeps a preferences file alive. */
    private static final List<WeakReference<SharedPreferences>> INSTANCES = new ArrayList<>();
    private static final int MAX_INSTANCES = 16;

    /** Guards against re-entering the hooked accessors while we read the store ourselves. */
    private static final ThreadLocal<Boolean> BUSY = new ThreadLocal<>();
    /** Avoids rawQuery hooks firing while our own SQLCipher reads run. */
    private static final ThreadLocal<Boolean> TWO_FAS_BUSY = new ThreadLocal<>();

    /** Name of the file the vault app reads through root. Lives in the source app's files dir. */
    private static final String SNAPSHOT_NAME = ".totp_snapshot";

    /** Alphabet for the secret formats we have to convert between; Steam hands us base64. */
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final String BASE64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    private static volatile String _lastSnapshotBody;
    private static volatile Application _application;

    private static boolean _receiverInstalled;
    private static BroadcastReceiver _probeReceiver;
    private static Application.ActivityLifecycleCallbacks _activityCallbacks;
    private static volatile long _lastProbeReceivedAt;
    /** Token from remote prefs or the latest {@code ACTION_PROBE} extra. */
    private static volatile String _roundToken = "";
    private static volatile long _broughtBackRound;
    private static final long _processStartedAt = System.currentTimeMillis();
    private static volatile boolean _twoFasDbEncrypted;

    /** The vault's open round as published through the framework; null when unsupported. */
    private static volatile SharedPreferences _roundPrefs;
    /** Round we already answered unasked, so the startup retries answer it only once. */
    private static long _answeredRound;
    /** Round finished by success, overlay dismiss, or {@code ACTION_ROUND_DONE}. */
    private static long _lastFinishedRound;
    /** Last {@code ACTION_ROUND_DONE} timestamp; bring-back stays authorized until this arrives. */
    private static long _lastDoneRound;
    /** Set while answering unasked: "nothing yet" is then not worth reporting. */
    private static boolean _unasked;

    private static final long HEARTBEAT_MS = 12_000L;
    private static final long WAITING_BROADCAST_GAP_MS = 2_500L;
    private static final Runnable HEARTBEAT_TASK = HookCore::tickStatusHeartbeat;
    private static volatile boolean _heartbeatRunning;
    private static long _lastWaitingBroadcastAt;
    private static String _lastWaitingDetail;
    private static String _lastSuccessEntries;
    private static String _lastSuccessOtpauth;
    private static String _lastSuccessNote;
    private static String _lastSuccessPuuid;
    private static long _lastSuccessRoundId;

    /** Package and human label of the app we are injected into; one value per process. */
    private static volatile String _package = TARGET;
    private static volatile String _label = "Riot Mobile";

    /** What we picked out of Steam's decrypted SecureStore blob, if anything. */
    private static volatile String _steamSecret;
    private static volatile String _steamAccount;
    private static volatile String _steamId;

    /** otpauth URIs captured from Aegis's unlocked in-memory vault. */
    private static volatile org.json.JSONArray _aegisUris = new org.json.JSONArray();
    private static long _lastAegisAnnounce;
    private static boolean _aegisCipherHookSeen;

    /** otpauth URIs captured when andOTP decrypts {@code files/secrets.dat}. */
    private static volatile org.json.JSONArray _andOtpUris = new org.json.JSONArray();
    private static long _lastAndOtpAnnounce;

    /** otpauth URIs captured when FreeOTP 2.x imports or decrypts HMAC keys in-process. */
    private static volatile org.json.JSONArray _freeOtpUris = new org.json.JSONArray();
    private static long _lastFreeOtpAnnounce;
    /** PBKDF2-derived AES backup master ({@code MasterKey#decrypt}); not the Keystore handle. */
    private static volatile byte[] _freeOtpBackupMasterAes;

    /** otpauth URIs captured from decrypted Bitwarden {@code CipherListView} / {@code CipherView}. */
    private static final Object BITWARDEN_LOCK = new Object();
    private static final java.util.LinkedHashMap<String, String> _bitwardenEntriesByKey =
            new java.util.LinkedHashMap<>();
    private static volatile org.json.JSONArray _bitwardenUris = new org.json.JSONArray();
    private static volatile boolean _bitwardenDirty;
    private static volatile boolean _bitwardenBatchSeen;
    private static long _lastBitwardenAnnounce;
    private static final long BITWARDEN_DEBOUNCE_MS = 450L;
    private static volatile Handler _bitwardenHandler;
    private static final Runnable BITWARDEN_FLUSH_TASK = HookCore::flushBitwardenCaptured;

    /** SQLCipher passphrase and URIs observed inside 2FAS Auth 6.1. */
    private static volatile org.json.JSONArray _twoFasUris = new org.json.JSONArray();
    private static long _lastTwoFasAnnounce;
    private static volatile String _twoFasPassphrase;
    private static volatile byte[] _twoFasPassphraseBytes;
    private static volatile WeakReference<Object> _twoFasSqlCipherDb;

    /**
     * Reads Aegis's decrypted in-memory vault instead of its encrypted file.
     *
     * <p>Aegis decrypts the vault only after the user unlocks it. Hooking the decrypted entry
     * collection avoids both the backup password and the AndroidKeyStore-bound biometrics: we
     * never touch the file, we only observe what the app has already made visible to itself.
     */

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
                if (uri != null && !hasUri(uris, uri)) {
                    uris.put(uri);
                }
            }
            String next = uris.toString();
            if (next.equals(_aegisUris.toString()) || uris.length() == 0) {
                return;
            }
            _aegisUris = uris;
            Application app = _application;
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (writeSnapshot(app, body)) {
                    _lastSnapshotBody = body;
                }
                announceAegis(app);
            }
            log("captured " + uris.length() + " Aegis accounts");
        } catch (Throwable t) {
            log("aegis vault parse failed: " + t);
        }
    }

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
        String secret = normalizeSecret(info.optString("secret", ""));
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
                .append(encode(label))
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
            uri.append("&issuer=").append(encode(issuer));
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
        announce(context);
        answerOpenRound(context);
    }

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
            log("andOTP loadDatabase capture failed: " + t);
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
            Application app = _application;
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (writeSnapshot(app, body)) {
                    _lastSnapshotBody = body;
                }
                announceAndOtp(app);
            }
            log("captured " + uris.length() + " andOTP accounts");
        } catch (Throwable t) {
            log("andOTP vault parse failed: " + t);
        }
    }

    private static void announceAndOtp(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastAndOtpAnnounce < 3000L) {
            return;
        }
        _lastAndOtpAnnounce = now;
        announce(context);
        answerOpenRound(context);
    }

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
            log("captured FreeOTP backup AES master len=" + raw.length);
        } catch (Throwable t) {
            log("freeotp backup master capture failed: " + t);
        }
    }

    public static javax.crypto.SecretKey freeOtpBackupMasterAesKey() {
        byte[] raw = _freeOtpBackupMasterAes;
        if (raw == null || raw.length == 0) {
            return null;
        }
        return new javax.crypto.spec.SecretKeySpec(raw, "AES");
    }

    private static String findFreeOtpTokenJsonForCapturedSecret() {
        Application app = _application;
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
                    tokenJson, secret, _package, _label);
            if (entry == null) {
                return;
            }
            String uri = OtpAuth.fromEntry(entry);
            if (uri == null) {
                return;
            }
            org.json.JSONArray uris = new org.json.JSONArray(_freeOtpUris.toString());
            if (hasUri(uris, uri)) {
                return;
            }
            uris.put(uri);
            _freeOtpUris = uris;
            Application app = _application;
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (writeSnapshot(app, body)) {
                    _lastSnapshotBody = body;
                }
                announceFreeOtp(app);
            }
            log("captured FreeOTP account " + entry.issuer + "/" + entry.name);
        } catch (Throwable t) {
            log("freeotp capture failed: " + t);
        }
    }

    private static void announceFreeOtp(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastFreeOtpAnnounce < 3000L) {
            return;
        }
        _lastFreeOtpAnnounce = now;
        announce(context);
        answerOpenRound(context);
    }

    public static void announceFreeOtpIfReady(Context context) {
        if (_freeOtpUris.length() == 0) {
            return;
        }
        announceFreeOtp(context);
    }

    private static void handleAegisProbe(Context context) {
        if (_aegisUris.length() == 0) {
            replyWaiting(context, "hook_aegis_locked");
            return;
        }
        try {
            replyEntries(context, new org.json.JSONArray(_aegisUris.toString()));
        } catch (Throwable t) {
            log("aegis reply failed: " + t);
            replyError(context, "hook_aegis_wrap_failed");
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
                byte[] plain = decryptBlob(blob.optString("keystoreAlias", "key_v1"), iv, ct,
                        blob.optInt("tlen", 128));
                if (plain == null) {
                    log("guard blob could not be decrypted");
                    continue;
                }
                org.json.JSONObject payload =
                        new org.json.JSONObject(new String(plain, "UTF-8"));
                org.json.JSONObject guard = findGuardNode(payload, 0);
                if (guard == null) {
                    log("no shared_secret under " + payload.names());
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
                log("read the Steam guard secret from the store");
                writeSteamSnapshot();
                return true;
            }
        } catch (Throwable t) {
            log("steam store read failed: " + t);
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

    private static byte[] decryptBlob(String aliasPrefix, String ivBase64, String ctBase64,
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
                    log("alias " + alias + " failed: " + t);
                }
            }
        } catch (Throwable t) {
            log("keystore access failed: " + t);
        }
        return null;
    }

    /**
     * Registers a no-op observer on every accessor of the wrapper class. The only side effect is
     * remembering the instance; nothing is read, logged or stored until a probe arrives.
     */

    public static void remember(SharedPreferences prefs) {
        boolean isNew = false;
        synchronized (INSTANCES) {
            boolean known = false;
            for (WeakReference<SharedPreferences> ref : INSTANCES) {
                if (ref.get() == prefs) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                if (INSTANCES.size() >= MAX_INSTANCES) {
                    INSTANCES.remove(0);
                }
                INSTANCES.add(new WeakReference<>(prefs));
                isNew = true;
            }
        }
        if (isNew) {
            // A new store showed up. Only worth a look when we have not snapshotted yet, so a
            // settled app costs nothing beyond the reference we just kept.
            maybeSnapshot(prefs);
        }
    }

    /**
     * Leaves a snapshot of the seed in the source app's own private directory so the vault app can
     * read it through root without waking us up.
     *
     * <p>Written only when the value actually changes, so a running app does not keep touching the
     * disk. Nothing leaves the device and nothing is written anywhere the app could not already
     * write.
     */
    private static void maybeSnapshot(SharedPreferences prefs) {
        if (Boolean.TRUE.equals(BUSY.get())) {
            return;
        }
        Application app = _application;
        if (app == null) {
            return;
        }
        BUSY.set(Boolean.TRUE);
        try {
            Map<String, ?> all;
            try {
                all = prefs.getAll();
            } catch (Throwable t) {
                return;
            }
            Object raw = all.get(KEY_SECRET);
            if (raw == null) {
                return;
            }
            String secret = normalizeSecret(String.valueOf(raw));
            if (secret.isEmpty()) {
                return;
            }
            String body = "{\"v\":1"
                    + ",\"otpauth\":" + quote(buildOtpauth(secret))
                    + ",\"puuid\":" + quote(stringify(all.get(KEY_PUUID)))
                    + ",\"created_at\":" + quote(stringify(all.get(KEY_CREATED)))
                    + ",\"ts\":" + System.currentTimeMillis()
                    + "}";
            if (body.equals(_lastSnapshotBody)) {
                return;
            }
            if (writeSnapshot(app, body)) {
                _lastSnapshotBody = body;
            }
            if (activeRoundId() != 0L) {
                announce(app);
                answerOpenRound(app);
            }
        } catch (Throwable t) {
            log("snapshot failed: " + t);
        } finally {
            BUSY.set(null);
        }
    }

    /** Atomic write into the source app's own files dir; returns whether it landed. */
    private static boolean writeSnapshot(Application app, String body) {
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
            log("snapshot write failed: " + t);
            return false;
        }
    }

    private static String quote(String value) {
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

    public static void setRoundPrefs(SharedPreferences prefs) {
        _roundPrefs = prefs;
        refreshLocaleFromPrefs();
    }

    static void refreshLocaleFromPrefs() {
        if (_roundPrefs != null) {
            ModuleStrings.setLocaleOverride(ProbeRound.localeTag(_roundPrefs));
        }
    }

    private static void refreshLocale(Intent intent) {
        if (intent != null && intent.hasExtra(EXTRA_LOCALE)) {
            ModuleStrings.setLocaleOverride(intent.getStringExtra(EXTRA_LOCALE));
            return;
        }
        refreshLocaleFromPrefs();
    }

    /** Tears down the manifest receiver before the shell loads a new DEX generation. */
    public static void teardown(Context context) {
        TargetStatusOverlay.teardown();
        if (context == null) {
            _receiverInstalled = false;
            _probeReceiver = null;
            _activityCallbacks = null;
            return;
        }
        Context app = context.getApplicationContext();
        if (_probeReceiver != null) {
            try {
                app.unregisterReceiver(_probeReceiver);
            } catch (Throwable t) {
                log("unregisterReceiver failed: " + t);
            }
        }
        if (_activityCallbacks != null && app instanceof Application) {
            try {
                ((Application) app).unregisterActivityLifecycleCallbacks(_activityCallbacks);
            } catch (Throwable t) {
                log("unregisterActivityLifecycleCallbacks failed: " + t);
            }
        }
        _receiverInstalled = false;
        _probeReceiver = null;
        _activityCallbacks = null;
    }

    /** Called once by the modern module entry after Application.onCreate(). */
    public static void onApplication(Context app, String packageName, String label) {
        if (app == null || _receiverInstalled) {
            return;
        }
        _application = (Application) app;
        _package = packageName;
        _label = label;
        _receiverInstalled = true;
        refreshLocaleFromPrefs();
        try {
            _activityCallbacks = new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                }

                @Override
                public void onActivityStarted(Activity activity) {
                    TargetStatusOverlay.onActivityStarted(activity);
                }

                @Override
                public void onActivityResumed(Activity activity) {
                    TargetStatusOverlay.onActivityResumed(activity);
                    onTargetActivityResumed(activity);
                }

                @Override
                public void onActivityPaused(Activity activity) {
                    TargetStatusOverlay.onActivityPaused(activity);
                }

                @Override
                public void onActivityStopped(Activity activity) {
                    TargetStatusOverlay.onActivityStopped(activity);
                }

                @Override
                public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
                }

                @Override
                public void onActivityDestroyed(Activity activity) {
                    TargetStatusOverlay.onActivityDestroyed(activity);
                }
            };
            _application.registerActivityLifecycleCallbacks(_activityCallbacks);

            _probeReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null) {
                        return;
                    }
                    String action = intent.getAction();
                    if (ACTION_PROBE.equals(action)) {
                        long extraRound = intent.getLongExtra(EXTRA_ROUND_ID, 0L);
                        ImportRoundGate.Decision decision = ImportRoundGate.resolveProbe(
                                extraRound,
                                ProbeRound.openSince(_roundPrefs, _package),
                                _roundPrefs != null,
                                _lastProbeReceivedAt,
                                System.currentTimeMillis(),
                                _answeredRound,
                                _lastFinishedRound);
                        if (decision.ignore || decision.roundId == 0L) {
                            log("ignored stale probe round=" + extraRound
                                    + " answered=" + _answeredRound
                                    + " finished=" + _lastFinishedRound);
                            return;
                        }
                        long roundId = decision.roundId;
                        if (decision.invented || extraRound != 0L || _lastProbeReceivedAt == 0L) {
                            _lastProbeReceivedAt = roundId;
                        }
                        refreshLocale(intent);
                        rememberRoundToken(intent);
                        TargetStatusOverlay.showReading(context, _label, roundId);
                        handleProbe(context);
                    } else if (ACTION_ROUND_DONE.equals(action)) {
                        long extraRound = intent.getLongExtra(EXTRA_ROUND_ID, 0L);
                        long active = activeRoundId();
                        long roundId = extraRound;
                        if (roundId == 0L) {
                            roundId = _answeredRound != 0L ? _answeredRound : active;
                        }
                        markRoundDone(roundId, extraRound, active);
                        stopStatusHeartbeat();
                        long overlayRound = Math.max(roundId, Math.max(_answeredRound, active));
                        TargetStatusOverlay.finishRound(overlayRound);
                        TargetStatusOverlay.hide();
                        log("round done " + overlayRound);
                    } else if (ACTION_HOT_RELOAD.equals(action)) {
                        if (!ModuleHotReloadHost.dispatchHotReload(context)) {
                            handleHotReload(context);
                        }
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(ACTION_PROBE);
            filter.addAction(ACTION_ROUND_DONE);
            filter.addAction(ACTION_HOT_RELOAD);
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(_probeReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(_probeReceiver, filter);
            }
            log("probe receiver ready");
            announceWithRetries(app);
            if (STEAM.equals(packageName) && _steamSecret != null) {
                writeSteamSnapshot();
            }
        } catch (Throwable t) {
            _receiverInstalled = false;
            log("registerReceiver failed: " + t);
        }
    }

    /**
     * Universal resume hook for every supported target app. Covers apps that were already running
     * in the background (so {@code Application.onCreate} does not re-run and OEM freezers may
     * delay or drop {@code ACTION_PROBE}), and surfaces the status overlay immediately.
     */
    private static void onTargetActivityResumed(final Activity activity) {
        final long roundId = activeRoundId();
        if (roundId == 0L || ImportRoundGate.isFinished(roundId, _answeredRound, _lastFinishedRound)) {
            return;
        }
        refreshLocaleFromPrefs();
        TargetStatusOverlay.showReading(activity, _label, roundId);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            long current = activeRoundId();
            if (current == 0L
                    || ImportRoundGate.isFinished(current, _answeredRound, _lastFinishedRound)) {
                return;
            }
            refreshLocaleFromPrefs();
            announce(activity);
            answerOpenRound(activity);
        }, 180L);
    }

    /** Aegis is already foreground: wake TOTPull if it has an open import round. */
    public static void announceAegisIfReady(Context context) {
        if (_aegisUris.length() > 0) {
            announceAegis(context);
        }
    }

    public static void announceAndOtpIfReady(Context context) {
        if (_andOtpUris.length() > 0) {
            announceAndOtp(context);
        }
    }

    public static void setTwoFasPassphrase(String passphrase) {
        if (passphrase == null || passphrase.isEmpty()) {
            return;
        }
        _twoFasPassphrase = passphrase;
        log("captured 2FAS database passphrase (" + passphrase.length() + " chars)");
    }

    public static void setTwoFasPassphraseBytes(byte[] passphrase) {
        if (passphrase == null || passphrase.length == 0) {
            return;
        }
        _twoFasPassphraseBytes = passphrase;
        log("captured 2FAS SupportOpenHelperFactory key (" + passphrase.length + " bytes)");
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
            Application app = _application;
            if (app != null) {
                String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                        + System.currentTimeMillis() + "}";
                if (writeSnapshot(app, body)) {
                    _lastSnapshotBody = body;
                }
                announceTwoFas(app);
            }
            log("captured " + uris.length() + " 2FAS accounts from SQLCipher");
        } catch (Throwable t) {
            log("2FAS SQLCipher parse failed: " + t);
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
        announce(context);
        answerOpenRound(context);
    }

    /**
     * Drops stale snapshot and announce throttles, re-reads live handles where possible, and
     * re-announces readiness to TOTPull.
     */
    public static void handleHotReload(Context context) {
        if (context == null) {
            return;
        }
        log("hot reload requested");
        refreshLocaleFromPrefs();
        _lastSnapshotBody = null;
        _answeredRound = 0L;
        _lastFinishedRound = 0L;
        _lastDoneRound = 0L;
        _broughtBackRound = 0L;
        _lastBringBack = 0L;
        _lastProbeReceivedAt = 0L;
        _lastAegisAnnounce = 0L;
        _lastAndOtpAnnounce = 0L;
        _lastFreeOtpAnnounce = 0L;
        _lastTwoFasAnnounce = 0L;
        _lastBitwardenAnnounce = 0L;
        Application app = _application;
        if (app == null && context.getApplicationContext() instanceof Application) {
            app = (Application) context.getApplicationContext();
        }
        if (app != null) {
            Object twoFasDb = _twoFasSqlCipherDb == null ? null : _twoFasSqlCipherDb.get();
            if (twoFasDb != null) {
                captureTwoFasFromSqlCipherDb(twoFasDb);
            }
            announceAegisIfReady(app);
            announceAndOtpIfReady(app);
            announceFreeOtpIfReady(app);
            announceTwoFasIfReady(app);
            announceBitwardenIfReady(app);
            if (STEAM.equals(_package) && _steamSecret != null) {
                writeSteamSnapshot();
            }
            announce(app);
            answerOpenRound(app);
        }
    }

    // ------------------------------------------------------------------ probe plumbing

    /**
     * Tells the vault app that we are up and able to answer.
     *
     * <p>Needed because the vault cannot ask on its own: once it hands us the foreground, OEM
     * power management freezes its process within seconds, and every retry it scheduled dies with
     * the freeze. The vault receives this on a manifest-declared receiver, which wakes it, and
     * decides there whether an import is actually in progress — so simply opening this app
     * normally never drags the user anywhere.
     */
    private static void announce(Context context) {
        try {
            Intent ready = new Intent(ACTION_READY);
            ready.setPackage(SELF_PACKAGE);
            ready.putExtra("source_package", _package);
            ready.putExtra("source_label", _label);
            attachRoundAuth(ready, activeRoundId());
            context.sendBroadcast(ready);
            log("announced readiness");
        } catch (Throwable t) {
            log("announce failed: " + t);
        }
    }

    /**
     * Announces now and a few more times while the app is still starting.
     *
     * <p>The first announcement lands before the app has opened its encrypted store, so the vault
     * gets a "nothing yet" answer. Each later announcement makes it ask again, and the moment the
     * store is captured the answer carries the seed. Announcements after a successful round are
     * ignored on the other side, so the extras cost nothing.
     */
    private static void announceWithRetries(final Context context) {
        refreshLocaleFromPrefs();
        announce(context);
        long initialRound = activeRoundId();
        if (initialRound != 0L
                && !ImportRoundGate.isFinished(initialRound, _answeredRound, _lastFinishedRound)) {
            TargetStatusOverlay.showReading(context, _label, initialRound);
        }
        Handler handler = new Handler(Looper.getMainLooper());
        int[] delays = {300, 1000, 2500, 4500, 7000};
        for (final int delay : delays) {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    refreshLocaleFromPrefs();
                    announce(context);
                    answerOpenRound(context);
                }
            }, delay);
        }
    }

    /**
     * Answers the vault's open round without waiting to be asked. The vault is usually frozen by
     * the time we are up, so the READY it should react to stays queued until the user returns.
     */
    private static void answerOpenRound(Context context) {
        long since = activeRoundId();
        if (since == 0L || ImportRoundGate.isFinished(since, _answeredRound, _lastFinishedRound)) {
            return;
        }
        refreshLocaleFromPrefs();
        log("open round found, answering unasked");
        _unasked = true;
        try {
            handleProbe(context);
        } finally {
            _unasked = false;
        }
    }

    /** Answers exactly one request, then goes quiet again. */
    public static void handleProbe(Context context) {
        if (STEAM.equals(_package)) {
            handleSteamProbe(context);
            return;
        }
        if (GA.equals(_package)) {
            handleGaProbe(context);
            return;
        }
        if (AEGIS.equals(_package)) {
            handleAegisProbe(context);
            return;
        }
        if (AZURE.equals(_package)) {
            handleAzureProbe(context);
            return;
        }
        if (FREEOTP.equals(_package) || FREEOTP_PLUS.equals(_package)) {
            handleFreeOtpProbe(context);
            return;
        }
        if (TWOFAS.equals(_package)) {
            handleTwoFasProbe(context);
            return;
        }
        if (AUTHY.equals(_package)) {
            handleAuthyProbe(context);
            return;
        }
        if (STRATUM.equals(_package)) {
            handleStratumProbe(context);
            return;
        }
        if (BITWARDEN_AUTH.equals(_package)) {
            handleBitwardenAuthProbe(context);
            return;
        }
        if (BITWARDEN.equals(_package)) {
            handleBitwardenVaultProbe(context);
            return;
        }
        if (ANDOTP.equals(_package)) {
            handleAndOtpProbe(context);
            return;
        }
        log("probe received, instances=" + INSTANCES.size());
        String secret = null;
        String puuid = null;
        String created = null;

        for (WeakReference<SharedPreferences> ref : snapshot()) {
            SharedPreferences prefs = ref.get();
            if (prefs == null) {
                continue;
            }
            try {
                Map<String, ?> all = prefs.getAll();
                Object value = all.get(KEY_SECRET);
                if (value == null) {
                    value = prefs.getString(KEY_SECRET, null);
                }
                if (value != null && String.valueOf(value).length() > 0) {
                    secret = String.valueOf(value);
                    puuid = stringify(all.get(KEY_PUUID));
                    created = stringify(all.get(KEY_CREATED));
                    break;
                }
            } catch (Throwable ignored) {
            }
        }

        if (secret == null) {
            int seen = INSTANCES.size();
            replyWaiting(context, seen == 0 ? "hook_riot_no_storage" : "hook_riot_no_codes");
            return;
        }
        secret = normalizeSecret(secret);
        if (secret.isEmpty()) {
            replyError(context, "hook_riot_bad_key");
            return;
        }

        String uri = buildOtpauth(secret);

        StringBuilder note = new StringBuilder();
        if (puuid != null) {
            note.append("puuid=").append(puuid);
        }
        if (created != null) {
            if (note.length() > 0) {
                note.append('\n');
            }
            note.append("created_at=").append(created);
        }

        reply(context, true, uri, puuid, note.toString(), null);
    }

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
                                if (uri != null && !hasUri(uris, uri)) {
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
            log("google authenticator read failed: " + t);
        }
        if (uris.length() == 0) {
            replyError(context, "hook_ga_no_accounts");
            return;
        }
        Application app = _application;
        if (app != null) {
            String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                    + System.currentTimeMillis() + "}";
            if (writeSnapshot(app, body)) {
                _lastSnapshotBody = body;
            }
        }
        replyEntries(context, uris);
    }

    /**
     * Reads OATH accounts straight out of Microsoft Authenticator's own PhoneFactor database.
     *
     * <p>Unlike the other sources there is nothing to decrypt: {@code oath_secret_key} is plain
     * Base64 of the HMAC key. Running inside the app process means we can open its private
     * database directly with no root and no keystore access — this is the hook/flavour-free route
     * that works under LSPatch as well as LSPosed.
     */
    private static void handleAzureProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath("PhoneFactor");
            if (db.isFile()) {
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try {
                    Cursor rows = database.rawQuery(
                            "select username, oath_secret_key from accounts "
                                    + "where oath_enabled=1 and oath_secret_key <> ''", null);
                    try {
                        while (rows.moveToNext()) {
                            byte[] raw = android.util.Base64.decode(rows.getString(1),
                                    android.util.Base64.DEFAULT);
                            if (raw.length < 10) {
                                continue;
                            }
                            String username = rows.getString(0);
                            String uri = "otpauth://totp/Microsoft:" + encode(username)
                                    + "?secret=" + base32Encode(raw)
                                    + "&issuer=Microsoft&digits=8&period=30&algorithm=SHA1";
                            if (!hasUri(uris, uri)) {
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
        } catch (Throwable t) {
            log("microsoft authenticator read failed: " + t);
        }
        if (uris.length() == 0) {
            replyError(context, "hook_azure_no_accounts");
            return;
        }
        Application app = _application;
        if (app != null) {
            String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                    + System.currentTimeMillis() + "}";
            if (writeSnapshot(app, body)) {
                _lastSnapshotBody = body;
            }
        }
        replyEntries(context, uris);
    }

  /**
     * Reads Stratum / Authenticator Pro tokens from plaintext {@code authenticator.db3}
     * inside the host process (no root, no SQLCipher when no DB password is set).
     */
    private static void handleStratumProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath(StratumStore.DATABASE);
            if (db.isFile()) {
                try (java.io.FileInputStream in = new java.io.FileInputStream(db)) {
                    byte[] header = new byte[16];
                    if (in.read(header) >= 16 && !TwoFasStore.isPlainSqlite(header)) {
                        replyError(context, "hook_stratum_encrypted");
                        return;
                    }
                }
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try {
                    StratumStore.ParseResult parsed = StratumStore.parseOpenDatabase(
                            database, _package, _label);
                    for (TotpEntry entry : parsed.entries) {
                        String uri = OtpAuth.fromEntry(entry);
                        if (uri != null && !hasUri(uris, uri)) {
                            uris.put(uri);
                        }
                    }
                } finally {
                    database.close();
                }
            }
        } catch (Throwable t) {
            log("stratum read failed: " + t);
        }
        finishBulkProbe(context, uris, "hook_stratum_no_accounts");
    }

    private static void handleBitwardenAuthProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath(BitwardenAuthStore.DATABASE);
            if (db.isFile()) {
                try (java.io.FileInputStream in = new java.io.FileInputStream(db)) {
                    byte[] header = new byte[16];
                    if (in.read(header) >= 16 && !TwoFasStore.isPlainSqlite(header)) {
                        replyError(context, "hook_bitwarden_auth_encrypted");
                        return;
                    }
                }
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try {
                    BitwardenAuthStore.ParseResult parsed = BitwardenAuthStore.parseOpenDatabase(
                            database, _package, _label);
                    for (TotpEntry entry : parsed.entries) {
                        String uri = OtpAuth.fromEntry(entry);
                        if (uri != null && !hasUri(uris, uri)) {
                            uris.put(uri);
                        }
                    }
                } finally {
                    database.close();
                }
            }
        } catch (Throwable t) {
            log("bitwarden authenticator read failed: " + t);
        }
        finishBulkProbe(context, uris, "hook_bitwarden_auth_no_accounts");
    }

    private static void handleBitwardenVaultProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        boolean complete = false;
        try {
            synchronized (BITWARDEN_LOCK) {
                if (_bitwardenUris.length() > 0) {
                    uris = new org.json.JSONArray(_bitwardenUris.toString());
                    complete = _bitwardenBatchSeen;
                }
            }
            if (uris.length() == 0) {
                org.json.JSONArray fromSnap = urisFromCompleteSnapshotFile(context);
                if (fromSnap.length() > 0) {
                    mergeProbeUris(uris, fromSnap);
                    complete = true;
                }
            }
        } catch (Throwable t) {
            log("bitwarden vault probe merge failed: " + t);
        }
        if (uris.length() == 0) {
            replyWaiting(context, "hook_bitwarden_vault_locked");
            return;
        }
        Application app = _application;
        if (app != null) {
            writeBitwardenSnapshot(app, uris, complete);
        }
        replyEntries(context, uris);
    }

    /**
     * Observes a full decrypted batch ({@code DecryptCipherListResult} /
     * {@code DecryptCipherResult}) so every TOTP item in the unlocked vault is captured atomically
     * instead of racing on the first item.
     */
    public static void captureBitwardenDecryptResult(Object decryptResult) {
        if (decryptResult == null) {
            return;
        }
        try {
            java.util.List<BitwardenVaultParser.CapturedEntry> captured =
                    BitwardenVaultParser.extractFromDecryptResult(decryptResult);
            if (captured.isEmpty()) {
                return;
            }
            org.json.JSONArray snapshotUris = null;
            int total;
            boolean changed = false;
            synchronized (BITWARDEN_LOCK) {
                for (BitwardenVaultParser.CapturedEntry item : captured) {
                    if (putBitwardenEntryLocked(item)) {
                        changed = true;
                    }
                }
                boolean newlyComplete = !_bitwardenBatchSeen;
                _bitwardenBatchSeen = true;
                total = _bitwardenUris.length();
                if (total > 0 && (changed || newlyComplete || _bitwardenDirty)) {
                    _bitwardenDirty = false;
                    snapshotUris = new org.json.JSONArray(_bitwardenUris.toString());
                }
            }
            Application app = _application;
            if (app != null && snapshotUris != null) {
                writeBitwardenSnapshot(app, snapshotUris, true);
            }
            if (changed || snapshotUris != null) {
                scheduleBitwardenFlush();
                log("captured Bitwarden batch size=" + captured.size() + " total=" + total);
            }
        } catch (Throwable t) {
            log("bitwarden batch capture failed: " + t);
        }
    }

    /**
     * Observes decrypted {@code CipherListView} items produced while listing the unlocked vault.
     * Flushes/announces are debounced so a multi-item decryption loop never answers early with a
     * single entry.
     */
    public static void captureBitwardenCipherListView(Object cipherListView) {
        captureBitwardenSingleCipher(cipherListView);
    }

    /**
     * Observes fully decrypted {@code CipherView} instances from the Bitwarden SDK (e.g. when a
     * single login item is opened or on older SDK paths).
     */
    public static void captureBitwardenCipherView(Object cipherView) {
        captureBitwardenSingleCipher(cipherView);
    }

    private static void captureBitwardenSingleCipher(Object cipher) {
        if (cipher == null) {
            return;
        }
        try {
            BitwardenVaultParser.CapturedEntry item =
                    BitwardenVaultParser.extractFromCipherObject(cipher);
            if (item == null) {
                return;
            }
            int total;
            boolean changed;
            synchronized (BITWARDEN_LOCK) {
                changed = putBitwardenEntryLocked(item);
                if (changed) {
                    _bitwardenDirty = true;
                }
                total = _bitwardenUris.length();
            }
            if (changed) {
                scheduleBitwardenFlush();
                log("captured Bitwarden TOTP total=" + total + " totpLen=" + item.rawTotpLength);
            }
        } catch (Throwable t) {
            log("bitwarden cipher capture failed: " + t);
        }
    }

    private static boolean putBitwardenEntryLocked(BitwardenVaultParser.CapturedEntry item) {
        if (item == null || item.entry == null) {
            return false;
        }
        String uri = OtpAuth.fromEntry(item.entry);
        if (uri == null || uri.isEmpty()) {
            return false;
        }
        String key = item.dedupeKey;
        if (key == null || key.isEmpty()) {
            key = uri;
        }
        String prev = _bitwardenEntriesByKey.get(key);
        if (uri.equals(prev)) {
            return false;
        }
        _bitwardenEntriesByKey.put(key, uri);
        org.json.JSONArray uris = new org.json.JSONArray();
        for (String value : _bitwardenEntriesByKey.values()) {
            if (!hasUri(uris, value)) {
                uris.put(value);
            }
        }
        _bitwardenUris = uris;
        return true;
    }

    private static void scheduleBitwardenFlush() {
        Handler handler = _bitwardenHandler;
        if (handler == null) {
            Looper main = Looper.getMainLooper();
            if (main == null) {
                flushBitwardenCaptured();
                return;
            }
            handler = new Handler(main);
            _bitwardenHandler = handler;
        }
        handler.removeCallbacks(BITWARDEN_FLUSH_TASK);
        handler.postDelayed(BITWARDEN_FLUSH_TASK, BITWARDEN_DEBOUNCE_MS);
    }

    private static void flushBitwardenCaptured() {
        org.json.JSONArray snapshotUris = null;
        boolean complete = false;
        boolean hasAny;
        synchronized (BITWARDEN_LOCK) {
            hasAny = _bitwardenUris.length() > 0;
            if (hasAny && _bitwardenDirty) {
                _bitwardenDirty = false;
                complete = _bitwardenBatchSeen;
                try {
                    snapshotUris = new org.json.JSONArray(_bitwardenUris.toString());
                } catch (Throwable ignored) {
                }
            }
        }
        Application app = _application;
        if (app == null || !hasAny) {
            return;
        }
        if (snapshotUris != null) {
            writeBitwardenSnapshot(app, snapshotUris, complete);
        }
        announceBitwarden(app);
    }

    private static void writeBitwardenSnapshot(
            Application app, org.json.JSONArray uris, boolean complete) {
        String body = "{\"v\":1,\"complete\":" + complete
                + ",\"entries\":" + uris
                + ",\"ts\":" + System.currentTimeMillis() + "}";
        if (writeSnapshot(app, body)) {
            _lastSnapshotBody = body;
        }
    }

    private static org.json.JSONArray urisFromCompleteSnapshotFile(Context context) {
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
            log("bitwarden snapshot read failed: " + t);
        }
        return out;
    }

    private static void announceBitwarden(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastBitwardenAnnounce < 3000L) {
            return;
        }
        _lastBitwardenAnnounce = now;
        announce(context);
        answerOpenRound(context);
    }

    public static void announceBitwardenIfReady(Context context) {
        if (_bitwardenUris.length() > 0) {
            announceBitwarden(context);
        }
    }

    private static void handleFreeOtpProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            if (_freeOtpUris.length() > 0) {
                uris = new org.json.JSONArray(_freeOtpUris.toString());
            }
            mergeProbeUris(uris, urisFromSnapshotFile(context));
            java.util.List<TotpEntry> entries = new java.util.ArrayList<>();
            java.util.List<TotpEntry> fromBackup = FreeOtpStore.entriesFromProvisionedBackup(
                    context, freeOtpBackupMasterAesKey(), context.getClassLoader(),
                    _package, _label);
            log("freeotp provisioned backup parsed " + fromBackup.size() + " entries");
            entries.addAll(fromBackup);
            entries.addAll(readFreeOtpPlusDatabase(context));
            android.content.SharedPreferences legacy =
                    context.getSharedPreferences("tokens", Context.MODE_PRIVATE);
            entries.addAll(FreeOtpStore.parsePrefs(legacy.getAll(), _package, _label));
            android.content.SharedPreferences store =
                    context.getSharedPreferences("tokenStore", Context.MODE_PRIVATE);
            entries.addAll(FreeOtpStore.parsePrefs(store.getAll(), _package, _label));
            for (TotpEntry entry : entries) {
                String uri = OtpAuth.fromEntry(entry);
                if (uri != null && !hasUri(uris, uri)) {
                    uris.put(uri);
                }
            }
        } catch (Throwable t) {
            log("freeotp read failed: " + t);
        }
        finishBulkProbe(context, uris, "hook_freeotp_no_accounts");
    }

    /** Replays URIs from a prior {@link #writeSnapshot} in this app process (survives cold start). */
    private static org.json.JSONArray urisFromSnapshotFile(Context context) {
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
            log("freeotp snapshot read failed: " + t);
        }
        return out;
    }

    private static void mergeProbeUris(org.json.JSONArray dest, org.json.JSONArray more) {
        if (dest == null || more == null) {
            return;
        }
        for (int i = 0; i < more.length(); i++) {
            String uri = more.optString(i, "");
            if (!uri.isEmpty() && !hasUri(dest, uri)) {
                dest.put(uri);
            }
        }
    }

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
                        cursorString(rows, "secret"),
                        cursorString(rows, "issuer"),
                        cursorString(rows, "label"),
                        firstCursor(rows, "tokenType", "type"),
                        firstCursor(rows, "algorithm", "algo"),
                        cursorInt(rows, "digits", 6),
                        cursorInt(rows, "period", 30),
                        cursorLong(rows, "counter", 0),
                        cursorString(rows, "encryptionType"),
                        cursorString(rows, "categories"),
                        _package, _label);
                if (entry != null) {
                    out.add(entry);
                }
            }
        } catch (Throwable t) {
            log("freeotp+ database read failed: " + t);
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

    private static void handleTwoFasProbe(Context context) {
        if (_twoFasUris.length() > 0) {
            try {
                replyEntries(context, new org.json.JSONArray(_twoFasUris.toString()));
            } catch (Throwable t) {
                log("2FAS reply failed: " + t);
                finishBulkProbe(context, new org.json.JSONArray(), "hook_twofas_no_accounts");
            }
            return;
        }
        org.json.JSONArray uris = readTwoFasFromSqlCipher(context);
        if (uris.length() > 0) {
            finishBulkProbe(context, uris, "hook_twofas_no_accounts");
            return;
        }
        org.json.JSONArray legacy = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath(TwoFasStore.DATABASE);
            if (db.isFile()) {
                byte[] header = readFileBytes(db);
                if (header != null && header.length >= 16 && !TwoFasStore.isPlainSqlite(header)) {
                    _twoFasDbEncrypted = true;
                    log("2fas database is SQLCipher-encrypted and no in-process handle yet");
                    finishBulkProbe(context, legacy, "hook_twofas_no_accounts");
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
                            if (uri != null && !hasUri(legacy, uri)) {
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
            log("2fas read failed: " + t);
        }
        finishBulkProbe(context, legacy, "hook_twofas_no_accounts");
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
            log("2fas local_services query failed: " + t);
            return null;
        }
    }

    static TotpEntry twoFasEntryFromCursor(Cursor rows, java.util.Map<String, String> groups) {
        return TwoFasStore.fromServiceCursor(rows, groups);
    }

    private static String firstCursor(Cursor rows, String... names) {
        for (String name : names) {
            String value = cursorString(rows, name);
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String cursorString(Cursor rows, String column) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return "";
        }
        return rows.getString(idx);
    }

    private static int cursorInt(Cursor rows, String column, int fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getInt(idx);
    }

    private static long cursorLong(Cursor rows, String column, long fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getLong(idx);
    }

    private static void handleAuthyProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            android.content.SharedPreferences prefs = context.getSharedPreferences(
                    "com.authy.storage.tokens.authenticator", Context.MODE_PRIVATE);
            String json = prefs.getString(AuthyStore.PREFS_KEY, "");
            for (TotpEntry entry : AuthyStore.parseJsonArray(json)) {
                String uri = OtpAuth.fromEntry(entry);
                if (uri != null && !hasUri(uris, uri)) {
                    uris.put(uri);
                }
            }
        } catch (Throwable t) {
            log("authy read failed: " + t);
        }
        finishBulkProbe(context, uris, "hook_authy_no_accounts");
    }

    private static void handleAndOtpProbe(Context context) {
        if (_andOtpUris.length() > 0) {
            try {
                replyEntries(context, new org.json.JSONArray(_andOtpUris.toString()));
            } catch (Throwable t) {
                log("andOTP reply failed: " + t);
                replyError(context, "hook_andotp_no_accounts");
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
                byte[] raw = readFileBytes(legacy);
                String text = raw == null ? "" : new String(raw, "UTF-8");
                if (!AndOtpStore.looksEncrypted(text)) {
                    for (TotpEntry entry : AndOtpStore.parse(text)) {
                        String uri = OtpAuth.fromEntry(entry);
                        if (uri != null && !hasUri(uris, uri)) {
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
            log("andotp read failed: " + t);
        }
        finishBulkProbe(context, uris, errorKey);
    }

    private static byte[] readFileBytes(File file) {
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

    private static void finishBulkProbe(Context context, org.json.JSONArray uris, String emptyKey) {
        if (uris.length() == 0) {
            replyFailure(context, emptyKey);
            return;
        }
        Application app = _application;
        if (app != null) {
            String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                    + System.currentTimeMillis() + "}";
            if (writeSnapshot(app, body)) {
                _lastSnapshotBody = body;
            }
        }
        replyEntries(context, uris);
    }

    private static boolean hasUri(org.json.JSONArray uris, String uri) {
        for (int i = 0; i < uris.length(); i++) {
            if (uri.equals(uris.optString(i))) {
                return true;
            }
        }
        return false;
    }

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
                .append(encode(who)).append("?secret=").append(gaSecretText(secret));
        if (issuer != null && !issuer.isEmpty()) {
            uri.append("&issuer=").append(encode(issuer));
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
    private static String gaSecretText(byte[] decrypted) {
        if (decrypted == null || decrypted.length == 0) {
            return "";
        }
        String text = new String(decrypted, java.nio.charset.StandardCharsets.US_ASCII).trim();
        if (text.matches("[A-Za-z2-7=]+")
                && TotpGenerator.isValidBase32(text.replace("=", ""))) {
            return text.replace("=", "").toUpperCase(java.util.Locale.ROOT);
        }
        return base32Encode(decrypted);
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
            log("google authenticator keystore failed: " + t);
        }
        return null;
    }

    private static void replyEntries(Context context, org.json.JSONArray uris) {
        try {
            Intent out = new Intent(ACTION_RESULT);
            out.setPackage(SELF_PACKAGE);
            out.putExtra("ok", true);
            out.putExtra("entries", uris.toString());
            out.putExtra("count", uris.length());
            out.putExtra("source_package", _package);
            out.putExtra("source_label", _label);
            long roundId = activeRoundId();
            attachRoundAuth(out, roundId);
            rememberSuccessPayload(roundId, uris.toString(), null, null, null);
            context.sendBroadcast(out);
            log("sent " + uris.length() + " accounts");
            markRoundAnswered(roundId);
            stopStatusHeartbeat();
            if (roundId != 0L) {
                TargetStatusOverlay.showSuccess(context, uris.length(), roundId);
            }
            bringBack(context, roundId);
        } catch (Throwable t) {
            log("entries reply failed: " + t);
        }
    }

    private static void handleSteamProbe(Context context) {
        if (_steamSecret == null) {
            readSteamStore(context);
        }
        String secret = _steamSecret;
        if (secret == null) {
            replyError(context, "hook_steam_no_secret");
            return;
        }
        String account = _steamAccount == null ? "" : _steamAccount;
        reply(context, true, buildSteamUri(secret, account), _steamId, null, null);
    }

    /**
     * Builds the URI the vault already understands for this type.
     *
     * <p>Steam's shared secret is base64 while otpauth secrets are base32, and the code itself is
     * five characters from a custom alphabet rather than six digits — the vault keys all of that
     * off the {@code steam/} prefix, which is why this looks nothing like the Riot one.
     */
    private static String buildSteamUri(String base64Secret, String account) {
        byte[] raw = base64Decode(base64Secret);
        if (raw == null || raw.length == 0) {
            return null;
        }
        String who = account == null || account.isEmpty() ? "Steam" : account;
        return "otpauth://steam/" + encode("Steam:" + who)
                + "?secret=" + base32Encode(raw)
                + "&algorithm=SHA1&digits=5&period=30";
    }

    /** Leaves a Steam snapshot where root can read it, mirroring the Riot path. */
    private static void writeSteamSnapshot() {
        Application app = _application;
        String uri = buildSteamUri(_steamSecret, _steamAccount);
        if (app == null || uri == null) {
            return;
        }
        String body = "{\"v\":1"
                + ",\"otpauth\":" + quote(uri)
                + ",\"puuid\":" + quote(_steamId)
                + ",\"ts\":" + System.currentTimeMillis()
                + "}";
        if (body.equals(_lastSnapshotBody)) {
            return;
        }
        if (writeSnapshot(app, body)) {
            _lastSnapshotBody = body;
        }
    }

    private static byte[] base64Decode(String value) {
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

    private static String base32Encode(byte[] data) {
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
    private static String buildOtpauth(String secret) {
        String issuer = "Riot Games";
        String label = "Riot Games";
        return "otpauth://totp/" + encode(issuer) + ":" + encode(label)
                + "?secret=" + secret
                + "&issuer=" + encode(issuer)
                + "&algorithm=" + ALGORITHM
                + "&digits=" + DIGITS
                + "&period=" + PERIOD;
    }

    private static void replyWaiting(Context context, String key) {
        replyFailure(context, key, ProbeFailureKind.Kind.WAITING_ACTION);
    }

    private static void replyError(Context context, String key) {
        replyFailure(context, key, ProbeFailureKind.Kind.ERROR);
    }

    private static void replyFailure(Context context, String key) {
        replyFailure(context, key, ProbeFailureKind.classify(key));
    }

    private static void replyFailure(Context context, String key, ProbeFailureKind.Kind kind) {
        refreshLocaleFromPrefs();
        String error = ModuleStrings.getOrFallback(
                context, key, ProbeFailureKind.fallbackZh(key), ProbeFailureKind.fallbackEn(key));
        reply(context, false, null, null, null, error, kind);
    }

    private static void reply(Context context, boolean ok, String otpauth,
                              String puuid, String note, String error) {
        reply(context, ok, otpauth, puuid, note, error, ProbeFailureKind.Kind.ERROR);
    }

    private static void reply(Context context, boolean ok, String otpauth,
                              String puuid, String note, String error,
                              ProbeFailureKind.Kind kind) {
        long roundId = activeRoundId();
        if (roundId != 0L) {
            if (ok) {
                TargetStatusOverlay.showSuccess(context, 1, roundId);
            } else if (ProbeFailureKind.isWaiting(kind)) {
                TargetStatusOverlay.showWaiting(context, error, roundId);
            } else {
                TargetStatusOverlay.showError(context, error, roundId);
            }
        }
        boolean waiting = !ok && ProbeFailureKind.isWaiting(kind);
        if (!ok && _unasked && !waiting) {
            return;
        }
        try {
            if (waiting) {
                sendWaitingStatus(context, error, roundId, "waiting");
                startStatusHeartbeat();
                return;
            }
            Intent out = new Intent(ACTION_RESULT);
            out.setPackage(SELF_PACKAGE);
            out.putExtra("ok", ok);
            attachRoundAuth(out, roundId);
            if (otpauth != null) {
                out.putExtra("otpauth", otpauth);
            }
            if (puuid != null) {
                out.putExtra("puuid", puuid);
            }
            if (note != null && !note.isEmpty()) {
                out.putExtra("note", note);
            }
            if (error != null) {
                out.putExtra("error", error);
            }
            out.putExtra("source_package", _package);
            out.putExtra("source_label", _label);
            if (ok) {
                rememberSuccessPayload(roundId, null, otpauth, note, puuid);
            } else {
                stopStatusHeartbeat();
            }
            context.sendBroadcast(out);
            if (ok) {
                markRoundAnswered(roundId);
                stopStatusHeartbeat();
                bringBack(context, roundId);
            }
        } catch (Throwable t) {
            log("reply failed: " + t);
        }
    }

    private static void rememberSuccessPayload(
            long roundId, String entries, String otpauth, String note, String puuid) {
        _lastSuccessRoundId = roundId;
        _lastSuccessEntries = entries;
        _lastSuccessOtpauth = otpauth;
        _lastSuccessNote = note;
        _lastSuccessPuuid = puuid;
    }

    private static void sendWaitingStatus(
            Context context, String error, long roundId, String phase) {
        long now = System.currentTimeMillis();
        String detail = error == null ? "" : error;
        if (detail.equals(_lastWaitingDetail)
                && now - _lastWaitingBroadcastAt < WAITING_BROADCAST_GAP_MS) {
            ProbeRound.heartbeatRemote(_roundPrefs, _package, roundId, now);
            return;
        }
        _lastWaitingBroadcastAt = now;
        _lastWaitingDetail = detail;
        Intent out = new Intent(ACTION_RESULT);
        out.setPackage(SELF_PACKAGE);
        out.putExtra("ok", false);
        out.putExtra("waiting", true);
        out.putExtra("phase", phase == null ? "waiting" : phase);
        attachRoundAuth(out, roundId);
        if (error != null) {
            out.putExtra("error", error);
        }
        out.putExtra("source_package", _package);
        out.putExtra("source_label", _label);
        context.sendBroadcast(out);
        ProbeRound.heartbeatRemote(_roundPrefs, _package, roundId, now);
        log("waiting status sent phase=" + phase);
    }

    static void onOverlayBecameLive(TargetStatusOverlay.State state) {
        if (state == TargetStatusOverlay.State.WAITING
                || state == TargetStatusOverlay.State.READING) {
            startStatusHeartbeat();
        } else {
            stopStatusHeartbeat();
        }
    }

    static void onOverlayBackgrounded() {
        stopStatusHeartbeat();
    }

    private static void startStatusHeartbeat() {
        if (_heartbeatRunning) {
            return;
        }
        Handler handler = new Handler(Looper.getMainLooper());
        _heartbeatRunning = true;
        handler.removeCallbacks(HEARTBEAT_TASK);
        handler.postDelayed(HEARTBEAT_TASK, HEARTBEAT_MS);
    }

    private static void stopStatusHeartbeat() {
        _heartbeatRunning = false;
        try {
            new Handler(Looper.getMainLooper()).removeCallbacks(HEARTBEAT_TASK);
        } catch (Throwable ignored) {
        }
    }

    private static void tickStatusHeartbeat() {
        if (!_heartbeatRunning) {
            return;
        }
        TargetStatusOverlay.State state = TargetStatusOverlay.currentState();
        if (state != TargetStatusOverlay.State.WAITING
                && state != TargetStatusOverlay.State.READING) {
            stopStatusHeartbeat();
            return;
        }
        if (!isForeground()) {
            stopStatusHeartbeat();
            return;
        }
        Context context = _application;
        long roundId = activeRoundId();
        if (context == null || roundId == 0L) {
            stopStatusHeartbeat();
            return;
        }
        String phase = state == TargetStatusOverlay.State.READING ? "reading" : "waiting";
        String detail = TargetStatusOverlay.currentMessage();
        _lastWaitingBroadcastAt = 0L;
        sendWaitingStatus(context, detail, roundId, phase);
        Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(HEARTBEAT_TASK, HEARTBEAT_MS);
    }

    private static void attachSuccessPayload(Intent back, long roundId) {
        if (back == null) {
            return;
        }
        String entries = _lastSuccessEntries;
        String otpauth = _lastSuccessOtpauth;
        if ((entries == null || entries.isEmpty()) && (otpauth == null || otpauth.isEmpty())) {
            return;
        }
        try {
            String payload = entries != null && !entries.isEmpty() ? entries : otpauth;
            int bytes = payload.getBytes("UTF-8").length;
            if (bytes > 192 * 1024) {
                log("success payload too large for Intent extras: " + bytes);
                return;
            }
            back.putExtra("ok", true);
            back.putExtra("source_package", _package);
            back.putExtra("source_label", _label);
            long id = roundId != 0L ? roundId : _lastSuccessRoundId;
            attachRoundAuth(back, id);
            if (entries != null && !entries.isEmpty()) {
                back.putExtra("entries", entries);
            }
            if (otpauth != null && !otpauth.isEmpty()) {
                back.putExtra("otpauth", otpauth);
            }
            if (_lastSuccessNote != null && !_lastSuccessNote.isEmpty()) {
                back.putExtra("note", _lastSuccessNote);
            }
            if (_lastSuccessPuuid != null) {
                back.putExtra("puuid", _lastSuccessPuuid);
            }
        } catch (Throwable t) {
            log("attach success payload failed: " + t);
        }
    }

    /** Active import round timestamp from remote prefs or a recent PROBE broadcast, or 0 if idle. */
    private static long activeRoundId() {
        long remote = ProbeRound.openSince(_roundPrefs, _package);
        if (remote != 0L) {
            return remote;
        }
        long received = _lastProbeReceivedAt;
        if (received > 0L && System.currentTimeMillis() - received <= ProbeRound.TTL_MS) {
            return received;
        }
        return 0L;
    }

    private static void rememberRoundToken(Intent intent) {
        String extra = intent == null ? null : intent.getStringExtra(EXTRA_ROUND_TOKEN);
        if (extra != null && !extra.isEmpty()) {
            _roundToken = extra;
            return;
        }
        String remote = ProbeRound.roundToken(_roundPrefs);
        if (remote != null && !remote.isEmpty()) {
            _roundToken = remote;
        }
    }

    private static String currentRoundToken() {
        String remote = ProbeRound.roundToken(_roundPrefs);
        if (remote != null && !remote.isEmpty()) {
            return remote;
        }
        return _roundToken == null ? "" : _roundToken;
    }

    private static void attachRoundAuth(Intent intent, long roundId) {
        if (intent == null) {
            return;
        }
        if (roundId != 0L) {
            intent.putExtra(EXTRA_ROUND_ID, roundId);
        }
        String token = currentRoundToken();
        if (token != null && !token.isEmpty()) {
            intent.putExtra(EXTRA_ROUND_TOKEN, token);
        }
    }

    /**
     * Fallback when direct cross-app jump back to TOTPull is restricted by Android/OEM policy:
     * exit the target app's own Activity stack so Android naturally reveals TOTPull underneath.
     */
    static void exitTargetToReturnToVault(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        TargetStatusOverlay.hide();
        try {
            activity.finishAffinity();
            log("exited target activity via finishAffinity to return to vault");
            if (!activity.isFinishing()) {
                activity.moveTaskToBack(true);
            }
        } catch (Throwable t) {
            log("finishAffinity fallback failed: " + t);
            try {
                if (!activity.moveTaskToBack(true)) {
                    activity.finish();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /** User tapped "Retry" inside the target-scope status overlay. */
    static void retryProbeNow(Context context) {
        if (context == null) {
            return;
        }
        refreshLocaleFromPrefs();
        rememberRoundToken(null);
        _answeredRound = 0L;
        _lastFinishedRound = 0L;
        _lastDoneRound = 0L;
        _broughtBackRound = 0L;
        _lastBringBack = 0L;
        if (activeRoundId() == 0L) {
            _lastProbeReceivedAt = System.currentTimeMillis();
        }
        long roundId = activeRoundId();
        TargetStatusOverlay.resetForRetry();
        if (roundId != 0L) {
            TargetStatusOverlay.showReading(context, _label, roundId);
        }
        handleProbe(context);
    }

    /** Best-effort lookup of the live resumed Activity when callbacks attached after onResume. */
    static Activity findResumedActivity() {
        try {
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Object thread = atClass.getMethod("currentActivityThread").invoke(null);
            if (thread == null) {
                return null;
            }
            java.lang.reflect.Field field = atClass.getDeclaredField("mActivities");
            field.setAccessible(true);
            Object mapObj = field.get(thread);
            if (!(mapObj instanceof Map<?, ?>)) {
                return null;
            }
            for (Object record : ((Map<?, ?>) mapObj).values()) {
                if (record == null) {
                    continue;
                }
                Class<?> rc = record.getClass();
                java.lang.reflect.Field pausedField = rc.getDeclaredField("paused");
                pausedField.setAccessible(true);
                if (pausedField.getBoolean(record)) {
                    continue;
                }
                java.lang.reflect.Field actField = rc.getDeclaredField("activity");
                actField.setAccessible(true);
                Object act = actField.get(record);
                if (act instanceof Activity) {
                    Activity a = (Activity) act;
                    if (!a.isFinishing() && !a.isDestroyed()) {
                        return a;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** When we last pulled the vault app forward, so the retry rounds do not keep doing it. */
    private static long _lastBringBack;

    /**
     * Brings the vault app back to the front once we have the seed.
     *
     * <p>The vault cannot do this for itself: after it hands us the foreground, Android blocks an
     * activity start coming from its own receiver, and the notification it posts still needs a
     * tap. This process is the app the user is looking at, so the very same start is allowed from
     * here. Only on success — a failed answer may just mean we are still booting, and bouncing the
     * user out then would kill the round before the next retry.
     */
    private static void bringBack(final Context context, final long answeredRoundId) {
        // A probe that was deferred while we were frozen can surface long after its round ended;
        // answering it must not yank the user out of this app. The answered id stays valid after
        // TOTPull disarms, until ACTION_ROUND_DONE arrives for that round.
        final long roundId = answeredRoundId != 0L ? answeredRoundId : activeRoundId();
        final boolean succeeded = ImportRoundGate.canBringBackSucceededRound(roundId, _lastDoneRound);
        final boolean openNow = succeeded || roundMayBeOpen();
        long now = System.currentTimeMillis();
        if (roundId != 0L && roundId == _broughtBackRound && now - _lastBringBack < 20_000L) {
            return;
        }
        if (roundId == 0L && now - _lastBringBack < 3_000L) {
            return;
        }
        _lastBringBack = now;
        _broughtBackRound = roundId;
        try {
            final Intent back = new Intent(Intent.ACTION_MAIN);
            back.setClassName(SELF_PACKAGE, SELF_PACKAGE + ".ui.MainActivity");
            back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            attachSuccessPayload(back, roundId);
            // Give the answer broadcast a moment to land, so the report is already on disk by the
            // time the activity resumes and goes looking for it.
            final Handler handler = new Handler(Looper.getMainLooper());
            handler.postDelayed(new Runnable() {
                private int _waits;

                @Override
                public void run() {
                    if (succeeded) {
                        if (!ImportRoundGate.canBringBackSucceededRound(roundId, _lastDoneRound)) {
                            _lastBringBack = 0L;
                            _broughtBackRound = 0L;
                            return;
                        }
                    } else if (!openNow && !roundMayBeOpen()) {
                        // Checked again because the round may reach us just after the probe did.
                        _lastBringBack = 0L;
                        _broughtBackRound = 0L;
                        return;
                    }
                    // Android silently drops the start until our own window is up.
                    if (!isForeground() && _waits++ < 20) {
                        handler.postDelayed(this, 300L);
                        return;
                    }
                    if (succeeded && !isForeground()) {
                        _lastBringBack = 0L;
                        _broughtBackRound = 0L;
                        return;
                    }
                    try {
                        Activity fg = TargetStatusOverlay.currentActivity();
                        Context starter = fg != null ? fg : context;
                        starter.startActivity(back);
                        log("brought vault back");
                    } catch (Throwable t) {
                        log("bring back failed: " + t);
                        TargetStatusOverlay.markAutoReturnRestricted();
                    }
                }
            }, 600L);
        } catch (Throwable t) {
            log("bring back failed: " + t);
            TargetStatusOverlay.markAutoReturnRestricted();
        }
    }

    /** Without remote preferences there is no way to tell, so assume the vault is waiting. */
    private static boolean roundMayBeOpen() {
        if (_roundPrefs == null) {
            return true;
        }
        return activeRoundId() != 0L;
    }

    /** Records a successful answer without dropping bring-back dedup for that round. */
    static void markRoundAnswered(long roundId) {
        if (roundId != 0L) {
            _answeredRound = ImportRoundGate.keepAnsweredRound(_answeredRound, roundId);
            _lastFinishedRound = Math.max(_lastFinishedRound, roundId);
        }
        _lastProbeReceivedAt = 0L;
    }

    static void markRoundFinished(long roundId) {
        markRoundDone(roundId, roundId, activeRoundId());
    }

    static void markRoundDone(long roundId, long extraRound, long activeRound) {
        _answeredRound = ImportRoundGate.keepAnsweredRound(_answeredRound, extraRound != 0L ? extraRound : roundId);
        _lastFinishedRound = ImportRoundGate.mergeFinishedRound(
                _lastFinishedRound, roundId, _answeredRound, activeRound);
        _lastDoneRound = Math.max(_lastDoneRound, _lastFinishedRound);
        _lastProbeReceivedAt = 0L;
        _broughtBackRound = 0L;
    }

    static boolean isForeground() {
        ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(info);
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    private static List<WeakReference<SharedPreferences>> snapshot() {
        synchronized (INSTANCES) {
            // Newest first: the store Riot touched most recently is the one we want.
            List<WeakReference<SharedPreferences>> copy = new ArrayList<>(INSTANCES);
            List<WeakReference<SharedPreferences>> reversed = new ArrayList<>(copy.size());
            for (int i = copy.size() - 1; i >= 0; i--) {
                reversed.add(copy.get(i));
            }
            return reversed;
        }
    }

    private static String stringify(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String normalizeSecret(String raw) {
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
    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    private static void log(String msg) {
        Log.i(TAG, msg);
    }
}
