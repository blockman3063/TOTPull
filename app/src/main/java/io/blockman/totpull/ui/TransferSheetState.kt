package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import java.util.Locale

/**
 * Java-facing request that opens the prism_ui transfer entry selector sheet.
 * [TransferManagerDialog.show] posts this through [UiBridge.requestTransferSheet].
 */
class TransferSheetRequest(
    val title: String,
    val summary: String,
    val entries: List<TotpEntry>,
    val isExport: Boolean,
    val unsupported: Set<TotpEntry>?,
    val existingKeys: Set<String>?,
    val warnings: List<String>?,
    val callback: TransferManagerDialog.Callback
)

/**
 * Pure selection, search, and confirmation logic for the import/export entry picker.
 * Tick state is keyed per entry and is independent of the current search filter.
 */
class TransferSheetState(
    entries: List<TotpEntry>,
    unsupported: Set<TotpEntry>?,
    existingKeys: Set<String>?,
    isExport: Boolean
) {
    val shown: List<TotpEntry> = entries.filter { it.isSupported() }
    val blocked: Set<TotpEntry> = unsupported ?: emptySet()
    val existing: Set<String> =
        if (!isExport && existingKeys != null) existingKeys else emptySet()
    val hasExisting: Boolean = shown.any { existing.contains(it.key()) }
    val isExport: Boolean = isExport

    private val checked = LinkedHashMap<TotpEntry, Boolean>()

    init {
        for (entry in shown) {
            val alreadyInVault = existing.isNotEmpty() && existing.contains(entry.key())
            checked[entry] = !blocked.contains(entry) && !alreadyInVault
        }
    }

    fun isBlocked(entry: TotpEntry): Boolean = blocked.contains(entry)

    fun isChecked(entry: TotpEntry): Boolean =
        !isBlocked(entry) && checked[entry] == true

    fun alreadyInVault(entry: TotpEntry): Boolean =
        existing.isNotEmpty() && existing.contains(entry.key())

    fun toggle(entry: TotpEntry) {
        if (isBlocked(entry) || !checked.containsKey(entry)) {
            return
        }
        checked[entry] = checked[entry] != true
    }

    fun selectAll(tick: Boolean) {
        for (entry in shown) {
            if (!isBlocked(entry)) {
                checked[entry] = tick
            }
        }
    }

    fun invert() {
        for (entry in shown) {
            if (!isBlocked(entry)) {
                checked[entry] = checked[entry] != true
            }
        }
    }

    fun newOnly() {
        for (entry in shown) {
            if (!isBlocked(entry)) {
                checked[entry] = !existing.contains(entry.key())
            }
        }
    }

    fun selectedCount(): Int {
        var count = 0
        for (entry in shown) {
            if (isChecked(entry)) {
                count++
            }
        }
        return count
    }

    fun selectableCount(): Int {
        var count = 0
        for (entry in shown) {
            if (!isBlocked(entry)) {
                count++
            }
        }
        return count
    }

    fun allSelectableSelected(): Boolean {
        val selectable = selectableCount()
        return selectable > 0 && selectedCount() == selectable
    }

    fun visible(query: String): List<TotpEntry> {
        val trimmed = query.trim()
        val matched = ArrayList<TotpEntry>()
        for (entry in shown) {
            if (entryMatches(entry, trimmed)) {
                matched.add(entry)
            }
        }
        sortEntries(matched)
        return matched
    }

    /** Selected entries in the original filtered-input order, never search order. */
    fun confirmed(): List<TotpEntry> {
        val selected = ArrayList<TotpEntry>()
        for (entry in shown) {
            if (isChecked(entry)) {
                selected.add(entry)
            }
        }
        return selected
    }

    companion object {
        fun entryMatches(entry: TotpEntry, query: String): Boolean {
            if (query.isEmpty()) {
                return true
            }
            val text = buildString {
                append(safe(entry.issuer)).append('\n')
                append(safe(entry.name)).append('\n')
                append(safe(entry.group)).append('\n')
                append(safe(entry.note)).append('\n')
                append(safe(entry.sourceLabel)).append('\n')
                append(safe(entry.displaySource())).append('\n')
                append(safe(entry.sourcePackage)).append('\n')
                append(safe(entry.type))
            }.lowercase(Locale.ROOT)
            for (token in query.lowercase(Locale.ROOT).split(Regex("\\s+"))) {
                if (token.isNotEmpty() && !text.contains(token)) {
                    return false
                }
            }
            return true
        }

        fun sortEntries(list: MutableList<TotpEntry>) {
            list.sortWith { a, b ->
                (safe(a.issuer) + "\n" + safe(a.name))
                    .compareTo(safe(b.issuer) + "\n" + safe(b.name), ignoreCase = true)
            }
        }

        private fun safe(value: String?): String = value ?: ""
    }
}
