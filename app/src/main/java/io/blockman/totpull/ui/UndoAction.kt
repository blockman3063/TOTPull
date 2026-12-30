package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry

/** One deleted row plus the vault index it occupied before removal. */
data class DeletedSlot(
    val index: Int,
    val entry: TotpEntry
)

enum class UndoKind {
    DELETE,
    HOTP
}

/**
 * Banner payload shown above the floating dock. Auto-dismisses after 5 seconds.
 */
data class UndoBannerState(
    val kind: UndoKind,
    val count: Int,
    val token: Long
)

/**
 * Pure restore helpers so delete / HOTP undo can be unit-tested without Android.
 */
object UndoActions {
    const val AUTO_DISMISS_MS: Long = 5_000L

    /**
     * Reinserts deleted rows at their original vault indices. Slots are applied
     * from lowest index to highest so later inserts land after earlier ones.
     */
    fun restoreDeleted(vault: MutableList<TotpEntry>, deleted: List<DeletedSlot>) {
        if (deleted.isEmpty()) {
            return
        }
        val ordered = deleted.sortedBy { it.index }
        for (slot in ordered) {
            val at = slot.index.coerceIn(0, vault.size)
            vault.add(at, slot.entry)
        }
    }

    fun undoHotpIncrement(entry: TotpEntry) {
        if (entry.counter > 0L) {
            entry.counter = entry.counter - 1L
        }
    }
}
