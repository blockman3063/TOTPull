package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AegisVaultTest {

    @Test
    fun encryptDecryptRoundtripRestoresExactDbJson() {
        val dbJson = """{"version":1,"groups":[],"entries":[{"type":"totp","uuid":"11111111-1111-1111-1111-111111111111","name":"alice@example.com","issuer":"Example","note":"","icon":null,"groups":[],"info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA1","digits":6,"period":30,"pin":""}}]}"""
        val password = "correct horse battery staple".toCharArray()

        val encrypted = AegisVault.encrypt(dbJson, password)
        assertTrue(AegisVault.isEncrypted(encrypted))

        val decrypted = AegisVault.decrypt(encrypted, password)
        assertEquals(dbJson, decrypted)
    }

    @Test
    fun decryptWithWrongPasswordThrowsWrongPassword() {
        val dbJson = """{"version":1,"groups":[],"entries":[]}"""
        val encrypted = AegisVault.encrypt(dbJson, "right-password".toCharArray())

        try {
            AegisVault.decrypt(encrypted, "wrong-password".toCharArray())
            fail("Expected AegisException for wrong password")
        } catch (e: AegisVault.AegisException) {
            assertEquals(AegisVault.Reason.WRONG_PASSWORD, e.reason)
        }
    }

    @Test
    fun exportEngineEncryptedAegisJsonRoundtripsThroughAegisVault() {
        val entry = TotpEntry().apply {
            issuer = "GitHub"
            name = "octocat"
            group = "Work"
            secret = "JBSWY3DPEHPK3PXP"
            type = TotpEntry.TYPE_TOTP
            algorithm = "SHA1"
            digits = 6
            period = 30
        }
        val password = "vault-secret-123".toCharArray()
        val encrypted = ExportEngine.toEncryptedAegisJson(listOf(entry), password)
        assertTrue(AegisVault.isEncrypted(encrypted))

        val decrypted = AegisVault.decrypt(encrypted, password)
        assertTrue(decrypted.contains("\"issuer\":\"GitHub\""))
        assertTrue(decrypted.contains("\"name\":\"octocat\""))
        assertTrue(decrypted.contains("\"secret\":\"JBSWY3DPEHPK3PXP\""))
    }

    @Test
    fun totpGeneratorAtAndNextProduceExpectedCodes() {
        val totp = TotpEntry().apply {
            secret = "JBSWY3DPEHPK3PXP"
            type = TotpEntry.TYPE_TOTP
            algorithm = "SHA1"
            digits = 6
            period = 30
        }
        val t0 = 59_000L
        val current = TotpGenerator.generateAt(totp, t0)
        val next = TotpGenerator.generateNext(totp, t0)
        assertEquals(TotpGenerator.generateAt(totp, t0 + 30_000L), next)
        assertEquals(6, current.length)
        assertEquals(6, next.length)
        assertNotEquals(current, next)

        val steam = TotpEntry().apply {
            secret = "JBSWY3DPEHPK3PXP"
            type = TotpEntry.TYPE_STEAM
            digits = 5
            period = 30
        }
        val steamNext = TotpGenerator.generateNext(steam, t0)
        assertEquals(TotpGenerator.generateAt(steam, t0 + 30_000L), steamNext)
        assertEquals(5, steamNext.length)

        val hotp = TotpEntry().apply {
            secret = "JBSWY3DPEHPK3PXP"
            type = TotpEntry.TYPE_HOTP
            counter = 1
        }
        assertEquals("", TotpGenerator.generateNext(hotp, t0))

        val unsupported = TotpEntry().apply {
            secret = "JBSWY3DPEHPK3PXP"
            type = TotpEntry.TYPE_YANDEX
        }
        assertEquals("", TotpGenerator.generateAt(unsupported, t0))
        assertEquals("", TotpGenerator.generateNext(unsupported, t0))
    }
}
