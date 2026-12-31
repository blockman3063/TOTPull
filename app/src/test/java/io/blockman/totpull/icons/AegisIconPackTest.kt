package io.blockman.totpull.icons

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.format.TotpullBackup
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AegisIconPackTest {

    @Test
    fun downloadProgressFractionAndPercentWithKnownTotal() {
        val idle = DownloadProgress()
        assertEquals(DownloadStage.IDLE, idle.stage)
        assertEquals(0L, idle.bytesRead)
        assertEquals(-1L, idle.totalBytes)

        val half = DownloadProgress(
            stage = DownloadStage.DOWNLOADING,
            bytesRead = 50L,
            totalBytes = 100L
        )
        assertEquals(0.5f, half.fraction!!, 0.0001f)
        assertEquals(50, half.percent)

        val complete = DownloadProgress(
            stage = DownloadStage.DOWNLOADING,
            bytesRead = 100L,
            totalBytes = 100L
        )
        assertEquals(1f, complete.fraction!!, 0.0001f)
        assertEquals(100, complete.percent)

        val extracting = DownloadProgress(
            stage = DownloadStage.EXTRACTING,
            bytesRead = 2048L,
            totalBytes = 2048L
        )
        assertEquals(1f, extracting.fraction!!, 0.0001f)
        assertEquals(100, extracting.percent)
    }

    @Test
    fun downloadProgressUnknownTotalHasNullFractionAndPercent() {
        val unknown = DownloadProgress(
            stage = DownloadStage.DOWNLOADING,
            bytesRead = 1234L,
            totalBytes = -1L
        )
        assertNull(unknown.fraction)
        assertNull(unknown.percent)

        val zeroTotal = DownloadProgress(bytesRead = 10L, totalBytes = 0L)
        assertNull(zeroTotal.fraction)
        assertNull(zeroTotal.percent)
    }

    @Test
    fun downloadProgressClampsFractionAndPercent() {
        val over = DownloadProgress(bytesRead = 250L, totalBytes = 100L)
        assertEquals(1f, over.fraction!!, 0.0001f)
        assertEquals(100, over.percent)

        val under = DownloadProgress(bytesRead = -10L, totalBytes = 100L)
        assertEquals(0f, under.fraction!!, 0.0001f)
        assertEquals(0, under.percent)
    }

    @Test
    fun parsePackJsonV1IssuerArray() {
        val pack = AegisIconPack.parsePackJson(
            """
            {
              "uuid": "c553f06f-2a17-46ca-87f5-56af90dd0500",
              "name": "Alex' Icon Pack",
              "version": 1,
              "icons": [
                {
                  "name": "Google",
                  "filename": "services/Google.png",
                  "category": "Services",
                  "issuer": [ "google" ]
                },
                {
                  "name": "Blizzard",
                  "filename": "services/Blizzard.png",
                  "category": "Gaming",
                  "issuer": [ "blizzard", "battle.net" ]
                }
              ]
            }
            """.trimIndent()
        )
        assertEquals("c553f06f-2a17-46ca-87f5-56af90dd0500", pack.uuid)
        assertEquals("Alex' Icon Pack", pack.name)
        assertEquals("1", pack.version)
        assertEquals(2, pack.iconCount)
        assertEquals(listOf("google"), pack.icons[0].issuers)
        assertEquals("Google", AegisIconPack.matchIssuer(pack, "Google")?.name)
        assertEquals("Blizzard", AegisIconPack.matchIssuer(pack, "battle.net")?.name)
    }

    @Test
    fun parsePackJsonV2StringIssuerAndNameFallback() {
        val pack = AegisIconPack.parsePackJson(
            """
            {
              "uuid": "c1018b93-4e8c-490a-b575-30dde62a833e",
              "name": "aegis-icons",
              "version": "20260701",
              "icons": [
                {
                  "filename": "icons/1_Primary/GitHub.svg",
                  "name": "GitHub",
                  "category": null,
                  "issuer": "GitHub"
                },
                {
                  "filename": "icons/1_Primary/Steam.svg",
                  "name": "Steam",
                  "category": null
                }
              ]
            }
            """.trimIndent()
        )
        assertEquals("20260701", pack.version)
        assertEquals(listOf("GitHub"), pack.icons[0].issuers)
        assertEquals(listOf("Steam"), pack.icons[1].issuers)
        assertEquals("GitHub", AegisIconPack.matchIssuer(pack, "github")?.name)
        assertEquals("Steam", AegisIconPack.matchIssuer(pack, "Steam")?.name)
    }

    @Test
    fun issuerNormalizationMatchesDomainStemAndPrefix() {
        val pack = AegisIconPack.parsePackJson(
            """
            {
              "uuid": "u",
              "name": "n",
              "version": 2,
              "icons": [
                { "name": "GitHub", "filename": "github.svg", "issuer": ["GitHub"] }
              ]
            }
            """.trimIndent()
        )
        assertEquals("github.com", AegisIconPack.normalizeIssuer("  GitHub.COM/login "))
        assertEquals("GitHub", AegisIconPack.matchIssuer(pack, "GitHub")?.name)
        assertEquals("GitHub", AegisIconPack.matchIssuer(pack, "github.com")?.name)
        assertEquals("GitHub", AegisIconPack.matchIssuer(pack, "https://www.github.com")?.name)
        assertNull(AegisIconPack.matchIssuer(pack, "GitLab"))
        assertNull(AegisIconPack.matchIssuer(pack, null))
        assertNull(AegisIconPack.matchIssuer(pack, "  "))
    }

    @Test
    fun zipSlipPathTraversalIsRejected() {
        assertFalse(AegisIconPack.isSafeRelativePath("../evil.svg"))
        assertFalse(AegisIconPack.isSafeRelativePath("icons/../../etc/passwd"))
        assertTrue(AegisIconPack.isSafeRelativePath("icons/1_Primary/GitHub.svg"))

        val dest = createTempDir("icon-pack-slip")
        try {
            val zip = zipOf(
                "pack.json" to packJson("github.svg"),
                "../evil.svg" to "<svg></svg>"
            )
            try {
                AegisIconPack.extractZip(ByteArrayInputStream(zip), dest)
                fail("zip-slip entry should be rejected")
            } catch (e: AegisIconPack.PackException) {
                assertTrue(e.message!!.contains("zip-slip") || e.message!!.contains("unsafe"))
            }
        } finally {
            dest.deleteRecursively()
        }
    }

    @Test
    fun invalidAndCorruptZipHandling() {
        val dest = createTempDir("icon-pack-bad")
        try {
            try {
                AegisIconPack.extractZip(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), dest)
                fail("corrupt ZIP should fail")
            } catch (_: Exception) {
                // ZipInputStream throws or pack.json is missing.
            }
            val missingJson = zipOf("icons/GitHub.svg" to "<svg></svg>")
            try {
                AegisIconPack.extractZip(ByteArrayInputStream(missingJson), dest)
                fail("ZIP without pack.json should fail")
            } catch (e: AegisIconPack.PackException) {
                assertTrue(e.message!!.contains("pack.json"))
            }
            try {
                AegisIconPack.parsePackJson("{not json")
                fail("invalid pack.json should fail")
            } catch (e: AegisIconPack.PackException) {
                assertTrue(e.message!!.contains("pack.json"))
            }
        } finally {
            dest.deleteRecursively()
        }
    }

    @Test
    fun compareVersionsMissingInstalledPackIsNotInstalled() {
        assertEquals(
            UpdateCheckState.NOT_INSTALLED,
            compareVersions(null, "v20260701", "a".repeat(64))
        )
    }

    @Test
    fun compareVersionsSha256MatchAndMismatch() {
        val hash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val installed = IconPackManager.PackMeta(
            name = "aegis-icons",
            version = "20260701",
            iconCount = 10,
            uuid = "u",
            sha256 = hash,
            releaseTag = "v20260701"
        )
        assertEquals(
            UpdateCheckState.UP_TO_DATE,
            compareVersions(installed, "v20260801", hash.uppercase())
        )
        assertEquals(
            UpdateCheckState.UPDATE_AVAILABLE,
            compareVersions(installed, "v20260701", "f".repeat(64))
        )
    }

    @Test
    fun compareVersionsTagMatchNormalizesLeadingVAndWhitespace() {
        val installed = IconPackManager.PackMeta(
            name = "aegis-icons",
            version = "20260701",
            iconCount = 10,
            uuid = "u",
            sha256 = "",
            releaseTag = " V20260701 "
        )
        assertEquals(
            UpdateCheckState.UP_TO_DATE,
            compareVersions(installed, "v20260701", "")
        )
        assertEquals(
            UpdateCheckState.UPDATE_AVAILABLE,
            compareVersions(installed, "v20260801", "")
        )
        val versionOnly = installed.copy(releaseTag = "", version = "20260701")
        assertEquals(
            UpdateCheckState.UP_TO_DATE,
            compareVersions(versionOnly, "  V20260701", "")
        )
        assertEquals(
            UpdateCheckState.UP_TO_DATE,
            compareVersions(versionOnly, "2026-07-01", "")
        )
    }

    @Test
    fun compareVersionsSha256TakesPriorityOverVersionString() {
        val localHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val remoteHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        val installed = IconPackManager.PackMeta(
            name = "aegis-icons",
            version = "1",
            iconCount = 1,
            uuid = "u",
            sha256 = localHash,
            releaseTag = "v1"
        )
        assertEquals(
            UpdateCheckState.UP_TO_DATE,
            compareVersions(installed, "v999", localHash)
        )
        assertEquals(
            UpdateCheckState.UPDATE_AVAILABLE,
            compareVersions(installed, "v1", remoteHash)
        )
    }

    @Test
    fun packMetaDefaultsKeepLegacyMetaJsonCompatible() {
        val meta = IconPackManager.PackMeta("n", "1", 2, "uuid")
        assertEquals("", meta.sha256)
        assertEquals("", meta.releaseTag)
        assertEquals("", stripSha256Digest(""))
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            stripSha256Digest("sha256:0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF")
        )
    }

    @Test
    fun extractValidPackThenClearFallback() {
        val dest = createTempDir("icon-pack-ok")
        try {
            val zip = zipOf(
                "pack.json" to packJson("icons/GitHub.svg"),
                "icons/GitHub.svg" to "<svg xmlns='http://www.w3.org/2000/svg'></svg>"
            )
            val parsed = AegisIconPack.extractZip(ByteArrayInputStream(zip), dest)
            assertEquals(1, parsed.iconCount)
            assertNotNull(AegisIconPack.findIconFile(dest, "icons/GitHub.svg"))
            assertEquals("GitHub", AegisIconPack.matchIssuer(parsed, "github.com")?.name)

            dest.deleteRecursively()
            dest.mkdirs()
            assertNull(AegisIconPack.findIconFile(dest, "icons/GitHub.svg"))
            assertNull(AegisIconPack.matchIssuer(parsed, "UnknownIssuerXYZ"))
        } finally {
            dest.deleteRecursively()
        }
    }

    @Test
    fun findByFilenameExactMatchAfterSafeNormalization() {
        val pack = sampleSearchPack()
        assertEquals("GitHub", AegisIconPack.findByFilename(pack, "SVG/github.svg")?.name)
        assertEquals("GitHub", AegisIconPack.findByFilename(pack, "  SVG\\github.svg  ")?.name)
        assertEquals("GitHub", AegisIconPack.findByFilename(pack, "/SVG/github.svg")?.name)
        assertNull(AegisIconPack.findByFilename(pack, "svg/github.svg"))
        assertNull(AegisIconPack.findByFilename(pack, "SVG/missing.svg"))
        assertNull(AegisIconPack.findByFilename(pack, null))
        assertNull(AegisIconPack.findByFilename(pack, "   "))
        assertNull(AegisIconPack.findByFilename(pack, "../SVG/github.svg"))
    }

    @Test
    fun searchIconsEmptyQueryReturnsAllSortedByName() {
        val pack = sampleSearchPack()
        val results = AegisIconPack.searchIcons(pack, "  ")
        assertEquals(listOf("Blizzard", "GitHub", "Google"), results.map { it.name })
    }

    @Test
    fun searchIconsMatchesNameCategoryIssuerAndFilenameTokens() {
        val pack = sampleSearchPack()
        assertEquals(listOf("GitHub"), AegisIconPack.searchIcons(pack, "github").map { it.name })
        assertEquals(listOf("Google"), AegisIconPack.searchIcons(pack, "services").map { it.name })
        assertEquals(listOf("Blizzard"), AegisIconPack.searchIcons(pack, "battle.net").map { it.name })
        assertEquals(listOf("GitHub"), AegisIconPack.searchIcons(pack, "svg/github").map { it.name })
        assertEquals(
            listOf("GitHub"),
            AegisIconPack.searchIcons(pack, "git  devel").map { it.name }
        )
        assertTrue(AegisIconPack.searchIcons(pack, "no-such-icon").isEmpty())
    }

    @Test
    fun totpEntryIconKeyJsonRoundTripAndBackwardCompatibility() {
        val entry = TotpEntry()
        entry.id = "id-icon"
        entry.name = "octocat"
        entry.issuer = "GitHub"
        entry.secret = "JBSWY3DPEHPK3PXP"
        entry.iconKey = "  SVG/github.svg  "

        val encoded = entry.toJson()
        assertEquals("SVG/github.svg", encoded.getString("iconKey"))
        val restored = TotpEntry.fromJson(encoded)
        assertEquals("SVG/github.svg", restored.iconKey)
        assertEquals("GitHub", restored.issuer)

        val legacy = JSONObject()
        legacy.put("id", "legacy")
        legacy.put("name", "alice")
        legacy.put("issuer", "Example")
        legacy.put("secret", "JBSWY3DPEHPK3PXP")
        val fromLegacy = TotpEntry.fromJson(legacy)
        assertEquals("", fromLegacy.iconKey)

        val emptyKey = TotpEntry.fromJson(JSONObject().put("iconKey", ""))
        assertEquals("", emptyKey.iconKey)
    }

    @Test
    fun totpullBackupPlainAndEncryptedRoundTripPreservesIconKey() {
        val withIcon = TotpEntry()
        withIcon.id = "id-custom"
        withIcon.name = "octocat"
        withIcon.issuer = "GitHub"
        withIcon.secret = "JBSWY3DPEHPK3PXP"
        withIcon.iconKey = "SVG/github.svg"

        val autoIcon = TotpEntry()
        autoIcon.id = "id-auto"
        autoIcon.name = "alice"
        autoIcon.issuer = "Example"
        autoIcon.secret = "JBSWY3DPEHPK3PXP"
        autoIcon.iconKey = ""

        val plain = TotpullBackup.encodePlain(listOf(withIcon, autoIcon), null, null, "1.0")
        val decodedPlain = TotpullBackup.decodePlain(plain)
        assertEquals(2, decodedPlain.entries.size)
        assertEquals("SVG/github.svg", decodedPlain.entries[0].iconKey)
        assertEquals("", decodedPlain.entries[1].iconKey)
        assertTrue(JSONObject(plain).getJSONArray("entries").getJSONObject(0).has("iconKey"))

        val password = "correct horse battery staple".toCharArray()
        val encrypted = TotpullBackup.encodeEncrypted(
            listOf(withIcon, autoIcon),
            null,
            null,
            "1.0",
            password
        )
        val decodedEncrypted = TotpullBackup.decodeEncrypted(encrypted, password)
        assertEquals("SVG/github.svg", decodedEncrypted.entries[0].iconKey)
        assertEquals("", decodedEncrypted.entries[1].iconKey)
        assertEquals("id-custom", decodedEncrypted.entries[0].id)
        assertEquals("id-auto", decodedEncrypted.entries[1].id)
    }

    private fun sampleSearchPack(): AegisIconPack.ParsedPack {
        return AegisIconPack.parsePackJson(
            """
            {
              "uuid": "search-uuid",
              "name": "Search Pack",
              "version": 1,
              "icons": [
                {
                  "name": "GitHub",
                  "filename": "SVG/github.svg",
                  "category": "Development",
                  "issuer": [ "GitHub", "github.com" ]
                },
                {
                  "name": "Google",
                  "filename": "SVG/google.svg",
                  "category": "Services",
                  "issuer": [ "Google" ]
                },
                {
                  "name": "Blizzard",
                  "filename": "SVG/blizzard.svg",
                  "category": "Gaming",
                  "issuer": [ "blizzard", "battle.net" ]
                }
              ]
            }
            """.trimIndent()
        )
    }

    private fun packJson(filename: String): String {
        return """
            {
              "uuid": "test-uuid",
              "name": "Test Pack",
              "version": 1,
              "icons": [
                { "name": "GitHub", "filename": "$filename", "issuer": ["GitHub"] }
              ]
            }
        """.trimIndent()
    }

    private fun zipOf(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun createTempDir(prefix: String): File {
        val dir = File.createTempFile(prefix, "")
        dir.delete()
        dir.mkdirs()
        return dir
    }
}
