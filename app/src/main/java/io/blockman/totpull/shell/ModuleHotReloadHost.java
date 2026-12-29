package io.blockman.totpull.shell;

import android.content.Context;

/**
 * Stable bridge from reloadable {@link io.blockman.totpull.HookCore} bytecode into the thin
 * {@link io.blockman.totpull.MainHook} shell that owns hook handles and DEX class loaders.
 */
public final class ModuleHotReloadHost {

    private static volatile ModuleDexReloader active;

    private ModuleHotReloadHost() {
    }

    public static void attach(ModuleDexReloader reloader) {
        active = reloader;
    }

    public static void detach(ModuleDexReloader reloader) {
        if (active == reloader) {
            active = null;
        }
    }

    /**
     * @return true when a dex reload (or cache-only refresh) ran in this process
     */
    public static boolean dispatchHotReload(Context context) {
        ModuleDexReloader reloader = active;
        if (reloader == null || context == null) {
            return false;
        }
        return reloader.performHotReload(context);
    }
}