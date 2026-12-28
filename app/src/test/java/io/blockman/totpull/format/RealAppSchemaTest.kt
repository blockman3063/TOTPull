package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression fixtures captured from official APKs installed on emulator-5554:
 * FreeOTP+ 3.8, 2FAS 6.1.0, andOTP 0.9.0.1, Stratum 1.7.0, FreeOTP 2.0.6, Aegis 3.4.3.
 */
class RealAppSchemaTest {

    @Test
    fun freeOtpPlus38JsonExportUsesSignedByteSecret() {
        val json = """
            {"tokenOrder":["TestIssuer:alice@example.com"],"tokens":[{"algo":"SHA1","categories":[],"counter":0,"digits":6,"issuerExt":"TestIssuer","issuerInt":"TestIssuer","period":30,"label":"alice@example.com","secret":[72,101,108,108,111,33,-34,-83,-66,-17],"type":"TOTP"}]}
        """.trimIndent()

        val result = ImportEngine.importText(json)
        assertEquals("FreeOTP JSON", result.detectedFormat)
        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertEquals("JBSWY3DPEHPK3PXP", entry.secret)
        assertEquals("TestIssuer", entry.issuer)
        assertEquals("alice@example.com", entry.name)
        assertEquals(6, entry.digits)
        assertEquals(30, entry.period)
        assertEquals("SHA1", entry.algorithm)
        assertEquals(
            TotpGenerator.generateAt(entry, 1_798_440_714_000L),
            TotpGenerator.generateTotp(entry, 1_798_440_714_000L)
        )
    }

    @Test
    fun shortBase32SecretAcceptedAcrossStores() {
        val shortSecret = "GASDDAS"
        assertTrue(TotpGenerator.isValidBase32(shortSecret))
        assertFalse(TotpGenerator.isValidBareClipboardSecret(shortSecret))
        assertEquals(shortSecret.length, TotpGenerator.normalizeSecret(shortSecret).length)

        val fromPlus = FreeOtpStore.fromOtpTokenRow(
            shortSecret,
            "IT-Tools",
            "GASDDAS",
            "TOTP",
            "SHA1",
            6,
            30,
            0,
            "PLAIN_TEXT",
            "[]",
            FreeOtpStore.PACKAGE_FREEOTP_PLUS,
            "FreeOTP+"
        )
        assertTrue(fromPlus != null)
        assertEquals(shortSecret, fromPlus!!.secret)

        val twoFas = TwoFasStore.fromRow(
            shortSecret, "IT-Tools", "GASDDAS", "", 6, 30, "SHA1", "TOTP", 0, ""
        )
        assertTrue(twoFas != null)
        assertEquals(shortSecret, twoFas!!.secret)

        val andOtpJson = """[{"secret":"$shortSecret","issuer":"IT-Tools","label":"GASDDAS","digits":6,"type":"TOTP","algorithm":"SHA1","period":30,"tags":[]}]"""
        val andOtp = AndOtpStore.parse(andOtpJson)
        assertEquals(1, andOtp.size)
        assertEquals(shortSecret, andOtp[0].secret)

        val uri = "otpauth://totp/IT-Tools:GASDDAS?secret=$shortSecret&issuer=IT-Tools"
        val imported = ImportEngine.importText(uri)
        assertEquals(1, imported.entries.size)
        assertEquals(shortSecret, imported.entries[0].secret)
    }

    @Test
    fun freeOtpPlus38RoomRowUsesPlaintextBase32() {
        val entry = FreeOtpStore.fromOtpTokenRow(
            "JBSWY3DPEHPK3PXP",
            "TestIssuer",
            "alice@example.com",
            "TOTP",
            "SHA1",
            6,
            30,
            0,
            "PLAIN_TEXT",
            "[]",
            FreeOtpStore.PACKAGE_FREEOTP_PLUS,
            "FreeOTP+"
        )
        requireNotNull(entry)
        assertEquals("JBSWY3DPEHPK3PXP", entry.secret)
        assertEquals("TestIssuer", entry.issuer)
        assertEquals("alice@example.com", entry.name)
        assertEquals(FreeOtpStore.PACKAGE_FREEOTP_PLUS, entry.sourcePackage)
        assertEquals("otp-token-db", FreeOtpStore.PLUS_DATABASE)
        assertEquals("otp_tokens", FreeOtpStore.PLUS_TABLE)
    }

    @Test
    fun freeOtpPlusEncryptedRoomRowIsSkipped() {
        val entry = FreeOtpStore.fromOtpTokenRow(
            "ciphertext",
            "TestIssuer",
            "alice@example.com",
            "TOTP",
            "SHA1",
            6,
            30,
            0,
            "AES_GCM",
            "[]",
            FreeOtpStore.PACKAGE_FREEOTP_PLUS,
            "FreeOTP+"
        )
        assertEquals(null, entry)
    }

    @Test
    fun twoFas610BackupOmitsOtpIssuerAndStillImports() {
        val json = """
            {"services":[{"name":"TestIssuer","secret":"JBSWY3DPEHPK3PXP","updatedAt":1798439790790,"otp":{"link":"otpauth://totp/TestIssuer:alice@example.com?secret=JBSWY3DPEHPK3PXP","label":"alice@example.com","account":"alice@example.com","tokenType":"TOTP","source":"Link"},"order":{"position":0},"icon":{"selected":"Label","label":{"text":"TE","backgroundColor":"LightBlue"},"iconCollection":{"id":"a5b3fb65-4ec5-43e6-8ec1-49e24ca9e7ad"}}}],"groups":[],"updatedAt":1798439888281,"schemaVersion":4,"appVersionCode":5000041,"appVersionName":"6.1.0","appOrigin":"android"}
        """.trimIndent()

        val result = ImportEngine.importText(json)
        assertEquals("2FAS JSON", result.detectedFormat)
        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertEquals("JBSWY3DPEHPK3PXP", entry.secret)
        assertEquals("TestIssuer", entry.issuer)
        assertEquals("alice@example.com", entry.name)
        assertEquals("2FAS", entry.sourceLabel)
        assertEquals(TotpEntry.TYPE_TOTP, entry.type)
    }

    @Test
    fun twoFas610DatabaseHeaderIsSqlCipherNotPlainSqlite() {
        val header = byteArrayOf(
            0xfd.toByte(), 0x73, 0x3b, 0x83.toByte(), 0x6f, 0x4e, 0x45, 0x54,
            0xc7.toByte(), 0xab.toByte(), 0xc2.toByte(), 0x9f.toByte(), 0x57, 0x0f, 0xaa.toByte(), 0x65
        )
        assertFalse(TwoFasStore.isPlainSqlite(header))
        assertTrue(TwoFasStore.isPlainSqlite("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)))
        assertEquals("database-2fas", TwoFasStore.DATABASE)
    }

    @Test
    fun andOtp0901PlainBackupUsesCombinedLabelAndEmptyIssuer() {
        val json = """
            [{"secret":"JBSWY3DPEHPK3PXP","issuer":"","label":"TestIssuer:alice@example.com","digits":6,"type":"TOTP","algorithm":"SHA1","thumbnail":"Default","last_used":1798440034547,"used_frequency":0,"period":30,"tags":[]}]
        """.trimIndent()

        val imported = ImportEngine.importText(json)
        assertEquals("andOTP JSON", imported.detectedFormat)
        assertEquals(1, imported.entries.size)
        assertEquals("JBSWY3DPEHPK3PXP", imported.entries[0].secret)
        assertEquals("TestIssuer:alice@example.com", imported.entries[0].name)
        assertEquals("TestIssuer:alice@example.com", imported.entries[0].issuer)

        val stored = AndOtpStore.parse(json)
        assertEquals(1, stored.size)
        assertEquals("JBSWY3DPEHPK3PXP", stored[0].secret)
        assertEquals("secrets.dat", AndOtpStore.ENCRYPTED_VAULT)
        assertTrue(AndOtpStore.looksEncrypted("\u00de\u00d2?\u00ca encrypted-secrets"))
        assertFalse(AndOtpStore.looksEncrypted(json))

        val decryptedBytes = json.toByteArray(Charsets.UTF_8)
        assertTrue(AndOtpStore.looksLikeDecryptedVault(decryptedBytes))
        assertEquals(1, AndOtpStore.urisFromDecryptedVault(decryptedBytes).length())
        assertFalse(AndOtpStore.looksLikeDecryptedVault(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)))
    }

    @Test
    fun freeOtp206TokenStoreXmlHasNoExtractableSecret() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
                <string name="8249165e-4fb3-4c34-aa39-0680862e7bc6">{&quot;issuerExt&quot;:&quot;TestIssuer&quot;,&quot;label&quot;:&quot;alice@example.com&quot;,&quot;lastUsed&quot;:1798440450878,&quot;type&quot;:&quot;TOTP&quot;}</string>
                <string name="tokenOrder">[&quot;8249165e-4fb3-4c34-aa39-0680862e7bc6&quot;]</string>
            </map>
        """.trimIndent()

        assertTrue(FreeOtpStore.looksLikeKeystoreTokenStore(xml))
        assertTrue(FreeOtpStore.parseTokensXml(xml, FreeOtpStore.PACKAGE_FREEOTP, "FreeOTP").isEmpty())
        val imported = ImportEngine.importText(xml)
        assertTrue(imported.entries.isEmpty())
        assertTrue(imported.warnings.any { it.contains("FreeOTP 2.x") })
    }

    @Test
    fun freeOtp206GcmNonceParsesFromAsn1Parameters() {
        val parameters = byteArrayOf(
            0x30, 0x11, 0x04, 0x0c,
            0xd7.toByte(), 0xf6.toByte(), 0x38, 0x39, 0xf7.toByte(), 0x1b, 0x54, 0xb4.toByte(),
            0x13, 0x46, 0x93.toByte(), 0x61,
            0x02, 0x01, 0x10
        )
        val nonce = FreeOtpStore.parseGcmNonce(parameters)
        assertEquals(12, nonce.size)
    }

    @Test
    fun freeOtp206BackupProvisionedFalseForNullPrefs() {
        assertFalse(FreeOtpStore.isBackupProvisioned(null))
    }

    @Test
    fun freeOtp206SerializedTokenJsonWithCapturedSecretImports() {
        val tokenJson = """
            {"issuerExt":"Test","label":"user@example.com","type":"TOTP","algo":"SHA1","digits":6,"period":30}
        """.trimIndent()
        val entry = FreeOtpStore.entryFromSerializedTokenJson(
            tokenJson,
            "JBSWY3DPEHPK3PXP",
            FreeOtpStore.PACKAGE_FREEOTP,
            "FreeOTP"
        )
        assertTrue(entry != null)
        assertEquals("JBSWY3DPEHPK3PXP", entry!!.secret)
        assertEquals("Test", entry.issuer)
        assertEquals("user@example.com", entry.name)
    }

    @Test
    fun stratum170UriListExportImports() {
        val text = "otpauth://totp/TestIssuer%3Aalice%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=TestIssuer\n"
        val result = ImportEngine.importText(text)
        assertEquals(1, result.entries.size)
        assertEquals("JBSWY3DPEHPK3PXP", result.entries[0].secret)
        assertEquals("TestIssuer", result.entries[0].issuer)
        assertEquals("alice@example.com", result.entries[0].name)
    }

    @Test
    fun aegis343PlainVaultImports() {
        val json = """
            {
                "version": 1,
                "header": { "slots": null, "params": null },
                "db": {
                    "version": 3,
                    "entries": [
                        {
                            "type": "totp",
                            "uuid": "8f30a630-26d5-46b2-b217-407c2f1a6190",
                            "name": "alice@example.com",
                            "issuer": "TestIssuer",
                            "note": "",
                            "favorite": false,
                            "icon": null,
                            "info": {
                                "secret": "JBSWY3DPEHPK3PXP",
                                "algo": "SHA1",
                                "digits": 6,
                                "period": 30
                            },
                            "groups": []
                        }
                    ],
                    "groups": [],
                    "icons_optimized": true
                }
            }
        """.trimIndent()

        val result = ImportEngine.importText(json)
        assertEquals("Aegis JSON", result.detectedFormat)
        assertEquals(1, result.entries.size)
        assertEquals("JBSWY3DPEHPK3PXP", result.entries[0].secret)
        assertEquals("TestIssuer", result.entries[0].issuer)
        assertEquals("alice@example.com", result.entries[0].name)
        assertEquals("SHA1", result.entries[0].algorithm)
    }
}
