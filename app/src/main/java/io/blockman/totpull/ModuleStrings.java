package io.blockman.totpull;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

/**
 * String resources for code running inside a hooked host process. The host cannot use
 * {@link AppStrings} directly (that resolves against the host's resources), so this loads
 * the module APK's own resources through the package manager and honors TOTPull's per-app
 * language override when supplied.
 */
public final class ModuleStrings {
    private static final String MODULE_PKG = "io.blockman.totpull";
    private static volatile String sLocaleOverride = "";
    private static Resources sCachedRes;
    private static String sCachedResKey;

    private ModuleStrings() {
    }

    /** Values: "" = follow system locale, "en", "zh-CN". */
    public static void setLocaleOverride(String tag) {
        String normalized = normalizeTag(tag);
        if (!normalized.equals(sLocaleOverride)) {
            sLocaleOverride = normalized;
            synchronized (ModuleStrings.class) {
                sCachedRes = null;
                sCachedResKey = null;
            }
        }
    }

    public static String getLocaleOverride() {
        return sLocaleOverride;
    }

    public static String get(Context hostContext, String name) {
        if (hostContext == null || name == null || name.isEmpty()) {
            return "";
        }
        try {
            Resources res = resolveResources(hostContext, sLocaleOverride);
            if (res == null) {
                return "";
            }
            int id = res.getIdentifier(name, "string", MODULE_PKG);
            if (id != 0) {
                return res.getString(id);
            }
        } catch (Throwable ignored) {
            // Fall through: a broken lookup must never break a probe reply.
        }
        return "";
    }

    private static Resources resolveResources(Context hostContext, String overrideTag) {
        String tag = normalizeTag(overrideTag);
        Locale sys = Locale.getDefault();
        String cacheKey = tag + "|" + (sys == null ? "" : sys.toLanguageTag());
        synchronized (ModuleStrings.class) {
            if (sCachedRes != null && cacheKey.equals(sCachedResKey)) {
                return sCachedRes;
            }
        }
        Resources loaded = loadResources(hostContext, tag);
        if (loaded != null) {
            synchronized (ModuleStrings.class) {
                sCachedRes = loaded;
                sCachedResKey = cacheKey;
            }
        }
        return loaded;
    }

    private static Resources loadResources(Context hostContext, String tag) {
        try {
            Context moduleCtx = hostContext.createPackageContext(MODULE_PKG, 0);
            if (tag.isEmpty()) {
                return moduleCtx.getResources();
            }
            Configuration config = new Configuration(moduleCtx.getResources().getConfiguration());
            config.setLocale(Locale.forLanguageTag(tag));
            return moduleCtx.createConfigurationContext(config).getResources();
        } catch (Throwable ignored) {
            // Under Android 11+ package visibility restrictions this is expected to fail; when an
            // explicit override is active, never fall back to unlocalized system resources.
            if (!tag.isEmpty()) {
                return null;
            }
        }
        try {
            ApplicationInfo info = hostContext.getPackageManager()
                    .getApplicationInfo(MODULE_PKG, 0);
            return hostContext.getPackageManager().getResourcesForApplication(info);
        } catch (Throwable ignored) {
            return null;
        }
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
            return String.format(effectiveLocale(), pattern, args);
        } catch (Throwable ignored) {
            return pattern;
        }
    }

    static boolean isChineseLocale() {
        return isChineseLocale(sLocaleOverride, Locale.getDefault());
    }

    static boolean isChineseLocale(String overrideTag, Locale systemLocale) {
        String tag = normalizeTag(overrideTag);
        if (!tag.isEmpty()) {
            Locale override = Locale.forLanguageTag(tag);
            String lang = override.getLanguage();
            if (!lang.isEmpty()) {
                return "zh".equalsIgnoreCase(lang);
            }
            return tag.toLowerCase(Locale.ROOT).startsWith("zh");
        }
        return systemLocale != null && "zh".equalsIgnoreCase(systemLocale.getLanguage());
    }

    static Locale effectiveLocale() {
        return effectiveLocale(sLocaleOverride, Locale.getDefault());
    }

    static Locale effectiveLocale(String overrideTag, Locale systemLocale) {
        String tag = normalizeTag(overrideTag);
        if (!tag.isEmpty()) {
            Locale override = Locale.forLanguageTag(tag);
            if (!override.getLanguage().isEmpty()) {
                return override;
            }
        }
        return systemLocale != null ? systemLocale : Locale.ROOT;
    }

    static String normalizeTag(String tag) {
        return tag == null ? "" : tag.trim();
    }
}
