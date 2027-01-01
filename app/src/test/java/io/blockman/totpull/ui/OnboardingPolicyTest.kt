package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingPolicyTest {
    @Test
    fun onboardingStepCount_isFive() {
        assertEquals(5, OnboardingPolicy.ONBOARDING_STEP_COUNT)
    }

    @Test
    fun clampOnboardingPage_clampsWithinDefaultRange() {
        assertEquals(0, OnboardingPolicy.clampOnboardingPage(-5))
        assertEquals(0, OnboardingPolicy.clampOnboardingPage(0))
        assertEquals(2, OnboardingPolicy.clampOnboardingPage(2))
        assertEquals(4, OnboardingPolicy.clampOnboardingPage(4))
        assertEquals(4, OnboardingPolicy.clampOnboardingPage(5))
        assertEquals(4, OnboardingPolicy.clampOnboardingPage(99))
    }

    @Test
    fun clampOnboardingPage_handlesCustomAndNonPositiveStepCounts() {
        assertEquals(0, OnboardingPolicy.clampOnboardingPage(-1, stepCount = 3))
        assertEquals(1, OnboardingPolicy.clampOnboardingPage(1, stepCount = 3))
        assertEquals(2, OnboardingPolicy.clampOnboardingPage(5, stepCount = 3))
        assertEquals(0, OnboardingPolicy.clampOnboardingPage(2, stepCount = 0))
        assertEquals(0, OnboardingPolicy.clampOnboardingPage(2, stepCount = -4))
    }

    @Test
    fun shouldRestoreSettingsAfterLocaleChange_followsInverseOfOnboardingActive() {
        assertFalse(OnboardingPolicy.shouldRestoreSettingsAfterLocaleChange(onboardingActive = true))
        assertTrue(OnboardingPolicy.shouldRestoreSettingsAfterLocaleChange(onboardingActive = false))
    }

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