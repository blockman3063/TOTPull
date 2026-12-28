package io.blockman.totpull

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.blockman.totpull.format.AndOtpStore
import io.blockman.totpull.format.AuthyStore
import io.blockman.totpull.format.ExportEngine
import io.blockman.totpull.format.FreeOtpStore
import io.blockman.totpull.format.ImportEngine
import io.blockman.totpull.format.TotpullBackup
import io.blockman.totpull.format.TwoFasStore
import io.blockman.totpull.format.TwoFasVault
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Full ART pipeline for every newly added app/format:
 * parse -> TotpStore (AndroidKeyStore AES/GCM) -> TotpGenerator -> ExportEngine ->
 * ImportEngine, asserting lossless OTP fields and identical generated codes.
 */
@RunWith(AndroidJUnit4::class)
class NewAppsEndToEndTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var store: TotpStore
    private var previousVault: List<TotpEntry> = emptyList()
    private var previousReadable = true

    @Before
    fun isolateVault() {
        store = TotpStore(context)
        previousVault = store.load()
        previousReadable = !store.readFailed()
        assertTrue("emulator vault must be readable before tests", previousReadable)
        assertTrue(store.clear())
        store = TotpStore(context)
    }

    @After
    fun restoreVault() {
        val current = TotpStore(context)
        current.clear()
        if (previousReadable && previousVault.isNotEmpty()) {
            TotpStore(context).save(previousVault)
        }
    }

    @Test
    fun freeOtpTokensXmlAndJsonRoundTripThroughVaultAndExports() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <string name="tokenOrder">[&quot;Discord:me@example.org&quot;]</string>
              <string name="Discord:me@example.org">{&quot;algo&quot;:&quot;SHA1&quot;,&quot;counter&quot;:0,&quot;digits&quot;:6,&quot;issuerExt&quot;:&quot;Discord&quot;,&quot;issuerInt&quot;:&quot;Discord&quot;,&quot;label&quot;:&quot;me@example.org&quot;,&quot;period&quot;:30,&quot;secret&quot;:[122,-15,11,51,-100,-109,21,89,-30,-35],&quot;type&quot;:&quot;TOTP&quot;}</string>
            </map>
        """.trimIndent()
        val fromXml = FreeOtpStore.parseTokensXml(xml, FreeOtpStore.PACKAGE_FREEOTP, "FreeOTP")
        assertEquals(1, fromXml.size)
        assertEquals("PLYQWM44SMKVTYW5", fromXml[0].secret)
        verifyPipeline("FreeOTP tokens.xml", fromXml, expectGroup = false, expectNote = false)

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
        val fromJson = ImportEngine.importText(json)
        assertEquals("FreeOTP JSON", fromJson.detectedFormat)
        verifyPipeline("FreeOTP JSON", fromJson.entries, expectGroup = false, expectNote = false)
    }

    @Test
    fun freeOtpPlusTokensXmlAndJsonRoundTripThroughVaultAndExports() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <string name="tokenOrder">[&quot;GitHub:octocat&quot;]</string>
              <string name="GitHub:octocat">{&quot;algo&quot;:&quot;SHA256&quot;,&quot;counter&quot;:0,&quot;digits&quot;:8,&quot;issuerExt&quot;:&quot;GitHub&quot;,&quot;issuerInt&quot;:&quot;GitHub&quot;,&quot;label&quot;:&quot;octocat&quot;,&quot;period&quot;:30,&quot;secret&quot;:&quot;JBSWY3DPEHPK3PXP&quot;,&quot;type&quot;:&quot;TOTP&quot;}</string>
            </map>
        """.trimIndent()
        val fromXml = FreeOtpStore.parseTokensXml(
            xml, FreeOtpStore.PACKAGE_FREEOTP_PLUS, "FreeOTP+"
        )
        assertEquals(1, fromXml.size)
        assertEquals("FreeOTP+", fromXml[0].sourceLabel)
        assertEquals(FreeOtpStore.PACKAGE_FREEOTP_PLUS, fromXml[0].sourcePackage)
        verifyPipeline("FreeOTP+ tokens.xml", fromXml, expectGroup = false, expectNote = false)

        val json = """
            {
              "tokens": [
                {
                  "issuer": "GitHub",
                  "label": "octocat",
                  "type": "TOTP",
                  "algo": "SHA256",
                  "digits": 8,
                  "period": 30,
                  "secret": "JBSWY3DPEHPK3PXP"
                }
              ]
            }
        """.trimIndent()
        val fromJson = ImportEngine.importText(json)
        assertEquals("FreeOTP JSON", fromJson.detectedFormat)
        fromJson.entries[0].sourceLabel = "FreeOTP+"
        fromJson.entries[0].sourcePackage = FreeOtpStore.PACKAGE_FREEOTP_PLUS
        verifyPipeline("FreeOTP+ JSON", fromJson.entries, expectGroup = false, expectNote = false)
    }

    @Test
    fun twoFasSqlitePlainAndEncryptedBackupsRoundTrip() {
        val dbFile = File(context.cacheDir, "totpull-e2e-database-2fas")
        if (dbFile.exists()) dbFile.delete()
        val writable = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            writable.execSQL("CREATE TABLE groups (id TEXT, name TEXT)")
            writable.execSQL(
                """
                CREATE TABLE local_services (
                    secret TEXT, name TEXT, otpAccount TEXT, otpIssuer TEXT,
                    otpDigits INTEGER, otpPeriod INTEGER, otpAlgorithm TEXT,
                    authType TEXT, hotpCounter INTEGER, groupId TEXT, isDeleted INTEGER
                )
                """.trimIndent()
            )
            writable.execSQL("INSERT INTO groups (id, name) VALUES ('gid-work', 'Work')")
            writable.execSQL(
                """
                INSERT INTO local_services
                (secret, name, otpAccount, otpIssuer, otpDigits, otpPeriod, otpAlgorithm, authType, hotpCounter, groupId, isDeleted)
                VALUES ('JBSWY3DPEHPK3PXP', 'GitHub', 'octocat', 'GitHub', 6, 30, 'SHA1', 'TOTP', 0, 'gid-work', 0)
                """.trimIndent()
            )
        } finally {
            writable.close()
        }

        val readable = SQLiteDatabase.openDatabase(
            dbFile.path, null, SQLiteDatabase.OPEN_READONLY
        )
        val fromDb = ArrayList<TotpEntry>()
        try {
            val groups = HashMap<String, String>()
            readable.rawQuery("SELECT id, name FROM groups", null).use { cursor ->
                val idIdx = cursor.getColumnIndex("id")
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    groups[cursor.getString(idIdx)] = cursor.getString(nameIdx)
                }
            }
            readable.rawQuery("SELECT * FROM local_services", null).use { rows ->
                while (rows.moveToNext()) {
                    val entry = TwoFasStore.fromRow(
                        rows.getString(rows.getColumnIndex("secret")),
                        rows.getString(rows.getColumnIndex("name")),
                        rows.getString(rows.getColumnIndex("otpAccount")),
                        rows.getString(rows.getColumnIndex("otpIssuer")),
                        rows.getInt(rows.getColumnIndex("otpDigits")),
                        rows.getInt(rows.getColumnIndex("otpPeriod")),
                        rows.getString(rows.getColumnIndex("otpAlgorithm")),
                        rows.getString(rows.getColumnIndex("authType")),
                        rows.getLong(rows.getColumnIndex("hotpCounter")),
                        TwoFasStore.groupName(groups, rows.getString(rows.getColumnIndex("groupId")))
                    )
                    assertNotNull(entry)
                    fromDb.add(entry!!)
                }
            }
        } finally {
            readable.close()
            dbFile.delete()
            File(dbFile.path + "-journal").delete()
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
        }
        assertEquals("Work", fromDb[0].group)
        verifyPipeline("2FAS SQLite", fromDb, expectGroup = true, expectNote = false)

        val plain = """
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
        val fromPlain = ImportEngine.importText(plain)
        assertEquals("2FAS JSON", fromPlain.detectedFormat)
        verifyPipeline("2FAS plaintext", fromPlain.entries, expectGroup = true, expectNote = false)

        val services =
            """[{"name":"GitHub","secret":"JBSWY3DPEHPK3PXP","groupId":"gid-work","otp":{"account":"octocat","issuer":"GitHub","digits":6,"period":30,"algorithm":"SHA1","tokenType":"TOTP"}}]"""
        val groupsJson = """[{"id":"gid-work","name":"Work"}]"""
        val password = "correct horse battery staple".toCharArray()
        val encrypted = TwoFasVault.encrypt(services, groupsJson, password)
        assertTrue(TwoFasVault.isEncrypted(encrypted))
        val decrypted = TwoFasVault.decrypt(encrypted, password)
        val fromEncrypted = ImportEngine.importText(decrypted)
        verifyPipeline("2FAS encrypted", fromEncrypted.entries, expectGroup = true, expectNote = false)
    }

    @Test
    fun authyXmlRoundTripThroughVaultAndExports() {
        val xml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <string name="com.authy.storage.tokens.authenticator.key">[{&quot;decryptedSecret&quot;:&quot;JBSWY3DPEHPK3PXP&quot;,&quot;digits&quot;:6,&quot;originalIssuer&quot;:&quot;Example&quot;,&quot;originalName&quot;:&quot;Example:alice&quot;,&quot;name&quot;:&quot;Example: alice&quot;}]</string>
            </map>
        """.trimIndent()
        val parsed = AuthyStore.parseXml(xml)
        assertEquals(1, parsed.size)
        verifyPipeline("Authy XML", parsed, expectGroup = false, expectNote = false)
    }

    @Test
    fun andOtpJsonAndStoreRoundTripThroughVaultAndExports() {
        val json = """
            [{"secret":"JBSWY3DPEHPK3PXP","label":"octocat","issuer":"GitHub","algorithm":"SHA1","digits":6,"period":30,"type":"TOTP","tags":["Work"]}]
        """.trimIndent()
        val fromStore = AndOtpStore.parse(json)
        assertEquals("Work", fromStore[0].group)
        verifyPipeline("andOTP otp.json", fromStore, expectGroup = true, expectNote = false)

        val imported = ImportEngine.importText(json)
        assertEquals("andOTP JSON", imported.detectedFormat)
        verifyPipeline("andOTP JSON", imported.entries, expectGroup = true, expectNote = false)
    }

    @Test
    fun stratumJsonRoundTripIncludingTotpHotpAndSteam() {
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
        val imported = ImportEngine.importText(json)
        assertEquals("Stratum", imported.detectedFormat)
        assertEquals(3, imported.entries.size)
        assertEquals(TotpEntry.TYPE_STEAM, imported.entries[2].type)
        verifyPipeline("Stratum", imported.entries, expectGroup = true, expectNote = false)
    }

    @Test
    fun protonJsonRoundTripPreservesUriAndNote() {
        val proton = """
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
        val imported = ImportEngine.importText(proton)
        assertEquals("Proton Authenticator", imported.detectedFormat)
        assertEquals("recovery codes in safe", imported.entries[0].note)
        verifyPipeline("Proton", imported.entries, expectGroup = false, expectNote = true)
    }

    @Test
    fun totpullPrivateFormatRoundTripPreservesVaultLayoutAndPrefs() {
        val first = TotpEntry().apply {
            id = "keep-1"
            name = "one"
            issuer = "Alpha"
            group = "G1"
            note = "n1"
            secret = "JBSWY3DPEHPK3PXP"
            type = TotpEntry.TYPE_TOTP
            algorithm = "SHA1"
            digits = 6
            period = 30
            pinned = true
            usageCount = 4
            lastUsedAt = 1234L
            sourcePackage = "pkg.one"
            sourceLabel = "One"
            pin = "9999"
        }
        val second = TotpEntry().apply {
            id = "keep-2"
            name = "two"
            issuer = "Beta"
            group = "G2"
            secret = "JBSWY3DPEHPK3PXP"
            type = TotpEntry.TYPE_STEAM
            algorithm = "SHA1"
            digits = 5
            period = 30
            sourcePackage = "pkg.two"
            sourceLabel = "Two"
        }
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

        persist(listOf(first, second))
        val loaded = store.load()
        assertEquals(2, loaded.size)
        val codesBefore = codesOf(loaded)

        val plain = ExportEngine.toTotpullJson(loaded, layout, prefs, "1.0")
        val plainImport = ImportEngine.importText(plain)
        assertEquals("TOTPull Backup", plainImport.detectedFormat)
        assertTotpullLossless(loaded, plainImport, layout, prefs, codesBefore)

        val password = "correct horse battery staple".toCharArray()
        val encrypted = ExportEngine.toEncryptedTotpull(loaded, layout, prefs, "1.0", password)
        assertTrue(TotpullBackup.isEncrypted(encrypted))
        val decoded = TotpullBackup.decodeEncrypted(encrypted, password)
        val reencoded = TotpullBackup.encodePlain(
            decoded.entries, decoded.layout, decoded.prefs, "1.0"
        )
        val encryptedImport = ImportEngine.importText(reencoded)
        assertTotpullLossless(loaded, encryptedImport, layout, prefs, codesBefore)

        val aegis = ExportEngine.toAegisJson(loaded)
        val aegisImport = ImportEngine.importText(aegis)
        assertEquals(2, aegisImport.entries.size)
        assertOtpFields(loaded, aegisImport.entries, expectGroup = true, expectNote = true)
        assertEquals(codesBefore, codesOf(aegisImport.entries))

        val uris = ExportEngine.toOtpauthText(loaded)
        val uriImport = ImportEngine.importText(uris)
        assertEquals(2, uriImport.entries.size)
        assertOtpFields(loaded, uriImport.entries, expectGroup = false, expectNote = false)
        assertEquals(codesBefore, codesOf(uriImport.entries))
    }

    private fun verifyPipeline(
        label: String,
        imported: List<TotpEntry>,
        expectGroup: Boolean,
        expectNote: Boolean
    ) {
        assertFalse("$label imported empty", imported.isEmpty())
        persist(imported)
        val loaded = store.load()
        assertEquals("$label vault size", imported.size, loaded.size)
        assertOtpFields(imported, loaded, expectGroup, expectNote)
        val codes = codesOf(loaded)
        for (code in codes) {
            assertTrue("$label generated empty code", code.isNotEmpty())
        }

        val layout = TotpullBackup.LayoutState()
        val prefs = TotpullBackup.PrefsState()
        val plain = ExportEngine.toTotpullJson(loaded, layout, prefs, "1.0")
        val plainImport = ImportEngine.importText(plain)
        assertEquals("$label totpull.json size", loaded.size, plainImport.entries.size)
        assertFullVaultFields(loaded, plainImport.entries)
        assertEquals("$label totpull.json codes", codes, codesOf(plainImport.entries))

        val password = "e2e-password".toCharArray()
        val encrypted = ExportEngine.toEncryptedTotpull(loaded, layout, prefs, "1.0", password)
        val decoded = TotpullBackup.decodeEncrypted(encrypted, password)
        val encryptedPlain = TotpullBackup.encodePlain(
            decoded.entries, decoded.layout, decoded.prefs, "1.0"
        )
        val encryptedImport = ImportEngine.importText(encryptedPlain)
        assertFullVaultFields(loaded, encryptedImport.entries)
        assertEquals("$label totpull codes", codes, codesOf(encryptedImport.entries))

        val aegis = ExportEngine.toAegisJson(loaded)
        val aegisImport = ImportEngine.importText(aegis)
        assertEquals("$label aegis size", loaded.size, aegisImport.entries.size)
        assertOtpFields(loaded, aegisImport.entries, expectGroup, expectNote)
        assertEquals("$label aegis codes", codes, codesOf(aegisImport.entries))

        val uris = ExportEngine.toOtpauthText(loaded)
        val uriImport = ImportEngine.importText(uris)
        assertEquals("$label otpauth size", loaded.size, uriImport.entries.size)
        assertOtpFields(loaded, uriImport.entries, expectGroup = false, expectNote = false)
        assertEquals("$label otpauth codes", codes, codesOf(uriImport.entries))
    }

    private fun persist(entries: List<TotpEntry>) {
        store = TotpStore(context)
        assertTrue(store.clear())
        store = TotpStore(context)
        assertTrue("TotpStore.save failed", store.save(entries))
        assertFalse(store.readFailed())
    }

    private fun codesOf(entries: List<TotpEntry>): List<String> {
        val now = 1_700_000_000_000L
        return entries.map { TotpGenerator.generateAt(it, now) }
    }

    private fun assertOtpFields(
        expected: List<TotpEntry>,
        actual: List<TotpEntry>,
        expectGroup: Boolean,
        expectNote: Boolean
    ) {
        assertEquals(expected.size, actual.size)
        for (i in expected.indices) {
            val a = expected[i]
            val b = actual[i]
            assertEquals(a.secret, b.secret)
            assertEquals(a.type, b.type)
            assertEquals(a.algorithm, b.algorithm)
            assertEquals(a.digits, b.digits)
            assertEquals(a.period, b.period)
            assertEquals(a.counter, b.counter)
            assertEquals(a.issuer, b.issuer)
            assertEquals(a.name, b.name)
            if (expectGroup) {
                assertEquals(a.group, b.group)
            }
            if (expectNote) {
                assertEquals(a.note, b.note)
            }
        }
    }

    private fun assertFullVaultFields(expected: List<TotpEntry>, actual: List<TotpEntry>) {
        assertEquals(expected.size, actual.size)
        for (i in expected.indices) {
            val a = expected[i]
            val b = actual[i]
            assertEquals(a.id, b.id)
            assertEquals(a.name, b.name)
            assertEquals(a.issuer, b.issuer)
            assertEquals(a.group, b.group)
            assertEquals(a.note, b.note)
            assertEquals(a.secret, b.secret)
            assertEquals(a.type, b.type)
            assertEquals(a.algorithm, b.algorithm)
            assertEquals(a.digits, b.digits)
            assertEquals(a.period, b.period)
            assertEquals(a.counter, b.counter)
            assertEquals(a.pin, b.pin)
            assertEquals(a.usageCount, b.usageCount)
            assertEquals(a.lastUsedAt, b.lastUsedAt)
            assertEquals(a.pinned, b.pinned)
            assertEquals(a.sourcePackage, b.sourcePackage)
            assertEquals(a.sourceLabel, b.sourceLabel)
        }
    }

    private fun assertTotpullLossless(
        original: List<TotpEntry>,
        imported: ImportEngine.Result,
        layout: TotpullBackup.LayoutState,
        prefs: TotpullBackup.PrefsState,
        codesBefore: List<String>
    ) {
        assertFullVaultFields(original, imported.entries)
        assertEquals(codesBefore, codesOf(imported.entries))
        assertNotNull(imported.layoutState)
        assertEquals(layout.groupMode, imported.layoutState.groupMode)
        assertEquals(layout.sortMode, imported.layoutState.sortMode)
        assertEquals(layout.sortDescending, imported.layoutState.sortDescending)
        assertEquals(layout.collapsedSections, imported.layoutState.collapsedSections)
        assertNotNull(imported.prefsState)
        assertEquals(prefs.themeMode, imported.prefsState.themeMode)
        assertEquals(prefs.dynamicColor, imported.prefsState.dynamicColor)
        assertEquals(prefs.amoledDark, imported.prefsState.amoledDark)
        assertEquals(prefs.hideCodes, imported.prefsState.hideCodes)
        assertEquals(prefs.nextCodePreview, imported.prefsState.nextCodePreview)
        assertEquals(prefs.secureScreen, imported.prefsState.secureScreen)
        assertEquals(prefs.hapticFeedback, imported.prefsState.hapticFeedback)
    }
}
