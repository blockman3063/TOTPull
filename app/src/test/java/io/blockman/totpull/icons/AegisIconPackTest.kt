package io.blockman.totpull.icons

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
