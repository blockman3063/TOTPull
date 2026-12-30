package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class EnteAuthStoreTest {

    @Test
    fun plaintextLinesParseWithEnteMetadata() {
        val display = JSONObject()
            .put("note", "work laptop")
            .put("pinned", true)
            .put("tags", org.json.JSONArray(listOf("work", "admin")))
        val encodedDisplay = URLEncoder.encode(display.toString(), "UTF-8")
        val text = """
            otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&algorithm=SHA256&digits=8&period=45&codeDisplay=$encodedDisplay
            otpauth://totp/Steam:gaben?secret=JBSWY3DPEHPK3PXP&issuer=Steam
        """.trimIndent()

        val result = ImportEngine.importText(text)
        assertEquals(EnteAuthStore.LABEL, result.detectedFormat)
        assertEquals(2, result.entries.size)
        val github = result.entries[0]
        assertEquals("GitHub", github.issuer)
        assertEquals("alice", github.name)
        assertEquals("SHA256", github.algorithm)
        assertEquals(8, github.digits)
        assertEquals(45, github.period)
        assertTrue(github.note.contains("work laptop"))
        assertTrue(github.note.contains("work"))
        assertTrue(github.pinned)
        assertEquals(EnteAuthStore.PACKAGE, github.sourcePackage)
    }

    @Test
    fun trashedCodesSkippedWithWarning() {
        val display = JSONObject().put("trashed", true)
        val encodedDisplay = URLEncoder.encode(display.toString(), "UTF-8")
        val line =
            "otpauth://totp/Test:user?secret=JBSWY3DPEHPK3PXP&codeDisplay=$encodedDisplay"
        val result = EnteAuthStore.parsePlaintext(line)
        assertTrue(result.entries.isEmpty())
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun jsonArrayRawDataPreservesDisplayNote() {
        val json = """
            [
              {
                "rawData": "otpauth://totp/Proton:me?secret=JBSWY3DPEHPK3PXP&issuer=Proton",
                "display": {"note": "primary mail", "pinned": false, "trashed": false}
              }
            ]
        """.trimIndent()
        val result = ImportEngine.importText(json)
        assertEquals(EnteAuthStore.LABEL, result.detectedFormat)
        assertEquals(1, result.entries.size)
        assertEquals("primary mail", result.entries[0].note)
    }

    @Test
    fun encryptedExportSetsNeedPassword() {
        val json = """
            {
              "version": 1,
              "kdfParams": {"memLimit": 4096, "opsLimit": 3, "salt": "abc"},
              "encryptedData": "cipher",
              "encryptionNonce": "nonce"
            }
        """.trimIndent()
        val result = ImportEngine.importText(json)
        assertTrue(result.needPassword)
        assertEquals(EnteAuthStore.LABEL, result.detectedFormat)
        assertTrue(result.entries.isEmpty())
        assertFalse(result.warnings.isEmpty())
    }

    @Test
    fun hotpUriImportsWhenSupported() {
        val line =
            "otpauth://hotp/Bank?secret=JBSWY3DPEHPK3PXP&counter=9&digits=6&algorithm=SHA1"
        val parsed = EnteAuthStore.parsePlaintext(line)
        assertEquals(1, parsed.entries.size)
        assertEquals(TotpEntry.TYPE_HOTP, parsed.entries[0].type)
        assertEquals(9L, parsed.entries[0].counter)
    }
}