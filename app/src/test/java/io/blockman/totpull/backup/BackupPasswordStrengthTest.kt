package io.blockman.totpull.backup

import io.blockman.totpull.backup.BackupPasswordStrength.Level
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupPasswordStrengthTest {

    @Test
    fun emptyPasswordReturnsEmpty() {
        assertEquals(Level.EMPTY, BackupPasswordStrength.evaluate(""))
        assertEquals(Level.EMPTY, BackupPasswordStrength.evaluate(StringBuilder()))
    }

    @Test
    fun shortOrSingleClassPasswordsAreWeak() {
        // Under 8 characters, even with all 4 classes
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("aA1!"))
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("aA1!bB2"))

        // 8+ or 12+ characters, but only 1 character class
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("abcdefgh"))
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("abcdefghijkl"))
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("ABCDEFGHJKLM"))
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("123456789012"))
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("!@#$%^&*()_+"))
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("        "))
    }

    @Test
    fun eightPlusWithTwoClassesOrUnderTwelveWithThreeClassesAreFair() {
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("abcdefgh1"))
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("Abcdefgh"))
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("1234567!"))
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("Abcdef12345"))
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("abcdefghijkl12"))
    }

    @Test
    fun strongPasswordsRequireEightWithFourClassesOrTwelveWithThreeClasses() {
        // Length 8 with all 4 classes
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("Abcd123!"))

        // Length 12 with 3 classes
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("Abcdefgh1234"))
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("abcdefgh123!"))
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("ABCDEFGH123!"))
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("Abcdefghijk!"))

        // Passphrase with length >= 12 and 4 classes
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("Correct-Horse-99!"))
    }

    @Test
    fun unicodeAndEdgeCasesClassifyCorrectly() {
        // Accented lower + upper letters count as lower/upper classes; length 8 -> FAIR
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("éàüöÉÀÜÖ"))
        // Accented lower + upper + digit at length 12 -> STRONG
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("ÉÀÜÖéàüö1234"))

        // CJK characters are non-letter-case/non-digit so they count as symbol class
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("密码短"))
        assertEquals(Level.WEAK, BackupPasswordStrength.evaluate("密码全是中文测试长度超过十二"))
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("密码安全1234"))
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("密码安全Abcd1234"))

        // Surrogate-pair emoji (symbol class) + digits (digit class), UTF-16 length >= 8 -> FAIR
        assertEquals(Level.FAIR, BackupPasswordStrength.evaluate("🔐🔑🛡️1234"))
        // Emoji + lower + upper + digit, length >= 8 -> STRONG
        assertEquals(Level.STRONG, BackupPasswordStrength.evaluate("🔐Abc123"))
    }
}
