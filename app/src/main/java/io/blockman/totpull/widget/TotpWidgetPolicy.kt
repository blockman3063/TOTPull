package io.blockman.totpull.widget

/**
 * Home-screen widget privacy gate. Plaintext OTP codes are never shown when
 * App Lock or Hide Codes is enabled.
 */
object TotpWidgetPolicy {
    enum class Mode { CODES, LOCKED, HIDDEN, EMPTY }

    fun mode(appLockEnabled: Boolean, hideCodes: Boolean, entryCount: Int): Mode {
        if (appLockEnabled) {
            return Mode.LOCKED
        }
        if (hideCodes) {
            return Mode.HIDDEN
        }
        if (entryCount <= 0) {
            return Mode.EMPTY
        }
        return Mode.CODES
    }

    fun mayShowPlaintextCodes(appLockEnabled: Boolean, hideCodes: Boolean): Boolean {
        return !appLockEnabled && !hideCodes
    }
}
