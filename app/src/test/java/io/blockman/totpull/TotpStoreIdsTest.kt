package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpStoreIdsTest {

    @Test
    fun ensureUniqueIdsRewritesBlankAndDuplicateIdsWithoutDroppingEntries() {
        val first = entry("shared-id", "one")
        val blank = entry("", "blank")
        val duplicate = entry("shared-id", "two")
        val unique = entry("keep-me", "three")
        val entries = mutableListOf(first, blank, duplicate, unique)

        val repaired = TotpStore.ensureUniqueIds(entries)

        assertEquals(2, repaired)
        assertEquals(4, entries.size)
        assertEquals("shared-id", first.id)
        assertEquals("keep-me", unique.id)
        assertFalse(blank.id.isNullOrEmpty())
        assertFalse(duplicate.id.isNullOrEmpty())
        assertNotEquals("shared-id", duplicate.id)
        assertEquals(4, entries.map { it.id }.toSet().size)
        assertEquals("one", first.name)
        assertEquals("blank", blank.name)
        assertEquals("two", duplicate.name)
        assertEquals("three", unique.name)
    }

    @Test
    fun ensureUniqueIdsLeavesAlreadyUniqueIdsAlone() {
        val entries = mutableListOf(entry("a", "one"), entry("b", "two"))
        assertEquals(0, TotpStore.ensureUniqueIds(entries))
        assertEquals("a", entries[0].id)
        assertEquals("b", entries[1].id)
    }

    @Test
    fun uniquifyIncomingIdsRewritesCollisionsAgainstTheVaultAndWithinTheBatch() {
        val existing = listOf(entry("vault-1", "kept"))
        val colliding = entry("vault-1", "imported-same-id")
        val blank = entry("", "imported-blank")
        val twinA = entry("batch-dup", "twin-a")
        val twinB = entry("batch-dup", "twin-b")
        val incoming = mutableListOf(colliding, blank, twinA, twinB)

        TotpStore.uniquifyIncomingIds(existing, incoming)

        assertEquals("vault-1", existing[0].id)
        assertEquals(4, incoming.size)
        assertNotEquals("vault-1", colliding.id)
        assertFalse(blank.id.isNullOrEmpty())
        assertEquals("batch-dup", twinA.id)
        assertNotEquals("batch-dup", twinB.id)
        val allIds = (existing + incoming).map { it.id }
        assertEquals(allIds.size, allIds.toSet().size)
        assertTrue(incoming.all { !it.id.isNullOrEmpty() })
        assertEquals("imported-same-id", colliding.name)
        assertEquals("twin-b", twinB.name)
    }

    private fun entry(id: String, name: String): TotpEntry {
        return TotpEntry().apply {
            this.id = id
            this.name = name
            this.secret = "JBSWY3DPEHPK3PXP"
        }
    }
}
