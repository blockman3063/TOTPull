package io.blockman.totpull.shell;

import dalvik.system.PathClassLoader;

/**
 * Loads module implementation bytecode child-first so an updated TOTPull APK's DEX replaces
 * classes already cached on the framework's initial {@link ClassLoader}.
 */
public final class ChildFirstApkClassLoader extends PathClassLoader {

    public ChildFirstApkClassLoader(String apkPath, ClassLoader parent) {
        super(apkPath, null, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (shouldDelegateToParent(name)) {
            return super.loadClass(name, resolve);
        }
        Class<?> loaded = findLoadedClass(name);
        if (loaded != null) {
            return loaded;
        }
        try {
            Class<?> found = findClass(name);
            if (resolve) {
                resolveClass(found);
            }
            return found;
        } catch (ClassNotFoundException missing) {
            return super.loadClass(name, resolve);
        }
    }

    /** Shared with JVM unit tests. */
    public static boolean shouldDelegateToParent(String name) {
        if (name == null || name.isEmpty()) {
            return true;
        }
        if (name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("android.")
                || name.startsWith("androidx.")
                || name.startsWith("dalvik.")
                || name.startsWith("libcore.")
                || name.startsWith("com.android.")
                || name.startsWith("io.github.libxposed.")) {
            return true;
        }
        if ("io.blockman.totpull.MainHook".equals(name)) {
            return true;
        }
        return name.startsWith("io.blockman.totpull.shell.");
    }
}