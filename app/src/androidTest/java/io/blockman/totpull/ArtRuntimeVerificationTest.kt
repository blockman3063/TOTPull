package io.blockman.totpull

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Xml
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.blockman.totpull.format.AndOtpStore
import io.blockman.totpull.format.AuthyStore
import io.blockman.totpull.format.FreeOtpStore
import io.blockman.totpull.format.ImportEngine
import io.blockman.totpull.format.PrefsXml
import io.blockman.totpull.format.TotpullBackup
import io.blockman.totpull.format.TwoFasStore
import io.blockman.totpull.format.TwoFasVault
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * On-device ART checks for the newly integrated backup, import, and store parsers.
 *
 * These tests never open [TotpStore] / vault.bin and never read or write the app's
 * real list_prefs / app_prefs. Temporary databases, SharedPreferences, and cache
 * files use dedicated names under the test process and are deleted afterwards.
 */
@RunWith(AndroidJUnit4::class)
class ArtRuntimeVerificationTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun androidJcaAesGcmAndPbkdf2WorkOnArt() {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(
            PBEKeySpec("art-password".toCharArray(), ByteArray(16) { 7 }, 1_000, 256)
        ).encoded
        val iv = ByteArray(12) { 3 }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal("totpull-art".toByteArray(Charsets.UTF_8))
        val decrypt = Cipher.getInstance("AES/GCM/NoPadding")
        decrypt.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        assertEquals("totpull-art", String(decrypt.doFinal(encrypted), Charsets.UTF_8))
    }

    @Test
    fun totpullBackupPlaintextAndEncryptedRoundTripOnArt() {
        val first = sampleEntry("id-steam", "steam-user", "Steam", "Games", TotpEntry.TYPE_STEAM, 5)
        val second = sampleEntry("id-hotp", "hotp-user", "Bank", "Work", TotpEntry.TYPE_HOTP, 8)
        second.algorithm = "SHA256"
        second.counter = 42
        val third = sampleEntry("id-totp", "alice", "Example", "", TotpEntry.TYPE_TOTP, 6)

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

        val plain = TotpullBackup.encodePlain(listOf(first, second, third), layout, prefs, "1.0")
        assertTrue(TotpullBackup.isTotpullBackup(plain))
        assertFalse(TotpullBackup.isEncrypted(plain))
        val decodedPlain = TotpullBackup.decodePlain(plain)
        assertEquals(listOf("id-steam", "id-hotp", "id-totp"), decodedPlain.entries.map { it.id })
        assertEquals("folder", decodedPlain.layout.groupMode)
        assertEquals("usage", decodedPlain.layout.sortMode)
        assertTrue(decodedPlain.layout.sortDescending)
        assertEquals(
            listOf("s:com.valvesoftware.android.steam.community", "f:Work"),
            decodedPlain.layout.collapsedSections
        )
        assertEquals("dark", decodedPlain.prefs.themeMode)
        assertFalse(decodedPlain.prefs.dynamicColor)
        assertTrue(decodedPlain.prefs.amoledDark)
        assertTrue(decodedPlain.prefs.hideCodes)
        assertFalse(decodedPlain.prefs.nextCodePreview)
        assertTrue(decodedPlain.prefs.secureScreen)
        assertFalse(decodedPlain.prefs.hapticFeedback)

        val password = "correct horse battery staple".toCharArray()
        val encrypted = TotpullBackup.encodeEncrypted(
            listOf(first, second, third), layout, prefs, "1.0", password
        )
        assertTrue(TotpullBackup.isEncrypted(encrypted))
        val decodedEncrypted = TotpullBackup.decodeEncrypted(encrypted, password)
        assertEquals(listOf("id-steam", "id-hotp", "id-totp"), decodedEncrypted.entries.map { it.id })
        assertEquals("JBSWY3DPEHPK3PXP", decodedEncrypted.entries[0].secret)
        assertEquals("folder", decodedEncrypted.layout.groupMode)
        assertEquals("usage", decodedEncrypted.layout.sortMode)
        assertTrue(decodedEncrypted.layout.sortDescending)
        assertEquals("dark", decodedEncrypted.prefs.themeMode)

        try {
            TotpullBackup.decodeEncrypted(encrypted, "wrong-password".toCharArray())
            fail("Expected TotpullException for wrong password")
        } catch (e: TotpullBackup.TotpullException) {
            assertEquals(TotpullBackup.Reason.WRONG_PASSWORD, e.reason)
        }
    }

    @Test
    fun twoFasVaultPbkdf2AesGcmRoundTripOnArt() {
        val services =
            """[{"name":"GitHub","secret":"JBSWY3DPEHPK3PXP","groupId":"gid-work","otp":{"account":"octocat","issuer":"GitHub","digits":6,"period":30,"algorithm":"SHA1","tokenType":"TOTP"}}]"""
        val groups = """[{"id":"gid-work","name":"Work"}]"""
        val password = "correct horse battery staple".toCharArray()
        val encrypted = TwoFasVault.encrypt(services, groups, password)
        assertTrue(TwoFasVault.isEncrypted(encrypted))
        val decrypted = TwoFasVault.decrypt(encrypted, password)
        val result = ImportEngine.importText(decrypted)
        assertEquals(1, result.entries.size)
        assertEquals("GitHub", result.entries[0].issuer)
        assertEquals("octocat", result.entries[0].name)
        assertEquals("Work", result.entries[0].group)

        try {
            TwoFasVault.decrypt(encrypted, "wrong-password".toCharArray())
            fail("Expected TwoFasException for wrong password")
        } catch (e: TwoFasVault.TwoFasException) {
            assertEquals(TwoFasVault.Reason.WRONG_PASSWORD, e.reason)
        }
    }

    @Test
    fun importEngineReadsTotpullBackupLayoutAndOrderOnArt() {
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
        val first = sampleEntry("keep-1", "one", "Alpha", "G1", TotpEntry.TYPE_TOTP, 6)
        first.note = "n1"
        first.pinned = true
        first.usageCount = 4
        first.lastUsedAt = 1234L
        first.sourcePackage = "pkg.one"
        first.sourceLabel = "One"
        first.pin = "9999"
        val second = sampleEntry("keep-2", "two", "Beta", "G2", TotpEntry.TYPE_STEAM, 5)
        second.sourcePackage = "pkg.two"
        second.sourceLabel = "Two"
        val json = TotpullBackup.encodePlain(listOf(first, second), layout, prefs, "1.0")

        val result = ImportEngine.importText(json)
        assertEquals("TOTPull Backup", result.detectedFormat)
        assertEquals(listOf("keep-1", "keep-2"), result.entries.map { it.id })
        assertEquals("G1", result.entries[0].group)
        assertEquals("n1", result.entries[0].note)
        assertTrue(result.entries[0].pinned)
        assertEquals(4, result.entries[0].usageCount)
        assertEquals("pkg.one", result.entries[0].sourcePackage)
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

    @Test
    fun importEngineReadsStratumProtonTwoFasAndFreeOtpOnArt() {
        val stratum = """
            {
              "Authenticators": [
                {
                  "Type": 2, "Issuer": "Google", "Username": "alice",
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
        val stratumResult = ImportEngine.importText(stratum)
        assertEquals("Stratum", stratumResult.detectedFormat)
        assertEquals(1, stratumResult.entries.size)
        assertEquals("Web", stratumResult.entries[0].group)
        assertEquals("Google", stratumResult.entries[0].issuer)

        val protonUri =
            "otpauth://totp/Deno:Mason?secret=JBSWY3DPEHPK3PXP&issuer=Deno&algorithm=SHA256&digits=7&period=20"
        val parsedUri = Uri.parse(protonUri)
        assertEquals("totp", parsedUri.host)
        assertEquals("JBSWY3DPEHPK3PXP", parsedUri.getQueryParameter("secret"))
        val fromHelper = TotpEntry.fromOtpauth(protonUri)
        assertNotNull(fromHelper)
        assertEquals("Deno", fromHelper.issuer)
        assertEquals("Mason", fromHelper.name)
        assertEquals("SHA256", fromHelper.algorithm)
        assertEquals(7, fromHelper.digits)
        assertEquals(20, fromHelper.period)

        val proton = """
            {
              "version": 1,
              "entries": [
                {
                  "content": {
                    "uri": "$protonUri",
                    "name": "Mason",
                    "note": "ignored-here"
                  },
                  "note": "recovery codes in safe"
                }
              ]
            }
        """.trimIndent()
        val protonResult = ImportEngine.importText(proton)
        assertEquals("Proton Authenticator", protonResult.detectedFormat)
        assertEquals(1, protonResult.entries.size)
        assertEquals("Deno", protonResult.entries[0].issuer)
        assertEquals("Mason", protonResult.entries[0].name)
        assertEquals("SHA256", protonResult.entries[0].algorithm)
        assertEquals(7, protonResult.entries[0].digits)
        assertEquals(20, protonResult.entries[0].period)
        assertEquals("recovery codes in safe", protonResult.entries[0].note)

        val twoFas = """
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
        val twoFasResult = ImportEngine.importText(twoFas)
        assertEquals("2FAS JSON", twoFasResult.detectedFormat)
        assertEquals("Work", twoFasResult.entries[0].group)
        assertEquals("octocat", twoFasResult.entries[0].name)

        val freeOtp = """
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
        val freeOtpResult = ImportEngine.importText(freeOtp)
        assertEquals("FreeOTP JSON", freeOtpResult.detectedFormat)
        assertEquals("Discord", freeOtpResult.entries[0].issuer)
        assertEquals("me@example.org", freeOtpResult.entries[0].name)
        assertEquals("PLYQWM44SMKVTYW5", freeOtpResult.entries[0].secret)
    }

    @Test
    fun storeParsersWorkWithArtXmlSqliteAndSharedPreferences() {
        val freeOtpXml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <string name="tokenOrder">[&quot;Discord:me@example.org&quot;]</string>
              <string name="Discord:me@example.org">{&quot;algo&quot;:&quot;SHA1&quot;,&quot;counter&quot;:0,&quot;digits&quot;:6,&quot;issuerExt&quot;:&quot;Discord&quot;,&quot;issuerInt&quot;:&quot;Discord&quot;,&quot;label&quot;:&quot;me@example.org&quot;,&quot;period&quot;:30,&quot;secret&quot;:[122,-15,11,51,-100,-109,21,89,-30,-35],&quot;type&quot;:&quot;TOTP&quot;}</string>
            </map>
        """.trimIndent()

        val pullParsed = readSharedPrefsStringsWithXmlPullParser(freeOtpXml)
        assertEquals(PrefsXml.readStrings(freeOtpXml), pullParsed)
        val fromXml = FreeOtpStore.parseTokensXml(freeOtpXml, FreeOtpStore.PACKAGE_FREEOTP, "FreeOTP")
        assertEquals(1, fromXml.size)
        assertEquals("PLYQWM44SMKVTYW5", fromXml[0].secret)
        assertEquals("Discord", fromXml[0].issuer)

        val prefsName = "totpull_art_freeotp_tokens"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().clear()
            .putString("tokenOrder", "[\"Discord:me@example.org\"]")
            .putString(
                "Discord:me@example.org",
                """{"algo":"SHA1","counter":0,"digits":6,"issuerExt":"Discord","issuerInt":"Discord","label":"me@example.org","period":30,"secret":[122,-15,11,51,-100,-109,21,89,-30,-35],"type":"TOTP"}"""
            )
            .commit()
        try {
            val fromPrefs = FreeOtpStore.parsePrefs(prefs.all, FreeOtpStore.PACKAGE_FREEOTP, "FreeOTP")
            assertEquals(1, fromPrefs.size)
            assertEquals("PLYQWM44SMKVTYW5", fromPrefs[0].secret)
        } finally {
            prefs.edit().clear().commit()
            context.deleteSharedPreferences(prefsName)
        }

        val authyXml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <map>
              <string name="com.authy.storage.tokens.authenticator.key">[{&quot;decryptedSecret&quot;:&quot;JBSWY3DPEHPK3PXP&quot;,&quot;digits&quot;:6,&quot;originalIssuer&quot;:&quot;Example&quot;,&quot;originalName&quot;:&quot;Example:alice&quot;,&quot;name&quot;:&quot;Example: alice&quot;}]</string>
            </map>
        """.trimIndent()
        val authy = AuthyStore.parseXml(authyXml)
        assertEquals(1, authy.size)
        assertEquals("Example", authy[0].issuer)
        assertEquals("alice", authy[0].name)
        assertFalse(AuthyStore.looksEncrypted(authyXml))

        val andOtpJson = """
            [{"secret":"JBSWY3DPEHPK3PXP","label":"octocat","issuer":"GitHub","algorithm":"SHA1","digits":6,"period":30,"type":"TOTP","tags":["Work"]}]
        """.trimIndent()
        val cacheFile = File(context.cacheDir, "totpull-art-andotp-otp.json")
        cacheFile.writeText(andOtpJson)
        try {
            val andOtp = AndOtpStore.parse(cacheFile.readText())
            assertEquals(1, andOtp.size)
            assertEquals("GitHub", andOtp[0].issuer)
            assertEquals("octocat", andOtp[0].name)
            assertEquals("Work", andOtp[0].group)
        } finally {
            cacheFile.delete()
        }

        val dbFile = File(context.cacheDir, "totpull-art-database-2fas")
        if (dbFile.exists()) {
            dbFile.delete()
        }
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
                assertTrue(rows.moveToNext())
                val entry = HookCore.twoFasEntryFromCursor(rows, groups)
                assertNotNull(entry)
                assertEquals("GitHub", entry.issuer)
                assertEquals("octocat", entry.name)
                assertEquals("Work", entry.group)
                assertEquals("2FAS", entry.sourceLabel)
                val fromRow = TwoFasStore.fromRow(
                    "JBSWY3DPEHPK3PXP", "GitHub", "octocat", "GitHub",
                    6, 30, "SHA1", "TOTP", 0, TwoFasStore.groupName(groups, "gid-work")
                )
                assertEquals(entry.secret, fromRow.secret)
                assertEquals(entry.group, fromRow.group)
            }
        } finally {
            readable.close()
            dbFile.delete()
            File(dbFile.path + "-journal").delete()
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
        }
    }

    @Test
    fun orgJsonSignedByteArrayRoundTripOnArt() {
        val array = JSONArray(listOf(122, -15, 11, 51, -100, -109, 21, 89, -30, -35))
        val secret = FreeOtpStore.secretFromJson(array)
        assertEquals("PLYQWM44SMKVTYW5", secret)
        val obj = JSONObject().put("secret", array)
        assertEquals(secret, FreeOtpStore.secretFromJson(obj.get("secret")))
        assertNull(TotpEntry.fromOtpauth("https://example.com"))
    }

    private fun readSharedPrefsStringsWithXmlPullParser(xml: String): Map<String, String> {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        val out = LinkedHashMap<String, String>()
        var event = parser.eventType
        var currentName: String? = null
        val text = StringBuilder()
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "string") {
                        currentName = parser.getAttributeValue(null, "name")
                        text.setLength(0)
                    }
                }
                XmlPullParser.TEXT -> {
                    if (currentName != null) {
                        text.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "string" && currentName != null) {
                        out[currentName] = text.toString()
                        currentName = null
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun sampleEntry(
        id: String,
        name: String,
        issuer: String,
        group: String,
        type: String,
        digits: Int
    ): TotpEntry {
        return TotpEntry().apply {
            this.id = id
            this.name = name
            this.issuer = issuer
            this.group = group
            this.secret = "JBSWY3DPEHPK3PXP"
            this.type = type
            this.algorithm = "SHA1"
            this.digits = digits
            this.period = 30
        }
    }
}
