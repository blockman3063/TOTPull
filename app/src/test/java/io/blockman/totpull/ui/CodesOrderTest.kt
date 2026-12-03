package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CodesOrderTest {
    @Test
    fun customOrderKeepsVaultOrderInsideSourceSections() {
        val zed = entry("Zed", "a", "com.a")
        val local = entry("Local", "c", "")
        val bee = entry("Bee", "d", "com.b")
        val amy = entry("Amy", "b", "com.a")
        val order = CodesOrder.displayOrder(
            listOf(zed, local, bee, amy),
            UiBridge.SORT_CUSTOM,
            UiBridge.GROUP_SOURCE
        )
        assertEquals(listOf(zed, amy, bee, local), order)
    }

    @Test
    fun nameSortIsIssuerFirstAndAccountSortIsTheAccountField() {
        val bank = entry("Bank", "aaa", "com.a")
        val alpha = entry("Alpha", "zzz", "com.a")
        val input = listOf(bank, alpha)

        val byName = CodesOrder.displayOrder(input, UiBridge.SORT_NAME, UiBridge.GROUP_SOURCE)
        val byAccount = CodesOrder.displayOrder(input, UiBridge.SORT_ACCOUNT, UiBridge.GROUP_SOURCE)

        assertEquals(listOf(alpha, bank), byName)
        assertEquals(listOf(bank, alpha), byAccount)
    }

    @Test
    fun recentSortPutsNewestFirstAndKeepsTiesStable() {
        val older = entry("A", "a", "com.a", lastUsed = 10)
        val tied = entry("B", "b", "com.a", lastUsed = 10)
        val newest = entry("C", "c", "com.a", lastUsed = 50)
        val order = CodesOrder.displayOrder(
            listOf(older, tied, newest),
            UiBridge.SORT_RECENT,
            UiBridge.GROUP_SOURCE
        )
        assertEquals(listOf(newest, older, tied), order)
    }

    @Test
    fun folderSortClustersFoldersThenFallsBackToName() {
        val workZed = entry("Zed", "a", "com.a", group = "Work")
        val home = entry("Home", "h", "com.a", group = "Home")
        val workAmy = entry("Amy", "b", "com.a", group = "Work")
        val order = CodesOrder.displayOrder(
            listOf(workZed, home, workAmy),
            UiBridge.SORT_GROUP,
            UiBridge.GROUP_SOURCE
        )
        assertEquals(listOf(home, workAmy, workZed), order)
    }

    @Test
    fun folderModeSectionsOnTheGroupFieldAndLeavesUngroupedLast() {
        val work = entry("A", "a", "com.z", group = "Work")
        val none = entry("B", "b", "com.a", group = "  ")
        val home = entry("C", "c", "com.m", group = "Home")
        val padded = entry("D", "d", "com.a", group = "Work ")
        val order = CodesOrder.displayOrder(
            listOf(work, none, home, padded),
            UiBridge.SORT_CUSTOM,
            UiBridge.GROUP_FOLDER
        )
        assertEquals(listOf(home, work, padded, none), order)
    }

    @Test
    fun unsupportedEntriesAreOmittedAndTheInputListIsNotReordered() {
        val first = entry("A", "a", "com.a")
        val hidden = entry("Y", "y", "com.a", type = TotpEntry.TYPE_YANDEX)
        val steam = entry("S", "s", "com.a", type = TotpEntry.TYPE_STEAM)
        val input = mutableListOf(first, hidden, steam)
        val snapshot = input.toList()

        val order = CodesOrder.displayOrder(input, UiBridge.SORT_CUSTOM, UiBridge.GROUP_SOURCE)

        assertEquals(listOf(first, steam), order)
        assertEquals(snapshot, input)
        assertSame(first, order[0])
    }

    @Test
    fun collapseKeysDoNotCollideAcrossModes() {
        val source = CodesOrder.collapseKey(UiBridge.GROUP_SOURCE, "Work")
        val folder = CodesOrder.collapseKey(UiBridge.GROUP_FOLDER, "Work")
        assertEquals("s:Work", source)
        assertEquals("f:Work", folder)
    }

    private fun entry(
        issuer: String,
        name: String,
        source: String,
        group: String = "",
        lastUsed: Long = 0,
        type: String = TotpEntry.TYPE_TOTP
    ): TotpEntry {
        val entry = TotpEntry()
        entry.issuer = issuer
        entry.name = name
        entry.sourcePackage = source
        entry.group = group
        entry.lastUsedAt = lastUsed
        entry.type = type
        return entry
    }
}
