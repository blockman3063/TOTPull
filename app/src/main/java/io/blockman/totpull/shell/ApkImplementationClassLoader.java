package io.blockman.totpull.shell;

import dalvik.system.DelegateLastClassLoader;

/**
 * Loads reloadable module bytecode from the installed APK while resolving libxposed API types and
 * the stable shell on the LSPosed parent {@link ClassLoader}.
 */
public final class ApkImplementationClassLoader extends ClassLoader {

    private final DelegateLastClassLoader apkLoader;

    public ApkImplementationClassLoader(String apkPath, ClassLoader parent) {
        super(parent);
        apkLoader = new DelegateLastClassLoader(apkPath, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (ChildFirstApkClassLoader.shouldDelegateToParent(name)) {
            return getParent().loadClass(name);
        }
        Class<?> loaded = apkLoader.loadClass(name);
        if (resolve) {
            resolveClass(loaded);
        }
        return loaded;
    }
}