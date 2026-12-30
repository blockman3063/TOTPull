package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFormatsTest {
    @Test
    fun migrationModesExcludeSteamAndUnsupportedEntries() {
        val totp = entry(TotpEntry.TYPE_TOTP)
        val steam = entry(TotpEntry.TYPE_STEAM)
        val yandex = entry(TotpEntry.TYPE_YANDEX)

        assertTrue(ExportFormats.isExportable(totp, ExportFormats.TOTPULL_ENCRYPTED))
        assertTrue(ExportFormats.isExportable(steam, ExportFormats.AEGIS_PLAIN))
        assertFalse(ExportFormats.isExportable(yandex, ExportFormats.OTPAUTH))

        assertTrue(ExportFormats.isMigration(ExportFormats.MIGRATION_LINK))
        assertTrue(ExportFormats.isMigration(ExportFormats.MIGRATION_QR))
        assertFalse(ExportFormats.isMigration(ExportFormats.TOTPULL_PLAIN))

        assertTrue(ExportFormats.isExportable(totp, ExportFormats.MIGRATION_QR))
        assertFalse(ExportFormats.isExportable(steam, ExportFormats.MIGRATION_LINK))
        assertEquals(1, ExportFormats.supportedCount(listOf(totp, steam, yandex), ExportFormats.MIGRATION_QR))
        assertEquals(2, ExportFormats.supportedCount(listOf(totp, steam, yandex), ExportFormats.TOTPULL_ENCRYPTED))
    }

    @Test
    fun steamOnlyVaultHasZeroGoogleMigrationCandidates() {
        val steam = entry(TotpEntry.TYPE_STEAM)
        assertEquals(0, ExportFormats.supportedCount(listOf(steam), ExportFormats.MIGRATION_LINK))
        assertEquals(0, ExportFormats.supportedCount(listOf(steam), ExportFormats.MIGRATION_QR))
        assertEquals(0, ExportFormats.supportedCount(emptyList(), ExportFormats.MIGRATION_QR))
        assertEquals(1, ExportFormats.supportedCount(listOf(steam), ExportFormats.AEGIS_PLAIN))
    }

    private fun entry(type: String): TotpEntry {
        val entry = TotpEntry()
        entry.type = type
        entry.secret = "JBSWY3DPEHPK3PXP"
        return entry
    }
}
