package io.blockman.totpull.ui

/**
 * First-run / security checklist visibility. Shown when setup is unfinished, or
 * when the vault already has entries but neither App Lock nor an encrypted backup
 * is in place. A user dismiss hides the card until the next process unless setup
 * is still unfinished.
 */
object OnboardingPolicy {
    const val ONBOARDING_STEP_COUNT = 5

    /** Clamps a pager index into `[0, stepCount - 1]`, or `0` when [stepCount] is not positive. */
    @JvmStatic
    fun clampOnboardingPage(page: Int, stepCount: Int = ONBOARDING_STEP_COUNT): Int {
        if (stepCount <= 0) {
            return 0
        }
        return page.coerceIn(0, stepCount - 1)
    }

    /**
     * After a locale-driven activity recreation, only restore Settings Appearance L2
     * when the onboarding overlay is not currently active.
     */
    @JvmStatic
    fun shouldRestoreSettingsAfterLocaleChange(onboardingActive: Boolean): Boolean =
        !onboardingActive

    fun shouldShow(
        setupDone: Boolean,
        vaultHasEntries: Boolean,
        appLockEnabled: Boolean,
        lastEncryptedBackupAt: Long,
        dismissed: Boolean
    ): Boolean {
        if (!setupDone) {
            return !dismissed
        }
        if (dismissed) {
            return false
        }
        if (!vaultHasEntries) {
            return false
        }
        return !appLockEnabled && lastEncryptedBackupAt <= 0L
    }

    /**
     * Full-screen first-launch guide: only for brand-new installs with an empty vault and
     * unfinished setup. Upgrading users with existing entries or completed setup are not interrupted.
     */
    fun shouldShowFirstLaunchGuide(
        guideDone: Boolean,
        vaultHasEntries: Boolean,
        setupDone: Boolean
    ): Boolean = !guideDone && !vaultHasEntries && !setupDone
}
