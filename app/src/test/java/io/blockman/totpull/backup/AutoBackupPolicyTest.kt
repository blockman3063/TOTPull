package io.blockman.totpull.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupPolicyTest {

    private val now = 1_700_000_000_000L

    @Test
    fun offOrEmptyVaultNeverDue() {
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                enabled = true,
                intervalDays = AutoBackupPolicy.INTERVAL_DAILY,
                lastAutoBackupAtMs = 0L,
                nowMs = now,
                hasVaultEntries = false,
            ),
        )
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                enabled = true,
                intervalDays = AutoBackupPolicy.INTERVAL_OFF,
                lastAutoBackupAtMs = 0L,
                nowMs = now,
                hasVaultEntries = true,
            ),
        )
    }

    @Test
    fun firstBackupDueWhenNeverRun() {
        assertTrue(
            AutoBackupPolicy.isBackupDue(
                enabled = true,
                intervalDays = AutoBackupPolicy.INTERVAL_WEEKLY,
                lastAutoBackupAtMs = 0L,
                nowMs = now,
                hasVaultEntries = true,
            ),
        )
    }

    @Test
    fun dailyIntervalRespectsElapsedTime() {
        val last = now - 86_400_000L
        assertTrue(
            AutoBackupPolicy.isBackupDue(
                enabled = true,
                intervalDays = AutoBackupPolicy.INTERVAL_DAILY,
                lastAutoBackupAtMs = last,
                nowMs = now,
                hasVaultEntries = true,
            ),
        )
        assertFalse(
            AutoBackupPolicy.isBackupDue(
                enabled = true,
                intervalDays = AutoBackupPolicy.INTERVAL_DAILY,
                lastAutoBackupAtMs = now - 12 * 3_600_000L,
                nowMs = now,
                hasVaultEntries = true,
            ),
        )
    }

    @Test
    fun filenameUsesUtcStamp() {
        assertEquals(
            "totpull-auto-20231114-221320.totpull",
            AutoBackupPolicy.buildFilename(1_700_000_000_000L),
        )
    }

    @Test
    fun retentionKeepsLatestFive() {
        val files = (1..7).map { idx ->
            "totpull-auto-2024010${idx}-12000$idx.totpull"
        }
        val prune = AutoBackupPolicy.filenamesToPrune(files, keepCount = 5)
        assertEquals(2, prune.size)
        assertTrue(prune.all { it < "totpull-auto-20240105-120005.totpull" })
    }

    @Test
    fun sanitizeRetentionCountAcceptsAllowedAndDefaultsInvalidToFive() {
        assertEquals(AutoBackupPolicy.RETENTION_3, AutoBackupPolicy.sanitizeRetentionCount(3))
        assertEquals(AutoBackupPolicy.RETENTION_5, AutoBackupPolicy.sanitizeRetentionCount(5))
        assertEquals(AutoBackupPolicy.RETENTION_10, AutoBackupPolicy.sanitizeRetentionCount(10))

        listOf(-5, 0, 1, 2, 4, 6, 9, 11, 99).forEach { invalid ->
            assertEquals(
                "Expected default retention for $invalid",
                AutoBackupPolicy.DEFAULT_RETENTION_COUNT,
                AutoBackupPolicy.sanitizeRetentionCount(invalid),
            )
        }
    }

    @Test
    fun filenamesToPruneRespectsKeepCountThreeFiveTenAndIgnoresNonAutoBackups() {
        val autoFilesNewestToOldest = (12 downTo 1).map { idx ->
            val day = idx.toString().padStart(2, '0')
            "totpull-auto-202402$day-080000.totpull"
        }
        val unrelated = listOf(
            "manual-backup.totpull",
            "totpull-auto-20240201-080000.totpull.json",
            "notes.txt",
            "totpull-auto-20240101-000000.tmp",
        )
        // Deliberately unsorted mixed input
        val mixed = (autoFilesNewestToOldest.reversed() + unrelated).shuffled(java.util.Random(42))

        val pruneKeep3 = AutoBackupPolicy.filenamesToPrune(mixed, keepCount = AutoBackupPolicy.RETENTION_3)
        assertEquals(autoFilesNewestToOldest.drop(3), pruneKeep3)
        assertTrue(pruneKeep3.none { it in unrelated })

        val pruneKeep5 = AutoBackupPolicy.filenamesToPrune(mixed, keepCount = AutoBackupPolicy.RETENTION_5)
        assertEquals(autoFilesNewestToOldest.drop(5), pruneKeep5)
        assertTrue(pruneKeep5.none { it in unrelated })

        val pruneKeep10 = AutoBackupPolicy.filenamesToPrune(mixed, keepCount = AutoBackupPolicy.RETENTION_10)
        assertEquals(autoFilesNewestToOldest.drop(10), pruneKeep10)
        assertTrue(pruneKeep10.none { it in unrelated })

        // When total size exceeds keepCount only because of unrelated files, nothing is pruned
        val onlyFourAutoWithUnrelated = autoFilesNewestToOldest.take(4) + unrelated
        assertEquals(emptyList<String>(), AutoBackupPolicy.filenamesToPrune(onlyFourAutoWithUnrelated, keepCount = 5))
        assertEquals(emptyList<String>(), AutoBackupPolicy.filenamesToPrune(autoFilesNewestToOldest, keepCount = 0))
    }

    @Test
    fun settingsEntryActionRequiresPassphraseBeforeOpeningSettings() {
        assertEquals(
            AutoBackupPolicy.SettingsEntryAction.PROMPT_PASSPHRASE,
            AutoBackupPolicy.settingsEntryAction(hasPassphrase = false),
        )
        assertEquals(
            AutoBackupPolicy.SettingsEntryAction.OPEN_SETTINGS,
            AutoBackupPolicy.settingsEntryAction(hasPassphrase = true),
        )
    }

    @Test
    fun sanitizeIntervalRejectsUnknownValues() {
        assertEquals(AutoBackupPolicy.INTERVAL_OFF, AutoBackupPolicy.sanitizeIntervalDays(99))
    }

    @Test
    fun parseBackupTimestampPrefersFilenameUtcStampAndFallsBackForCustomNames() {
        assertEquals(
            1_700_000_000_000L,
            AutoBackupManager.parseBackupTimestampMs("totpull-auto-20231114-221320.totpull", fallbackMs = 123L),
        )
        assertEquals(
            987_654L,
            AutoBackupManager.parseBackupTimestampMs("custom-snapshot.totpull", fallbackMs = 987_654L),
        )
        assertEquals(
            42L,
            AutoBackupManager.parseBackupTimestampMs("totpull-auto-badstamp.totpull", fallbackMs = 42L),
        )
        assertEquals(
            0L,
            AutoBackupManager.parseBackupTimestampMs("custom-snapshot.totpull", fallbackMs = -5L),
        )
    }

    @Test
    fun snapshotComparatorOrdersNewestTimestampThenDisplayName() {
        val older = AutoBackupManager.BackupSnapshot(
            id = "1",
            displayName = "totpull-auto-20240101-100000.totpull",
            timestampMs = 1_704_103_200_000L,
            sizeBytes = 512L,
            isSaf = false,
            uriOrPath = "/tmp/1",
        )
        val sameTsA = older.copy(id = "2", displayName = "a.totpull", timestampMs = 1_704_189_600_000L)
        val sameTsB = older.copy(id = "3", displayName = "b.totpull", timestampMs = 1_704_189_600_000L)

        val sorted = listOf(older, sameTsA, sameTsB).sortedWith(
            compareByDescending<AutoBackupManager.BackupSnapshot> { it.timestampMs }
                .thenByDescending { it.displayName }
        )
        assertEquals(listOf(sameTsB, sameTsA, older), sorted)
    }
}