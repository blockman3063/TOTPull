package io.blockman.totpull.ui

/**
 * First-run / security checklist visibility. Shown when setup is unfinished, or
 * when the vault already has entries but neither App Lock nor an encrypted backup
 * is in place. A user dismiss hides the card until the next process unless setup
 * is still unfinished.
 */
object OnboardingPolicy {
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
}
