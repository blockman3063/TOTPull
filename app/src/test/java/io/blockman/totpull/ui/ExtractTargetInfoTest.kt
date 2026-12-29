package io.blockman.totpull.ui

import io.blockman.totpull.HookStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractTargetInfoTest {

    private data class Spec(
        val label: String,
        val supportsRoot: Boolean
    )

    private val targets = listOf(
        Spec("Riot Mobile", false),
        Spec("Steam", false),
        Spec("Google Authenticator", false),
        Spec("Aegis", true),
        Spec("Microsoft Authenticator", true),
        Spec("FreeOTP", false),
        Spec("FreeOTP+", true),
        Spec("2FAS", false),
        Spec("Authy", false),
        Spec("andOTP", false),
        Spec("Stratum", true),
        Spec("Bitwarden Authenticator", true),
        Spec("Bitwarden", false)
    )

    private fun info(
        spec: Spec,
        installed: Boolean,
        hasXposed: Boolean,
        hasRoot: Boolean
    ): ExtractTargetInfo {
        return ExtractTargetInfo(
            packageName = spec.label,
            label = spec.label,
            installed = installed,
            supportsRoot = spec.supportsRoot,
            xposedAvailable = hasXposed,
            rootAvailable = spec.supportsRoot && hasRoot
        )
    }

    @Test
    fun normalModeDisablesEveryTarget() {
        for (spec in targets) {
            val target = info(spec, installed = true, hasXposed = false, hasRoot = false)
            assertFalse("${spec.label} xposed", target.xposedAvailable)
            assertFalse("${spec.label} root", target.rootAvailable)
            assertFalse("${spec.label} canExtract", target.canExtract)
        }
    }

    @Test
    fun rootOnlyModeEnablesRootCapableAppsOnly() {
        for (spec in targets) {
            val target = info(spec, installed = true, hasXposed = false, hasRoot = true)
            assertFalse("${spec.label} xposed", target.xposedAvailable)
            if (spec.supportsRoot) {
                assertTrue("${spec.label} root", target.rootAvailable)
                assertTrue("${spec.label} canExtract", target.canExtract)
            } else {
                assertFalse("${spec.label} root", target.rootAvailable)
                assertFalse("${spec.label} canExtract", target.canExtract)
            }
        }
    }

    @Test
    fun xposedOnlyModeEnablesEveryInstalledTarget() {
        for (spec in targets) {
            val target = info(spec, installed = true, hasXposed = true, hasRoot = false)
            assertTrue("${spec.label} xposed", target.xposedAvailable)
            assertFalse("${spec.label} root", target.rootAvailable)
            assertTrue("${spec.label} canExtract", target.canExtract)
        }
    }

    /** The framework is attached and exactly [scope] is ticked, as `XposedService` reports it. */
    private fun scoped(
        label: String,
        scope: Set<String>,
        hasRoot: Boolean = false,
        installed: Boolean = true
    ): ExtractTargetInfo {
        val spec = targets.first { it.label == label }
        return info(spec, installed, hasXposed = label in scope, hasRoot = hasRoot)
            .copy(xposedServiceActive = true)
    }

    @Test
    fun onlyTheScopedAppIsEnabled() {
        val scope = setOf("Steam")

        val steam = scoped("Steam", scope)
        assertTrue(steam.xposedAvailable)
        assertTrue(steam.canExtract)
        assertNull(steam.block)

        val riot = scoped("Riot Mobile", scope)
        assertFalse(riot.xposedAvailable)
        assertFalse(riot.canExtract)
        assertEquals(ExtractBlock.NOT_IN_SCOPE, riot.block)
    }

    @Test
    fun unscopedAppWithRootIsEnabledThroughRootOnly() {
        val aegis = scoped("Aegis", scope = setOf("Steam"), hasRoot = true)
        assertFalse("LSPosed badge stays dimmed", aegis.xposedAvailable)
        assertTrue("Root badge is active", aegis.rootAvailable)
        assertTrue(aegis.canExtract)
        assertNull(aegis.block)
    }

    @Test
    fun rootDoesNotUnlockAnUnscopedAppThatRootCannotRead() {
        val riot = scoped("Riot Mobile", scope = setOf("Steam"), hasRoot = true)
        assertFalse(riot.rootAvailable)
        assertEquals(ExtractBlock.NOT_IN_SCOPE, riot.block)
    }

    @Test
    fun blockReasonTellsScopeFromMissingFramework() {
        assertEquals(ExtractBlock.NOT_IN_SCOPE_OR_ROOT, scoped("Aegis", emptySet()).block)

        val riot = targets.first { it.label == "Riot Mobile" }
        val aegis = targets.first { it.label == "Aegis" }
        assertEquals(
            ExtractBlock.NO_XPOSED,
            info(riot, installed = true, hasXposed = false, hasRoot = false).block
        )
        assertEquals(
            ExtractBlock.NO_XPOSED_OR_ROOT,
            info(aegis, installed = true, hasXposed = false, hasRoot = false).block
        )
    }

    @Test
    fun missingAppIsReportedAsSuchEvenWhenScoped() {
        val steam = scoped("Steam", scope = setOf("Steam"), installed = false)
        assertFalse(steam.canExtract)
        assertEquals(ExtractBlock.NOT_INSTALLED, steam.block)
    }

    @Test
    fun nothingIsInScopeWithoutABoundService() {
        assertFalse(HookStatus.isServiceBound())
        assertTrue(HookStatus.getScopedPackages().isEmpty())
        assertFalse(HookStatus.isPackageInScope("com.valvesoftware.android.steam.community"))
        assertFalse(HookStatus.isPackageInScope(null))
    }

    @Test
    fun sortForPickerOrdersExtractableThenInstalledThenMissing() {
        val extractableSteam = info(
            targets.first { it.label == "Steam" },
            installed = true,
            hasXposed = true,
            hasRoot = false
        )
        val extractableAegis = info(
            targets.first { it.label == "Aegis" },
            installed = true,
            hasXposed = false,
            hasRoot = true
        )
        val installedBlockedRiot = info(
            targets.first { it.label == "Riot Mobile" },
            installed = true,
            hasXposed = false,
            hasRoot = false
        )
        val installedBlockedGoogle = info(
            targets.first { it.label == "Google Authenticator" },
            installed = true,
            hasXposed = false,
            hasRoot = true
        )
        val missingAuthy = info(
            targets.first { it.label == "Authy" },
            installed = false,
            hasXposed = true,
            hasRoot = true
        )
        val missing2Fas = info(
            targets.first { it.label == "2FAS" },
            installed = false,
            hasXposed = false,
            hasRoot = false
        )

        val sorted = ExtractTargetInfo.sortForPicker(
            listOf(
                missingAuthy,
                installedBlockedRiot,
                extractableSteam,
                missing2Fas,
                installedBlockedGoogle,
                extractableAegis
            )
        )

        assertEquals(
            listOf(
                "Aegis",
                "Steam",
                "Google Authenticator",
                "Riot Mobile",
                "2FAS",
                "Authy"
            ),
            sorted.map { it.label }
        )
        assertTrue(sorted[0].canExtract)
        assertTrue(sorted[1].canExtract)
        assertTrue(sorted[2].installed && !sorted[2].canExtract)
        assertTrue(sorted[3].installed && !sorted[3].canExtract)
        assertFalse(sorted[4].installed)
        assertFalse(sorted[5].installed)
    }

    @Test
    fun sortForPickerKeepsAlphabeticalOrderInsideEachTier() {
        val mixed = listOf(
            info(targets.first { it.label == "andOTP" }, installed = false, hasXposed = false, hasRoot = false),
            info(targets.first { it.label == "Steam" }, installed = true, hasXposed = false, hasRoot = false),
            info(targets.first { it.label == "Aegis" }, installed = true, hasXposed = true, hasRoot = false),
            info(targets.first { it.label == "2FAS" }, installed = true, hasXposed = true, hasRoot = false),
            info(targets.first { it.label == "FreeOTP" }, installed = false, hasXposed = true, hasRoot = true),
            info(targets.first { it.label == "Authy" }, installed = true, hasXposed = false, hasRoot = false)
        )
        val sorted = ExtractTargetInfo.sortForPicker(mixed)
        assertEquals(
            listOf("2FAS", "Aegis", "Authy", "Steam", "andOTP", "FreeOTP"),
            sorted.map { it.label }
        )
    }

    @Test
    fun sortForPickerIsStableWhenLabelsMatchInsideATier() {
        val first = ExtractTargetInfo(
            packageName = "com.example.one",
            label = "Same App",
            installed = true,
            supportsRoot = false,
            xposedAvailable = true
        )
        val second = ExtractTargetInfo(
            packageName = "com.example.two",
            label = "Same App",
            installed = true,
            supportsRoot = false,
            xposedAvailable = true
        )
        val sorted = ExtractTargetInfo.sortForPicker(listOf(first, second))
        assertEquals(listOf("com.example.one", "com.example.two"), sorted.map { it.packageName })
    }

    @Test
    fun sortForPickerHandlesEmptyAndSingleItemLists() {
        assertEquals(emptyList<ExtractTargetInfo>(), ExtractTargetInfo.sortForPicker(emptyList()))
        val only = info(
            targets.first { it.label == "Steam" },
            installed = false,
            hasXposed = false,
            hasRoot = false
        )
        assertEquals(listOf(only), ExtractTargetInfo.sortForPicker(listOf(only)))
    }

    @Test
    fun uninstalledAppCannotExtractRegardlessOfPermissions() {
        val modes = listOf(
            false to false,
            false to true,
            true to false,
            true to true
        )
        for (spec in targets) {
            for ((hasXposed, hasRoot) in modes) {
                val target = info(spec, installed = false, hasXposed = hasXposed, hasRoot = hasRoot)
                assertFalse(
                    "${spec.label} installed=false xposed=$hasXposed root=$hasRoot",
                    target.canExtract
                )
            }
        }
    }
}
