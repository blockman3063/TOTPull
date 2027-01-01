package io.blockman.totpull.backup

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure scheduling and filename policy for local SAF auto-backups.
 */
object AutoBackupPolicy {

    const val INTERVAL_OFF = 0
    const val INTERVAL_DAILY = 1
    const val INTERVAL_EVERY_3_DAYS = 3
    const val INTERVAL_WEEKLY = 7

    const val RETENTION_3 = 3
    const val RETENTION_5 = 5
    const val RETENTION_10 = 10
    const val DEFAULT_RETENTION_COUNT = RETENTION_5
    const val AUTO_BACKUP_PREFIX = "totpull-auto-"
    const val AUTO_BACKUP_SUFFIX = ".totpull"

    private val FILE_STAMP: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US).withZone(ZoneOffset.UTC)

    enum class SettingsEntryAction {
        OPEN_SETTINGS,
        PROMPT_PASSPHRASE,
    }

    @JvmStatic
    fun settingsEntryAction(hasPassphrase: Boolean): SettingsEntryAction {
        return if (hasPassphrase) {
            SettingsEntryAction.OPEN_SETTINGS
        } else {
            SettingsEntryAction.PROMPT_PASSPHRASE
        }
    }

    fun isBackupDue(
        enabled: Boolean,
        intervalDays: Int,
        lastAutoBackupAtMs: Long,
        nowMs: Long,
        hasVaultEntries: Boolean,
    ): Boolean {
        if (!enabled || intervalDays <= 0 || !hasVaultEntries) {
            return false
        }
        if (lastAutoBackupAtMs <= 0L) {
            return true
        }
        val intervalMs = intervalDays.toLong() * 86_400_000L
        return nowMs - lastAutoBackupAtMs >= intervalMs
    }

    @JvmStatic
    fun sanitizeIntervalDays(days: Int): Int {
        return when (days) {
            INTERVAL_OFF,
            INTERVAL_DAILY,
            INTERVAL_EVERY_3_DAYS,
            INTERVAL_WEEKLY,
            -> days
            else -> INTERVAL_OFF
        }
    }

    @JvmStatic
    fun sanitizeRetentionCount(count: Int): Int {
        return when (count) {
            RETENTION_3,
            RETENTION_5,
            RETENTION_10,
            -> count
            else -> DEFAULT_RETENTION_COUNT
        }
    }

    fun buildFilename(nowMs: Long): String {
        val stamp = FILE_STAMP.format(Instant.ofEpochMilli(nowMs))
        return AUTO_BACKUP_PREFIX + stamp + AUTO_BACKUP_SUFFIX
    }

    /**
     * Keeps the newest [keepCount] names from [filenames] (lexicographic order works for our
     * timestamp pattern) and returns names that should be deleted.
     */
    fun filenamesToPrune(filenames: List<String>, keepCount: Int = DEFAULT_RETENTION_COUNT): List<String> {
        if (keepCount <= 0 || filenames.size <= keepCount) {
            return emptyList()
        }
        val sorted = filenames
            .filter { it.startsWith(AUTO_BACKUP_PREFIX) && it.endsWith(AUTO_BACKUP_SUFFIX) }
            .sortedDescending()
        if (sorted.size <= keepCount) {
            return emptyList()
        }
        return sorted.drop(keepCount)
    }
}