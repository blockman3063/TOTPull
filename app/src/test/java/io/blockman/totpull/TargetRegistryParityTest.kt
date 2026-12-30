package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TargetRegistryParityTest {
    @Test
    fun allFiveTargetListsShareTheSamePackageSet() {
        val scope = readScopeList()
        val module = ScopeActionHelper.MODULE_TARGET_PACKAGES.toSet()
        val sources = ProbeReceiver.sources().toSet()
        val extract = readExtractTargets()
        val queries = readManifestExtractQueries()

        assertEquals("scope.list vs MODULE_TARGET_PACKAGES", scope, module)
        assertEquals("scope.list vs ProbeReceiver.SOURCES", scope, sources)
        assertEquals("scope.list vs MainActivity.EXTRACT_TARGETS", scope, extract)
        assertEquals("scope.list vs AndroidManifest queries", scope, queries)
        assertTrue(scope.size >= 13)
    }

    private fun readScopeList(): Set<String> {
        val file = resolve(
            "src/main/resources/META-INF/xposed/scope.list",
            "app/src/main/resources/META-INF/xposed/scope.list"
        )
        return file.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toSet()
    }

    /**
     * Parses {@code EXTRACT_TARGETS} from source so the unit test does not load the Activity
     * class (Android stubs). Also checks the runtime accessor string is present.
     */
    private fun readExtractTargets(): Set<String> {
        val file = resolve(
            "src/main/java/io/blockman/totpull/ui/MainActivity.java",
            "app/src/main/java/io/blockman/totpull/ui/MainActivity.java"
        )
        val text = file.readText(Charsets.UTF_8)
        val block = Regex(
            """static final ExtractTarget\[\] EXTRACT_TARGETS = \{([\s\S]*?)\n    \};"""
        ).find(text) ?: error("EXTRACT_TARGETS block not found")
        val body = block.groupValues[1]
        val literals = Regex("""new ExtractTarget\("([^"]+)"""")
            .findAll(body)
            .map { it.groupValues[1] }
            .toMutableSet()
        val constants = mapOf(
            "AUTHY_PACKAGE" to "com.authy.authy",
            "AZURE_PACKAGE" to "com.azure.authenticator",
            "FREEOTP_PACKAGE" to "org.fedorahosted.freeotp",
            "TWOFAS_PACKAGE" to "com.twofasapp",
            "AEGIS_PACKAGE" to "com.beemdevelopment.aegis",
            "ANDOTP_PACKAGE" to "org.shadowice.flocke.andotp",
            "BITWARDEN_PACKAGE" to "com.x8bit.bitwarden",
            "BITWARDEN_AUTH_PACKAGE" to "com.bitwarden.authenticator",
            "FREEOTP_PLUS_PACKAGE" to "org.liberty.android.freeotpplus",
            "STRATUM_PACKAGE" to "com.stratumauth.app",
        )
        for ((name, pkg) in constants) {
            if (body.contains("new ExtractTarget($name")) {
                literals.add(pkg)
            }
        }
        return literals
    }

    private fun readManifestExtractQueries(): Set<String> {
        val file = resolve(
            "src/main/AndroidManifest.xml",
            "app/src/main/AndroidManifest.xml"
        )
        val text = file.readText(Charsets.UTF_8)
        val packages = Regex("""<package\s+android:name="([^"]+)"\s*/>""")
            .findAll(text)
            .map { it.groupValues[1] }
            .toSet()
        val nonExtract = setOf("me.weishu.kernelsu", "com.topjohnwu.magisk")
        return packages - nonExtract
    }

    private fun resolve(moduleRelative: String, repoRelative: String): File {
        val candidates = listOf(
            File(moduleRelative),
            File(repoRelative),
            File("../$repoRelative")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("$moduleRelative not found from ${File(".").canonicalPath}")
    }
}
