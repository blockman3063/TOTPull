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

    @Test
    fun uppercaseOtpauthAndSteamEncoderSupported() {
        val upper = BitwardenVaultParser.parseLoginTotp(
            "OTPAUTH://TOTP/Example:alice?secret=JBSWY3DPEHPK3PXP&issuer=Example",
            "Fallback",
            "user"
        )!!
        assertEquals("alice", upper.name)
        assertEquals("Example", upper.issuer)
        assertEquals(TotpEntry.TYPE_TOTP, upper.type)

        val steam = BitwardenVaultParser.parseLoginTotp(
            "otpauth://totp/Steam:gaben?secret=JBSWY3DPEHPK3PXP&encoder=steam",
            "Steam",
            "gaben"
        )!!
        assertEquals(TotpEntry.TYPE_STEAM, steam.type)
        assertEquals(5, steam.digits)
    }

    @Suppress("unused")
    private class FakeLoginListView(val totp: String?, val username: String?)

    @Suppress("unused")
    private class FakeLoginType(val v1: FakeLoginListView)

    @Suppress("unused")
    private class FakeCardType(val v1: Any)

    @Suppress("unused")
    private class FakeCipherListView(
        val id: String?,
        val name: String?,
        val subtitle: String?,
        val type: Any?
    )

    @Suppress("unused")
    private class FakeLoginView(val totp: String?, val username: String?)

    @Suppress("unused")
    private class FakeCipherView(
        val id: String?,
        val name: String?,
        val login: FakeLoginView?
    )

    @Suppress("unused")
    private class FakeDecryptCipherListResult(val successes: List<Any>)

    @Test
    fun extractsFullVaultFromDecryptCipherListResult() {
        val listResult = FakeDecryptCipherListResult(
            listOf(
                FakeCipherListView(
                    id = "c1",
                    name = "GitHub",
                    subtitle = "octocat",
                    type = FakeLoginType(FakeLoginListView("JBSWY3DPEHPK3PXP", "octocat"))
                ),
                FakeCipherListView(
                    id = "c2",
                    name = "Discord",
                    subtitle = "sub-user",
                    type = FakeLoginType(
                        FakeLoginListView(
                            "otpauth://totp/Discord?secret=MFRGGZDFMZTWQ2LK",
                            null
                        )
                    )
                ),
                FakeCipherListView(
                    id = "c3",
                    name = "NoTotp",
                    subtitle = "u",
                    type = FakeLoginType(FakeLoginListView(null, "u"))
                ),
                FakeCipherListView(
                    id = "c4",
                    name = "Visa",
                    subtitle = "1234",
                    type = FakeCardType("card-data")
                ),
                FakeCipherView(
                    id = "c5",
                    name = "Steam",
                    login = FakeLoginView("steam://JBSWY3DPEHPK3PXP", "gaben")
                )
            )
        )

        val entries = BitwardenVaultParser.extractFromDecryptResult(listResult)
        assertEquals(3, entries.size)

        assertEquals("id:c1", entries[0].dedupeKey)
        assertEquals("GitHub", entries[0].entry.issuer)
        assertEquals("octocat", entries[0].entry.name)

        assertEquals("id:c2", entries[1].dedupeKey)
        assertEquals("Discord", entries[1].entry.issuer)
        assertEquals("Discord", entries[1].entry.name)

        assertEquals("id:c5", entries[2].dedupeKey)
        assertEquals(TotpEntry.TYPE_STEAM, entries[2].entry.type)
    }

    @Test
    fun cipherListViewFallsBackToSubtitleWhenUsernameMissing() {
        val view = FakeCipherListView(
            id = "c-sub",
            name = "Cloudflare",
            subtitle = "admin@example.com",
            type = FakeLoginType(FakeLoginListView("JBSWY3DPEHPK3PXP", ""))
        )
        val captured = BitwardenVaultParser.extractFromCipherObject(view)!!
        assertEquals("id:c-sub", captured.dedupeKey)
        assertEquals("Cloudflare", captured.entry.issuer)
        assertEquals("admin@example.com", captured.entry.name)
    }
}