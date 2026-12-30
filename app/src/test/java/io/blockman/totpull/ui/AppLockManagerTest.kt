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
}
