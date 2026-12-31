package io.blockman.totpull.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingPolicyTest {
    @Test
    fun firstLaunchGuide_brandNewInstall() {
        assertTrue(
            OnboardingPolicy.shouldShowFirstLaunchGuide(
                guideDone = false,
                vaultHasEntries = false,
                setupDone = false
            )
        )
    }

    @Test
    fun firstLaunchGuide_hiddenWhenGuideDone() {
        assertFalse(
            OnboardingPolicy.shouldShowFirstLaunchGuide(
                guideDone = true,
                vaultHasEntries = false,
                setupDone = false
            )
        )
    }

    @Test
    fun firstLaunchGuide_hiddenWhenVaultHasEntries() {
        assertFalse(
            OnboardingPolicy.shouldShowFirstLaunchGuide(
                guideDone = false,
                vaultHasEntries = true,
                setupDone = false
            )
        )
    }

    @Test
    fun firstLaunchGuide_hiddenWhenSetupDone() {
        assertFalse(
            OnboardingPolicy.shouldShowFirstLaunchGuide(
                guideDone = false,
                vaultHasEntries = false,
                setupDone = true
            )
        )
    }

    @Test
    fun securityChecklist_shownWhenSetupUnfinishedAndNotDismissed() {
        assertTrue(
            OnboardingPolicy.shouldShow(
                setupDone = false,
                vaultHasEntries = false,
                appLockEnabled = false,
                lastEncryptedBackupAt = 0L,
                dismissed = false
            )
        )
    }

    @Test
    fun securityChecklist_hiddenWhenDismissedBeforeSetupDone() {
        assertFalse(
            OnboardingPolicy.shouldShow(
                setupDone = false,
                vaultHasEntries = false,
                appLockEnabled = false,
                lastEncryptedBackupAt = 0L,
                dismissed = true
            )
        )
    }

    @Test
    fun securityChecklist_shownWhenVaultHasEntriesWithoutLockOrBackup() {
        assertTrue(
            OnboardingPolicy.shouldShow(
                setupDone = true,
                vaultHasEntries = true,
                appLockEnabled = false,
                lastEncryptedBackupAt = 0L,
                dismissed = false
            )
        )
    }

    @Test
    fun securityChecklist_hiddenWhenAppLockEnabled() {
        assertFalse(
            OnboardingPolicy.shouldShow(
                setupDone = true,
                vaultHasEntries = true,
                appLockEnabled = true,
                lastEncryptedBackupAt = 0L,
                dismissed = false
            )
        )
    }

    @Test
    fun securityChecklist_hiddenWhenEncryptedBackupExists() {
        assertFalse(
            OnboardingPolicy.shouldShow(
                setupDone = true,
                vaultHasEntries = true,
                appLockEnabled = false,
                lastEncryptedBackupAt = 1L,
                dismissed = false
            )
        )
    }

    @Test
    fun securityChecklist_hiddenWhenEmptyVaultAfterSetup() {
        assertFalse(
            OnboardingPolicy.shouldShow(
                setupDone = true,
                vaultHasEntries = false,
                appLockEnabled = false,
                lastEncryptedBackupAt = 0L,
                dismissed = false
            )
        )
    }
}