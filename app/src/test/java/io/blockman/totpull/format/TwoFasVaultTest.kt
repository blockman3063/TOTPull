package io.blockman.totpull.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TwoFasVaultTest {

    @Test
    fun encryptDecryptRoundtripRestoresServicesAndGroups() {
        val services = """[{"name":"GitHub","secret":"JBSWY3DPEHPK3PXP","groupId":"gid-work","otp":{"account":"octocat","issuer":"GitHub","digits":6,"period":30,"algorithm":"SHA1","tokenType":"TOTP"}}]"""
        val groups = """[{"id":"gid-work","name":"Work"}]"""
        val password = "correct horse battery staple".toCharArray()

        val encrypted = TwoFasVault.encrypt(services, groups, password)
        assertTrue(TwoFasVault.isEncrypted(encrypted))

        val decrypted = TwoFasVault.decrypt(encrypted, password)
        val result = ImportEngine.importText(decrypted)
        assertEquals(1, result.entries.size)
        assertEquals("GitHub", result.entries[0].issuer)
        assertEquals("octocat", result.entries[0].name)
        assertEquals("Work", result.entries[0].group)
    }

    @Test
    fun decryptWithWrongPasswordThrowsWrongPassword() {
        val services = """[{"name":"GitHub","secret":"JBSWY3DPEHPK3PXP","otp":{"account":"octocat","issuer":"GitHub","tokenType":"TOTP"}}]"""
        val encrypted = TwoFasVault.encrypt(services, null, "right-password".toCharArray())
        try {
            TwoFasVault.decrypt(encrypted, "wrong-password".toCharArray())
            fail("Expected TwoFasException for wrong password")
        } catch (e: TwoFasVault.TwoFasException) {
            assertEquals(TwoFasVault.Reason.WRONG_PASSWORD, e.reason)
        }
    }
}
