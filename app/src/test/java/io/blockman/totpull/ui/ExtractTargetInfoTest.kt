package io.blockman.totpull.ui

import io.blockman.totpull.HookStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractTargetInfoTest {

    private data class Spec(
        val packageName: String,
        val label: String,
        val supportsRoot: Boolean,
        val category: ExtractTargetCategory
    )

    private val targets = listOf(
        Spec("com.riotgames.mobile.leagueconnect", "Riot Mobile", false, ExtractTargetCategory.NON_OTP_MANAGER),
        Spec("com.valvesoftware.android.steam.community", "Steam", false, ExtractTargetCategory.NON_OTP_MANAGER),
        Spec("com.google.android.apps.authenticator2", "Google Authenticator", false, ExtractTargetCategory.LIMITED_EXPORT),
        Spec("com.beemdevelopment.aegis", "Aegis", true, ExtractTargetCategory.EXPORTABLE),
        Spec("com.azure.authenticator", "Microsoft Authenticator", true, ExtractTargetCategory.LIMITED_EXPORT),
        Spec("org.fedorahosted.freeotp", "FreeOTP", false, ExtractTargetCategory.LIMITED_EXPORT),
        Spec("org.liberty.android.freeotpplus", "FreeOTP+", true, ExtractTargetCategory.EXPORTABLE),
        Spec("com.twofasapp", "2FAS", false, ExtractTargetCategory.EXPORTABLE),
        Spec("com.authy.authy", "Authy", false, ExtractTargetCategory.LIMITED_EXPORT),
        Spec("org.shadowice.flocke.andotp", "andOTP", false, ExtractTargetCategory.EXPORTABLE),
        Spec("com.stratumauth.app", "Stratum", true, ExtractTargetCategory.EXPORTABLE),
        Spec("com.bitwarden.authenticator", "Bitwarden Authenticator", true, ExtractTargetCategory.EXPORTABLE),
        Spec("com.x8bit.bitwarden", "Bitwarden", false, ExtractTargetCategory.EXPORTABLE)
    )

    private fun spec(label: String): Spec = targets.first { it.label == label }

    private fun info(
        spec: Spec,
        installed: Boolean,
        hasXposed: Boolean,
        hasRoot: Boolean,
        labelOverride: String? = null
    ): ExtractTargetInfo {
        return ExtractTargetInfo(
            packageName = spec.packageName,
            label = labelOverride ?: spec.label,
            installed = installed,
            supportsRoot = spec.supportsRoot,
            xposedAvailable = hasXposed,
            rootAvailable = spec.supportsRoot && hasRoot,
            category = spec.category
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
        val targetSpec = spec(label)
        return info(
            targetSpec,
            installed,
            hasXposed = targetSpec.packageName in scope,
            hasRoot = hasRoot
        ).copy(xposedServiceActive = true)
    }

    @Test
    fun onlyTheScopedAppIsEnabled() {
        val scope = setOf("com.valvesoftware.android.steam.community")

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
        val aegis = scoped(
            "Aegis",
            scope = setOf("com.valvesoftware.android.steam.community"),
            hasRoot = true
        )
        assertFalse("LSPosed badge stays dimmed", aegis.xposedAvailable)
        assertTrue("Root badge is active", aegis.rootAvailable)
        assertTrue(aegis.canExtract)
        assertNull(aegis.block)
    }

    @Test
    fun rootDoesNotUnlockAnUnscopedAppThatRootCannotRead() {
        val riot = scoped(
            "Riot Mobile",
            scope = setOf("com.valvesoftware.android.steam.community"),
            hasRoot = true
        )
        assertFalse(riot.rootAvailable)
        assertEquals(ExtractBlock.NOT_IN_SCOPE, riot.block)
    }

    @Test
    fun blockReasonTellsScopeFromMissingFramework() {
        assertEquals(ExtractBlock.NOT_IN_SCOPE_OR_ROOT, scoped("Aegis", emptySet()).block)

        val riot = spec("Riot Mobile")
        val aegis = spec("Aegis")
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
        val steam = scoped(
            "Steam",
            scope = setOf("com.valvesoftware.android.steam.community"),
            installed = false
        )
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
    fun sortForPickerOrdersExtractableThenInstalledThenMissingWithCategoryInsideEachTier() {
        val extractableAegis = info(spec("Aegis"), installed = true, hasXposed = false, hasRoot = true)
        val extractableSteam = info(spec("Steam"), installed = true, hasXposed = true, hasRoot = false)
        val installedBlockedGoogle = info(
            spec("Google Authenticator"),
            installed = true,
            hasXposed = false,
            hasRoot = true
        )
        val installedBlockedRiot = info(
            spec("Riot Mobile"),
            installed = true,
            hasXposed = false,
            hasRoot = false
        )
        val missing2Fas = info(spec("2FAS"), installed = false, hasXposed = false, hasRoot = false)
        val missingAuthy = info(spec("Authy"), installed = false, hasXposed = true, hasRoot = true)

        val sorted = ExtractTargetInfo.sortForPicker(
            listOf(
                missing2Fas,
                installedBlockedGoogle,
                extractableAegis,
                missingAuthy,
                installedBlockedRiot,
                extractableSteam
            )
        )

        assertEquals(
            listOf(
                "Steam",
                "Aegis",
                "Riot Mobile",
                "Google Authenticator",
                "Authy",
                "2FAS"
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
    fun sortForPickerOrdersAll13SupportedAppsByCategoryThenLabel() {
        val allMissing = targets.map {
            info(it, installed = false, hasXposed = false, hasRoot = false)
        }
        val sorted = ExtractTargetInfo.sortForPicker(allMissing.reversed())

        assertEquals(
            listOf(
                "Riot Mobile",
                "Steam",
                "Authy",
                "FreeOTP",
                "Google Authenticator",
                "Microsoft Authenticator",
                "2FAS",
                "Aegis",
                "andOTP",
                "Bitwarden",
                "Bitwarden Authenticator",
                "FreeOTP+",
                "Stratum"
            ),
            sorted.map { it.label }
        )
        assertEquals(
            listOf(
                ExtractTargetCategory.NON_OTP_MANAGER,
                ExtractTargetCategory.NON_OTP_MANAGER,
                ExtractTargetCategory.LIMITED_EXPORT,
                ExtractTargetCategory.LIMITED_EXPORT,
                ExtractTargetCategory.LIMITED_EXPORT,
                ExtractTargetCategory.LIMITED_EXPORT,
                ExtractTargetCategory.EXPORTABLE,
                ExtractTargetCategory.EXPORTABLE,
                ExtractTargetCategory.EXPORTABLE,
                ExtractTargetCategory.EXPORTABLE,
                ExtractTargetCategory.EXPORTABLE,
                ExtractTargetCategory.EXPORTABLE,
                ExtractTargetCategory.EXPORTABLE
            ),
            sorted.map { it.category }
        )
    }

    @Test
    fun mainActivityExtractTargetsCarryCategoryTags() {
        val expected = mapOf(
            "com.valvesoftware.android.steam.community" to ExtractTargetCategory.NON_OTP_MANAGER,
            "com.riotgames.mobile.leagueconnect" to ExtractTargetCategory.NON_OTP_MANAGER,
            "com.google.android.apps.authenticator2" to ExtractTargetCategory.LIMITED_EXPORT,
            "com.authy.authy" to ExtractTargetCategory.LIMITED_EXPORT,
            "com.azure.authenticator" to ExtractTargetCategory.LIMITED_EXPORT,
            "org.fedorahosted.freeotp" to ExtractTargetCategory.LIMITED_EXPORT,
            "com.twofasapp" to ExtractTargetCategory.EXPORTABLE,
            "com.beemdevelopment.aegis" to ExtractTargetCategory.EXPORTABLE,
            "org.shadowice.flocke.andotp" to ExtractTargetCategory.EXPORTABLE,
            "com.x8bit.bitwarden" to ExtractTargetCategory.EXPORTABLE,
            "com.bitwarden.authenticator" to ExtractTargetCategory.EXPORTABLE,
            "org.liberty.android.freeotpplus" to ExtractTargetCategory.EXPORTABLE,
            "com.stratumauth.app" to ExtractTargetCategory.EXPORTABLE
        )
        assertEquals(expected.keys, MainActivity.EXTRACT_TARGETS.map { it.packageName }.toSet())
        for (target in MainActivity.EXTRACT_TARGETS) {
            assertEquals(target.packageName, expected[target.packageName], target.category)
        }
    }

    @Test
    fun sortForPickerOrdersByCategoryThenCaseInsensitiveLabel() {
        val localized = listOf(
            info(spec("FreeOTP"), installed = false, hasXposed = false, hasRoot = false, labelOverride = "freeotp"),
            info(spec("Microsoft Authenticator"), installed = false, hasXposed = false, hasRoot = false, labelOverride = "microsoft authenticator"),
            info(spec("Authy"), installed = false, hasXposed = false, hasRoot = false, labelOverride = "AUTHY"),
            info(spec("Google Authenticator"), installed = false, hasXposed = false, hasRoot = false, labelOverride = "Google Authenticator"),
            info(spec("Riot Mobile"), installed = false, hasXposed = false, hasRoot = false, labelOverride = "riot mobile"),
            info(spec("Steam"), installed = false, hasXposed = false, hasRoot = false, labelOverride = "STEAM")
        )

        val sorted = ExtractTargetInfo.sortForPicker(localized)

        assertEquals(
            listOf(
                "riot mobile",
                "STEAM",
                "AUTHY",
                "freeotp",
                "Google Authenticator",
                "microsoft authenticator"
            ),
            sorted.map { it.label }
        )
    }

    @Test
    fun sortForPickerSortsExportableAndUnknownPackagesAlphabetically() {
        val unknownAlpha = ExtractTargetInfo(
            packageName = "com.example.alpha",
            label = "Alpha Auth",
            installed = false,
            supportsRoot = false
        )
        val unknownZeta = ExtractTargetInfo(
            packageName = "com.example.zeta",
            label = "Zeta Auth",
            installed = false,
            supportsRoot = false
        )
        val mixed = listOf(
            unknownZeta,
            info(spec("Stratum"), installed = false, hasXposed = false, hasRoot = false),
            info(spec("andOTP"), installed = false, hasXposed = false, hasRoot = false),
            unknownAlpha,
            info(spec("FreeOTP+"), installed = false, hasXposed = false, hasRoot = false),
            info(spec("2FAS"), installed = false, hasXposed = false, hasRoot = false),
            info(spec("Aegis"), installed = false, hasXposed = false, hasRoot = false),
            info(spec("Bitwarden Authenticator"), installed = false, hasXposed = false, hasRoot = false),
            info(spec("Bitwarden"), installed = false, hasXposed = false, hasRoot = false)
        )

        val sorted = ExtractTargetInfo.sortForPicker(mixed)

        assertEquals(
            listOf(
                "2FAS",
                "Aegis",
                "Alpha Auth",
                "andOTP",
                "Bitwarden",
                "Bitwarden Authenticator",
                "FreeOTP+",
                "Stratum",
                "Zeta Auth"
            ),
            sorted.map { it.label }
        )
        assertEquals(ExtractTargetCategory.EXPORTABLE, unknownAlpha.category)
        assertEquals(ExtractTargetCategory.EXPORTABLE, unknownZeta.category)
    }

    @Test
    fun sortForPickerIsStableWhenLabelsMatchInsideACategory() {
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
    fun sortForPickerKeepsCategoryOrderInsideEachAvailabilityTier() {
        fun tagged(
            packageName: String,
            label: String,
            category: ExtractTargetCategory,
            installed: Boolean,
            canExtract: Boolean
        ) = ExtractTargetInfo(
            packageName = packageName,
            label = label,
            installed = installed,
            supportsRoot = false,
            xposedAvailable = canExtract,
            category = category
        )

        val sorted = ExtractTargetInfo.sortForPicker(
            listOf(
                tagged("exportable.missing", "Zed Export", ExtractTargetCategory.EXPORTABLE, installed = false, canExtract = false),
                tagged("limited.installed", "Zed Limited", ExtractTargetCategory.LIMITED_EXPORT, installed = true, canExtract = false),
                tagged("nonotp.extractable", "Zed NonOtp", ExtractTargetCategory.NON_OTP_MANAGER, installed = true, canExtract = true),
                tagged("exportable.extractable", "Aaa Export", ExtractTargetCategory.EXPORTABLE, installed = true, canExtract = true),
                tagged("limited.extractable", "Mmm Limited", ExtractTargetCategory.LIMITED_EXPORT, installed = true, canExtract = true),
                tagged("nonotp.installed", "Aaa NonOtp", ExtractTargetCategory.NON_OTP_MANAGER, installed = true, canExtract = false),
                tagged("exportable.installed", "Aaa Export Installed", ExtractTargetCategory.EXPORTABLE, installed = true, canExtract = false),
                tagged("limited.missing", "Aaa Limited Missing", ExtractTargetCategory.LIMITED_EXPORT, installed = false, canExtract = false),
                tagged("nonotp.missing", "Zzz NonOtp Missing", ExtractTargetCategory.NON_OTP_MANAGER, installed = false, canExtract = false)
            )
        )

        assertEquals(
            listOf(
                "Zed NonOtp",
                "Mmm Limited",
                "Aaa Export",
                "Aaa NonOtp",
                "Zed Limited",
                "Aaa Export Installed",
                "Zzz NonOtp Missing",
                "Aaa Limited Missing",
                "Zed Export"
            ),
            sorted.map { it.label }
        )
    }

    @Test
    fun sortForPickerHandlesEmptyAndSingleItemLists() {
        assertEquals(emptyList<ExtractTargetInfo>(), ExtractTargetInfo.sortForPicker(emptyList()))
        val only = info(
            spec("Steam"),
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
