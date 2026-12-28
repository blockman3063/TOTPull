package io.blockman.totpull;

import io.github.libxposed.service.XposedService;

/**
 * Proof that an Xposed framework is attached to this module.
 *
 * <p>LSPosed refuses to let a module hook its own package, so {@link MainHook} never runs inside
 * {@code io.blockman.totpull}. The live signal is {@link XposedService}: when LSPosed binds the
 * module, {@link App} records the service here and the settings page can report readiness without
 * waiting for a target-app probe.
 *
 * <p>Deliberately root-free: the flag lives in this process, so reading it needs no {@code su},
 * no snapshot and no cooperation from the target app. That matters because a module can be
 * perfectly healthy while this app has no root at all (LSPatch, or root denied for us).
 *
 * <p>False is not proof of absence. Under LSPatch only the patched target app is injected, so the
 * service may never bind even though extraction still works - which is why the info page also
 * reports target-side readiness from a successful probe.
 */
public final class HookStatus {
    /**
     * Set when {@link XposedService} binds, so the copy of this class that the app actually reads
     * reflects framework attachment even though LSPosed will not inject this package.
     */
    public static volatile boolean ACTIVE = false;

    /** Xposed API version reported by the framework, 0 when unknown. */
    public static volatile int API = 0;

    /** Framework display name from {@link XposedService#getFrameworkName()}, empty when unbound. */
    public static volatile String FRAMEWORK = "";

    /** Live service binder, or null when the framework is not attached. */
    public static volatile XposedService SERVICE = null;

    private HookStatus() {
    }

    public static boolean isActive() {
        return ACTIVE;
    }

    /** Records a successful framework bind from {@link App}. */
    public static void onServiceBind(XposedService service) {
        SERVICE = service;
        ACTIVE = true;
        API = service.getApiVersion();
        String name = service.getFrameworkName();
        FRAMEWORK = name == null ? "" : name;
    }

    /** Drops the live binder after the framework disconnects. */
    public static void onServiceDied() {
        SERVICE = null;
        ACTIVE = false;
        API = 0;
        FRAMEWORK = "";
    }
}
