package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class UndoActionTest {
    @Test
    fun restoreSingleDeletePutsEntryBackAtOriginalIndex() {
        val a = entry("a")
        val b = entry("b")
        val c = entry("c")
        val vault = mutableListOf(a, c)
        UndoActions.restoreDeleted(vault, listOf(DeletedSlot(1, b)))
        assertEquals(listOf("a", "b", "c"), vault.map { it.id })
    }

    @Test
    fun restoreBatchDeleteKeepsOriginalVaultOrder() {
        val a = entry("a")
        val b = entry("b")
        val c = entry("c")
        val d = entry("d")
        val vault = mutableListOf(b, d)
        UndoActions.restoreDeleted(
            vault,
            listOf(DeletedSlot(2, c), DeletedSlot(0, a))
        )
        assertEquals(listOf("a", "b", "c", "d"), vault.map { it.id })
    }

    @Test
    fun undoHotpDecrementsCounterByOneWithoutGoingNegative() {
        val hotp = entry("hotp")
        hotp.type = TotpEntry.TYPE_HOTP
        hotp.counter = 4L
        UndoActions.undoHotpIncrement(hotp)
        assertEquals(3L, hotp.counter)

        hotp.counter = 0L
        UndoActions.undoHotpIncrement(hotp)
        assertEquals(0L, hotp.counter)
    }

    private fun entry(id: String): TotpEntry {
        return TotpEntry().apply {
            this.id = id
            secret = "JBSWY3DPEHPK3PXP"
        }
    }
}
