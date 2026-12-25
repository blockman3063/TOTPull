package io.blockman.totpull.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Persistent application appearance, privacy, and UX preferences stored in "app_prefs".
 */
public final class AppPrefs {
    private static final String PREFS = "app_prefs";

    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_DYNAMIC_COLOR = "dynamic_color";
    private static final String KEY_AMOLED_DARK = "amoled_dark";
    private static final String KEY_HIDE_CODES = "hide_codes";
    private static final String KEY_NEXT_CODE_PREVIEW = "next_code_preview";
    private static final String KEY_SECURE_SCREEN = "secure_screen";
    private static final String KEY_HAPTIC_FEEDBACK = "haptic_feedback";

    private AppPrefs() {
    }

    public static boolean supportsDynamicColor() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    public static String themeMode(Context context) {
        String value = prefs(context).getString(KEY_THEME_MODE, THEME_SYSTEM);
        return sanitizeThemeMode(value);
    }

    public static void setThemeMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_THEME_MODE, sanitizeThemeMode(mode)).apply();
    }

    public static int nightMode(Context context) {
        String mode = themeMode(context);
        if (THEME_LIGHT.equals(mode)) {
            return AppCompatDelegate.MODE_NIGHT_NO;
        }
        if (THEME_DARK.equals(mode)) {
            return AppCompatDelegate.MODE_NIGHT_YES;
        }
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }

    public static boolean dynamicColor(Context context) {
        return prefs(context).getBoolean(KEY_DYNAMIC_COLOR, supportsDynamicColor());
    }

    public static void setDynamicColor(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply();
    }

    public static boolean amoledDark(Context context) {
        return prefs(context).getBoolean(KEY_AMOLED_DARK, false);
    }

    public static void setAmoledDark(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AMOLED_DARK, enabled).apply();
    }

    public static boolean hideCodes(Context context) {
        return prefs(context).getBoolean(KEY_HIDE_CODES, false);
    }

    public static void setHideCodes(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_HIDE_CODES, enabled).apply();
    }

    public static boolean nextCodePreview(Context context) {
        return prefs(context).getBoolean(KEY_NEXT_CODE_PREVIEW, true);
    }

    public static void setNextCodePreview(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_NEXT_CODE_PREVIEW, enabled).apply();
    }

    public static boolean secureScreen(Context context) {
        return prefs(context).getBoolean(KEY_SECURE_SCREEN, false);
    }

    public static void setSecureScreen(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_SECURE_SCREEN, enabled).apply();
    }

    public static boolean hapticFeedback(Context context) {
        return prefs(context).getBoolean(KEY_HAPTIC_FEEDBACK, true);
    }

    public static void setHapticFeedback(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_HAPTIC_FEEDBACK, enabled).apply();
    }

    private static String sanitizeThemeMode(String value) {
        if (THEME_LIGHT.equals(value) || THEME_DARK.equals(value) || THEME_SYSTEM.equals(value)) {
            return value;
        }
        return THEME_SYSTEM;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
