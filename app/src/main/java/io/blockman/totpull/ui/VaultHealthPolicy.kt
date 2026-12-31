package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator

enum class VaultHealthStatus {
    HEALTHY,
    ATTENTION,
    ACTION_NEEDED
}

/**
 * Offline vault audit. Counts hygiene issues and security checklist gaps without
 * touching disk, so unit tests can cover every boundary with in-memory entries.
 */
data class VaultHealthReport(
    val duplicateSecretCount: Int,
    val weakSecretCount: Int,
    val missingIssuerCount: Int,
    val ungroupedCount: Int,
    val appLockEnabled: Boolean,
    val hasRecentEncryptedBackup: Boolean,
    val autoBackupEnabled: Boolean,
    val issuesCount: Int,
    val status: VaultHealthStatus
)

object VaultHealthPolicy {
    const val WEAK_SECRET_BYTES: Int = 10
    const val RECENT_BACKUP_MS: Long = 30L * 24L * 60L * 60L * 1000L

    fun hasRecentEncryptedBackup(lastEncryptedBackupAt: Long, nowMs: Long): Boolean {
        if (lastEncryptedBackupAt <= 0L) {
            return false
        }
        return nowMs - lastEncryptedBackupAt <= RECENT_BACKUP_MS
    }

    fun audit(
        entries: List<TotpEntry>,
        appLockEnabled: Boolean,
        hasRecentEncryptedBackup: Boolean,
        autoBackupEnabled: Boolean
    ): VaultHealthReport {
        val duplicateSecretCount = countDuplicateSecrets(entries)
        var weakSecretCount = 0
        var missingIssuerCount = 0
        var ungroupedCount = 0
        for (entry in entries) {
            if (entry.issuer.isNullOrBlank()) {
                missingIssuerCount++
            }
            if (entry.group.isNullOrBlank()) {
                ungroupedCount++
            }
            if (entry.isSupported && isWeakSecret(entry.secret)) {
                weakSecretCount++
            }
        }

        var issuesCount = duplicateSecretCount + weakSecretCount + missingIssuerCount + ungroupedCount
        if (!appLockEnabled) {
            issuesCount++
        }
        if (!hasRecentEncryptedBackup) {
            issuesCount++
        }
        if (!autoBackupEnabled) {
            issuesCount++
        }

        val status = when {
            duplicateSecretCount > 0 ||
                weakSecretCount > 0 ||
                !appLockEnabled ||
                !hasRecentEncryptedBackup -> VaultHealthStatus.ACTION_NEEDED
            missingIssuerCount > 0 ||
                ungroupedCount > 0 ||
                !autoBackupEnabled -> VaultHealthStatus.ATTENTION
            else -> VaultHealthStatus.HEALTHY
        }

        return VaultHealthReport(
            duplicateSecretCount = duplicateSecretCount,
            weakSecretCount = weakSecretCount,
            missingIssuerCount = missingIssuerCount,
            ungroupedCount = ungroupedCount,
            appLockEnabled = appLockEnabled,
            hasRecentEncryptedBackup = hasRecentEncryptedBackup,
            autoBackupEnabled = autoBackupEnabled,
            issuesCount = issuesCount,
            status = status
        )
    }

    internal fun isWeakSecret(secret: String?): Boolean {
        val decoded = TotpGenerator.decodeSecret(secret)
        return decoded.isEmpty() || decoded.size < WEAK_SECRET_BYTES
    }

    /**
     * Extra copies only: three entries sharing one canonical secret contribute 2.
     * Blank secrets are skipped here because they already count as weak.
     */
    internal fun countDuplicateSecrets(entries: List<TotpEntry>): Int {
        val counts = HashMap<String, Int>()
        for (entry in entries) {
            val canonical = TotpGenerator.canonicalSecret(entry.secret)
            if (canonical.isEmpty()) {
                continue
            }
            counts[canonical] = (counts[canonical] ?: 0) + 1
        }
        var extras = 0
        for (count in counts.values) {
            if (count > 1) {
                extras += count - 1
            }
        }
        return extras
    }
}
