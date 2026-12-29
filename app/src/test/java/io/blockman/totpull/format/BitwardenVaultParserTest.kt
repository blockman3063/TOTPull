package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BitwardenVaultParserTest {

    @Test
    fun otpauthUriPreservedAndFilled() {
        val entry = BitwardenVaultParser.parseLoginTotp(
            "otpauth://totp/Example:alice?secret=JBSWY3DPEHPK3PXP&issuer=Example",
            "Vault name",
            "fallback"
        )!!
        assertEquals("alice", entry.name)
        assertEquals("Example", entry.issuer)
        assertEquals(TotpEntry.TYPE_TOTP, entry.type)
        assertEquals(BitwardenVaultParser.PACKAGE, entry.sourcePackage)
    }

    @Test
    fun steamSchemeConvertedToSteamEntry() {
        val entry = BitwardenVaultParser.parseLoginTotp(
            "steam://JBSWY3DPEHPK3PXP",
            "Steam",
            "gaben"
        )!!
        assertEquals(TotpEntry.TYPE_STEAM, entry.type)
        assertEquals(5, entry.digits)
        assertEquals("Steam", entry.issuer)
    }

    @Test
    fun bareBase32UsesCipherNameAndUsername() {
        val entry = BitwardenVaultParser.parseLoginTotp(
            "JBSWY3DPEHPK3PXP",
            "GitHub",
            "octocat"
        )!!
        assertEquals("octocat", entry.name)
        assertEquals("GitHub", entry.issuer)
        assertEquals(TotpEntry.TYPE_TOTP, entry.type)
    }

    @Test
    fun shortBase32Accepted() {
        val entry = BitwardenVaultParser.parseLoginTotp(
            "JBSWY3DP",
            "Svc",
            "u"
        )
        assertNotNull(entry)
    }

    @Test
    fun emptyAndGarbageSkipped() {
        assertNull(BitwardenVaultParser.parseLoginTotp("", "n", "u"))
        assertNull(BitwardenVaultParser.parseLoginTotp("not-base32!", "n", "u"))
    }

    @Test
    fun dedupeKeyPrefersCipherId() {
        val entry = BitwardenVaultParser.parseLoginTotp(
            "JBSWY3DPEHPK3PXP", "GitHub", "u"
        )!!
        assertEquals("id:abc-123", BitwardenVaultParser.dedupeKey("abc-123", entry))
        assertEquals(
            "secret:JBSWY3DPEHPK3PXP",
            BitwardenVaultParser.dedupeKey("", entry)
        )
    }
}