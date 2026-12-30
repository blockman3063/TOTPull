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
    fun sanitizeIntervalRejectsUnknownValues() {
        assertEquals(AutoBackupPolicy.INTERVAL_OFF, AutoBackupPolicy.sanitizeIntervalDays(99))
    }
}