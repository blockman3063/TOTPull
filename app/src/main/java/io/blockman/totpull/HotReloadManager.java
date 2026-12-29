package io.blockman.totpull;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Coordinates a full hot reload: refresh local capability/vault state in TOTPull and wake every
 * scoped target process to drop stale module caches and re-announce readiness.
 */
public final class HotReloadManager {
    private static final String TAG = "HotReload";

    /** Package-targeted broadcast handled inside each injected source app ({@link HookCore}). */
    public static final String ACTION_HOT_RELOAD = "io.blockman.totpull.action.HOT_RELOAD";

    private HotReloadManager() {
    }

    /**
     * Packages that should receive {@link #ACTION_HOT_RELOAD}: LSPosed scope intersected with
     * installed apps. Stable sort for UI and tests.
     */
    public static List<String> planBroadcastTargets(Set<String> scopedPackages,
                                                    PackageInstallCheck installCheck) {
        if (scopedPackages == null || scopedPackages.isEmpty()) {
            return Collections.emptyList();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        ArrayList<String> sorted = new ArrayList<>(scopedPackages);
        Collections.sort(sorted);
        for (String pkg : sorted) {
            if (pkg == null || pkg.isEmpty()) {
                continue;
            }
            if (installCheck != null && !installCheck.isInstalled(pkg)) {
                continue;
            }
            out.add(pkg);
        }
        return new ArrayList<>(out);
    }

    public static List<String> planBroadcastTargets(Context context) {
        return planBroadcastTargets(HookStatus.getScopedPackages(),
                pkg -> isPackageInstalled(context, pkg));
    }

    public static void sendHotReloadBroadcasts(Context context, List<String> targetPackages) {
        if (context == null || targetPackages == null || targetPackages.isEmpty()) {
            return;
        }
        for (String pkg : targetPackages) {
            try {
                Intent intent = new Intent(ACTION_HOT_RELOAD);
                intent.setPackage(pkg);
                context.sendBroadcast(intent);
                Log.i(TAG, "HOT_RELOAD -> " + pkg);
            } catch (Throwable t) {
                Log.w(TAG, "HOT_RELOAD failed for " + pkg, t);
            }
        }
    }

    public static void sendHotReloadBroadcasts(Context context) {
        sendHotReloadBroadcasts(context, planBroadcastTargets(context));
    }

    /** Clears in-app probe/import scratch state without touching the vault file. */
    public static void clearInAppProbeCaches(Context context) {
        Capabilities.invalidateRootShell();
        Capabilities.lastDiagnostic = "";
        ProbeRound.disarm(HookStatus.SERVICE);
        if (context != null) {
            ProbeReceiver.clearPending(context.getApplicationContext());
        }
        HookStatus.refreshScopeLogging();
    }

    private static boolean isPackageInstalled(Context context, String packageName) {
        try {
            context.getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException missing) {
            return false;
        }
    }

    /** Injectable installed check for unit tests. */
    public interface PackageInstallCheck {
        boolean isInstalled(String packageName);
    }
}