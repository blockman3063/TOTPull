package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultHealthPolicyTest {
    private val now = 1_700_000_000_000L
    private val strongSecret = TotpGenerator.base32Encode(ByteArray(20) { 0x11 })
    private val tenByteSecret = TotpGenerator.base32Encode(ByteArray(10) { 0x22 })
    private val shortSecret = TotpGenerator.base32Encode(ByteArray(9) { 0x33 })

    @Test
    fun healthyVaultHasNoIssues() {
        val report = VaultHealthPolicy.audit(
            entries = listOf(healthyEntry("GitHub", "Work")),
            appLockEnabled = true,
            hasRecentEncryptedBackup = true,
            autoBackupEnabled = true
        )
        assertEquals(0, report.duplicateSecretCount)
        assertEquals(0, report.weakSecretCount)
        assertEquals(0, report.missingIssuerCount)
        assertEquals(0, report.ungroupedCount)
        assertEquals(0, report.issuesCount)
        assertEquals(VaultHealthStatus.HEALTHY, report.status)
        assertTrue(report.appLockEnabled)
        assertTrue(report.hasRecentEncryptedBackup)
        assertTrue(report.autoBackupEnabled)
    }

    @Test
    fun duplicateSecretsCountExtrasOnly() {
        val first = healthyEntry("GitHub", "Work")
        val second = healthyEntry("GitHub Mirror", "Work").apply { secret = first.secret }
        val third = healthyEntry("Other", "Work", TotpGenerator.base32Encode(ByteArray(20) { 0x44 }))
        val report = VaultHealthPolicy.audit(
            entries = listOf(first, second, third),
            appLockEnabled = true,
            hasRecentEncryptedBackup = true,
            autoBackupEnabled = true
        )
        assertEquals(1, report.duplicateSecretCount)
        assertEquals(VaultHealthStatus.ACTION_NEEDED, report.status)
        assertTrue(report.issuesCount >= 1)
    }

    @Test
    fun weakAndEmptySecretsAreCountedForSupportedEntries() {
        val weak = healthyEntry("Weak", "Work").apply { secret = shortSecret }
        val empty = healthyEntry("Empty", "Work").apply { secret = "" }
        val tenBytes = healthyEntry("Ten", "Work").apply { secret = tenByteSecret }
        val yandex = healthyEntry("Yandex", "Work").apply {
            type = TotpEntry.TYPE_YANDEX
            secret = shortSecret
        }
        val report = VaultHealthPolicy.audit(
            entries = listOf(weak, empty, tenBytes, yandex),
            appLockEnabled = true,
            hasRecentEncryptedBackup = true,
            autoBackupEnabled = true
        )
        assertEquals(2, report.weakSecretCount)
        assertEquals(VaultHealthStatus.ACTION_NEEDED, report.status)
        assertFalse(VaultHealthPolicy.isWeakSecret(tenByteSecret))
        assertTrue(VaultHealthPolicy.isWeakSecret(shortSecret))
        assertTrue(VaultHealthPolicy.isWeakSecret(""))
    }

    @Test
    fun missingIssuerAndGroupAreAttentionWhenSecurityIsOk() {
        val missingIssuer = healthyEntry("", "Work")
        val ungrouped = healthyEntry("GitHub", "", TotpGenerator.base32Encode(ByteArray(20) { 0x55 }))
        val report = VaultHealthPolicy.audit(
            entries = listOf(missingIssuer, ungrouped),
            appLockEnabled = true,
            hasRecentEncryptedBackup = true,
            autoBackupEnabled = true
        )
        assertEquals(1, report.missingIssuerCount)
        assertEquals(1, report.ungroupedCount)
        assertEquals(2, report.issuesCount)
        assertEquals(VaultHealthStatus.ATTENTION, report.status)
    }

    @Test
    fun securityChecklistFlagsDriveStatus() {
        val entries = listOf(healthyEntry("GitHub", "Work"))

        val noLock = VaultHealthPolicy.audit(
            entries = entries,
            appLockEnabled = false,
            hasRecentEncryptedBackup = true,
            autoBackupEnabled = true
        )
        assertEquals(VaultHealthStatus.ACTION_NEEDED, noLock.status)
        assertEquals(1, noLock.issuesCount)

        val staleBackup = VaultHealthPolicy.audit(
            entries = entries,
            appLockEnabled = true,
            hasRecentEncryptedBackup = false,
            autoBackupEnabled = true
        )
        assertEquals(VaultHealthStatus.ACTION_NEEDED, staleBackup.status)

        val noAutoBackup = VaultHealthPolicy.audit(
            entries = entries,
            appLockEnabled = true,
            hasRecentEncryptedBackup = true,
            autoBackupEnabled = false
        )
        assertEquals(VaultHealthStatus.ATTENTION, noAutoBackup.status)
        assertEquals(1, noAutoBackup.issuesCount)
    }

    @Test
    fun recentEncryptedBackupUsesThirtyDayWindow() {
        assertFalse(VaultHealthPolicy.hasRecentEncryptedBackup(0L, now))
        assertTrue(
            VaultHealthPolicy.hasRecentEncryptedBackup(
                now - VaultHealthPolicy.RECENT_BACKUP_MS,
                now
            )
        )
        assertFalse(
            VaultHealthPolicy.hasRecentEncryptedBackup(
                now - VaultHealthPolicy.RECENT_BACKUP_MS - 1L,
                now
            )
        )
    }

    private fun healthyEntry(
        issuer: String,
        group: String,
        secret: String = strongSecret
    ): TotpEntry {
        return TotpEntry().apply {
            this.issuer = issuer
            this.name = "account"
            this.group = group
            this.secret = secret
            this.type = TotpEntry.TYPE_TOTP
        }
    }
}
