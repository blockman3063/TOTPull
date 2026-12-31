package io.blockman.totpull;

import android.util.Log;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.libxposed.service.XposedService;

/**
 * What the Xposed framework says about this module, asked live.
 *
 * <p>LSPosed refuses to let a module hook its own package, so {@link MainHook} never runs inside
 * {@code io.blockman.totpull}. The signal is {@link XposedService} instead: the framework binds it
 * to the module app, {@link App} records it here, and it also answers which apps the user ticked.
 *
 * <p>Two questions that must not be mixed up: {@link #isServiceBound} is about the framework,
 * {@link #isPackageInScope} about one source app. An enabled module still never loads into an app
 * outside its scope, so only the latter may enable an import.
 */
public final class HookStatus {
    private static final String TAG = "TOTPull";

    /** Xposed API version reported by the framework, 0 when unknown. */
    public static volatile int API = 0;

    /** Framework display name from {@link XposedService#getFrameworkName()}, empty when unbound. */
    public static volatile String FRAMEWORK = "";

    /** Live service binder, or null when the framework is not attached. */
    public static volatile XposedService SERVICE = null;

    /** Last scope written to the log, so that repeated queries do not flood it. */
    private static volatile Set<String> loggedScope;

    private HookStatus() {
    }

    /** True while the framework has this module enabled and attached. */
    public static boolean isServiceBound() {
        return SERVICE != null;
    }

    public static boolean isActive() {
        return isServiceBound();
    }

    /**
     * Packages currently ticked for this module in the framework's manager. Never cached: the user
     * edits the list in another app. Empty when the framework is absent or stopped answering.
     */
    public static Set<String> getScopedPackages() {
        XposedService service = SERVICE;
        if (service == null) {
            return Collections.emptySet();
        }
        try {
            List<String> scope = service.getScope();
            Set<String> packages = scope == null
                    ? Collections.emptySet() : new LinkedHashSet<>(scope);
            if (!packages.equals(loggedScope)) {
                loggedScope = packages;
                Log.i(TAG, "XposedService scope=" + packages);
            }
            return packages;
        } catch (Throwable t) {
            // The framework can die between the check above and the call.
            Log.w(TAG, "scope unavailable", t);
            return Collections.emptySet();
        }
    }

    /** True only when the framework is attached and this very app is in the module's scope. */
    public static boolean isPackageInScope(String packageName) {
        return packageName != null && getScopedPackages().contains(packageName);
    }

    /**
     * Asks the framework to add {@code packages} to this module's scope.
     * Returns false when the service is unbound or the request cannot be sent.
     */
    public static boolean requestScopeForPackages(
            List<String> packages, XposedService.OnScopeEventListener listener) {
        XposedService service = SERVICE;
        if (service == null || packages == null || packages.isEmpty() || listener == null) {
            return false;
        }
        try {
            service.requestScope(packages, listener);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "requestScope failed", t);
            return false;
        }
    }

    /**
     * Drops one package from this module's scope. Returns false when the service is
     * unbound, the package is empty, or the framework rejects the call.
     */
    public static boolean removeScopeForPackage(String packageName) {
        XposedService service = SERVICE;
        if (service == null || packageName == null || packageName.isEmpty()) {
            return false;
        }
        try {
            service.removeScope(Collections.singletonList(packageName));
            loggedScope = null;
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "removeScope failed", t);
            return false;
        }
    }

    /** Records a successful framework bind from {@link App}. */
    public static void onServiceBind(XposedService service) {
        SERVICE = service;
        API = service.getApiVersion();
        String name = service.getFrameworkName();
        FRAMEWORK = name == null ? "" : name;
    }

    /** Drops the binder after the framework disconnects, unless a newer one replaced it. */
    public static void onServiceDied(XposedService service) {
        if (SERVICE != service) {
            return;
        }
        SERVICE = null;
        API = 0;
        FRAMEWORK = "";
        loggedScope = null;
    }

    /** Forces the next scope query to log again; used after hot reload. */
    static void refreshScopeLogging() {
        loggedScope = null;
    }
}
