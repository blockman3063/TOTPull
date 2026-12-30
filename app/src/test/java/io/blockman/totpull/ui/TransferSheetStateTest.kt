package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferSheetStateTest {
    @Test
    fun filtersUnsupportedTypesAndKeepsOriginalConfirmOrder() {
        val first = entry("GitHub", "alice", TotpEntry.TYPE_TOTP)
        val steam = entry("Steam", "bob", TotpEntry.TYPE_STEAM)
        val yandex = entry("Yandex", "carol", TotpEntry.TYPE_YANDEX)
        val last = entry("Aegis", "dave", TotpEntry.TYPE_HOTP)
        val state = TransferSheetState(
            entries = listOf(first, steam, yandex, last),
            unsupported = setOf(steam),
            existingKeys = null,
            isExport = true
        )

        assertEquals(listOf(first, steam, last), state.shown)
        assertTrue(state.isBlocked(steam))
        assertFalse(state.isChecked(steam))
        assertEquals(listOf(first, last), state.confirmed())
        assertEquals(listOf(last, first, steam), state.visible(""))
    }

    @Test
    fun searchDoesNotChangeTicksAndSelectAllInvertNewOnlyWork() {
        val fresh = entry("Alpha", "one", TotpEntry.TYPE_TOTP)
        val existing = entry("Beta", "two", TotpEntry.TYPE_TOTP)
        val blocked = entry("Gamma", "three", TotpEntry.TYPE_STEAM)
        val state = TransferSheetState(
            entries = listOf(fresh, existing, blocked),
            unsupported = setOf(blocked),
            existingKeys = setOf(existing.key()),
            isExport = false
        )

        assertTrue(state.hasExisting)
        assertTrue(state.isChecked(fresh))
        assertFalse(state.isChecked(existing))
        assertFalse(state.isChecked(blocked))

        assertEquals(listOf(fresh), state.visible("alpha"))
        assertTrue(state.isChecked(fresh))
        assertFalse(state.isChecked(existing))

        state.selectAll(true)
        assertTrue(state.isChecked(fresh))
        assertTrue(state.isChecked(existing))
        assertFalse(state.isChecked(blocked))
        assertTrue(state.allSelectableSelected())

        state.invert()
        assertFalse(state.isChecked(fresh))
        assertFalse(state.isChecked(existing))

        state.newOnly()
        assertTrue(state.isChecked(fresh))
        assertFalse(state.isChecked(existing))
        assertEquals(listOf(fresh), state.confirmed())
    }

    @Test
    fun toggleIgnoresBlockedEntries() {
        val totp = entry("Mail", "inbox", TotpEntry.TYPE_TOTP)
        val steam = entry("Steam", "player", TotpEntry.TYPE_STEAM)
        val state = TransferSheetState(
            entries = listOf(totp, steam),
            unsupported = setOf(steam),
            existingKeys = null,
            isExport = true
        )
        state.toggle(steam)
        state.toggle(totp)
        assertFalse(state.isChecked(steam))
        assertFalse(state.isChecked(totp))
        assertTrue(state.confirmed().isEmpty())
    }

    private fun entry(issuer: String, name: String, type: String): TotpEntry {
        val entry = TotpEntry()
        entry.issuer = issuer
        entry.name = name
        entry.type = type
        entry.secret = "JBSWY3DPEHPK3PXP"
        return entry
    }
}
