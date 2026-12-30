package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingBufferTest {
    private val key = ByteArray(16) { it.toByte() }
    private val payload = """[{"otpauth":"otpauth://totp/Demo?secret=JBSWY3DPEHPK3PXP"}]"""

    @Test
    fun sealedRoundTripWithinTtl() {
        val now = 1_700_000_000_000L
        val sealed = IncomingBuffer.seal(payload, key, now)
        assertTrue(sealed.startsWith("v1s:"))
        assertNotEquals(payload, sealed)
        assertEquals(payload, IncomingBuffer.open(sealed, key, now + 1_000L))
    }

    @Test
    fun plaintextFallbackRoundTripWithinTtl() {
        val now = 1_700_000_000_000L
        val sealed = IncomingBuffer.seal(payload, null, now)
        assertTrue(sealed.startsWith("v1p:"))
        assertEquals(payload, IncomingBuffer.open(sealed, null, now + 1_000L))
    }

    @Test
    fun staleBufferExpiresAfterFiveMinutes() {
        val now = 1_700_000_000_000L
        val sealed = IncomingBuffer.seal(payload, key, now)
        assertNull(IncomingBuffer.open(sealed, key, now + IncomingBuffer.TTL_MS + 1L))
        assertTrue(IncomingBuffer.expired(now, now + IncomingBuffer.TTL_MS + 1L))
        assertFalse(IncomingBuffer.expired(now, now + IncomingBuffer.TTL_MS))
    }

    @Test
    fun legacyUnstampedPlaintextIsRejected() {
        assertNull(IncomingBuffer.open(payload, key, System.currentTimeMillis()))
    }
}
