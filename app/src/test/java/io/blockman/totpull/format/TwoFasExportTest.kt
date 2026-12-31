package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.ui.ExportFormats
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TwoFasExportTest {

    @Test
    fun plainExportRoundTripTotpVariants() {
        val sha1 = entry(
            name = "alice",
            issuer = "Example",
            group = "Personal",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
        )
        val sha256 = entry(
            name = "bob",
            issuer = "Bank",
            group = "Work",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA256",
            digits = 8,
            period = 45,
        )
        val sha512 = entry(
            name = "carol",
            issuer = "Cloud",
            group = "Work",
            secret = "jbsw y3dp ehpk 3pxp",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA512",
            digits = 6,
            period = 60,
        )

        val json = TwoFasVault.exportPlain(listOf(sha1, sha256, sha512))
        assertSchema(json)

        val result = ImportEngine.importText(json)
        assertEquals("2FAS JSON", result.detectedFormat)
        assertEquals(3, result.entries.size)
        assertEntry(result.entries[0], sha1)
        assertEntry(result.entries[1], sha256)
        assertEntry(result.entries[2], sha512)
    }

    @Test
    fun plainExportRoundTripHotpAndSteam() {
        val hotp = entry(
            name = "device",
            issuer = "Vendor",
            group = "Tokens",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_HOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
            counter = 99,
        )
        val steam = entry(
            name = "steam-user",
            issuer = "Steam",
            group = "Games",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_STEAM,
            algorithm = "SHA1",
            digits = 5,
            period = 30,
        )

        val json = ExportEngine.toTwoFasPlain(listOf(hotp, steam))
        val result = ImportEngine.importText(json)
        assertEquals(2, result.entries.size)
        assertEntry(result.entries[0], hotp)
        assertEntry(result.entries[1], steam)
        assertEquals(99, result.entries[0].counter)
        assertEquals(TotpEntry.TYPE_STEAM, result.entries[1].type)
        assertEquals(5, result.entries[1].digits)
    }

    @Test
    fun encryptedExportDecryptsAndImports() {
        val entry = entry(
            name = "octocat",
            issuer = "GitHub",
            group = "Work",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
        )
        val password = "export-test-password".toCharArray()
        val encrypted = ExportEngine.toTwoFasEncrypted(listOf(entry), password)
        assertTrue(TwoFasVault.isEncrypted(encrypted))
        assertSchema(encrypted, expectServices = false)

        val decrypted = TwoFasVault.decrypt(encrypted, password)
        val result = ImportEngine.importText(decrypted)
        assertEquals(1, result.entries.size)
        assertEntry(result.entries[0], entry)
    }

    @Test
    fun encryptedExportWrongPasswordFails() {
        val entry = entry(
            name = "user",
            issuer = "Issuer",
            group = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
        )
        val encrypted = TwoFasVault.exportEncrypted(listOf(entry), "right".toCharArray())
        try {
            TwoFasVault.decrypt(encrypted, "wrong".toCharArray())
            fail("Expected TwoFasException for wrong password")
        } catch (e: TwoFasVault.TwoFasException) {
            assertEquals(TwoFasVault.Reason.WRONG_PASSWORD, e.reason)
        }
    }

    @Test
    fun unsupportedEntriesAreExcluded() {
        val totp = entry(
            name = "ok",
            issuer = "Ok",
            group = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
        )
        val yandex = entry(
            name = "bad",
            issuer = "Yandex",
            group = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_YANDEX,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
        )
        val motp = entry(
            name = "bad2",
            issuer = "Motp",
            group = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_MOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
        )

        val json = TwoFasVault.exportPlain(listOf(totp, yandex, motp))
        val services = JSONObject(json).getJSONArray("services")
        assertEquals(1, services.length())
        val result = ImportEngine.importText(json)
        assertEquals(1, result.entries.size)
        assertEquals("Ok", result.entries[0].issuer)
    }

    @Test
    fun twoFasStoreFromExportedServiceRow() {
        val original = entry(
            name = "octocat",
            issuer = "GitHub",
            group = "Work",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA256",
            digits = 7,
            period = 20,
        )
        val json = TwoFasVault.exportPlain(listOf(original))
        val root = JSONObject(json)
        val service = root.getJSONArray("services").getJSONObject(0)
        val groups = mutableMapOf<String, String>()
        val groupsArr = root.getJSONArray("groups")
        for (i in 0 until groupsArr.length()) {
            val g = groupsArr.getJSONObject(i)
            groups[g.getString("id")] = g.getString("name")
        }
        val fromStore = TwoFasStore.fromRow(
            service.getString("secret"),
            service.getString("name"),
            service.getJSONObject("otp").getString("account"),
            service.getJSONObject("otp").getString("issuer"),
            service.getJSONObject("otp").getInt("digits"),
            service.getJSONObject("otp").getInt("period"),
            service.getJSONObject("otp").getString("algorithm"),
            service.getJSONObject("otp").getString("tokenType"),
            service.getJSONObject("otp").optLong("counter", 0),
            TwoFasStore.groupName(groups, service.optString("groupId", "")),
        )
        requireNotNull(fromStore)
        assertEntry(fromStore, original)
    }

    @Test
    fun exportFormatsSupportTwoFasModes() {
        val totp = sampleSupported(TotpEntry.TYPE_TOTP)
        val hotp = sampleSupported(TotpEntry.TYPE_HOTP)
        val steam = sampleSupported(TotpEntry.TYPE_STEAM)
        val yandex = sampleSupported(TotpEntry.TYPE_YANDEX)

        assertTrue(ExportFormats.isExportable(totp, ExportFormats.TWOFAS_PLAIN))
        assertTrue(ExportFormats.isExportable(hotp, ExportFormats.TWOFAS_ENCRYPTED))
        assertTrue(ExportFormats.isExportable(steam, ExportFormats.TWOFAS_PLAIN))
        assertFalse(ExportFormats.isExportable(yandex, ExportFormats.TWOFAS_PLAIN))

        val vault = listOf(totp, hotp, steam, yandex)
        assertEquals(3, ExportFormats.supportedCount(vault, ExportFormats.TWOFAS_PLAIN))
        assertEquals(3, ExportFormats.supportedCount(vault, ExportFormats.TWOFAS_ENCRYPTED))
    }

    private fun assertSchema(json: String, expectServices: Boolean = true) {
        val root = JSONObject(json)
        assertEquals(4, root.getInt("schemaVersion"))
        assertEquals("android", root.getString("appOrigin"))
        assertTrue(root.has("appVersionCode"))
        assertTrue(root.has("appVersionName"))
        if (expectServices) {
            assertTrue(root.getJSONArray("services").length() > 0)
        }
    }

    private fun assertEntry(actual: TotpEntry, expected: TotpEntry) {
        assertEquals(expected.issuer, actual.issuer)
        assertEquals(expected.name, actual.name)
        assertEquals(expected.group, actual.group)
        assertEquals(expected.type, actual.type)
        assertEquals(expected.getAlgorithmForMac(), actual.getAlgorithmForMac())
        assertEquals(expected.digits, actual.digits)
        assertEquals(expected.period, actual.period)
        assertEquals(expected.counter, actual.counter)
        assertEquals(expected.secret.replace(" ", "").uppercase(), actual.secret.uppercase())
    }

    private fun sampleSupported(type: String): TotpEntry =
        entry(
            name = "user",
            issuer = "Issuer",
            group = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = type,
            algorithm = "SHA1",
            digits = if (type == TotpEntry.TYPE_STEAM) 5 else 6,
            period = 30,
        )

    private fun entry(
        name: String,
        issuer: String,
        group: String,
        secret: String,
        type: String,
        algorithm: String,
        digits: Int,
        period: Int,
        counter: Long = 0,
    ): TotpEntry {
        val e = TotpEntry()
        e.name = name
        e.issuer = issuer
        e.group = group
        e.secret = secret
        e.type = type
        e.algorithm = algorithm
        e.digits = digits
        e.period = period
        e.counter = counter
        return e
    }
}