package io.blockman.totpull.ui

import org.junit.Assert.assertFalse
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
        Spec("FreeOTP", true),
        Spec("FreeOTP+", true),
        Spec("2FAS", true),
        Spec("Authy", true),
        Spec("andOTP", true)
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
