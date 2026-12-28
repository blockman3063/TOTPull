package io.blockman.totpull.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Remembers the codes-page sort, sort direction, grouping and collapsed sections across
 * launches. Display preferences only; the vault order itself still lives in the encrypted store.
 */
public final class ListPrefs {
    private static final String PREFS = "list_prefs";
    private static final String KEY_SORT = "sort_mode";
    private static final String KEY_SORT_DESC = "sort_desc";
    private static final String KEY_GROUP = "group_mode";
    private static final String KEY_COLLAPSED = "collapsed_sections";

    private ListPrefs() {
    }

    public static String sortMode(Context context) {
        String value = prefs(context).getString(KEY_SORT, UiBridge.SORT_CUSTOM);
        return sortModeValue(value);
    }

    public static void setSortMode(Context context, String value) {
        prefs(context).edit().putString(KEY_SORT, sortModeValue(value)).apply();
    }

    public static boolean sortDescending(Context context) {
        SharedPreferences p = prefs(context);
        if (!p.contains(KEY_SORT_DESC)) {
            return CodesOrder.defaultDescending(sortMode(context));
        }
        return p.getBoolean(KEY_SORT_DESC, false);
    }

    public static void setSortDescending(Context context, boolean descending) {
        prefs(context).edit().putBoolean(KEY_SORT_DESC, descending).apply();
    }

    public static String groupMode(Context context) {
        String value = prefs(context).getString(KEY_GROUP, UiBridge.GROUP_SOURCE);
        return groupModeValue(value);
    }

    public static void setGroupMode(Context context, String value) {
        prefs(context).edit().putString(KEY_GROUP, groupModeValue(value)).apply();
    }

    public static Set<String> collapsedSections(Context context) {
        Set<String> stored = prefs(context).getStringSet(KEY_COLLAPSED, null);
        if (stored == null || stored.isEmpty()) {
            return new LinkedHashSet<>();
        }
        return new LinkedHashSet<>(stored);
    }

    public static void setCollapsedSections(Context context, Set<String> sections) {
        Set<String> copy = sections == null
                ? Collections.emptySet()
                : new LinkedHashSet<>(sections);
        prefs(context).edit().putStringSet(KEY_COLLAPSED, copy).apply();
    }

    private static String sortModeValue(String value) {
        if (UiBridge.SORT_NAME.equals(value)
                || UiBridge.SORT_ACCOUNT.equals(value)
                || UiBridge.SORT_RECENT.equals(value)
                || UiBridge.SORT_USAGE.equals(value)
                || UiBridge.SORT_GROUP.equals(value)
                || UiBridge.SORT_CUSTOM.equals(value)) {
            return value;
        }
        return UiBridge.SORT_CUSTOM;
    }

    private static String groupModeValue(String value) {
        if (UiBridge.GROUP_FOLDER.equals(value)
                || UiBridge.GROUP_NONE.equals(value)
                || UiBridge.GROUP_SOURCE.equals(value)) {
            return value;
        }
        return UiBridge.GROUP_SOURCE;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
