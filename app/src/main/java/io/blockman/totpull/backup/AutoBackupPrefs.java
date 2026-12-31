package io.blockman.totpull.backup;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

/**
 * Persistent auto-backup settings (separate from {@code app_prefs}).
 */
public final class AutoBackupPrefs {

    static final String PREFS = "auto_backup_prefs";

    public static final String STATUS_NONE = "";
    public static final String STATUS_OK = "ok";
    public static final String STATUS_FAILED = "failed";
    public static final String STATUS_SKIPPED = "skipped";

    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_INTERVAL_DAYS = "interval_days";
    private static final String KEY_TREE_URI = "tree_uri";
    private static final String KEY_LAST_AUTO_BACKUP_AT = "last_auto_backup_at";
    private static final String KEY_WRAPPED_PASSWORD = "wrapped_password";
    private static final String KEY_RETENTION_COUNT = "retention_count";
    private static final String KEY_LAST_STATUS = "last_status";
    private static final String KEY_LAST_ERROR_CODE = "last_error_code";
    private static final String KEY_LAST_ATTEMPT_AT = "last_attempt_at";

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

    public static int retentionCount(Context context) {
        return AutoBackupPolicy.sanitizeRetentionCount(
                prefs(context).getInt(KEY_RETENTION_COUNT, AutoBackupPolicy.DEFAULT_RETENTION_COUNT));
    }

    public static void setRetentionCount(Context context, int count) {
        prefs(context).edit().putInt(
                KEY_RETENTION_COUNT, AutoBackupPolicy.sanitizeRetentionCount(count)).apply();
    }

    public static String lastStatus(Context context) {
        return sanitizeStatus(prefs(context).getString(KEY_LAST_STATUS, STATUS_NONE));
    }

    public static void setLastStatus(Context context, String status) {
        prefs(context).edit().putString(KEY_LAST_STATUS, sanitizeStatus(status)).apply();
    }

    public static String lastErrorCode(Context context) {
        String code = prefs(context).getString(KEY_LAST_ERROR_CODE, "");
        return code == null ? "" : code;
    }

    public static void setLastErrorCode(Context context, String errorCode) {
        prefs(context).edit().putString(KEY_LAST_ERROR_CODE, errorCode == null ? "" : errorCode).apply();
    }

    public static long lastAttemptAt(Context context) {
        return prefs(context).getLong(KEY_LAST_ATTEMPT_AT, 0L);
    }

    public static void setLastAttemptAt(Context context, long atMs) {
        prefs(context).edit().putLong(KEY_LAST_ATTEMPT_AT, Math.max(0L, atMs)).apply();
    }

    public static void recordAttempt(Context context, String status, String errorCode, long atMs) {
        prefs(context).edit()
                .putString(KEY_LAST_STATUS, sanitizeStatus(status))
                .putString(KEY_LAST_ERROR_CODE, errorCode == null ? "" : errorCode)
                .putLong(KEY_LAST_ATTEMPT_AT, Math.max(0L, atMs))
                .apply();
    }

    private static String sanitizeStatus(String status) {
        if (STATUS_OK.equals(status)
                || STATUS_FAILED.equals(status)
                || STATUS_SKIPPED.equals(status)) {
            return status;
        }
        return STATUS_NONE;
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