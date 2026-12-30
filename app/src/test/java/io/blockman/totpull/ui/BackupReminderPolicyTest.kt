package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupReminderPolicyTest {
    private val now = 1_700_000_000_000L

    @Test
    fun emptyVaultNeverReminds() {
        assertFalse(
            BackupReminderPolicy.shouldRemind(
                vaultNonEmpty = false,
                lastEncryptedBackupAt = 0L,
                snoozedUntil = 0L,
                nowMs = now
            )
        )
    }

    @Test
    fun neverBackedUpVaultReminds() {
        assertTrue(
            BackupReminderPolicy.shouldRemind(
                vaultNonEmpty = true,
                lastEncryptedBackupAt = 0L,
                snoozedUntil = 0L,
                nowMs = now
            )
        )
    }

    @Test
    fun recentBackupDoesNotRemind() {
        assertFalse(
            BackupReminderPolicy.shouldRemind(
                vaultNonEmpty = true,
                lastEncryptedBackupAt = now - BackupReminderPolicy.REMIND_AFTER_MS + 1_000L,
                snoozedUntil = 0L,
                nowMs = now
            )
        )
    }

    @Test
    fun staleBackupRemindsAfterThirtyDays() {
        assertTrue(
            BackupReminderPolicy.shouldRemind(
                vaultNonEmpty = true,
                lastEncryptedBackupAt = now - BackupReminderPolicy.REMIND_AFTER_MS - 1L,
                snoozedUntil = 0L,
                nowMs = now
            )
        )
    }

    @Test
    fun snoozeHidesReminderForSevenDays() {
        val until = BackupReminderPolicy.snoozeUntil(now)
        assertEquals(now + BackupReminderPolicy.SNOOZE_MS, until)
        assertFalse(
            BackupReminderPolicy.shouldRemind(
                vaultNonEmpty = true,
                lastEncryptedBackupAt = 0L,
                snoozedUntil = until,
                nowMs = now + 1_000L
            )
        )
        assertTrue(
            BackupReminderPolicy.shouldRemind(
                vaultNonEmpty = true,
                lastEncryptedBackupAt = 0L,
                snoozedUntil = until,
                nowMs = until + 1L
            )
        )
    }
}
