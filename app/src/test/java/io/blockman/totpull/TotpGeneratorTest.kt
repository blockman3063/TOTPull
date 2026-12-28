package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpGeneratorTest {
    private val testSecret = "JBSWY3DPEHPK3PXP"

    @Test
    fun generateNextMatchesNextPeriodExactlyAtBoundaries() {
        val entry = TotpEntry().apply {
            type = TotpEntry.TYPE_TOTP
            secret = testSecret
            algorithm = "SHA1"
            digits = 6
            period = 30
        }

        // Right before boundary (29.999s) -> counter 0 -> next is counter 1 (30.000s)
        val atEndOfZero = 29_999L
        val atStartOfOne = 30_000L
        assertEquals(
            TotpGenerator.generateAt(entry, atStartOfOne),
            TotpGenerator.generateNext(entry, atEndOfZero)
        )
        assertNotEquals(
            TotpGenerator.generateAt(entry, atEndOfZero),
            TotpGenerator.generateNext(entry, atEndOfZero)
        )

        // Right at boundary (30.000s) -> counter 1 -> next is counter 2 (60.000s)
        val atStartOfTwo = 60_000L
        assertEquals(
            TotpGenerator.generateAt(entry, atStartOfTwo),
            TotpGenerator.generateNext(entry, atStartOfOne)
        )
    }

    @Test
    fun generateNextSupportsSteamEvenWhenPeriodUnset() {
        val steam = TotpEntry().apply {
            type = TotpEntry.TYPE_STEAM
            secret = testSecret
            period = 0
        }
        val t0 = 59_500L
        val t1 = 60_000L
        assertEquals(5, TotpGenerator.generateNext(steam, t0).length)
        assertEquals(
            TotpGenerator.generateAt(steam, t1),
            TotpGenerator.generateNext(steam, t0)
        )
    }

    @Test
    fun shortBase32SecretGeneratesTotp() {
        val entry = TotpEntry().apply {
            type = TotpEntry.TYPE_TOTP
            secret = "GASDDAS"
            algorithm = "SHA1"
            digits = 6
            period = 30
        }
        assertTrue(TotpGenerator.isValidBase32(entry.secret))
        val code = TotpGenerator.generateTotp(entry, 1_700_000_000_000L)
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
    }

    @Test
    fun generateNextReturnsEmptyForHotp() {
        val hotp = TotpEntry().apply {
            type = TotpEntry.TYPE_HOTP
            secret = testSecret
            counter = 5L
        }
        assertEquals("", TotpGenerator.generateNext(hotp, 123_456L))
    }
}
