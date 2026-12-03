package io.blockman.totpull.ui;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Remembers the codes-page sort and grouping across launches. Display preferences only;
 * the vault order itself still lives in the encrypted store.
 */
public final class ListPrefs {
    private static final String PREFS = "list_prefs";
    private static final String KEY_SORT = "sort_mode";
    private static final String KEY_GROUP = "group_mode";

    private ListPrefs() {
    }

    public static String sortMode(Context context) {
        String value = prefs(context).getString(KEY_SORT, UiBridge.SORT_CUSTOM);
        if (UiBridge.SORT_NAME.equals(value)
                || UiBridge.SORT_ACCOUNT.equals(value)
                || UiBridge.SORT_RECENT.equals(value)
                || UiBridge.SORT_GROUP.equals(value)) {
            return value;
        }
        return UiBridge.SORT_CUSTOM;
    }

    public static void setSortMode(Context context, String value) {
        prefs(context).edit().putString(KEY_SORT, sortModeValue(value)).apply();
    }

    public static String groupMode(Context context) {
        String value = prefs(context).getString(KEY_GROUP, UiBridge.GROUP_SOURCE);
        return UiBridge.GROUP_FOLDER.equals(value) ? UiBridge.GROUP_FOLDER : UiBridge.GROUP_SOURCE;
    }

    public static void setGroupMode(Context context, String value) {
        prefs(context).edit()
                .putString(KEY_GROUP, UiBridge.GROUP_FOLDER.equals(value)
                        ? UiBridge.GROUP_FOLDER : UiBridge.GROUP_SOURCE)
                .apply();
    }

    private static String sortModeValue(String value) {
        if (UiBridge.SORT_NAME.equals(value)
                || UiBridge.SORT_ACCOUNT.equals(value)
                || UiBridge.SORT_RECENT.equals(value)
                || UiBridge.SORT_GROUP.equals(value)
                || UiBridge.SORT_CUSTOM.equals(value)) {
            return value;
        }
        return UiBridge.SORT_CUSTOM;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
