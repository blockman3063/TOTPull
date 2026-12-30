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
    fun sourceSectionsOrderByDisplayLabelRatherThanPackageName() {
        val microsoft = entry("MS", "m", "com.azure.authenticator", sourceLabel = "Microsoft Authenticator")
        val aegis = entry("AegisEntry", "a", "com.beemdevelopment.aegis", sourceLabel = "Aegis")
        val local = entry("Local", "l", "")
        val order = CodesOrder.displayOrder(
            listOf(microsoft, local, aegis),
            UiBridge.SORT_CUSTOM,
            UiBridge.GROUP_SOURCE
        )
        assertEquals(listOf(aegis, microsoft, local), order)
    }

    @Test
    fun nameSortIsIssuerFirstWithAccountFallbackAndSupportsDirection() {
        val bank = entry("Bank", "aaa", "com.a")
        val alpha = entry("Alpha", "zzz", "com.a")
        val noIssuer = entry("", "Charlie", "com.a")
        val input = listOf(bank, alpha, noIssuer)

        val asc = CodesOrder.displayOrder(input, UiBridge.SORT_NAME, false, UiBridge.GROUP_SOURCE)
        val desc = CodesOrder.displayOrder(input, UiBridge.SORT_NAME, true, UiBridge.GROUP_SOURCE)
        val byAccount = CodesOrder.displayOrder(input, UiBridge.SORT_ACCOUNT, false, UiBridge.GROUP_SOURCE)

        assertEquals(listOf(alpha, bank, noIssuer), asc)
        assertEquals(listOf(noIssuer, bank, alpha), desc)
        assertEquals(listOf(bank, noIssuer, alpha), byAccount)
    }

    @Test
    fun recentSortPutsUsedEntriesBeforeNeverUsedAndRespectsDirection() {
        val older = entry("A", "a", "com.a", lastUsed = 10)
        val never = entry("B", "b", "com.a", lastUsed = 0)
        val newest = entry("C", "c", "com.a", lastUsed = 50)
        val input = listOf(older, never, newest)

        val desc = CodesOrder.displayOrder(input, UiBridge.SORT_RECENT, true, UiBridge.GROUP_SOURCE)
        val asc = CodesOrder.displayOrder(input, UiBridge.SORT_RECENT, false, UiBridge.GROUP_SOURCE)

        assertEquals(listOf(newest, older, never), desc)
        assertEquals(listOf(older, newest, never), asc)
    }

    @Test
    fun usageSortOrdersByUsageCountWithRecentAndNameTieBreakers() {
        val rare = entry("Rare", "r", "com.a", usageCount = 1, lastUsed = 100)
        val frequentNew = entry("Beta", "b", "com.a", usageCount = 5, lastUsed = 200)
        val frequentOld = entry("Alpha", "a", "com.a", usageCount = 5, lastUsed = 50)
        val unused = entry("Zero", "z", "com.a", usageCount = 0, lastUsed = 0)
        val input = listOf(rare, frequentOld, unused, frequentNew)

        val mostUsed = CodesOrder.displayOrder(input, UiBridge.SORT_USAGE, true, UiBridge.GROUP_NONE)
        val leastUsed = CodesOrder.displayOrder(input, UiBridge.SORT_USAGE, false, UiBridge.GROUP_NONE)

        assertEquals(listOf(frequentNew, frequentOld, rare, unused), mostUsed)
        assertEquals(listOf(unused, rare, frequentNew, frequentOld), leastUsed)
    }

    @Test
    fun folderSortClustersFoldersPutsUngroupedLastAndFallsBackToName() {
        val ungrouped = entry("Aardvark", "u", "com.a", group = "")
        val workZed = entry("Zed", "a", "com.a", group = "Work")
        val home = entry("Home", "h", "com.a", group = "Home")
        val workAmy = entry("Amy", "b", "com.a", group = "Work")
        val input = listOf(ungrouped, workZed, home, workAmy)

        val asc = CodesOrder.displayOrder(input, UiBridge.SORT_GROUP, false, UiBridge.GROUP_SOURCE)
        val desc = CodesOrder.displayOrder(input, UiBridge.SORT_GROUP, true, UiBridge.GROUP_SOURCE)

        assertEquals(listOf(home, workAmy, workZed, ungrouped), asc)
        assertEquals(listOf(workAmy, workZed, home, ungrouped), desc)
    }

    @Test
    fun flatGroupModeSortsGloballyAcrossSourcesAndFolders() {
        val zed = entry("Zed", "z", "com.a", group = "Alpha")
        val alpha = entry("Alpha", "a", "com.z", group = "Work")
        val middle = entry("Middle", "m", "", group = "")
        val order = CodesOrder.displayOrder(
            listOf(zed, alpha, middle),
            UiBridge.SORT_NAME,
            false,
            UiBridge.GROUP_NONE
        )
        assertEquals(listOf(alpha, middle, zed), order)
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
        val flat = CodesOrder.collapseKey(UiBridge.GROUP_NONE, "Work")
        assertEquals("s:Work", source)
        assertEquals("f:Work", folder)
        assertEquals("n:Work", flat)
    }

    @Test
    fun pinnedEntriesFloatToTopAcrossAllSortModesIncludingCustom() {
        val a = entry("Alpha", "a", "com.a", usageCount = 10, lastUsed = 500, pinned = false)
        val zPinned = entry("Zed", "z", "com.a", usageCount = 0, lastUsed = 0, pinned = true)
        val mPinned = entry("Mid", "m", "com.a", usageCount = 1, lastUsed = 100, pinned = true)
        val b = entry("Beta", "b", "com.a", usageCount = 5, lastUsed = 300, pinned = false)
        val input = listOf(a, zPinned, mPinned, b)

        // Custom preserves relative order within pinned and within unpinned.
        val custom = CodesOrder.displayOrder(input, UiBridge.SORT_CUSTOM, false, UiBridge.GROUP_NONE)
        assertEquals(listOf(zPinned, mPinned, a, b), custom)

        // Name sort puts pinned first (sorted by name), then unpinned (sorted by name).
        val byName = CodesOrder.displayOrder(input, UiBridge.SORT_NAME, false, UiBridge.GROUP_NONE)
        assertEquals(listOf(mPinned, zPinned, a, b), byName)

        // Recent sort puts pinned first (sorted by recency), then unpinned.
        val byRecent = CodesOrder.displayOrder(input, UiBridge.SORT_RECENT, true, UiBridge.GROUP_NONE)
        assertEquals(listOf(mPinned, zPinned, a, b), byRecent)

        // Usage sort puts pinned first (sorted by usage), then unpinned.
        val byUsage = CodesOrder.displayOrder(input, UiBridge.SORT_USAGE, true, UiBridge.GROUP_NONE)
        assertEquals(listOf(mPinned, zPinned, a, b), byUsage)
    }

    @Test
    fun pinnedEntriesFloatToTopInsideEachSection() {
        val a1 = entry("Alpha", "a", "com.a", pinned = false)
        val a2 = entry("Zed", "z", "com.a", pinned = true)
        val b1 = entry("Beta", "b", "com.b", pinned = false)
        val b2 = entry("Yolo", "y", "com.b", pinned = true)
        val order = CodesOrder.displayOrder(
            listOf(a1, a2, b1, b2),
            UiBridge.SORT_NAME,
            false,
            UiBridge.GROUP_SOURCE
        )
        assertEquals(listOf(a2, a1, b2, b1), order)
    }

    @Test
    fun findDuplicateIdsKeepsFirstOrMostUsedCopyPerKey() {
        val secret1 = "JBSWY3DPEHPK3PXP"
        val secret2 = "NB2W45DFOIZA===="

        val unique = entry("GitHub", "u", "com.a", secret = secret2)
        val dupFirst = entry("Google", "me@example.com", "com.a", secret = secret1, usageCount = 1, lastUsed = 10)
        val dupMostUsed = entry("Google", "me@example.com", "com.b", secret = secret1, usageCount = 5, lastUsed = 5)
        val dupUnused = entry("Google", "me@example.com", "com.c", secret = secret1, usageCount = 0, lastUsed = 0)

        val tieFirst = entry("Slack", "work", "com.a", secret = secret1, usageCount = 2, lastUsed = 20)
        val tieSecond = entry("Slack", "work", "com.b", secret = secret1, usageCount = 2, lastUsed = 20)

        val duplicates = CodesOrder.findDuplicateIds(
            listOf(unique, dupFirst, dupMostUsed, dupUnused, tieFirst, tieSecond)
        )

        assertEquals(setOf(dupFirst.id, dupUnused.id, tieSecond.id), duplicates)
    }

    @Test
    fun builtInChineseSourceLabelsLocalizeWhileCustomLabelsStayIntact() {
        val bw = entry("GitHub", "me", "com.bitwarden.authenticator", sourceLabel = "Bitwarden 验证器")
        val ga = entry("Google", "me", "com.google.android.apps.authenticator2", sourceLabel = "谷歌验证器")
        val custom = entry("Corp", "me", "com.bitwarden.authenticator", sourceLabel = "Work Auth")

        assertEquals("Bitwarden Authenticator", bw.displaySource())
        assertEquals("Google Authenticator", ga.displaySource())
        assertEquals("Work Auth", custom.displaySource())
        assertEquals("Bitwarden Authenticator", CodesOrder.sourceLabelOf(listOf(bw), bw.sourcePackage))
        assertEquals("Work Auth", CodesOrder.sourceLabelOf(listOf(custom), custom.sourcePackage))
    }

    private fun entry(
        issuer: String,
        name: String,
        source: String,
        sourceLabel: String = "",
        group: String = "",
        lastUsed: Long = 0,
        usageCount: Int = 0,
        type: String = TotpEntry.TYPE_TOTP,
        pinned: Boolean = false,
        secret: String = ""
    ): TotpEntry {
        val entry = TotpEntry()
        entry.issuer = issuer
        entry.name = name
        entry.sourcePackage = source
        entry.sourceLabel = sourceLabel
        entry.group = group
        entry.lastUsedAt = lastUsed
        entry.usageCount = usageCount
        entry.type = type
        entry.pinned = pinned
        entry.secret = secret
        return entry
    }
}
