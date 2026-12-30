package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeePassImportTest {

    @Test
    fun keepassXmlOtpFieldMapsGroupTitleAndNotes() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <KeePassFile>
              <Root>
                <Group>
                  <Name>Work</Name>
                  <Entry>
                    <String><Key>Title</Key><Value>GitHub</Value></String>
                    <String><Key>UserName</Key><Value>octocat</Value></String>
                    <String><Key>Notes</Key><Value>2FA device</Value></String>
                    <String><Key>otp</Key><Value>otpauth://totp/GitHub:octocat?secret=JBSWY3DPEHPK3PXP&amp;issuer=GitHub</Value></String>
                  </Entry>
                </Group>
              </Root>
            </KeePassFile>
        """.trimIndent()

        val result = ImportEngine.importText(xml)
        assertEquals(KeePassXmlStore.LABEL, result.detectedFormat)
        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertEquals("GitHub", entry.issuer)
        assertEquals("octocat", entry.name)
        assertEquals("Work", entry.group)
        assertEquals("2FA device", entry.note)
        assertEquals("JBSWY3DPEHPK3PXP", entry.secret)
    }

    @Test
    fun keepassNativeTotpFieldsMapAlgorithmAndPeriod() {
        val xml = """
            <KeePassFile><Root><Group><Name>Personal</Name><Entry>
              <String><Key>Title</Key><Value>Bank</Value></String>
              <String><Key>UserName</Key><Value>bob</Value></String>
              <String><Key>TimeOtp-Secret-Base32</Key><Value>JBSWY3DPEHPK3PXP</Value></String>
              <String><Key>TimeOtp-Period</Key><Value>60</Value></String>
              <String><Key>TimeOtp-Length</Key><Value>8</Value></String>
              <String><Key>TimeOtp-Algorithm</Key><Value>HMAC-SHA-256</Value></String>
            </Entry></Group></Root></KeePassFile>
        """.trimIndent()

        val parsed = KeePassXmlStore.parse(xml)
        assertEquals(1, parsed.entries.size)
        val entry = parsed.entries[0]
        assertEquals(TotpEntry.TYPE_TOTP, entry.type)
        assertEquals("SHA256", entry.algorithm)
        assertEquals(60, entry.period)
        assertEquals(8, entry.digits)
        assertEquals("Personal", entry.group)
    }

    @Test
    fun keepassHotpBase32UsesCounter() {
        val xml = """
            <KeePassFile><Root><Group><Name/><Entry>
              <String><Key>Title</Key><Value>Vault</Value></String>
              <String><Key>HmacOtp-Secret-Base32</Key><Value>JBSWY3DPEHPK3PXP</Value></String>
              <String><Key>HmacOtp-Counter</Key><Value>42</Value></String>
            </Entry></Group></Root></KeePassFile>
        """.trimIndent()

        val parsed = KeePassXmlStore.parse(xml)
        assertEquals(1, parsed.entries.size)
        assertEquals(TotpEntry.TYPE_HOTP, parsed.entries[0].type)
        assertEquals(42L, parsed.entries[0].counter)
    }

    @Test
    fun keepassXcCsvDetectsTotpColumn() {
        val csv = """
            Group,Title,Username,Notes,TOTP
            Finance,Bank,bob,card reader,otpauth://totp/Bank:bob?secret=JBSWY3DPEHPK3PXP&issuer=Bank
        """.trimIndent()

        val result = ImportEngine.importText(csv)
        assertEquals(1, result.entries.size)
        assertEquals("Bank", result.entries[0].issuer)
        assertEquals("bob", result.entries[0].name)
        assertEquals("Finance", result.entries[0].group)
        assertEquals("card reader", result.entries[0].note)
        assertEquals("CSV", result.entries[0].sourceLabel)
    }

    @Test
    fun nestedGroupsBuildFolderPath() {
        val xml = """
            <KeePassFile><Root><Group>
              <Name>RootGroup</Name>
              <Group>
                <Name>Nested</Name>
                <Entry>
                  <String><Key>Title</Key><Value>Svc</Value></String>
                  <String><Key>otp</Key><Value>otpauth://totp/Svc:a?secret=JBSWY3DPEHPK3PXP</Value></String>
                </Entry>
              </Group>
            </Group></Root></KeePassFile>
        """.trimIndent()

        val parsed = KeePassXmlStore.parse(xml)
        assertEquals("RootGroup/Nested", parsed.entries[0].group)
    }
}