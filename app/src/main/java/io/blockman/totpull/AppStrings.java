package io.blockman.totpull;

import android.content.Context;

/**
 * Locale-independent access to string resources for classes that have no Context
 * (data models and parsers). Initialized by {@link App}.
 */
public final class AppStrings {
    private static Context sAppCtx;
    private static Context sLocalizedCtx;
    private static String sCachedLocaleTag;

    private AppStrings() {
    }

    public static synchronized void init(Context context) {
        sAppCtx = context == null ? null : context.getApplicationContext();
        sLocalizedCtx = null;
        sCachedLocaleTag = null;
    }

    public static synchronized void refresh() {
        sLocalizedCtx = null;
        sCachedLocaleTag = null;
    }

    private static synchronized Context localizedContext() {
        if (sAppCtx == null) {
            return null;
        }
        String tag = LocaleHelper.current(sAppCtx);
        if (sLocalizedCtx == null || !tag.equals(sCachedLocaleTag)) {
            sLocalizedCtx = LocaleHelper.wrap(sAppCtx);
            sCachedLocaleTag = tag;
        }
        return sLocalizedCtx;
    }

    public static String get(int resId) {
        Context ctx = localizedContext();
        return ctx == null ? "" : ctx.getString(resId);
    }

    public static String get(int resId, Object... args) {
        Context ctx = localizedContext();
        return ctx == null ? "" : ctx.getString(resId, args);
    }
}
