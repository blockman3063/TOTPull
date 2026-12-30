package io.blockman.totpull.ui

/**
 * Pure reminder policy for encrypted vault backups.
 *
 * Remind when the vault has entries and either no encrypted backup has ever been
 * recorded, or the last encrypted backup is older than [REMIND_AFTER_MS]. A snooze
 * timestamp hides the banner until that instant.
 */
object BackupReminderPolicy {
    const val REMIND_AFTER_MS: Long = 30L * 24L * 60L * 60L * 1000L
    const val SNOOZE_MS: Long = 7L * 24L * 60L * 60L * 1000L

    fun shouldRemind(
        vaultNonEmpty: Boolean,
        lastEncryptedBackupAt: Long,
        snoozedUntil: Long,
        nowMs: Long
    ): Boolean {
        if (!vaultNonEmpty) {
            return false
        }
        if (snoozedUntil > nowMs) {
            return false
        }
        if (lastEncryptedBackupAt <= 0L) {
            return true
        }
        return nowMs - lastEncryptedBackupAt > REMIND_AFTER_MS
    }

    fun snoozeUntil(nowMs: Long): Long = nowMs + SNOOZE_MS
}
