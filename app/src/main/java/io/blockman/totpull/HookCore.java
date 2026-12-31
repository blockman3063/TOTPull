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
import io.blockman.totpull.extract.AegisExtractor;
import io.blockman.totpull.extract.AndOtpExtractor;
import io.blockman.totpull.extract.BitwardenExtractor;
import io.blockman.totpull.extract.ExtractContext;
import io.blockman.totpull.extract.ExtractDispatch;
import io.blockman.totpull.extract.FreeOtpExtractor;
import io.blockman.totpull.extract.RiotExtractor;
import io.blockman.totpull.extract.SteamExtractor;
import io.blockman.totpull.extract.TargetExtractor;
import io.blockman.totpull.extract.TwoFasExtractor;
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

    /** SQLCipher passphrase and URIs observed inside 2FAS Auth 6.1. */
    private static volatile org.json.JSONArray _twoFasUris = new org.json.JSONArray();
    private static long _lastTwoFasAnnounce;
    private static volatile String _twoFasPassphrase;
    private static volatile byte[] _twoFasPassphraseBytes;
    private static volatile WeakReference<Object> _twoFasSqlCipherDb;

    private static final ExtractContext.Host HOST = new ExtractContext.Host() {
        @Override public void log(String msg) { HookCore.log(msg); }
        @Override public Application application() { return _application; }
        @Override public String packageName() { return _package; }
        @Override public String label() { return _label; }
        @Override public long activeRoundId() { return HookCore.activeRoundId(); }
        @Override public void announce(Context context) { HookCore.announce(context); }
        @Override public void answerOpenRound(Context context) { HookCore.answerOpenRound(context); }
        @Override public void replyEntries(Context context, org.json.JSONArray uris) { HookCore.replyEntries(context, uris); }
        @Override public void replyWaiting(Context context, String key) { HookCore.replyWaiting(context, key); }
        @Override public void replyError(Context context, String key) { HookCore.replyError(context, key); }
        @Override public void replyFailure(Context context, String key) { HookCore.replyFailure(context, key); }
        @Override public void reply(Context context, boolean ok, String otpauth, String puuid, String note, String error) {
            HookCore.reply(context, ok, otpauth, puuid, note, error);
        }
        @Override public String getLastSnapshotBody() { return _lastSnapshotBody; }
        @Override public void setLastSnapshotBody(String body) { _lastSnapshotBody = body; }
    };


    /**
     * Reads Aegis's decrypted in-memory vault instead of its encrypted file.
     *
     * <p>Aegis decrypts the vault only after the user unlocks it. Hooking the decrypted entry
     * collection avoids both the backup password and the AndroidKeyStore-bound biometrics: we
     * never touch the file, we only observe what the app has already made visible to itself.
     */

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
        ExtractContext.bind(HOST);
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
                SteamExtractor.writeSteamSnapshot();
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
                SteamExtractor.writeSteamSnapshot();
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
        TargetExtractor extractor = ExtractDispatch.forPackage(_package);
        if (extractor != null) {
            extractor.handleProbe(context);
            return;
        }
        RiotExtractor.INSTANCE.handleProbe(context);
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

    /** User tapped "Cancel" inside the target-scope status overlay. */
    static void cancelRoundFromOverlay(long roundId) {
        cancelRoundFromOverlay(roundId, TargetStatusOverlay.currentActivity());
    }

    /**
     * Cancels the round from the overlay: marks the round answered so stale probes cannot revive
     * it while keeping {@code _lastDoneRound < id} until {@code ACTION_ROUND_DONE} arrives, sends
     * the cancel broadcast, and immediately tries to return TOTPull to the foreground.
     */
    static void cancelRoundFromOverlay(long roundId, Activity activity) {
        long active = activeRoundId();
        long id = roundId != 0L ? roundId : active;
        if (id == 0L) {
            stopStatusHeartbeat();
            return;
        }
        markRoundAnswered(id);
        stopStatusHeartbeat();
        _lastSuccessRoundId = 0L;
        _lastSuccessEntries = null;
        _lastSuccessOtpauth = null;
        _lastSuccessNote = null;
        _lastSuccessPuuid = null;
        Context context = activity != null
                ? activity
                : (_application != null ? _application : TargetStatusOverlay.currentActivity());
        if (context == null) {
            log("overlay cancel skipped broadcast: no context round=" + id);
            TargetStatusOverlay.markAutoReturnRestricted();
            return;
        }
        String msg = ModuleStrings.getOrFallback(
                context,
                "overlay_msg_cancelled",
                "已在目标应用中取消读取。",
                "Import cancelled in target app.");
        try {
            refreshLocaleFromPrefs();
            Intent out = new Intent(ACTION_RESULT);
            out.setPackage(SELF_PACKAGE);
            out.putExtra("ok", false);
            out.putExtra("waiting", false);
            out.putExtra("cancelled", true);
            out.putExtra("phase", "cancelled");
            out.putExtra("error", msg);
            out.putExtra("source_package", _package);
            out.putExtra("source_label", _label);
            attachRoundAuth(out, id);
            context.sendBroadcast(out);
            log("overlay cancelled round=" + id);
        } catch (Throwable t) {
            log("overlay cancel broadcast failed: " + t);
        }
        try {
            _lastBringBack = System.currentTimeMillis();
            _broughtBackRound = id;
            Intent back = buildBringBackIntent(id);
            back.putExtra("cancelled", true);
            back.putExtra("phase", "cancelled");
            back.putExtra("error", msg);
            back.putExtra("source_package", _package);
            back.putExtra("source_label", _label);
            attachRoundAuth(back, id);
            launchVaultReturn(context, activity, back, id, true, true, 0L);
        } catch (Throwable t) {
            log("overlay cancel bring back failed: " + t);
            TargetStatusOverlay.markAutoReturnRestricted();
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
            final Intent back = buildBringBackIntent(roundId);
            attachSuccessPayload(back, roundId);
            // Give the answer broadcast a moment to land, so the report is already on disk by the
            // time the activity resumes and goes looking for it.
            launchVaultReturn(context, null, back, roundId, succeeded, openNow, 600L);
        } catch (Throwable t) {
            log("bring back failed: " + t);
            TargetStatusOverlay.markAutoReturnRestricted();
        }
    }

    private static Intent buildBringBackIntent(long roundId) {
        Intent back = new Intent(Intent.ACTION_MAIN);
        back.setClassName(SELF_PACKAGE, SELF_PACKAGE + ".ui.MainActivity");
        back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (roundId != 0L) {
            back.putExtra(EXTRA_ROUND_ID, roundId);
        }
        return back;
    }

    private static void launchVaultReturn(
            final Context context,
            final Activity preferredActivity,
            final Intent back,
            final long roundId,
            final boolean authorizedRound,
            final boolean openNow,
            final long delayMs) {
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable task = new Runnable() {
            private int _waits;

            @Override
            public void run() {
                if (authorizedRound) {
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
                if (authorizedRound && !isForeground()) {
                    _lastBringBack = 0L;
                    _broughtBackRound = 0L;
                    return;
                }
                try {
                    Activity fg = preferredActivity != null
                            ? preferredActivity : TargetStatusOverlay.currentActivity();
                    Context starter = fg != null ? fg : context;
                    starter.startActivity(back);
                    log("brought vault back");
                } catch (Throwable t) {
                    log("bring back failed: " + t);
                    TargetStatusOverlay.markAutoReturnRestricted();
                }
            }
        };
        if (delayMs <= 0L) {
            task.run();
        } else {
            handler.postDelayed(task, delayMs);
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

    private static void log(String msg) {
        Log.i(TAG, msg);
    }


    public static void captureAegisVaultBytes(byte[] plain) { AegisExtractor.captureAegisVaultBytes(plain); }
    public static void announceAegisIfReady(Context context) { AegisExtractor.announceAegisIfReady(context); }
    public static void captureAndOtpLoadedEntries(Object entries) { AndOtpExtractor.captureAndOtpLoadedEntries(entries); }
    public static void captureAndOtpVaultBytes(byte[] plain) { AndOtpExtractor.captureAndOtpVaultBytes(plain); }
    public static void announceAndOtpIfReady(Context context) { AndOtpExtractor.announceAndOtpIfReady(context); }
    public static void captureFreeOtpDecryptedHmacKey(Object secretKey) { FreeOtpExtractor.captureFreeOtpDecryptedHmacKey(secretKey); }
    public static void captureFreeOtpBackupMasterAes(Object secretKey) { FreeOtpExtractor.captureFreeOtpBackupMasterAes(secretKey); }
    public static javax.crypto.SecretKey freeOtpBackupMasterAesKey() { return FreeOtpExtractor.backupMasterAesKey(); }
    public static void captureFreeOtpImport(Object secretKey, Object token) { FreeOtpExtractor.captureFreeOtpImport(secretKey, token); }
    public static void announceFreeOtpIfReady(Context context) { FreeOtpExtractor.announceFreeOtpIfReady(context); }
    public static void setTwoFasPassphrase(String passphrase) { TwoFasExtractor.setTwoFasPassphrase(passphrase); }
    public static void setTwoFasPassphraseBytes(byte[] passphrase) { TwoFasExtractor.setTwoFasPassphraseBytes(passphrase); }
    public static void rememberTwoFasSqlCipherDb(Object db) { TwoFasExtractor.rememberTwoFasSqlCipherDb(db); }
    public static boolean isTwoFasSqlCipherReadBusy() { return TwoFasExtractor.isTwoFasSqlCipherReadBusy(); }
    public static void captureTwoFasFromSqlCipherDb(Object sqlCipherDb) { TwoFasExtractor.captureTwoFasFromSqlCipherDb(sqlCipherDb); }
    public static void announceTwoFasIfReady(Context context) { TwoFasExtractor.announceTwoFasIfReady(context); }
    public static void captureBitwardenDecryptResult(Object decryptResult) { BitwardenExtractor.captureBitwardenDecryptResult(decryptResult); }
    public static void captureBitwardenCipherListView(Object cipherListView) { BitwardenExtractor.captureBitwardenCipherListView(cipherListView); }
    public static void captureBitwardenCipherView(Object cipherView) { BitwardenExtractor.captureBitwardenCipherView(cipherView); }
    public static void announceBitwardenIfReady(Context context) { BitwardenExtractor.announceBitwardenIfReady(context); }
    public static void remember(SharedPreferences prefs) { RiotExtractor.remember(prefs); }
    public static TotpEntry twoFasEntryFromCursor(Cursor rows, java.util.Map<String, String> groups) {
        return TwoFasExtractor.twoFasEntryFromCursor(rows, groups);
    }
}

