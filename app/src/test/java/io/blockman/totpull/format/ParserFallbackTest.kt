package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fallback tiers, short secrets, and resilient field parsing. */
class ParserFallbackTest {

    private val longSecret = "JBSWY3DPEHPK3PXP"
    private val shortSecret = "JBSWY3D"

    @Test
    fun shortBase32AcceptedInStructuredPaths() {
        assertTrue(TotpGenerator.isValidBase32(shortSecret))
        val uri = "otpauth://totp/Issuer:user?secret=$shortSecret&issuer=Issuer"
        val entry = TotpEntry.fromOtpauth(uri)
        assertNotNull(entry)
        assertEquals(shortSecret, entry!!.secret)
    }

    @Test
    fun otpauthUriCaseInsensitiveTypeAndHyphenatedAlgorithm() {
        val uri =
            "otpauth://TOTP/Example:acct?secret=$longSecret&algorithm=SHA-256&digits=8.0&period=45.0"
        val entry = TotpEntry.fromOtpauth(uri)
        assertNotNull(entry)
        assertEquals(TotpEntry.TYPE_TOTP, entry!!.type)
        assertEquals("SHA256", entry.algorithm)
        assertEquals(8, entry.digits)
        assertEquals(45, entry.period)
    }

    @Test
    fun otpauthSecretStripsWhitespaceAndHyphens() {
        val uri = "otpauth://totp/Test:x?secret=jbsw y3d-peh-pk3pxp"
        val entry = TotpEntry.fromOtpauth(uri)
        assertNotNull(entry)
        assertEquals(longSecret, entry!!.secret)
    }

    @Test
    fun signedAndUnsignedByteArraySecrets() {
        val signed = TotpGenerator.normalizeAnySecret("[-1,0,63,127]")
        val unsigned = TotpGenerator.normalizeAnySecret("[0,255,128,64]")
        assertTrue(TotpGenerator.isValidBase32(signed))
        assertTrue(TotpGenerator.isValidBase32(unsigned))
    }

    @Test
    fun genericNestedJsonWalkerFindsWrappedTokens() {
        val json = """
            {
              "app": "unknown",
              "vault": {
                "data": [
                  {"label": "Acct", "issuer": "Svc", "seed": "$shortSecret", "digits": "6"}
                ]
              }
            }
        """.trimIndent()
        val result = ImportEngine.importText(json)
        assertEquals(1, result.entries.size)
        assertEquals(shortSecret, result.entries[0].secret)
        assertEquals("Svc", result.entries[0].issuer)
    }

    @Test
    fun csvSecretColumnQuotedFields() {
        val csv = """
            name,secret,issuer
            alice,"$longSecret",GitHub
        """.trimIndent()
        val result = ImportEngine.importText(csv)
        assertEquals(1, result.entries.size)
        assertEquals(longSecret, result.entries[0].secret)
        assertEquals("GitHub", result.entries[0].issuer)
    }

    @Test
    fun embeddedUriWithJsonEscapes() {
        val text = """{"note":"see otpauth:\/\/totp\/X:y?secret=$longSecret&issuer=X"}"""
        val result = ImportEngine.importText(text)
        assertEquals(1, result.entries.size)
        assertEquals(longSecret, result.entries[0].secret)
    }

    @Test
    fun embeddedUriWithXmlEntityAmp() {
        val html =
            "<p>backup otpauth://totp/A:b?secret=$longSecret&amp;issuer=A</p>"
        val result = ImportEngine.importText(html)
        assertEquals(1, result.entries.size)
        assertEquals(longSecret, result.entries[0].secret)
    }

    @Test
    fun bareEnglishWordNotImportedAsSecret() {
        val result = ImportEngine.importText("HELLOTHERE")
        assertTrue(result.entries.isEmpty())
    }

    @Test
    fun bareShortSecretWithDigitAccepted() {
        val bare = "AB2CDEF"
        assertTrue(TotpGenerator.isValidBareClipboardSecret(bare))
        val result = ImportEngine.importText(bare)
        assertEquals(1, result.entries.size)
        assertEquals("AB2CDEF", result.entries[0].secret)
    }

    @Test
    fun andOtpAlternativeFieldNames() {
        val json = """
            [{"name":"bob","service":"Bank","seed":"$shortSecret","otpType":"totp","digits":"8"}]
        """.trimIndent()
        val parsed = AndOtpStore.parse(json)
        assertEquals(1, parsed.size)
        assertEquals(shortSecret, parsed[0].secret)
        assertEquals("Bank", parsed[0].issuer)
        assertEquals(8, parsed[0].digits)
    }

    @Test
    fun prefsXmlSetAndEntityEscapedJson() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <set name="tags">
                <string>Work</string>
                <string>Personal</string>
              </set>
              <string name="com.authy.storage.tokens.authenticator.key">[{&quot;decryptedSecret&quot;:&quot;$longSecret&quot;,&quot;digits&quot;:6,&quot;originalIssuer&quot;:&quot;Ex&quot;,&quot;originalName&quot;:&quot;Ex:alice&quot;}]</string>
            </map>
        """.trimIndent()
        val strings = PrefsXml.readStrings(xml)
        assertEquals("Work,Personal", strings["tags"])
        val authy = AuthyStore.parseJsonArray(strings["com.authy.storage.tokens.authenticator.key"]!!)
        assertEquals(1, authy.size)
        assertEquals(longSecret, authy[0].secret)
    }

    @Test
    fun motpOtpauthHostRejected() {
        assertNull(TotpEntry.fromOtpauth("otpauth://motp/Test:x?secret=$longSecret"))
    }
}