package io.blockman.totpull

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashStoreTest {

    private val dayMs = 24L * 60L * 60L * 1000L
    private val baseTime = 1_700_000_000_000L

    @Test
    fun serializeAndDeserializeRoundTripsFullEntryList() {
        val totp = sampleEntry(
            id = "id-1",
            issuer = "GitHub",
            name = "alice@example.com",
            type = TotpEntry.TYPE_TOTP,
            secret = "JBSWY3DPEHPK3PXP",
            digits = 6,
            period = 30
        ).apply {
            group = "Work"
            note = "primary account"
            pinned = true
            sourcePackage = "com.example.auth"
            sourceLabel = "Example Auth"
        }
        val hotp = sampleEntry(
            id = "id-2",
            issuer = "YubiKey",
            name = "backup",
            type = TotpEntry.TYPE_HOTP,
            secret = "KRUGS4ZANFZSAYJA",
            digits = 8,
            period = 30
        ).apply {
            counter = 42L
        }
        val original = listOf(
            TrashEntry(totp, baseTime),
            TrashEntry(hotp, baseTime - 5 * dayMs)
        )

        val json = TrashStore.serialize(original)
        val decoded = TrashStore.deserialize(json)

        assertEquals(2, decoded.size)
        assertEquals(baseTime, decoded[0].deletedAt)
        assertEquals("id-1", decoded[0].entry.id)
        assertEquals("GitHub", decoded[0].entry.issuer)
        assertEquals("alice@example.com", decoded[0].entry.name)
        assertEquals("JBSWY3DPEHPK3PXP", decoded[0].entry.secret)
        assertEquals("Work", decoded[0].entry.group)
        assertEquals("primary account", decoded[0].entry.note)
        assertTrue(decoded[0].entry.pinned)
        assertEquals("com.example.auth", decoded[0].entry.sourcePackage)
        assertEquals("Example Auth", decoded[0].entry.sourceLabel)

        assertEquals(baseTime - 5 * dayMs, decoded[1].deletedAt)
        assertEquals("id-2", decoded[1].entry.id)
        assertEquals(TotpEntry.TYPE_HOTP, decoded[1].entry.type)
        assertEquals(8, decoded[1].entry.digits)
        assertEquals(42L, decoded[1].entry.counter)
    }

    @Test
    fun serializeEmptyOrNullListProducesEmptyJsonArray() {
        assertEquals("[]", TrashStore.serialize(emptyList()))
        assertEquals("[]", TrashStore.serialize(null))
        assertTrue(TrashStore.deserialize("[]").isEmpty())
    }

    @Test
    fun retentionExpiryAndRemainingDaysBoundaries() {
        val item = TrashEntry(sampleEntry("exp-1", "Acme", "user"), baseTime)

        assertEquals(30L * dayMs, TrashEntry.RETENTION_MS)
        // Clock skew before deletion clamps to 30 and is not expired.
        assertFalse(item.isExpired(baseTime - 60_000L))
        assertEquals(30, item.remainingDays(baseTime - 60_000L))

        // Immediately after deletion.
        assertFalse(item.isExpired(baseTime))
        assertEquals(30, item.remainingDays(baseTime))
        assertFalse(item.isExpired(baseTime + 1L))
        assertEquals(30, item.remainingDays(baseTime + 1L))

        // Exact day boundaries.
        assertEquals(29, item.remainingDays(baseTime + dayMs))
        assertEquals(29, item.remainingDays(baseTime + dayMs + 1L))
        assertEquals(2, item.remainingDays(baseTime + 29L * dayMs - 1L))
        assertEquals(1, item.remainingDays(baseTime + 29L * dayMs))
        assertFalse(item.isExpired(baseTime + TrashEntry.RETENTION_MS - 1L))
        assertEquals(1, item.remainingDays(baseTime + TrashEntry.RETENTION_MS - 1L))

        // Exact 30-day mark and beyond are expired.
        assertTrue(item.isExpired(baseTime + TrashEntry.RETENTION_MS))
        assertEquals(0, item.remainingDays(baseTime + TrashEntry.RETENTION_MS))
        assertTrue(item.isExpired(baseTime + TrashEntry.RETENTION_MS + 10L * dayMs))
        assertEquals(0, item.remainingDays(baseTime + TrashEntry.RETENTION_MS + 10L * dayMs))
    }

    @Test
    fun purgeExpiredDropsOnlyExpiredItemsAndPreservesOrder() {
        val fresh = TrashEntry(sampleEntry("fresh", "A", "a"), baseTime)
        val borderUnexpired = TrashEntry(
            sampleEntry("border-ok", "B", "b"),
            baseTime - TrashEntry.RETENTION_MS + 1L
        )
        val borderExpired = TrashEntry(
            sampleEntry("border-exp", "C", "c"),
            baseTime - TrashEntry.RETENTION_MS
        )
        val old = TrashEntry(
            sampleEntry("old", "D", "d"),
            baseTime - 45L * dayMs
        )

        val kept = TrashStore.purgeExpired(
            listOf(fresh, borderExpired, borderUnexpired, old),
            baseTime
        )

        assertEquals(listOf("fresh", "border-ok"), kept.map { it.entry.id })
    }

    @Test
    fun addEntriesPrependsNewestFirstAutoPurgesAndDeduplicatesIds() {
        val expiredExisting = TrashEntry(
            sampleEntry("expired-id", "Old", "old"),
            baseTime - 31L * dayMs
        )
        val replacedExisting = TrashEntry(
            sampleEntry("dup-id", "Previous", "prev"),
            baseTime - 10L * dayMs
        )
        val keptExisting = TrashEntry(
            sampleEntry("keep-id", "Kept", "kept"),
            baseTime - 2L * dayMs
        )

        val newA = sampleEntry("new-a", "NewA", "a")
        val dupReplacement = sampleEntry("dup-id", "Replaced", "new")
        val dupInBatch = sampleEntry("new-a", "NewA-Duplicate", "a-dup")

        val updated = TrashStore.addEntries(
            listOf(expiredExisting, replacedExisting, keptExisting),
            listOf(newA, dupReplacement, dupInBatch),
            baseTime
        )

        assertEquals(listOf("new-a", "dup-id", "keep-id"), updated.map { it.entry.id })
        assertEquals("NewA", updated[0].entry.issuer)
        assertEquals(baseTime, updated[0].deletedAt)
        assertEquals("Replaced", updated[1].entry.issuer)
        assertEquals(baseTime, updated[1].deletedAt)
        assertEquals("Kept", updated[2].entry.issuer)
        assertEquals(baseTime - 2L * dayMs, updated[2].deletedAt)
    }

    @Test
    fun partitionByIdsSplitsMatchedAndRemainingWithoutMutatingInputs() {
        val items = listOf(
            TrashEntry(sampleEntry("id-1", "One", "1"), baseTime),
            TrashEntry(sampleEntry("id-2", "Two", "2"), baseTime - dayMs),
            TrashEntry(sampleEntry("id-3", "Three", "3"), baseTime - 2L * dayMs)
        )

        val result = TrashStore.partitionByIds(items, setOf("id-3", "id-1", "missing"))
        assertEquals(listOf("id-1", "id-3"), result.matched.map { it.entry.id })
        assertEquals(listOf("id-2"), result.remaining.map { it.entry.id })
        assertEquals(3, items.size)

        val emptySplit = TrashStore.partitionByIds(items, emptySet())
        assertTrue(emptySplit.matched.isEmpty())
        assertEquals(3, emptySplit.remaining.size)

        val nullSplit = TrashStore.partitionByIds(null, setOf("id-1"))
        assertTrue(nullSplit.matched.isEmpty())
        assertTrue(nullSplit.remaining.isEmpty())
    }

    @Test
    fun deserializeAndFromJsonHandleMalformedInputSafely() {
        assertTrue(TrashStore.deserialize(null).isEmpty())
        assertTrue(TrashStore.deserialize("").isEmpty())
        assertTrue(TrashStore.deserialize("   ").isEmpty())
        assertTrue(TrashStore.deserialize("not json").isEmpty())
        assertTrue(TrashStore.deserialize("{\"entry\":{}}").isEmpty())

        assertNull(TrashEntry.fromJson(null))
        assertNull(TrashEntry.fromJson(JSONObject("{}")))
        assertNull(TrashEntry.fromJson(JSONObject("{\"deletedAt\":123,\"entry\":\"bad\"}")))

        val valid = TrashEntry(sampleEntry("ok-1", "Valid", "user"), baseTime).toJson().toString()
        val mixed = "[\"garbage\", 42, null, {\"deletedAt\":100}, {\"deletedAt\":100,\"entry\":\"bad\"}, $valid]"
        val parsed = TrashStore.deserialize(mixed)
        assertEquals(1, parsed.size)
        assertNotNull(parsed[0].entry)
        assertEquals("ok-1", parsed[0].entry.id)
        assertEquals(baseTime, parsed[0].deletedAt)
    }

    private fun sampleEntry(
        id: String,
        issuer: String,
        name: String,
        type: String = TotpEntry.TYPE_TOTP,
        secret: String = "JBSWY3DPEHPK3PXP",
        digits: Int = 6,
        period: Int = 30
    ): TotpEntry = TotpEntry().apply {
        this.id = id
        this.issuer = issuer
        this.name = name
        this.type = type
        this.secret = secret
        this.digits = digits
        this.period = period
    }
}
