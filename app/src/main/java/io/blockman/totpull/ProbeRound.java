package io.blockman.totpull;

import android.content.SharedPreferences;
import android.os.Process;
import android.util.Log;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.XposedService;

/**
 * The part of an import round that the source app can see without this app being awake.
 *
 * <p>The broadcast handshake alone needs both processes running, but OEM freezers (ColorOS does it
 * about a second after we leave the foreground) defer even manifest-declared broadcasts until the
 * user comes back. So the open round is also published through the framework's remote preferences:
 * the module reads it from inside the source app, answers on its own and brings us back, and the
 * deferred answer is delivered as soon as that thaws us.
 */
public final class ProbeRound {
    private static final String TAG = "ProbeRound";

    /** Remote preferences group shared with the module. */
    public static final String GROUP = "probe_round";
    private static final String KEY_PACKAGE = "package";
    private static final String KEY_SINCE = "since";
    private static final String KEY_HEARTBEAT = "heartbeat";
    /** 128-bit hex token published with the armed round; hooked apps echo it on answers. */
    static final String KEY_ROUND_TOKEN = "round_token";
    static final String KEY_LOCALE = "locale";
    /** 16 bytes = 128-bit token, hex-encoded to 32 characters. */
    static final int ROUND_TOKEN_BYTES = 16;

    /** How long an opened round may still be answered. Heartbeats extend this window. */
    public static final long TTL_MS = 180_000L;

    private static final int PER_USER_RANGE = 100_000;

    private ProbeRound() {
    }

    // ------------------------------------------------------------------ decisions

    static boolean isOpen(String armedPackage, long since, String packageName, long now) {
        return isOpen(armedPackage, since, 0L, packageName, now);
    }

    static boolean isOpen(
            String armedPackage, long since, long heartbeat, String packageName, long now) {
        if (packageName == null || !packageName.equals(armedPackage) || since <= 0L || now < since) {
            return false;
        }
        long last = Math.max(since, heartbeat);
        return now - last <= TTL_MS;
    }

    /** One process the framework reports as carrying this module. */
    static final class Hooked {
        final String processName;
        final int uid;
        final boolean current;

        Hooked(String processName, int uid, boolean current) {
            this.processName = processName;
            this.uid = uid;
            this.current = current;
        }
    }

    /**
     * True unless the app's main process already runs the current module. A process that started
     * before the module was installed or scoped never gets hooked, and launching the app merely
     * resumes it. "Not running" is indistinguishable from here, and restarting is harmless then.
     */
    static boolean needsRestart(List<Hooked> running, String packageName, int userId) {
        for (Hooked target : running) {
            if (target.current && packageName.equals(target.processName)
                    && target.uid / PER_USER_RANGE == userId) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ vault side

    /** Publishes the round. Without a bound framework the broadcast handshake is all we have. */
    public static void arm(XposedService service, String packageName) {
        arm(service, packageName, System.currentTimeMillis());
    }

    /**
     * Publishes the round with the vault's pending timestamp so {@code EXTRA_ROUND_ID},
     * {@code pendingSince}, and {@link #openSince} share one id.
     */
    public static void arm(XposedService service, String packageName, long since) {
        arm(service, packageName, since, null);
    }

    /**
     * Publishes the round and optionally syncs TOTPull's per-app locale tag ({@code ""},
     * {@code "en"}, {@code "zh-CN"}) in the same remote preferences transaction.
     */
    public static void arm(
            XposedService service, String packageName, long since, String localeTag) {
        arm(service, packageName, since, localeTag, null);
    }

    /**
     * Publishes the round, locale, and {@code round_token}. When {@code roundToken} is empty a
     * fresh 128-bit token is generated so the module can echo it even if the vault omitted one.
     */
    public static void arm(
            XposedService service, String packageName, long since, String localeTag,
            String roundToken) {
        if (service == null) {
            return;
        }
        long stamp = since > 0L ? since : System.currentTimeMillis();
        String token = (roundToken == null || roundToken.isEmpty())
                ? newRoundToken() : roundToken;
        try {
            SharedPreferences.Editor editor = service.getRemotePreferences(GROUP).edit()
                    .putString(KEY_PACKAGE, packageName)
                    .putLong(KEY_SINCE, stamp)
                    .putLong(KEY_HEARTBEAT, stamp)
                    .putString(KEY_ROUND_TOKEN, token);
            if (localeTag != null) {
                editor.putString(KEY_LOCALE, normalizeLocaleTag(localeTag));
            }
            boolean written = editor.commit();
            Log.i(TAG, "armed=" + written + " for " + packageName + " since=" + stamp);
        } catch (Throwable t) {
            Log.w(TAG, "arm failed", t);
        }
    }

    /** Cryptographically random 128-bit hex token for one import round. */
    public static String newRoundToken() {
        byte[] raw = new byte[ROUND_TOKEN_BYTES];
        new SecureRandom().nextBytes(raw);
        StringBuilder hex = new StringBuilder(raw.length * 2);
        for (byte b : raw) {
            hex.append(String.format("%02x", b & 0xff));
        }
        return hex.toString();
    }

    /** Publishes TOTPull's per-app language override so scoped-app overlays match immediately. */
    public static void syncLocale(XposedService service, String localeTag) {
        if (service == null) {
            return;
        }
        try {
            String normalized = normalizeLocaleTag(localeTag);
            boolean written = service.getRemotePreferences(GROUP).edit()
                    .putString(KEY_LOCALE, normalized)
                    .commit();
            Log.i(TAG, "synced locale=" + normalized + " written=" + written);
        } catch (Throwable t) {
            Log.w(TAG, "syncLocale failed", t);
        }
    }

    static String normalizeLocaleTag(String tag) {
        return tag == null ? "" : tag.trim();
    }

    public static void disarm(XposedService service) {
        if (service == null) {
            return;
        }
        try {
            service.getRemotePreferences(GROUP).edit()
                    .remove(KEY_PACKAGE).remove(KEY_SINCE).remove(KEY_HEARTBEAT)
                    .remove(KEY_ROUND_TOKEN).commit();
        } catch (Throwable t) {
            Log.w(TAG, "disarm failed", t);
        }
    }

    /**
     * Records that the target is still working on {@code roundId} without changing {@code since}.
     */
    public static void heartbeat(XposedService service, String packageName, long roundId) {
        heartbeat(service, packageName, roundId, System.currentTimeMillis());
    }

    public static void heartbeat(XposedService service, String packageName, long roundId, long now) {
        if (service == null || packageName == null || roundId == 0L) {
            return;
        }
        try {
            android.content.SharedPreferences prefs = service.getRemotePreferences(GROUP);
            if (!packageName.equals(prefs.getString(KEY_PACKAGE, null))) {
                return;
            }
            if (prefs.getLong(KEY_SINCE, 0L) != roundId) {
                return;
            }
            prefs.edit().putLong(KEY_HEARTBEAT, now).commit();
        } catch (Throwable t) {
            Log.w(TAG, "heartbeat failed", t);
        }
    }

    static void heartbeatRemote(SharedPreferences remote, String packageName, long roundId, long now) {
        if (remote == null || packageName == null || roundId == 0L) {
            return;
        }
        try {
            if (!packageName.equals(remote.getString(KEY_PACKAGE, null))) {
                return;
            }
            if (remote.getLong(KEY_SINCE, 0L) != roundId) {
                return;
            }
            remote.edit().putLong(KEY_HEARTBEAT, now).commit();
        } catch (Throwable ignored) {
        }
    }

    /** False when the framework cannot tell, e.g. under LSPatch where the target is always hooked. */
    public static boolean needsRestart(XposedService service, String packageName) {
        if (service == null) {
            return false;
        }
        try {
            List<Hooked> running = new ArrayList<>();
            for (HookedTarget target : service.getRunningTargets()) {
                running.add(new Hooked(target.getProcessName(), target.getUid(),
                        target.getState() == HookedTarget.State.UP_TO_DATE));
            }
            boolean restart = needsRestart(running, packageName,
                    Process.myUid() / PER_USER_RANGE);
            Log.i(TAG, packageName + " hooked and current=" + !restart);
            return restart;
        } catch (Throwable t) {
            Log.w(TAG, "running targets unavailable", t);
            return false;
        }
    }

    // ------------------------------------------------------------------ module side

    /** Start time of the round open for {@code packageName}, or 0 when there is none. */
    static long openSince(SharedPreferences remote, String packageName) {
        if (remote == null) {
            return 0L;
        }
        try {
            long since = remote.getLong(KEY_SINCE, 0L);
            long heartbeat = remote.getLong(KEY_HEARTBEAT, 0L);
            return isOpen(remote.getString(KEY_PACKAGE, null), since, heartbeat, packageName,
                    System.currentTimeMillis()) ? since : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** Round token published with the open round, or empty when none is armed. */
    static String roundToken(SharedPreferences remote) {
        if (remote == null) {
            return "";
        }
        try {
            String token = remote.getString(KEY_ROUND_TOKEN, "");
            return token == null ? "" : token;
        } catch (Throwable t) {
            return "";
        }
    }

    /** Per-app locale tag persisted by TOTPull ("" = follow system, "en", "zh-CN"). */
    static String localeTag(SharedPreferences remote) {
        if (remote == null) {
            return "";
        }
        try {
            return normalizeLocaleTag(remote.getString(KEY_LOCALE, ""));
        } catch (Throwable t) {
            return "";
        }
    }
}
