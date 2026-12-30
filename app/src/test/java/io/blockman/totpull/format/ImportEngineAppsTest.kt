package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportEngineAppsTest {

    @Test
    fun stratumJsonMapsTotpHotpSteamAndCategories() {
        val json = """
            {
              "Authenticators": [
                {
                  "Type": 2, "Issuer": "Google", "Username": "alice",
                  "Secret": "JBSWY3DPEHPK3PXP", "Algorithm": 0, "Digits": 6, "Period": 30, "Counter": 0
                },
                {
                  "Type": 1, "Issuer": "Bank", "Username": "bob",
                  "Secret": "JBSWY3DPEHPK3PXP", "Algorithm": 1, "Digits": 8, "Period": 30, "Counter": 7
                },
                {
                  "Type": 4, "Issuer": "Steam", "Username": "gaben",
                  "Secret": "JBSWY3DPEHPK3PXP", "Algorithm": 0, "Digits": 5, "Period": 30, "Counter": 0
                },
                {
                  "Type": 3, "Issuer": "mOTP", "Username": "skip",
                  "Secret": "JBSWY3DPEHPK3PXP", "Algorithm": 0, "Digits": 6, "Period": 30, "Counter": 0
                }
              ],
              "Categories": [
                {"Id": "a8323a2a", "Name": "Web", "Ranking": 0}
              ],
              "AuthenticatorCategories": [
                {"CategoryId": "a8323a2a", "AuthenticatorSecret": "JBSWY3DPEHPK3PXP", "Ranking": 0}
              ]
            }
        """.trimIndent()

        val result = ImportEngine.importText(json)
        assertEquals("Stratum", result.detectedFormat)
        assertEquals(3, result.entries.size)
        assertTrue(result.warnings.isNotEmpty())

        val totp = result.entries[0]
        assertEquals(TotpEntry.TYPE_TOTP, totp.type)
        assertEquals("Google", totp.issuer)
        assertEquals("alice", totp.name)
        assertEquals("SHA1", totp.algorithm)
        assertEquals("Web", totp.group)
        assertEquals("Stratum", totp.sourceLabel)
        assertEquals("com.stratumauth.app", totp.sourcePackage)

        val hotp = result.entries[1]
        assertEquals(TotpEntry.TYPE_HOTP, hotp.type)
        assertEquals("SHA256", hotp.algorithm)
        assertEquals(8, hotp.digits)
        assertEquals(7L, hotp.counter)

        val steam = result.entries[2]
        assertEquals(TotpEntry.TYPE_STEAM, steam.type)
        assertEquals(5, steam.digits)
    }

    @Test
    fun protonAuthenticatorJsonParsesUriAndNote() {
        val json = """
            {
              "version": 1,
              "entries": [
                {
                  "content": {
                    "uri": "otpauth://totp/Deno:Mason?secret=JBSWY3DPEHPK3PXP&issuer=Deno&algorithm=SHA256&digits=7&period=20",
                    "name": "Mason",
                    "note": "ignored-here"
                  },
                  "note": "recovery codes in safe"
                }
              ]
            }
        """.trimIndent()

        val result = ImportEngine.importText(json)
        assertEquals("Proton Authenticator", result.detectedFormat)
        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertEquals("Deno", entry.issuer)
        assertEquals("Mason", entry.name)
        assertEquals("JBSWY3DPEHPK3PXP", entry.secret)
        assertEquals("SHA256", entry.algorithm)
        assertEquals(7, entry.digits)
        assertEquals(20, entry.period)
        assertEquals("recovery codes in safe", entry.note)
        assertEquals("Proton Authenticator", entry.sourceLabel)
        assertEquals("proton.android.authenticator", entry.sourcePackage)
    }

    @Test
    fun twoFasJsonMapsGroupIdAgainstTopLevelGroups() {
        val json = """
            {
              "schemaVersion": 4,
              "groups": [{"id": "gid-work", "name": "Work"}],
              "services": [
                {
                  "name": "GitHub",
                  "secret": "JBSWY3DPEHPK3PXP",
                  "groupId": "gid-work",
                  "otp": {
                    "account": "octocat",
                    "issuer": "GitHub",
                    "digits": 6,
                    "period": 30,
                    "algorithm": "SHA1",
                    "tokenType": "TOTP"
                  }
                }
              ]
            }
        """.trimIndent()

        val result = ImportEngine.importText(json)
        assertEquals("2FAS JSON", result.detectedFormat)
        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertEquals("GitHub", entry.issuer)
        assertEquals("octocat", entry.name)
        assertEquals("Work", entry.group)
        assertEquals("2FAS", entry.sourceLabel)
    }

    @Test
    fun twoFasLegacyGroupArrayStillMaps() {
        val json = """
            {
              "services": [
                {
                  "name": "GitHub",
                  "secret": "JBSWY3DPEHPK3PXP",
                  "group": ["Legacy"],
                  "otp": {"account": "octocat", "issuer": "GitHub", "tokenType": "TOTP"}
                }
              ]
            }
        """.trimIndent()
        val result = ImportEngine.importText(json)
        assertEquals("Legacy", result.entries[0].group)
    }

    @Test
    fun freeOtpJsonAcceptsSignedByteSecretsAndIssuerExt() {
        val json = """
            {
              "tokens": [
                {
                  "issuerExt": "Discord",
                  "issuerInt": "Discord",
                  "label": "me@example.org",
                  "type": "TOTP",
                  "algo": "SHA1",
                  "digits": 6,
                  "period": 30,
                  "counter": 0,
                  "secret": [122, -15, 11, 51, -100, -109, 21, 89, -30, -35]
                }
              ]
            }
        """.trimIndent()

        val result = ImportEngine.importText(json)
        assertEquals("FreeOTP JSON", result.detectedFormat)
        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertEquals("Discord", entry.issuer)
        assertEquals("me@example.org", entry.name)
        assertEquals("PLYQWM44SMKVTYW5", entry.secret)
        assertEquals("FreeOTP", entry.sourceLabel)
    }

    @Test
    fun freeOtpTokensXmlParsesSignedSecrets() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <string name="tokenOrder">[&quot;Discord:me@example.org&quot;]</string>
              <string name="Discord:me@example.org">{&quot;algo&quot;:&quot;SHA1&quot;,&quot;counter&quot;:0,&quot;digits&quot;:6,&quot;issuerExt&quot;:&quot;Discord&quot;,&quot;issuerInt&quot;:&quot;Discord&quot;,&quot;label&quot;:&quot;me@example.org&quot;,&quot;period&quot;:30,&quot;secret&quot;:[122,-15,11,51,-100,-109,21,89,-30,-35],&quot;type&quot;:&quot;TOTP&quot;}</string>
            </map>
        """.trimIndent()

        val parsed = FreeOtpStore.parseTokensXml(xml, FreeOtpStore.PACKAGE_FREEOTP, "FreeOTP")
        assertEquals(1, parsed.size)
        assertEquals("PLYQWM44SMKVTYW5", parsed[0].secret)
        assertEquals("Discord", parsed[0].issuer)

        val imported = ImportEngine.importText(xml)
        assertEquals(1, imported.entries.size)
        assertEquals("PLYQWM44SMKVTYW5", imported.entries[0].secret)
    }

    @Test
    fun authyJsonAndXmlParseDecryptedSecrets() {
        val token = """
            {"accountType":"authenticator","decryptedSecret":"JBSWY3DPEHPK3PXP","digits":6,
             "originalIssuer":"Example","originalName":"Example:alice","name":"Example: alice"}
        """.trimIndent()
        val json = "[$token]"
        val imported = ImportEngine.importText(json)
        assertEquals("Authy JSON", imported.detectedFormat)
        assertEquals(1, imported.entries.size)
        assertEquals("Example", imported.entries[0].issuer)
        assertEquals("alice", imported.entries[0].name)
        assertEquals("Authy", imported.entries[0].sourceLabel)

        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <string name="com.authy.storage.tokens.authenticator.key">[{&quot;decryptedSecret&quot;:&quot;JBSWY3DPEHPK3PXP&quot;,&quot;digits&quot;:6,&quot;originalIssuer&quot;:&quot;Example&quot;,&quot;originalName&quot;:&quot;Example:alice&quot;,&quot;name&quot;:&quot;Example: alice&quot;}]</string>
            </map>
        """.trimIndent()
        val fromXml = AuthyStore.parseXml(xml)
        assertEquals(1, fromXml.size)
        assertEquals("JBSWY3DPEHPK3PXP", fromXml[0].secret)
        assertFalse(AuthyStore.looksEncrypted(xml))
    }

    @Test
    fun signedByteSecretMatchesBase32Helper() {
        val secret = FreeOtpStore.secretFromJson(
            org.json.JSONArray(listOf(122, -15, 11, 51, -100, -109, 21, 89, -30, -35))
        )
        assertEquals(
            TotpGenerator.base32Encode(
                byteArrayOf(122, -15, 11, 51, -100, -109, 21, 89, -30, -35)
            ),
            secret
        )
    }

    @Test
    fun yandexAndMotpUrisAreSkippedWithUnsupportedWarning() {
        val text = """
            otpauth://totp/Keep:me?secret=JBSWY3DPEHPK3PXP
            otpauth://motp/Skip:motp?secret=JBSWY3DPEHPK3PXP
            otpauth://yandex/Skip:ya?secret=JBSWY3DPEHPK3PXP
        """.trimIndent()
        val result = ImportEngine.importText(text)
        assertEquals(1, result.entries.size)
        assertEquals("Keep", result.entries[0].issuer)
        assertEquals(2, result.warnings.size)
        assertTrue(ImportEngine.isUnsupportedOtpauth("otpauth://motp/x?secret=JBSWY3DPEHPK3PXP"))
        assertTrue(ImportEngine.isUnsupportedOtpauth("otpauth://yandex/x?secret=JBSWY3DPEHPK3PXP"))
    }
}
