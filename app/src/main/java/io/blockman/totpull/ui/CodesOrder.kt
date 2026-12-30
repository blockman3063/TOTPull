package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import java.util.Locale

/**
 * How the codes page sections and orders entries. Display-only: nothing here writes the
 * vault. [displayOrder] is the order "save as custom" bakes in, so the list and that
 * action cannot drift apart.
 *
 * <p>Source mode sections on [TotpEntry.sourcePackage] (empty = hand-added, always last),
 * ordered alphabetically by each source's display label. Folder mode sections on the trimmed
 * [TotpEntry.group] field (empty = ungrouped, always last). Flat mode ([UiBridge.GROUP_NONE])
 * puts all entries into a single unsectioned list so global sorts and free dragging work across
 * the entire vault.
 */
object CodesOrder {
    @JvmStatic
    fun sectionKey(entry: TotpEntry, groupMode: String): String {
        return when (groupMode) {
            UiBridge.GROUP_NONE -> ""
            UiBridge.GROUP_FOLDER -> entry.group?.trim().orEmpty()
            else -> entry.sourcePackage ?: ""
        }
    }

    /** Collapse state is per mode, so a package name and a folder name cannot hide each other. */
    @JvmStatic
    fun collapseKey(groupMode: String, sectionKey: String): String {
        val prefix = when (groupMode) {
            UiBridge.GROUP_FOLDER -> "f:"
            UiBridge.GROUP_NONE -> "n:"
            else -> "s:"
        }
        return prefix + sectionKey
    }

    /** Default direction for a sort mode: recent & usage default to descending (highest first). */
    @JvmStatic
    fun defaultDescending(sortMode: String): Boolean {
        return sortMode == UiBridge.SORT_RECENT || sortMode == UiBridge.SORT_USAGE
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

    /**
     * Orders section keys by their human-readable label (e.g. "Aegis" before "Microsoft
     * Authenticator" even though "com.azure..." precedes "com.beemdevelopment..."), keeping
     * the empty section (local / ungrouped) last.
     */
    @JvmStatic
    fun sectionComparatorByLabel(labelOf: (String) -> String): Comparator<String> {
        return Comparator { a, b ->
            when {
                a.isEmpty() && b.isEmpty() -> 0
                a.isEmpty() -> 1
                b.isEmpty() -> -1
                else -> {
                    val byLabel = labelOf(a).compareTo(labelOf(b), ignoreCase = true)
                    if (byLabel != 0) byLabel else a.compareTo(b, ignoreCase = true)
                }
            }
        }
    }

    /** Sorts [bucket] in place using the mode's default direction. */
    @JvmStatic
    fun sortBucket(bucket: MutableList<TotpEntry>, sortMode: String) {
        sortBucket(bucket, sortMode, defaultDescending(sortMode))
    }

    /**
     * Sorts [bucket] in place. Pinned entries always sort before non-pinned entries in every
     * mode (including custom, using a stable sort so relative order within pinned and unpinned
     * groups is preserved).
     */
    @JvmStatic
    fun sortBucket(bucket: MutableList<TotpEntry>, sortMode: String, descending: Boolean) {
        val inner: Comparator<TotpEntry>? = when (sortMode) {
            UiBridge.SORT_NAME -> Comparator { a, b ->
                val cmp = nameKey(a).compareTo(nameKey(b))
                if (descending) -cmp else cmp
            }
            UiBridge.SORT_ACCOUNT -> Comparator { a, b ->
                val cmp = accountKey(a).compareTo(accountKey(b))
                if (descending) -cmp else cmp
            }
            UiBridge.SORT_RECENT -> Comparator { a, b ->
                // Never-used entries (lastUsedAt == 0) always stay at the bottom regardless
                // of asc/desc, so "oldest used first" still surfaces actually used codes first.
                val aUsed = a.lastUsedAt > 0L
                val bUsed = b.lastUsedAt > 0L
                when {
                    aUsed != bUsed -> if (aUsed) -1 else 1
                    !aUsed -> 0
                    else -> {
                        val cmp = a.lastUsedAt.compareTo(b.lastUsedAt)
                        if (descending) -cmp else cmp
                    }
                }
            }
            UiBridge.SORT_USAGE -> Comparator { a, b ->
                val cmp = a.usageCount.compareTo(b.usageCount)
                val primary = if (descending) -cmp else cmp
                if (primary != 0) {
                    primary
                } else {
                    val recent = b.lastUsedAt.compareTo(a.lastUsedAt)
                    if (recent != 0) recent else nameKey(a).compareTo(nameKey(b))
                }
            }
            UiBridge.SORT_GROUP -> Comparator { a, b ->
                val ga = a.group?.trim().orEmpty()
                val gb = b.group?.trim().orEmpty()
                // Ungrouped entries always sit at the bottom, matching folder section order.
                when {
                    ga.isEmpty() && gb.isEmpty() -> nameKey(a).compareTo(nameKey(b))
                    ga.isEmpty() -> 1
                    gb.isEmpty() -> -1
                    else -> {
                        val groupCmp = ga.compareTo(gb, ignoreCase = true)
                        val ordered = if (descending) -groupCmp else groupCmp
                        if (ordered != 0) ordered else nameKey(a).compareTo(nameKey(b))
                    }
                }
            }
            else -> null
        }
        val comparator = Comparator<TotpEntry> { a, b ->
            if (a.pinned != b.pinned) {
                if (a.pinned) -1 else 1
            } else {
                inner?.compare(a, b) ?: 0
            }
        }
        bucket.sortWith(comparator)
    }

    /**
     * Groups [entries] by [TotpEntry.key] and returns the IDs of duplicate copies.
     * Within each duplicate group, keeps the most-used copy (highest [TotpEntry.usageCount],
     * then latest [TotpEntry.lastUsedAt], then [TotpEntry.pinned], then first encountered).
     */
    @JvmStatic
    fun findDuplicateIds(entries: List<TotpEntry>): Set<String> {
        val groups = LinkedHashMap<String, MutableList<TotpEntry>>()
        for (entry in entries) {
            groups.getOrPut(entry.key()) { ArrayList() }.add(entry)
        }
        val duplicateIds = LinkedHashSet<String>()
        for (group in groups.values) {
            if (group.size <= 1) {
                continue
            }
            var keeper = group[0]
            for (i in 1 until group.size) {
                val candidate = group[i]
                if (isBetterKeeper(candidate, keeper)) {
                    keeper = candidate
                }
            }
            for (entry in group) {
                if (entry !== keeper && entry.id != null) {
                    duplicateIds.add(entry.id)
                }
            }
        }
        return duplicateIds
    }

    /** Keepers retained for each duplicate group, in vault encounter order. */
    @JvmStatic
    fun duplicateKeepers(entries: List<TotpEntry>): List<TotpEntry> {
        val groups = LinkedHashMap<String, MutableList<TotpEntry>>()
        for (entry in entries) {
            groups.getOrPut(entry.key()) { ArrayList() }.add(entry)
        }
        val keepers = ArrayList<TotpEntry>()
        for (group in groups.values) {
            if (group.size <= 1) {
                continue
            }
            var keeper = group[0]
            for (i in 1 until group.size) {
                val candidate = group[i]
                if (isBetterKeeper(candidate, keeper)) {
                    keeper = candidate
                }
            }
            keepers.add(keeper)
        }
        return keepers
    }

    private fun isBetterKeeper(candidate: TotpEntry, current: TotpEntry): Boolean {
        if (candidate.usageCount != current.usageCount) {
            return candidate.usageCount > current.usageCount
        }
        if (candidate.lastUsedAt != current.lastUsedAt) {
            return candidate.lastUsedAt > current.lastUsedAt
        }
        if (candidate.pinned != current.pinned) {
            return candidate.pinned
        }
        return false
    }

    /**
     * Supported entries in the order the codes page shows with no search, no type/source/folder
     * filter and nothing collapsed. Unsupported types stay out; the caller keeps them.
     */
    @JvmStatic
    fun displayOrder(
        entries: List<TotpEntry>,
        sortMode: String,
        groupMode: String
    ): List<TotpEntry> {
        return displayOrder(entries, sortMode, defaultDescending(sortMode), groupMode)
    }

    @JvmStatic
    fun displayOrder(
        entries: List<TotpEntry>,
        sortMode: String,
        descending: Boolean,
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
        if (groupMode == UiBridge.GROUP_SOURCE) {
            keys.sortWith(sectionComparatorByLabel { key ->
                sourceLabelOf(groups.getValue(key), key)
            })
        } else {
            keys.sortWith(sectionComparator())
        }
        val out = ArrayList<TotpEntry>(entries.size)
        for (key in keys) {
            val bucket = groups.getValue(key)
            sortBucket(bucket, sortMode, descending)
            out.addAll(bucket)
        }
        return out
    }

    /** Resolves a source bucket's human-readable label for sorting and headers. */
    @JvmStatic
    fun sourceLabelOf(bucket: List<TotpEntry>, packageName: String): String {
        for (entry in bucket) {
            val label = TotpEntry.localizedSourceLabel(entry.sourcePackage, entry.sourceLabel)
            if (label.isNotEmpty()) {
                return label
            }
        }
        return packageName
    }

    /** Primary displayed name (issuer, falling back to account) so sort matches card titles. */
    private fun nameKey(entry: TotpEntry): String {
        val issuer = entry.issuer?.trim().orEmpty()
        val name = entry.name?.trim().orEmpty()
        val primary = issuer.ifEmpty { name }
        return (primary + "\n" + name).lowercase(Locale.ROOT)
    }

    /** Primary displayed account (name, falling back to issuer). */
    private fun accountKey(entry: TotpEntry): String {
        val name = entry.name?.trim().orEmpty()
        val issuer = entry.issuer?.trim().orEmpty()
        val primary = name.ifEmpty { issuer }
        return (primary + "\n" + issuer).lowercase(Locale.ROOT)
    }
}
