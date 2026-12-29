package io.blockman.totpull;

import android.util.Log;

import io.blockman.totpull.shell.ModuleDexReloader;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam;
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * Stable libxposed API 102 entry ({@code io.github.libxposed:api:102.0.0}). Hook handles and DEX
 * reload logic live in {@link io.blockman.totpull.shell.ModuleDexReloader}; installable hooks live
 * in {@link ReloadableHookEngine} loaded child-first from the current module APK.
 */
public class MainHook extends XposedModule {
    private static final String TAG = "TOTPull";

    private final ModuleDexReloader reloader = new ModuleDexReloader(this);

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        moduleLog("module loaded in " + param.getProcessName() + ", api=" + getApiVersion());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        String pkg = param.getPackageName();
        if (!ReloadableHookEngine.isTargetPackage(pkg)) {
            return;
        }
        moduleLog("package ready " + pkg);
        reloader.onPackageReady(pkg, param.getClassLoader());
    }

    @Override
    public boolean onHotReloading(HotReloadingParam param) {
        moduleLog("framework hot reloading");
        return reloader.onFrameworkHotReloading(param);
    }

    @Override
    public void onHotReloaded(HotReloadedParam param) {
        reloader.onFrameworkHotReloaded(param);
    }

    private void moduleLog(String msg) {
        log(Log.INFO, TAG, msg);
    }
}