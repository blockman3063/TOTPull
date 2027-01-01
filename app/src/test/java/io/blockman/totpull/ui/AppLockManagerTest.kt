package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockManagerTest {
    @Test
    fun pinMustBeFourToEightDigits() {
        assertFalse(AppLockCrypto.isValidPin(null))
        assertFalse(AppLockCrypto.isValidPin(""))
        assertFalse(AppLockCrypto.isValidPin("123"))
        assertFalse(AppLockCrypto.isValidPin("123456789"))
        assertFalse(AppLockCrypto.isValidPin("12ab"))
        assertTrue(AppLockCrypto.isValidPin("1234"))
        assertTrue(AppLockCrypto.isValidPin("12345678"))
    }

    @Test
    fun hashIsSaltedAndNeverEqualsPlaintext() {
        val pin = "2468"
        val saltA = AppLockCrypto.generateSalt()
        val saltB = AppLockCrypto.generateSalt()
        val hashA = AppLockCrypto.hashPin(pin, saltA, iterations = 2_000)
        val hashB = AppLockCrypto.hashPin(pin, saltB, iterations = 2_000)
        val hashAAgain = AppLockCrypto.hashPin(pin, saltA, iterations = 2_000)

        assertFalse(hashA.contentEquals(pin.toByteArray()))
        assertTrue(AppLockCrypto.hashesEqual(hashA, hashAAgain))
        assertFalse(AppLockCrypto.hashesEqual(hashA, hashB))
        assertNotEquals(AppLockCrypto.encode(saltA), AppLockCrypto.encode(saltB))
    }

    @Test
    fun verifyAcceptsMatchingPinAndRejectsWrongPin() {
        val pin = "135790"
        val salt = AppLockCrypto.generateSalt()
        val hash = AppLockCrypto.hashPin(pin, salt)
        val saltB64 = AppLockCrypto.encode(salt)
        val hashB64 = AppLockCrypto.encode(hash)

        assertTrue(AppLockCrypto.verifyPin(pin, saltB64, hashB64))
        assertFalse(AppLockCrypto.verifyPin("135791", saltB64, hashB64))
        assertFalse(AppLockCrypto.verifyPin("0000", saltB64, hashB64))
    }

    @Test
    fun resumeLocksAfterConfiguredTimeout() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.timeoutMs = 60_000L
        session.unlock()

        session.recordBackground(1_000L)
        assertFalse(session.shouldLockOnResume(30_000L))
        assertTrue(session.shouldLockOnResume(61_000L))
    }

    @Test
    fun immediateTimeoutLocksOnAnyBackgroundReturn() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.timeoutMs = 0L
        session.unlock()
        session.recordBackground(5_000L)
        assertTrue(session.shouldLockOnResume(5_000L))
        assertTrue(session.shouldLockOnResume(5_001L))
    }

    @Test
    fun disabledLockNeverLocksOnResume() {
        val session = AppLockSession()
        session.enabled = false
        session.hasPin = true
        session.timeoutMs = 0L
        session.recordBackground(1L)
        assertFalse(session.shouldLockOnResume(10_000L))
        session.lockIfEnabled()
        assertFalse(session.locked)
    }

    @Test
    fun coldStartLocksWhenEnabled() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.lockIfEnabled()
        assertTrue(session.locked)
        assertTrue(session.shouldLockOnResume(0L))
        session.unlock()
        assertFalse(session.locked)
        assertEquals(0L, session.lastBackgroundAt)
    }

    @Test
    fun lockoutCooldownThresholdsMatchFailureCounts() {
        listOf(-1, 0, 1, 2, 3, 4).forEach { failures ->
            assertEquals(
                "Expected 0ms cooldown for $failures failures",
                0L,
                AppLockLockoutPolicy.cooldownForFailures(failures),
            )
        }
        listOf(5, 6, 7).forEach { failures ->
            assertEquals(
                "Expected 30s cooldown for $failures failures",
                30_000L,
                AppLockLockoutPolicy.cooldownForFailures(failures),
            )
        }
        listOf(8, 9).forEach { failures ->
            assertEquals(
                "Expected 120s cooldown for $failures failures",
                120_000L,
                AppLockLockoutPolicy.cooldownForFailures(failures),
            )
        }
        listOf(10, 11, 50).forEach { failures ->
            assertEquals(
                "Expected 300s cooldown for $failures failures",
                300_000L,
                AppLockLockoutPolicy.cooldownForFailures(failures),
            )
        }
    }

    @Test
    fun remainingLockoutMsHandlesCountdownExpiryAndClockRollbackClamp() {
        val max = AppLockLockoutPolicy.MAX_LOCKOUT_MS
        assertEquals(300_000L, max)

        // Zero or negative target timestamp means no lockout
        assertEquals(0L, AppLockLockoutPolicy.remainingLockoutMs(0L, nowMs = 1_000_000L))
        assertEquals(0L, AppLockLockoutPolicy.remainingLockoutMs(-500L, nowMs = 1_000_000L))

        // Expired lockout returns 0
        assertEquals(0L, AppLockLockoutPolicy.remainingLockoutMs(1_000_000L, nowMs = 1_000_000L))
        assertEquals(0L, AppLockLockoutPolicy.remainingLockoutMs(1_000_000L, nowMs = 1_000_001L))

        // Active countdown returns exact remaining duration up to MAX_LOCKOUT_MS
        assertEquals(25_000L, AppLockLockoutPolicy.remainingLockoutMs(1_000_000L, nowMs = 975_000L))
        assertEquals(max, AppLockLockoutPolicy.remainingLockoutMs(1_000_000L, nowMs = 1_000_000L - max))

        // Backward wall-clock rollback clamps remaining time to MAX_LOCKOUT_MS instead of locking indefinitely
        assertEquals(max, AppLockLockoutPolicy.remainingLockoutMs(1_000_000_000L, nowMs = 1_000L))
        assertEquals(max, AppLockLockoutPolicy.remainingLockoutMs(1_000_000L, nowMs = 1_000_000L - max - 1L))
        assertEquals(max, AppLockLockoutPolicy.remainingLockoutMs(Long.MAX_VALUE, nowMs = 1_000L))
    }

    @Test
    fun pinVerifyResultVariantsExposeExpectedState() {
        val success: PinVerifyResult = PinVerifyResult.Success
        val wrong: PinVerifyResult = PinVerifyResult.WrongPin(failedAttempts = 5, cooldownMs = 30_000L)
        val lockedOut: PinVerifyResult = PinVerifyResult.LockedOut(remainingMs = 120_000L)

        assertTrue(success is PinVerifyResult.Success)
        assertEquals(PinVerifyResult.WrongPin(5, 30_000L), wrong)
        assertEquals(PinVerifyResult.LockedOut(120_000L), lockedOut)
    }

    @Test
    fun immediateSuppressionSkipsOneResumeWithinWindowThenLocksNormally() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.timeoutMs = 0L
        session.unlock()

        session.suppressNextBackgroundLock(nowElapsedMs = 1_000L, windowMs = 180_000L)
        session.recordBackground(1_050L)
        assertFalse(session.shouldLockOnResume(5_000L))

        // One-shot suppression is consumed on the first resume; a normal background trip locks immediately.
        session.recordBackground(10_000L)
        assertTrue(session.shouldLockOnResume(10_500L))
    }

    @Test
    fun immediateSuppressionExpiresAfterWindow() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.timeoutMs = 0L
        session.unlock()

        session.suppressNextBackgroundLock(nowElapsedMs = 1_000L, windowMs = 180_000L)
        session.recordBackground(1_050L)
        assertTrue(session.shouldLockOnResume(181_001L))
    }

    @Test
    fun suppressionNeverBypassesAlreadyLockedSession() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.timeoutMs = 0L
        session.lockIfEnabled()

        session.suppressNextBackgroundLock(nowElapsedMs = 1_000L, windowMs = 180_000L)
        session.recordBackground(1_050L)
        assertTrue(session.shouldLockOnResume(2_000L))
    }

    @Test
    fun clearBackgroundSuppressionCancelsActiveWindowSoImmediateTimeoutLocks() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.timeoutMs = 0L
        session.unlock()

        session.suppressNextBackgroundLock(nowElapsedMs = 1_000L, windowMs = 180_000L)
        session.clearBackgroundSuppression()
        session.recordBackground(1_050L)
        assertTrue(session.shouldLockOnResume(5_000L))
    }

    @Test
    fun shouldRecordBackgroundOnStopSkipsConfigChangesAndLocaleRecreate() {
        assertFalse(
            AppLockManager.shouldRecordBackgroundOnStop(
                isChangingConfigurations = true,
                recreatingForLocale = false
            )
        )
        assertFalse(
            AppLockManager.shouldRecordBackgroundOnStop(
                isChangingConfigurations = false,
                recreatingForLocale = true
            )
        )
        assertFalse(
            AppLockManager.shouldRecordBackgroundOnStop(
                isChangingConfigurations = true,
                recreatingForLocale = true
            )
        )
        assertTrue(
            AppLockManager.shouldRecordBackgroundOnStop(
                isChangingConfigurations = false,
                recreatingForLocale = false
            )
        )
        assertTrue(AppLockManager.shouldRecordBackgroundOnStop(isChangingConfigurations = false))
        assertFalse(AppLockManager.shouldRecordBackgroundOnStop(isChangingConfigurations = true))
    }

    @Test
    fun localeRecreateAndConfigChangeDoNotLockOrSuppressSubsequentBackground() {
        val session = AppLockSession()
        session.enabled = true
        session.hasPin = true
        session.timeoutMs = 0L
        session.unlock()

        // Locale-switch recreate() stops without recording background or installing suppression.
        if (AppLockManager.shouldRecordBackgroundOnStop(
                isChangingConfigurations = false,
                recreatingForLocale = true
            )
        ) {
            session.recordBackground(1_000L)
        }
        assertEquals(0L, session.lastBackgroundAt)
        assertEquals(0L, session.suppressUntilElapsedMs)
        assertFalse(session.shouldLockOnResume(1_200L))

        // Configuration-change stop also skips recording background and leaves no suppression.
        if (AppLockManager.shouldRecordBackgroundOnStop(
                isChangingConfigurations = true,
                recreatingForLocale = false
            )
        ) {
            session.recordBackground(2_000L)
        }
        assertEquals(0L, session.lastBackgroundAt)
        assertEquals(0L, session.suppressUntilElapsedMs)
        assertFalse(session.shouldLockOnResume(2_200L))

        // Subsequent real backgrounding (e.g. Home) immediately locks under timeoutMs == 0L.
        if (AppLockManager.shouldRecordBackgroundOnStop(
                isChangingConfigurations = false,
                recreatingForLocale = false
            )
        ) {
            session.recordBackground(3_000L)
        }
        assertEquals(3_000L, session.lastBackgroundAt)
        assertTrue(session.shouldLockOnResume(3_050L))
    }

    @Test
    fun biometricOfferAfterPinSetupOnlyRunsWhenEnablingOnAvailableDevice() {
        assertTrue(
            AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup(
                mode = AppLockSetupMode.ENABLE,
                biometricAvailable = true,
                biometricAlreadyEnabled = false
            )
        )
        assertFalse(
            AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup(
                mode = AppLockSetupMode.ENABLE,
                biometricAvailable = false,
                biometricAlreadyEnabled = false
            )
        )
        assertFalse(
            AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup(
                mode = AppLockSetupMode.ENABLE,
                biometricAvailable = true,
                biometricAlreadyEnabled = true
            )
        )
        assertFalse(
            AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup(
                mode = AppLockSetupMode.CHANGE,
                biometricAvailable = true,
                biometricAlreadyEnabled = false
            )
        )
        assertFalse(
            AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup(
                mode = AppLockSetupMode.DISABLE,
                biometricAvailable = true,
                biometricAlreadyEnabled = false
            )
        )
    }
}
