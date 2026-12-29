package io.blockman.totpull.shell;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dalvik.system.BaseDexClassLoader;

import io.blockman.totpull.HotReloadManager;
import io.blockman.totpull.MainHook;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam;
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam;

/**
 * Tracks libxposed {@link HookHandle} instances (API 102 return type of {@code hook(...)} — there
 * is no separate {@code MethodUnhooker} type in this dependency) and reloads
 * {@link io.blockman.totpull.ReloadableHookEngine} plus {@link io.blockman.totpull.HookCore} from
 * the latest installed TOTPull APK via {@link ChildFirstApkClassLoader}.
 */
public final class ModuleDexReloader {
    private static final String TAG = "TOTPull";
    static final String MODULE_PACKAGE = "io.blockman.totpull";
    private static final String ENGINE_CLASS = "io.blockman.totpull.ReloadableHookEngine";
    private static final String HOOK_CORE_CLASS = "io.blockman.totpull.HookCore";

    private final MainHook module;
    private String targetPackage;
    private ClassLoader targetAppClassLoader;

    private final List<HookHandle> handles = new ArrayList<>();
    private ClassLoader implementationLoader;
    private String loadedApkPath = "";
    private long loadedApkLastUpdate;
    private int generation;

    public ModuleDexReloader(MainHook module) {
        this.module = module;
    }

    private static final String STATE_PACKAGE = "packageName";
    private static final String STATE_CLASS_LOADER = "classLoader";
    private static final String STATE_GENERATION = "generation";

    public void onPackageReady(String packageName, ClassLoader appClassLoader) {
        targetPackage = packageName;
        targetAppClassLoader = appClassLoader;
        ModuleHotReloadHost.attach(this);
        loadGeneration(resolveHostContext(null));
    }

    /**
     * Framework-driven hot reload preparation (libxposed API 102 {@link HotReloadingParam}).
     * Tears down receivers/callbacks owned by the outgoing module ClassLoader and hands boot-safe
     * target metadata to the incoming module instance via {@code setSavedInstanceState}.
     */
    public boolean onFrameworkHotReloading(HotReloadingParam param) {
        Context host = resolveHostContext(null);
        teardownCurrentGeneration(host);
        ModuleHotReloadHost.detach(this);
        if (param != null) {
            HashMap<String, Object> saved = new HashMap<>();
            if (targetPackage != null) {
                saved.put(STATE_PACKAGE, targetPackage);
            }
            if (targetAppClassLoader != null) {
                saved.put(STATE_CLASS_LOADER, targetAppClassLoader);
            }
            saved.put(STATE_GENERATION, generation);
            param.setSavedInstanceState(saved);
        }
        moduleLog("framework hot reloading prepared target=" + targetPackage
                + " generation=" + generation);
        return true;
    }

    /**
     * Framework-driven module hot reload completion (libxposed API 102 {@link HotReloadedParam}).
     * Runs on a fresh {@link MainHook} instance in the new module ClassLoader where
     * {@code onPackageReady} will not be invoked again.
     */
    public void onFrameworkHotReloaded(HotReloadedParam param) {
        Context host = resolveHostContext(null);
        restoreStateFromHotReload(param, host);
        ModuleHotReloadHost.attach(this);

        List<HookHandle> oldHandles = param == null ? null : param.getOldHookHandles();
        int retired = oldHandles == null ? 0 : oldHandles.size();
        moduleLog("framework hot reloaded target=" + targetPackage
                + " retiring hooks=" + retired);
        if (oldHandles != null) {
            for (HookHandle handle : oldHandles) {
                unhookQuietly(handle);
            }
            handles.removeAll(oldHandles);
        }
        if (targetPackage == null || targetAppClassLoader == null) {
            moduleLog("framework hot reload skipped: missing target package or classLoader");
            return;
        }
        if (loadGeneration(host)) {
            if (host != null) {
                rebindApplicationAfterReload(host);
                invokeHookCoreHotReload(host, true);
                sendAck(host);
            }
            moduleLog("framework hot reload complete generation=" + generation
                    + " target=" + targetPackage + " hooks=" + handles.size());
        }
    }

    private void restoreStateFromHotReload(HotReloadedParam param, Context host) {
        if (param != null) {
            Object savedObj = param.getSavedInstanceState();
            if (savedObj instanceof Map<?, ?>) {
                Map<?, ?> saved = (Map<?, ?>) savedObj;
                Object pkg = saved.get(STATE_PACKAGE);
                if (pkg instanceof String && !((String) pkg).isEmpty()) {
                    targetPackage = (String) pkg;
                }
                Object cl = saved.get(STATE_CLASS_LOADER);
                if (cl instanceof ClassLoader) {
                    targetAppClassLoader = (ClassLoader) cl;
                }
                Object gen = saved.get(STATE_GENERATION);
                if (gen instanceof Number) {
                    generation = ((Number) gen).intValue();
                }
            }
        }
        if (host != null) {
            if (targetPackage == null || targetPackage.isEmpty()) {
                targetPackage = host.getPackageName();
            }
            if (targetAppClassLoader == null) {
                targetAppClassLoader = host.getClassLoader();
            }
        }
        if ((targetPackage == null || targetPackage.isEmpty()) && param != null) {
            String proc = param.getProcessName();
            if (proc != null && !proc.isEmpty()) {
                int colon = proc.indexOf(':');
                targetPackage = colon < 0 ? proc : proc.substring(0, colon);
            }
        }
    }

    public boolean performHotReload(Context context) {
        Context app = context.getApplicationContext();
        ModuleApk moduleInfo = resolveModuleApk(app);
        if (moduleInfo == null) {
            moduleLog("hot reload: module apk unknown");
            return invokeHookCoreHotReload(app, false);
        }
        boolean dexChanged = !moduleInfo.sourceDir.equals(loadedApkPath)
                || moduleInfo.lastUpdateTime != loadedApkLastUpdate;
        if (dexChanged) {
            teardownCurrentGeneration(app);
            moduleLog("hot reload: unhook before dex swap");
            unhookAll();
            boolean loaded = loadGeneration(app);
            if (!loaded) {
                moduleLog("hot reload: dex load failed");
                return false;
            }
            rebindApplicationAfterReload(app);
        }
        boolean refreshed = invokeHookCoreHotReload(app, dexChanged);
        if (refreshed || dexChanged) {
            sendAck(app);
        }
        return true;
    }

    private boolean loadGeneration(Context context) {
        ModuleApk apk = resolveModuleApk(context);
        if (apk == null || apk.sourceDir == null) {
            moduleLog("load generation: module apk unknown");
            return false;
        }
        try {
            ClassLoader parent = module.getClass().getClassLoader();
            implementationLoader = selectImplementationLoader(apk, parent);
            moduleLog("implementation loader="
                    + implementationLoader.getClass().getSimpleName() + " apk=" + apk.sourceDir);
            Class<?> engineClass = implementationLoader.loadClass(ENGINE_CLASS);
            Constructor<?> ctor = engineClass.getConstructor(XposedModule.class);
            Object engine = ctor.newInstance(module);
            Method install = engineClass.getMethod("install", String.class, ClassLoader.class);
            @SuppressWarnings("unchecked")
            List<HookHandle> installed = (List<HookHandle>) install.invoke(
                    engine, targetPackage, targetAppClassLoader);
            handles.clear();
            if (installed != null) {
                handles.addAll(installed);
            }
            loadedApkPath = apk.sourceDir;
            loadedApkLastUpdate = apk.lastUpdateTime;
            generation++;
            moduleLog("loaded generation=" + generation + " apk=" + loadedApkPath
                    + " hooks=" + handles.size());
            return true;
        } catch (Throwable t) {
            moduleLog("load generation failed: " + t);
            return false;
        }
    }

    private void teardownCurrentGeneration(Context context) {
        invokeHookCoreTeardown(context);
    }

    private void invokeHookCoreTeardown(Context context) {
        if (implementationLoader == null) {
            return;
        }
        try {
            Class<?> hookCore = implementationLoader.loadClass(HOOK_CORE_CLASS);
            Method teardown = hookCore.getMethod("teardown", Context.class);
            teardown.invoke(null, context);
        } catch (Throwable t) {
            moduleLog("HookCore.teardown failed: " + t);
        }
    }

    private void rebindApplicationAfterReload(Context context) {
        if (!(context.getApplicationContext() instanceof Application)) {
            return;
        }
        Application application = (Application) context.getApplicationContext();
        invokeHookCoreOnApplication(application);
    }

    private void invokeHookCoreOnApplication(Application application) {
        ClassLoader loader = implementationLoader;
        if (loader == null || targetPackage == null) {
            return;
        }
        try {
            Class<?> hookCore = loader.loadClass(HOOK_CORE_CLASS);
            Method onApp = hookCore.getMethod("onApplication", Context.class, String.class,
                    String.class);
            Class<?> engine = loader.loadClass(ENGINE_CLASS);
            Method targetLabel = engine.getMethod("targetLabel", String.class);
            String label = String.valueOf(targetLabel.invoke(null, targetPackage));
            onApp.invoke(null, application, targetPackage, label);
        } catch (Throwable t) {
            moduleLog("HookCore.onApplication rebind failed: " + t);
        }
    }

    private boolean invokeHookCoreHotReload(Context context, boolean dexChanged) {
        ClassLoader loader = implementationLoader;
        if (loader == null) {
            return false;
        }
        try {
            Class<?> hookCore = loader.loadClass(HOOK_CORE_CLASS);
            Method hotReload = hookCore.getMethod("handleHotReload", Context.class);
            hotReload.invoke(null, context);
            moduleLog("HookCore.handleHotReload ok dexChanged=" + dexChanged);
            return true;
        } catch (Throwable t) {
            moduleLog("HookCore.handleHotReload failed: " + t);
            return false;
        }
    }

    private void sendAck(Context context) {
        if (targetPackage == null) {
            return;
        }
        try {
            Intent ack = new Intent(HotReloadManager.ACTION_HOT_RELOAD_ACK);
            ack.setPackage(MODULE_PACKAGE);
            ack.putExtra(HotReloadManager.EXTRA_SOURCE_PACKAGE, targetPackage);
            ack.putExtra(HotReloadManager.EXTRA_RELOAD_GENERATION, generation);
            ack.putExtra(HotReloadManager.EXTRA_MODULE_LAST_UPDATE, loadedApkLastUpdate);
            context.sendBroadcast(ack);
            moduleLog("hot reload ACK generation=" + generation + " target=" + targetPackage);
        } catch (Throwable t) {
            moduleLog("ack failed: " + t);
        }
    }

    private ModuleApk resolveModuleApk(Context context) {
        try {
            ApplicationInfo moduleInfo = module.getModuleApplicationInfo();
            if (moduleInfo != null && moduleInfo.sourceDir != null) {
                return new ModuleApk(
                        moduleInfo.sourceDir, new File(moduleInfo.sourceDir).lastModified());
            }
        } catch (Throwable ignored) {
        }
        Context host = resolveHostContext(context);
        if (host != null) {
            try {
                PackageManager pm = host.getPackageManager();
                PackageInfo pkg = pm.getPackageInfo(MODULE_PACKAGE, 0);
                ApplicationInfo info = pkg.applicationInfo;
                return new ModuleApk(info.sourceDir, pkg.lastUpdateTime);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        String path = apkPathFromClassLoader(module.getClass().getClassLoader());
        if (path == null) {
            return null;
        }
        return new ModuleApk(path, new File(path).lastModified());
    }

    /**
     * ART/OEM builds reject custom {@link ChildFirstApkClassLoader}; {@link DelegateLastClassLoader}
     * loads updated module bytecode from disk while resolving libxposed types from the parent.
     */
  /**
     * Prefer the framework module {@link ClassLoader} when it already owns the reloadable classes.
     * A secondary APK {@link ClassLoader} is used only when the installed module APK changed and
     * we must bypass stale DEX cached on the parent.
     */
    private ClassLoader selectImplementationLoader(ModuleApk apk, ClassLoader parent) {
        boolean apkChanged = !apk.sourceDir.equals(loadedApkPath)
                || apk.lastUpdateTime != loadedApkLastUpdate;
        if (!apkChanged) {
            try {
                parent.loadClass(ENGINE_CLASS);
                moduleLog("using framework module ClassLoader (apk unchanged)");
                return parent;
            } catch (ClassNotFoundException ignored) {
            }
        }
        if (loadedApkPath.isEmpty()) {
            try {
                parent.loadClass(ENGINE_CLASS);
                moduleLog("using framework module ClassLoader (initial generation)");
                return parent;
            } catch (ClassNotFoundException ignored) {
            }
        }
        moduleLog("creating APK implementation ClassLoader apkChanged=" + apkChanged);
        return createImplementationLoader(apk.sourceDir, parent);
    }

    private static ClassLoader createImplementationLoader(String apkPath, ClassLoader parent) {
        if (Build.VERSION.SDK_INT >= 27) {
            return new ApkImplementationClassLoader(apkPath, parent);
        }
        return new ChildFirstApkClassLoader(apkPath, parent);
    }

    private static Context resolveHostContext(Context context) {
        if (context != null) {
            return context.getApplicationContext();
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method current = at.getDeclaredMethod("currentApplication");
            current.setAccessible(true);
            Object app = current.invoke(null);
            if (app instanceof Context) {
                return ((Context) app).getApplicationContext();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static String apkPathFromClassLoader(ClassLoader loader) {
        ClassLoader current = loader;
        while (current != null) {
            if (current instanceof BaseDexClassLoader) {
                try {
                    java.lang.reflect.Method getPath = BaseDexClassLoader.class
                            .getDeclaredMethod("getPath");
                    return (String) getPath.invoke(current);
                } catch (Throwable ignored) {
                    return null;
                }
            }
            current = current.getParent();
        }
        return null;
    }

    private static final class ModuleApk {
        final String sourceDir;
        final long lastUpdateTime;

        ModuleApk(String sourceDir, long lastUpdateTime) {
            this.sourceDir = sourceDir;
            this.lastUpdateTime = lastUpdateTime;
        }
    }

    private void unhookAll() {
        for (HookHandle handle : new ArrayList<>(handles)) {
            unhookQuietly(handle);
        }
        handles.clear();
    }

    private static void unhookQuietly(HookHandle handle) {
        if (handle == null) {
            return;
        }
        try {
            handle.unhook();
        } catch (Throwable ignored) {
        }
    }

    private void moduleLog(String msg) {
        module.log(Log.INFO, TAG, msg);
    }
}