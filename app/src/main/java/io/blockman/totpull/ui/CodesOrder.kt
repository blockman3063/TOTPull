package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import java.util.Locale

/**
 * How the codes page sections and orders entries. Display-only: nothing here writes the
 * vault. [displayOrder] is the order "save as custom" bakes in, so the list and that
 * action cannot drift apart.
 *
 * <p>Source mode sections on [TotpEntry.sourcePackage] (empty = hand-added, always last).
 * Folder mode sections on the trimmed [TotpEntry.group] field (empty = ungrouped, last).
 * Custom sort keeps vault order inside each section; the other modes sort inside it.
 */
object CodesOrder {
    @JvmStatic
    fun sectionKey(entry: TotpEntry, groupMode: String): String {
        return if (groupMode == UiBridge.GROUP_FOLDER) {
            entry.group?.trim().orEmpty()
        } else {
            // Not trimmed: source packages are exact keys, matching the previous list.
            entry.sourcePackage ?: ""
        }
    }

    /** Collapse state is per mode, so a package name and a folder name cannot hide each other. */
    @JvmStatic
    fun collapseKey(groupMode: String, sectionKey: String): String {
        val prefix = if (groupMode == UiBridge.GROUP_FOLDER) "f:" else "s:"
        return prefix + sectionKey
    }

    /** Empty section (local entries, or ungrouped) sorts last; the rest are alphabetical. */
    @JvmStatic
    fun sectionComparator(): Comparator<String> {
        return Comparator { a, b ->
            when {
                a.isEmpty() && b.isEmpty() -> 0
                a.isEmpty() -> 1
                b.isEmpty() -> -1
                else -> a.compareTo(b, ignoreCase = true)
            }
        }
    }

    /** Sorts [bucket] in place. Custom (and anything unknown) leaves the current order. */
    @JvmStatic
    fun sortBucket(bucket: MutableList<TotpEntry>, sortMode: String) {
        when (sortMode) {
            UiBridge.SORT_NAME -> bucket.sortBy { nameKey(it) }
            UiBridge.SORT_ACCOUNT -> bucket.sortBy { accountKey(it) }
            UiBridge.SORT_RECENT -> bucket.sortByDescending { it.lastUsedAt }
            UiBridge.SORT_GROUP -> bucket.sortBy { folderKey(it) }
        }
    }

    /**
     * Supported entries in the order the codes page shows with no search, no type/source
     * filter and nothing collapsed. Unsupported types stay out; the caller keeps them.
     */
    @JvmStatic
    fun displayOrder(
        entries: List<TotpEntry>,
        sortMode: String,
        groupMode: String
    ): List<TotpEntry> {
        val groups = LinkedHashMap<String, MutableList<TotpEntry>>()
        for (entry in entries) {
            if (!entry.isSupported()) {
                continue
            }
            val key = sectionKey(entry, groupMode)
            groups.getOrPut(key) { ArrayList() }.add(entry)
        }
        val keys = ArrayList(groups.keys)
        keys.sortWith(sectionComparator())
        val out = ArrayList<TotpEntry>(entries.size)
        for (key in keys) {
            val bucket = groups.getValue(key)
            sortBucket(bucket, sortMode)
            out.addAll(bucket)
        }
        return out
    }

    private fun nameKey(entry: TotpEntry): String {
        return ((entry.issuer ?: "") + "\n" + (entry.name ?: "")).lowercase(Locale.ROOT)
    }

    private fun accountKey(entry: TotpEntry): String {
        return ((entry.name ?: "") + "\n" + (entry.issuer ?: "")).lowercase(Locale.ROOT)
    }

    private fun folderKey(entry: TotpEntry): String {
        return ((entry.group?.trim() ?: "") + "\n" + nameKey(entry))
    }
}
