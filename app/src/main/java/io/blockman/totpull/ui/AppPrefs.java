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

    public static final long APP_LOCK_TIMEOUT_IMMEDIATE_MS = 0L;
    public static final long APP_LOCK_TIMEOUT_30S_MS = 30_000L;
    public static final long APP_LOCK_TIMEOUT_60S_MS = 60_000L;
    public static final long APP_LOCK_TIMEOUT_300S_MS = 300_000L;
    public static final long APP_LOCK_TIMEOUT_DEFAULT_MS = APP_LOCK_TIMEOUT_60S_MS;

    public static final long CLIPBOARD_CLEAR_OFF_MS = 0L;
    public static final long CLIPBOARD_CLEAR_30S_MS = 30_000L;
    public static final long CLIPBOARD_CLEAR_60S_MS = 60_000L;
    public static final long CLIPBOARD_CLEAR_DEFAULT_MS = CLIPBOARD_CLEAR_30S_MS;

    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_DYNAMIC_COLOR = "dynamic_color";
    private static final String KEY_AMOLED_DARK = "amoled_dark";
    private static final String KEY_HIDE_CODES = "hide_codes";
    private static final String KEY_NEXT_CODE_PREVIEW = "next_code_preview";
    private static final String KEY_SECURE_SCREEN = "secure_screen";
    private static final String KEY_HAPTIC_FEEDBACK = "haptic_feedback";
    private static final String KEY_APP_LOCK_ENABLED = "app_lock_enabled";
    private static final String KEY_APP_LOCK_PIN_HASH = "app_lock_pin_hash";
    private static final String KEY_APP_LOCK_PIN_SALT = "app_lock_pin_salt";
    private static final String KEY_APP_LOCK_BIOMETRIC = "app_lock_biometric";
    private static final String KEY_APP_LOCK_TIMEOUT_MS = "app_lock_timeout_ms";
    private static final String KEY_APP_LOCK_FAILED_ATTEMPTS = "app_lock_failed_attempts";
    private static final String KEY_APP_LOCK_LOCKOUT_UNTIL_MS = "app_lock_lockout_until_ms";
    private static final String KEY_LAST_ENCRYPTED_BACKUP_AT = "last_encrypted_backup_at";
    private static final String KEY_BACKUP_REMINDER_SNOOZED_UNTIL = "backup_reminder_snoozed_until";
    private static final String KEY_CLIPBOARD_CLEAR_TIMEOUT_MS = "clipboard_clear_timeout_ms";
    private static final String KEY_ONBOARDING_DISMISSED = "onboarding_dismissed";
    private static final String KEY_FIRST_LAUNCH_GUIDE_DONE = "first_launch_guide_done";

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

    public static boolean appLockEnabled(Context context) {
        return prefs(context).getBoolean(KEY_APP_LOCK_ENABLED, false);
    }

    public static void setAppLockEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_APP_LOCK_ENABLED, enabled).apply();
    }

    public static String appLockPinHash(Context context) {
        String value = prefs(context).getString(KEY_APP_LOCK_PIN_HASH, "");
        return value == null ? "" : value;
    }

    public static void setAppLockPinHash(Context context, String hash) {
        prefs(context).edit().putString(KEY_APP_LOCK_PIN_HASH, hash == null ? "" : hash).apply();
    }

    public static String appLockPinSalt(Context context) {
        String value = prefs(context).getString(KEY_APP_LOCK_PIN_SALT, "");
        return value == null ? "" : value;
    }

    public static void setAppLockPinSalt(Context context, String salt) {
        prefs(context).edit().putString(KEY_APP_LOCK_PIN_SALT, salt == null ? "" : salt).apply();
    }

    public static boolean appLockBiometric(Context context) {
        return prefs(context).getBoolean(KEY_APP_LOCK_BIOMETRIC, false);
    }

    public static void setAppLockBiometric(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_APP_LOCK_BIOMETRIC, enabled).apply();
    }

    public static long appLockTimeoutMs(Context context) {
        return sanitizeAppLockTimeout(prefs(context).getLong(
                KEY_APP_LOCK_TIMEOUT_MS, APP_LOCK_TIMEOUT_DEFAULT_MS));
    }

    public static void setAppLockTimeoutMs(Context context, long timeoutMs) {
        prefs(context).edit().putLong(KEY_APP_LOCK_TIMEOUT_MS, sanitizeAppLockTimeout(timeoutMs)).apply();
    }

    public static int appLockFailedAttempts(Context context) {
        return Math.max(0, prefs(context).getInt(KEY_APP_LOCK_FAILED_ATTEMPTS, 0));
    }

    public static void setAppLockFailedAttempts(Context context, int attempts) {
        prefs(context).edit().putInt(KEY_APP_LOCK_FAILED_ATTEMPTS, Math.max(0, attempts)).apply();
    }

    public static long appLockLockoutUntilMs(Context context) {
        return Math.max(0L, prefs(context).getLong(KEY_APP_LOCK_LOCKOUT_UNTIL_MS, 0L));
    }

    public static void setAppLockLockoutUntilMs(Context context, long untilMs) {
        prefs(context).edit().putLong(KEY_APP_LOCK_LOCKOUT_UNTIL_MS, Math.max(0L, untilMs)).apply();
    }

    public static long lastEncryptedBackupAt(Context context) {
        return prefs(context).getLong(KEY_LAST_ENCRYPTED_BACKUP_AT, 0L);
    }

    public static void setLastEncryptedBackupAt(Context context, long atMs) {
        prefs(context).edit().putLong(KEY_LAST_ENCRYPTED_BACKUP_AT, Math.max(0L, atMs)).apply();
    }

    public static long backupReminderSnoozedUntil(Context context) {
        return prefs(context).getLong(KEY_BACKUP_REMINDER_SNOOZED_UNTIL, 0L);
    }

    public static void setBackupReminderSnoozedUntil(Context context, long untilMs) {
        prefs(context).edit().putLong(KEY_BACKUP_REMINDER_SNOOZED_UNTIL, Math.max(0L, untilMs)).apply();
    }

    public static long clipboardClearTimeoutMs(Context context) {
        return sanitizeClipboardClearTimeout(prefs(context).getLong(
                KEY_CLIPBOARD_CLEAR_TIMEOUT_MS, CLIPBOARD_CLEAR_DEFAULT_MS));
    }

    public static void setClipboardClearTimeoutMs(Context context, long timeoutMs) {
        prefs(context).edit().putLong(
                KEY_CLIPBOARD_CLEAR_TIMEOUT_MS, sanitizeClipboardClearTimeout(timeoutMs)).apply();
    }

    public static boolean onboardingDismissed(Context context) {
        return prefs(context).getBoolean(KEY_ONBOARDING_DISMISSED, false);
    }

    public static void setOnboardingDismissed(Context context, boolean dismissed) {
        prefs(context).edit().putBoolean(KEY_ONBOARDING_DISMISSED, dismissed).apply();
    }

    public static boolean firstLaunchGuideDone(Context context) {
        return prefs(context).getBoolean(KEY_FIRST_LAUNCH_GUIDE_DONE, false);
    }

    public static void setFirstLaunchGuideDone(Context context, boolean done) {
        prefs(context).edit().putBoolean(KEY_FIRST_LAUNCH_GUIDE_DONE, done).apply();
    }

    public static long sanitizeClipboardClearTimeout(long timeoutMs) {
        if (timeoutMs == CLIPBOARD_CLEAR_OFF_MS
                || timeoutMs == CLIPBOARD_CLEAR_30S_MS
                || timeoutMs == CLIPBOARD_CLEAR_60S_MS) {
            return timeoutMs;
        }
        return CLIPBOARD_CLEAR_DEFAULT_MS;
    }

    public static long sanitizeAppLockTimeout(long timeoutMs) {
        if (timeoutMs == APP_LOCK_TIMEOUT_IMMEDIATE_MS
                || timeoutMs == APP_LOCK_TIMEOUT_30S_MS
                || timeoutMs == APP_LOCK_TIMEOUT_60S_MS
                || timeoutMs == APP_LOCK_TIMEOUT_300S_MS) {
            return timeoutMs;
        }
        return APP_LOCK_TIMEOUT_DEFAULT_MS;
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
