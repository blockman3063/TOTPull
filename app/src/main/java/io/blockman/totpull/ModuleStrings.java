package io.blockman.totpull;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;

import java.util.Locale;

/**
 * String resources for code running inside a hooked host process. The host cannot use
 * {@link AppStrings} directly (that resolves against the host's resources), so this loads
 * the module APK's own resources through the package manager; the locale follows the
 * host process config, which follows the system.
 */
public final class ModuleStrings {
    private static final String MODULE_PKG = "io.blockman.totpull";
    private static Resources sRes;

    private ModuleStrings() {
    }

    public static String get(Context hostContext, String name) {
        if (hostContext == null) {
            return "";
        }
        try {
            if (sRes == null) {
                ApplicationInfo info = hostContext.getPackageManager()
                        .getApplicationInfo(MODULE_PKG, 0);
                sRes = hostContext.getPackageManager().getResourcesForApplication(info);
            }
            int id = sRes.getIdentifier(name, "string", MODULE_PKG);
            if (id != 0) {
                return sRes.getString(id);
            }
        } catch (Throwable ignored) {
            // Fall through: a broken lookup must never break a probe reply.
        }
        return "";
    }

    /**
     * Resolves a string from the module APK, formatting {@code args} when supplied, and falling
     * back to localized defaults when the host process cannot query the module package resources.
     */
    public static String getOrFallback(
            Context hostContext, String name, String fallbackZh, String fallbackEn, Object... args) {
        String pattern = get(hostContext, name);
        if (pattern == null || pattern.isEmpty()) {
            pattern = isChineseLocale() ? fallbackZh : fallbackEn;
        }
        if (args == null || args.length == 0) {
            return pattern;
        }
        try {
            return String.format(Locale.getDefault(), pattern, args);
        } catch (Throwable ignored) {
            return pattern;
        }
    }

    private static boolean isChineseLocale() {
        Locale locale = Locale.getDefault();
        return locale != null && "zh".equalsIgnoreCase(locale.getLanguage());
    }
}
