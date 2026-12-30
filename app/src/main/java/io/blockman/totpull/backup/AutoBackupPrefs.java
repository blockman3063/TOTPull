package io.blockman.totpull.backup;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

/**
 * Persistent auto-backup settings (separate from {@code app_prefs}).
 */
public final class AutoBackupPrefs {

    static final String PREFS = "auto_backup_prefs";

    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_INTERVAL_DAYS = "interval_days";
    private static final String KEY_TREE_URI = "tree_uri";
    private static final String KEY_LAST_AUTO_BACKUP_AT = "last_auto_backup_at";
    private static final String KEY_WRAPPED_PASSWORD = "wrapped_password";

    private AutoBackupPrefs() {
    }

    public static boolean enabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static int intervalDays(Context context) {
        return AutoBackupPolicy.sanitizeIntervalDays(
                prefs(context).getInt(KEY_INTERVAL_DAYS, AutoBackupPolicy.INTERVAL_OFF));
    }

    public static void setIntervalDays(Context context, int days) {
        prefs(context).edit().putInt(KEY_INTERVAL_DAYS,
                AutoBackupPolicy.sanitizeIntervalDays(days)).apply();
    }

    public static Uri treeUri(Context context) {
        String raw = prefs(context).getString(KEY_TREE_URI, "");
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return Uri.parse(raw);
        } catch (Exception e) {
            return null;
        }
    }

    public static void setTreeUri(Context context, Uri uri) {
        String value = uri == null ? "" : uri.toString();
        prefs(context).edit().putString(KEY_TREE_URI, value).apply();
    }

    public static long lastAutoBackupAt(Context context) {
        return prefs(context).getLong(KEY_LAST_AUTO_BACKUP_AT, 0L);
    }

    public static void setLastAutoBackupAt(Context context, long atMs) {
        prefs(context).edit().putLong(KEY_LAST_AUTO_BACKUP_AT, Math.max(0L, atMs)).apply();
    }

    public static boolean hasWrappedPassword(Context context) {
        String wrapped = prefs(context).getString(KEY_WRAPPED_PASSWORD, "");
        return wrapped != null && !wrapped.isEmpty();
    }

    public static void setWrappedBackupPassword(Context context, char[] password) throws Exception {
        String wrapped = AutoBackupPasswordCipher.wrap(password);
        prefs(context).edit().putString(KEY_WRAPPED_PASSWORD, wrapped).apply();
    }

    public static void clearWrappedBackupPassword(Context context) {
        prefs(context).edit().remove(KEY_WRAPPED_PASSWORD).apply();
    }

    public static char[] unwrapBackupPassword(Context context) throws Exception {
        String wrapped = prefs(context).getString(KEY_WRAPPED_PASSWORD, "");
        if (wrapped == null || wrapped.isEmpty()) {
            return new char[0];
        }
        return AutoBackupPasswordCipher.unwrap(wrapped);
    }

    static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}