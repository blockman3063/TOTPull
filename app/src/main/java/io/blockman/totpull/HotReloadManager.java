package io.blockman.totpull;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.XposedService;

/**
 * Coordinates a full hot reload: refreshes local capability/vault state in TOTPull and triggers
 * libxposed API 102 {@link XposedService#hotReloadModule} on every running target process (with
 * broadcast fallback for frameworks that do not support API 102 hot reload).
 */
public final class HotReloadManager {
    private static final String TAG = "HotReload";

    /** Package-targeted broadcast handled inside each injected source app ({@link HookCore}). */
    public static final String ACTION_HOT_RELOAD = "io.blockman.totpull.action.HOT_RELOAD";
    /** Sent from a scoped process back to TOTPull after a successful DEX/cache reload. */
    public static final String ACTION_HOT_RELOAD_ACK = "io.blockman.totpull.action.HOT_RELOAD_ACK";

    public static final String EXTRA_SOURCE_PACKAGE = "source_package";
    public static final String EXTRA_RELOAD_GENERATION = "reload_generation";
    public static final String EXTRA_MODULE_LAST_UPDATE = "module_last_update";

    private static final long SERVICE_RELOAD_TIMEOUT_MS = 5_000L;
    private static final long ACK_WAIT_MS = 2_000L;
    private static final int PER_USER_RANGE = 100_000;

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

    public static final class HotReloadResult {
        public final int targetCount;
        public final int ackCount;

        HotReloadResult(int targetCount, int ackCount) {
            this.targetCount = targetCount;
            this.ackCount = ackCount;
        }
    }

    /**
     * Triggers libxposed API 102 {@link XposedService#hotReloadModule} for every running hooked
     * process first, then falls back to {@link #ACTION_HOT_RELOAD} broadcasts for any remaining
     * scoped packages not reloaded by the framework.
     */
    public static HotReloadResult sendAndCollectAcks(Context context) {
        Context app = context.getApplicationContext();
        List<String> scopedTargets = planBroadcastTargets(app);
        Set<String> reloadedPackages = ConcurrentHashMap.newKeySet();

        hotReloadViaFrameworkService(reloadedPackages);

        List<String> fallbackTargets = new ArrayList<>();
        for (String pkg : scopedTargets) {
            if (!reloadedPackages.contains(pkg)) {
                fallbackTargets.add(pkg);
            }
        }
        if (!fallbackTargets.isEmpty()) {
            sendBroadcastsAndCollectAcks(app, fallbackTargets, reloadedPackages);
        }

        int total = Math.max(scopedTargets.size(), reloadedPackages.size());
        return new HotReloadResult(total, reloadedPackages.size());
    }

    /**
     * Attempts an in-place libxposed API 102 hot reload for a single running target package when
     * its loaded module is stale, avoiding a destructive {@code force-stop} whenever possible.
     *
     * @return true when the target's main process was hot-reloaded successfully
     */
    public static boolean hotReloadTargetIfStale(XposedService service, String packageName) {
        if (service == null || packageName == null || packageName.isEmpty()
                || HookStatus.API < XposedService.API_102) {
            return false;
        }
        try {
            int myUserId = Process.myUid() / PER_USER_RANGE;
            List<HookedTarget> running = service.getRunningTargets();
            if (running == null || running.isEmpty()) {
                return false;
            }
            HookedTarget match = null;
            for (HookedTarget target : running) {
                if (target == null) {
                    continue;
                }
                if (packageName.equals(target.getProcessName())
                        && target.getUid() / PER_USER_RANGE == myUserId) {
                    if (target.getState() == HookedTarget.State.UP_TO_DATE) {
                        return false;
                    }
                    match = target;
                    break;
                }
            }
            if (match == null) {
                return false;
            }
            CountDownLatch latch = new CountDownLatch(1);
            AtomicBoolean ok = new AtomicBoolean(false);
            Bundle extras = new Bundle();
            extras.putString("reason", "probe_stale");
            Log.i(TAG, "requesting framework hotReloadModule for stale " + packageName
                    + " pid=" + match.getPid() + " state=" + match.getState());
            service.hotReloadModule(match, extras, (target, result) -> {
                io.github.libxposed.service.HotReloadResult.Status status =
                        result == null ? null : result.status();
                String msg = result == null ? "" : result.message();
                Log.i(TAG, "hotReloadModule(" + packageName + ") -> " + status + " " + msg);
                if (status == io.github.libxposed.service.HotReloadResult.Status.SUCCEEDED) {
                    ok.set(true);
                }
                latch.countDown();
            });
            latch.await(SERVICE_RELOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            return ok.get();
        } catch (Throwable t) {
            Log.w(TAG, "hotReloadTargetIfStale failed for " + packageName, t);
            return false;
        }
    }

    private static void hotReloadViaFrameworkService(Set<String> reloadedPackages) {
        XposedService service = HookStatus.SERVICE;
        if (service == null || HookStatus.API < XposedService.API_102) {
            return;
        }
        List<HookedTarget> running;
        try {
            running = service.getRunningTargets();
        } catch (Throwable t) {
            Log.w(TAG, "getRunningTargets failed", t);
            return;
        }
        if (running == null || running.isEmpty()) {
            Log.i(TAG, "framework hotReloadModule: no running hooked targets");
            return;
        }
        CountDownLatch latch = new CountDownLatch(running.size());
        Bundle extras = new Bundle();
        extras.putString("reason", "manual_hot_reload");
        for (HookedTarget target : running) {
            if (target == null) {
                latch.countDown();
                continue;
            }
            final String proc = target.getProcessName();
            final String pkg = basePackageName(proc);
            try {
                Log.i(TAG, "framework hotReloadModule -> " + proc
                        + " pid=" + target.getPid() + " state=" + target.getState());
                service.hotReloadModule(target, extras, (reloadedTarget, result) -> {
                    io.github.libxposed.service.HotReloadResult.Status status =
                            result == null ? null : result.status();
                    String msg = result == null ? "" : result.message();
                    Log.i(TAG, "framework hotReloadModule result " + proc
                            + " -> " + status + " " + msg);
                    if (status == io.github.libxposed.service.HotReloadResult.Status.SUCCEEDED
                            && !pkg.isEmpty()) {
                        reloadedPackages.add(pkg);
                    }
                    latch.countDown();
                });
            } catch (Throwable t) {
                Log.w(TAG, "framework hotReloadModule failed for " + proc, t);
                latch.countDown();
            }
        }
        try {
            latch.await(SERVICE_RELOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sendBroadcastsAndCollectAcks(
            Context app, List<String> targets, Set<String> acks) {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (intent == null || !ACTION_HOT_RELOAD_ACK.equals(intent.getAction())) {
                    return;
                }
                String source = intent.getStringExtra(EXTRA_SOURCE_PACKAGE);
                if (source != null && !source.isEmpty()) {
                    acks.add(source);
                }
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_HOT_RELOAD_ACK);
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            app.registerReceiver(receiver, filter);
        }
        try {
            sendHotReloadBroadcasts(app, targets);
            try {
                Thread.sleep(ACK_WAIT_MS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        } finally {
            try {
                app.unregisterReceiver(receiver);
            } catch (Throwable ignored) {
            }
        }
    }

    static String basePackageName(String processName) {
        if (processName == null) {
            return "";
        }
        int colon = processName.indexOf(':');
        return colon < 0 ? processName : processName.substring(0, colon);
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