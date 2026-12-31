package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TotpullBackupTest {

    @Test
    fun plaintextRoundTripPreservesEveryEntryFieldAndOrder() {
        val first = sampleEntry(
            id = "id-steam",
            name = "steam-user",
            issuer = "Steam",
            group = "Games",
            note = "guard",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_STEAM,
            algorithm = "SHA1",
            digits = 5,
            period = 30,
            counter = 0,
            pin = "1234",
            usageCount = 7,
            lastUsedAt = 1_700_000_000_000L,
            pinned = true,
            sourcePackage = "com.valvesoftware.android.steam.community",
            sourceLabel = "Steam"
        )
        val second = sampleEntry(
            id = "id-hotp",
            name = "hotp-user",
            issuer = "Bank",
            group = "Work",
            note = "counter token",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_HOTP,
            algorithm = "SHA256",
            digits = 8,
            period = 30,
            counter = 42,
            pin = "",
            usageCount = 3,
            lastUsedAt = 1_700_000_100_000L,
            pinned = false,
            sourcePackage = "com.example.bank",
            sourceLabel = "Bank App"
        )
        val third = sampleEntry(
            id = "id-totp",
            name = "alice",
            issuer = "Example",
            group = "",
            note = "",
            secret = "jbsw y3dp ehpk 3pxp",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA512",
            digits = 6,
            period = 60,
            counter = 0,
            pin = "",
            usageCount = 1,
            lastUsedAt = 1_700_000_200_000L,
            pinned = false,
            sourcePackage = "",
            sourceLabel = ""
        )

        val json = TotpullBackup.encodePlain(listOf(first, second, third), null, null, "1.0")
        assertTrue(TotpullBackup.isTotpullBackup(json))
        assertFalse(TotpullBackup.isEncrypted(json))

        val decoded = TotpullBackup.decodePlain(json)
        assertEquals(3, decoded.entries.size)
        assertEquals("id-steam", decoded.entries[0].id)
        assertEquals("id-hotp", decoded.entries[1].id)
        assertEquals("id-totp", decoded.entries[2].id)
        assertEntryEquals(first, decoded.entries[0], expectedSecret = "JBSWY3DPEHPK3PXP")
        assertEntryEquals(second, decoded.entries[1], expectedSecret = "JBSWY3DPEHPK3PXP")
        assertEntryEquals(third, decoded.entries[2], expectedSecret = "JBSWY3DPEHPK3PXP")
        assertEquals(TotpEntry.TYPE_STEAM, decoded.entries[0].type)
        assertEquals(TotpEntry.TYPE_HOTP, decoded.entries[1].type)
        assertEquals(TotpEntry.TYPE_TOTP, decoded.entries[2].type)
    }

    @Test
    fun layoutAndPreferencesRoundTrip() {
        val layout = TotpullBackup.LayoutState().apply {
            groupMode = "folder"
            sortMode = "usage"
            sortDescending = true
            collapsedSections.add("s:com.valvesoftware.android.steam.community")
            collapsedSections.add("f:Work")
        }
        val prefs = TotpullBackup.PrefsState().apply {
            themeMode = "dark"
            dynamicColor = false
            amoledDark = true
            hideCodes = true
            nextCodePreview = false
            secureScreen = true
            hapticFeedback = false
        }

        val json = TotpullBackup.encodePlain(emptyList(), layout, prefs, "1.0")
        val decoded = TotpullBackup.decodePlain(json)

        assertNotNull(decoded.layout)
        assertEquals("folder", decoded.layout.groupMode)
        assertEquals("usage", decoded.layout.sortMode)
        assertTrue(decoded.layout.sortDescending)
        assertEquals(
            listOf("s:com.valvesoftware.android.steam.community", "f:Work"),
            decoded.layout.collapsedSections
        )

        assertNotNull(decoded.prefs)
        assertEquals("dark", decoded.prefs.themeMode)
        assertFalse(decoded.prefs.dynamicColor)
        assertTrue(decoded.prefs.amoledDark)
        assertTrue(decoded.prefs.hideCodes)
        assertFalse(decoded.prefs.nextCodePreview)
        assertTrue(decoded.prefs.secureScreen)
        assertFalse(decoded.prefs.hapticFeedback)
    }

    @Test
    fun encryptedRoundTripRestoresPlaintextBackup() {
        val entry = sampleEntry(
            id = "id-enc",
            name = "octocat",
            issuer = "GitHub",
            group = "Work",
            note = "n",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
            counter = 0,
            pin = "",
            usageCount = 2,
            lastUsedAt = 99L,
            pinned = true,
            sourcePackage = "com.github.android",
            sourceLabel = "GitHub"
        )
        val layout = TotpullBackup.LayoutState().apply {
            groupMode = "none"
            sortMode = "custom"
            sortDescending = false
        }
        val password = "correct horse battery staple".toCharArray()
        val encrypted = TotpullBackup.encodeEncrypted(listOf(entry), layout, null, "1.0", password)

        assertTrue(TotpullBackup.isTotpullBackup(encrypted))
        assertTrue(TotpullBackup.isEncrypted(encrypted))
        val envelope = JSONObject(encrypted)
        assertEquals("totpull-backup", envelope.getString("format"))
        assertEquals(1, envelope.getInt("version"))
        assertTrue(envelope.getBoolean("encrypted"))
        assertEquals("scrypt", envelope.getJSONObject("kdf").getString("name"))
        assertEquals("AES-256-GCM", envelope.getJSONObject("cipher").getString("name"))

        val decoded = TotpullBackup.decodeEncrypted(encrypted, password)
        assertEquals(1, decoded.entries.size)
        assertEntryEquals(entry, decoded.entries[0], expectedSecret = "JBSWY3DPEHPK3PXP")
        assertEquals("none", decoded.layout.groupMode)
        assertEquals("custom", decoded.layout.sortMode)
        assertFalse(decoded.layout.sortDescending)
        assertTrue(decoded.layout.collapsedSections.isEmpty())
        assertNull(decoded.prefs)
    }

    @Test
    fun fullLayoutStateRoundTripsLosslesslyThroughPlainAndEncrypted() {
        val layout = TotpullBackup.LayoutState().apply {
            groupMode = "folder"
            sortMode = "usage"
            sortDescending = true
            collapsedSections.add("s:com.valvesoftware.android.steam.community")
            collapsedSections.add("f:Work & Finance")
            collapsedSections.add("f:工作")
        }
        val prefs = TotpullBackup.PrefsState().apply {
            themeMode = "dark"
            dynamicColor = false
            amoledDark = true
            hideCodes = true
            nextCodePreview = false
            secureScreen = true
            hapticFeedback = false
        }
        val entry = minimalEntry()
        val password = "Correct-Horse-Battery-99!".toCharArray()

        val plainJson = TotpullBackup.encodePlain(listOf(entry), layout, prefs, "1.0")
        val plainDecoded = TotpullBackup.decodePlain(plainJson)
        assertEquals("folder", plainDecoded.layout.groupMode)
        assertEquals("usage", plainDecoded.layout.sortMode)
        assertTrue(plainDecoded.layout.sortDescending)
        assertEquals(
            listOf(
                "s:com.valvesoftware.android.steam.community",
                "f:Work & Finance",
                "f:工作",
            ),
            plainDecoded.layout.collapsedSections,
        )

        val encrypted = TotpullBackup.encodeEncrypted(listOf(entry), layout, prefs, "1.0", password)
        val encryptedDecoded = TotpullBackup.decodeEncrypted(encrypted, password)
        assertEquals("folder", encryptedDecoded.layout.groupMode)
        assertEquals("usage", encryptedDecoded.layout.sortMode)
        assertTrue(encryptedDecoded.layout.sortDescending)
        assertEquals(
            listOf(
                "s:com.valvesoftware.android.steam.community",
                "f:Work & Finance",
                "f:工作",
            ),
            encryptedDecoded.layout.collapsedSections,
        )
        assertNotNull(encryptedDecoded.prefs)
        assertEquals("dark", encryptedDecoded.prefs.themeMode)
        assertFalse(encryptedDecoded.prefs.dynamicColor)
        assertTrue(encryptedDecoded.prefs.amoledDark)
        assertTrue(encryptedDecoded.prefs.hideCodes)
        assertFalse(encryptedDecoded.prefs.nextCodePreview)
        assertTrue(encryptedDecoded.prefs.secureScreen)
        assertFalse(encryptedDecoded.prefs.hapticFeedback)
    }

    @Test
    fun decryptWithWrongPasswordThrowsWrongPassword() {
        val encrypted = TotpullBackup.encodeEncrypted(
            listOf(minimalEntry()),
            TotpullBackup.LayoutState(),
            TotpullBackup.PrefsState(),
            "1.0",
            "right-password".toCharArray()
        )
        listOf("wrong-password", "right-passwor", "", "Right-Password").forEach { candidate ->
            try {
                TotpullBackup.decodeEncrypted(encrypted, candidate.toCharArray())
                fail("Expected TotpullException for wrong password: $candidate")
            } catch (e: TotpullBackup.TotpullException) {
                assertEquals(TotpullBackup.Reason.WRONG_PASSWORD, e.reason)
            }
        }
    }

    @Test
    fun decryptTamperedCiphertextThrows() {
        val encrypted = TotpullBackup.encodeEncrypted(
            listOf(minimalEntry()),
            TotpullBackup.LayoutState(),
            TotpullBackup.PrefsState(),
            "1.0",
            "vault-secret".toCharArray()
        )
        val root = JSONObject(encrypted)
        val payload = root.getString("payload")
        val flipped = payload.toCharArray()
        flipped[0] = if (flipped[0] == 'A') 'B' else 'A'
        root.put("payload", String(flipped))

        try {
            TotpullBackup.decodeEncrypted(root.toString(), "vault-secret".toCharArray())
            fail("Expected TotpullException for tampered ciphertext")
        } catch (e: TotpullBackup.TotpullException) {
            assertTrue(
                e.reason == TotpullBackup.Reason.WRONG_PASSWORD
                        || e.reason == TotpullBackup.Reason.BAD_FORMAT
            )
        }
    }

    @Test
    fun unsupportedVersionThrows() {
        val json = TotpullBackup.encodePlain(listOf(minimalEntry()), null, null, "1.0")
        val root = JSONObject(json)
        root.put("version", 99)
        try {
            TotpullBackup.decodePlain(root.toString())
            fail("Expected TotpullException for unsupported version")
        } catch (e: TotpullBackup.TotpullException) {
            assertEquals(TotpullBackup.Reason.UNSUPPORTED_VERSION, e.reason)
        }
    }

    @Test
    fun decodePlainUniquifiesDuplicateAndBlankEntryIds() {
        val first = sampleEntry(
            id = "dup-id",
            name = "one",
            issuer = "Alpha",
            group = "",
            note = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
            counter = 0,
            pin = "",
            usageCount = 0,
            lastUsedAt = 0L,
            pinned = false,
            sourcePackage = "",
            sourceLabel = ""
        )
        val second = sampleEntry(
            id = "dup-id",
            name = "two",
            issuer = "Beta",
            group = "",
            note = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
            counter = 0,
            pin = "",
            usageCount = 0,
            lastUsedAt = 0L,
            pinned = false,
            sourcePackage = "",
            sourceLabel = ""
        )
        val third = sampleEntry(
            id = "",
            name = "three",
            issuer = "Gamma",
            group = "",
            note = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
            counter = 0,
            pin = "",
            usageCount = 0,
            lastUsedAt = 0L,
            pinned = false,
            sourcePackage = "",
            sourceLabel = ""
        )

        val json = TotpullBackup.encodePlain(listOf(first, second, third), null, null, "1.0")
        val decoded = TotpullBackup.decodePlain(json)

        assertEquals(3, decoded.entries.size)
        assertEquals("dup-id", decoded.entries[0].id)
        assertEquals("one", decoded.entries[0].name)
        assertEquals("two", decoded.entries[1].name)
        assertEquals("three", decoded.entries[2].name)
        assertTrue(decoded.entries[1].id.isNotEmpty())
        assertTrue(decoded.entries[2].id.isNotEmpty())
        assertEquals(3, decoded.entries.map { it.id }.toSet().size)

        val imported = ImportEngine.importText(json)
        assertEquals("TOTPull Backup", imported.detectedFormat)
        assertEquals(3, imported.entries.size)
        assertEquals(3, imported.entries.map { it.id }.toSet().size)
        assertEquals("one", imported.entries[0].name)
        assertEquals("two", imported.entries[1].name)
        assertEquals("three", imported.entries[2].name)
    }

    @Test
    fun importEngineDetectsPlaintextTotpullBackup() {
        val layout = TotpullBackup.LayoutState().apply {
            groupMode = "source"
            sortMode = "custom"
            sortDescending = false
            collapsedSections.add("s:com.valvesoftware.android.steam.community")
        }
        val prefs = TotpullBackup.PrefsState().apply {
            themeMode = "system"
            hideCodes = true
        }
        val first = sampleEntry(
            id = "keep-1",
            name = "one",
            issuer = "Alpha",
            group = "G1",
            note = "n1",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
            counter = 0,
            pin = "9999",
            usageCount = 4,
            lastUsedAt = 1234L,
            pinned = true,
            sourcePackage = "pkg.one",
            sourceLabel = "One"
        )
        val second = sampleEntry(
            id = "keep-2",
            name = "two",
            issuer = "Beta",
            group = "G2",
            note = "n2",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_STEAM,
            algorithm = "SHA1",
            digits = 5,
            period = 30,
            counter = 0,
            pin = "",
            usageCount = 0,
            lastUsedAt = 0L,
            pinned = false,
            sourcePackage = "pkg.two",
            sourceLabel = "Two"
        )
        val json = TotpullBackup.encodePlain(listOf(first, second), layout, prefs, "1.0")

        val result = ImportEngine.importText(json)
        assertEquals("TOTPull Backup", result.detectedFormat)
        assertEquals(2, result.entries.size)
        assertEquals("keep-1", result.entries[0].id)
        assertEquals("keep-2", result.entries[1].id)
        assertEquals("G1", result.entries[0].group)
        assertEquals("n1", result.entries[0].note)
        assertTrue(result.entries[0].pinned)
        assertEquals(4, result.entries[0].usageCount)
        assertEquals(1234L, result.entries[0].lastUsedAt)
        assertEquals("pkg.one", result.entries[0].sourcePackage)
        assertEquals("One", result.entries[0].sourceLabel)
        assertEquals("9999", result.entries[0].pin)
        assertEquals(TotpEntry.TYPE_STEAM, result.entries[1].type)

        assertNotNull(result.layoutState)
        assertEquals("source", result.layoutState.groupMode)
        assertEquals("custom", result.layoutState.sortMode)
        assertFalse(result.layoutState.sortDescending)
        assertEquals(
            listOf("s:com.valvesoftware.android.steam.community"),
            result.layoutState.collapsedSections
        )

        assertNotNull(result.prefsState)
        assertEquals("system", result.prefsState.themeMode)
        assertTrue(result.prefsState.hideCodes)
    }

    private fun minimalEntry(): TotpEntry {
        return sampleEntry(
            id = "min",
            name = "n",
            issuer = "i",
            group = "",
            note = "",
            secret = "JBSWY3DPEHPK3PXP",
            type = TotpEntry.TYPE_TOTP,
            algorithm = "SHA1",
            digits = 6,
            period = 30,
            counter = 0,
            pin = "",
            usageCount = 0,
            lastUsedAt = 0L,
            pinned = false,
            sourcePackage = "",
            sourceLabel = ""
        )
    }

    private fun sampleEntry(
        id: String,
        name: String,
        issuer: String,
        group: String,
        note: String,
        secret: String,
        type: String,
        algorithm: String,
        digits: Int,
        period: Int,
        counter: Long,
        pin: String,
        usageCount: Int,
        lastUsedAt: Long,
        pinned: Boolean,
        sourcePackage: String,
        sourceLabel: String
    ): TotpEntry {
        return TotpEntry().apply {
            this.id = id
            this.name = name
            this.issuer = issuer
            this.group = group
            this.note = note
            this.secret = secret
            this.type = type
            this.algorithm = algorithm
            this.digits = digits
            this.period = period
            this.counter = counter
            this.pin = pin
            this.usageCount = usageCount
            this.lastUsedAt = lastUsedAt
            this.pinned = pinned
            this.sourcePackage = sourcePackage
            this.sourceLabel = sourceLabel
        }
    }

    private fun assertEntryEquals(expected: TotpEntry, actual: TotpEntry, expectedSecret: String) {
        assertEquals(expected.id, actual.id)
        assertEquals(expected.name, actual.name)
        assertEquals(expected.issuer, actual.issuer)
        assertEquals(expected.group, actual.group)
        assertEquals(expected.note, actual.note)
        assertEquals(expectedSecret, actual.secret)
        assertEquals(expected.type, actual.type)
        assertEquals(expected.algorithm, actual.algorithm)
        assertEquals(expected.digits, actual.digits)
        assertEquals(expected.period, actual.period)
        assertEquals(expected.counter, actual.counter)
        assertEquals(expected.pin, actual.pin)
        assertEquals(expected.usageCount, actual.usageCount)
        assertEquals(expected.lastUsedAt, actual.lastUsedAt)
        assertEquals(expected.pinned, actual.pinned)
        assertEquals(expected.sourcePackage, actual.sourcePackage)
        assertEquals(expected.sourceLabel, actual.sourceLabel)
    }
}
