package io.blockman.totpull;

import android.content.SharedPreferences;
import android.os.Process;
import android.util.Log;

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

    /** How long an opened round may still be answered. */
    public static final long TTL_MS = 120_000L;

    private static final int PER_USER_RANGE = 100_000;

    private ProbeRound() {
    }

    // ------------------------------------------------------------------ decisions

    static boolean isOpen(String armedPackage, long since, String packageName, long now) {
        return packageName != null && packageName.equals(armedPackage)
                && since > 0 && now >= since && now - since <= TTL_MS;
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
        if (service == null) {
            return;
        }
        try {
            boolean written = service.getRemotePreferences(GROUP).edit()
                    .putString(KEY_PACKAGE, packageName)
                    .putLong(KEY_SINCE, System.currentTimeMillis())
                    .commit();
            Log.i(TAG, "armed=" + written + " for " + packageName);
        } catch (Throwable t) {
            Log.w(TAG, "arm failed", t);
        }
    }

    public static void disarm(XposedService service) {
        if (service == null) {
            return;
        }
        try {
            service.getRemotePreferences(GROUP).edit()
                    .remove(KEY_PACKAGE).remove(KEY_SINCE).commit();
        } catch (Throwable t) {
            Log.w(TAG, "disarm failed", t);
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
            return isOpen(remote.getString(KEY_PACKAGE, null), since, packageName,
                    System.currentTimeMillis()) ? since : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }
}
