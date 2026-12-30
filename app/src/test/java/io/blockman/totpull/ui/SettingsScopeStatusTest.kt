package io.blockman.totpull.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsScopeStatusTest {

    private fun target(
        installed: Boolean,
        inScope: Boolean,
        supportsRoot: Boolean
    ): ExtractTargetInfo {
        return ExtractTargetInfo(
            packageName = "pkg",
            label = "App",
            installed = installed,
            supportsRoot = supportsRoot,
            xposedAvailable = inScope
        )
    }

    @Test
    fun installedScopedAppShowsScopedPill() {
        assertEquals(
            listOf(SettingsScopeBadge.SCOPED),
            SettingsScopeStatus.badges(target(installed = true, inScope = true, supportsRoot = false))
        )
    }

    @Test
    fun installedUnscopedRootAppShowsBothPills() {
        assertEquals(
            listOf(SettingsScopeBadge.NOT_SCOPED, SettingsScopeBadge.SUPPORTS_ROOT),
            SettingsScopeStatus.badges(target(installed = true, inScope = false, supportsRoot = true))
        )
    }

    @Test
    fun missingAppShowsNotInstalledAndOptionalRoot() {
        assertEquals(
            listOf(SettingsScopeBadge.NOT_INSTALLED, SettingsScopeBadge.SUPPORTS_ROOT),
            SettingsScopeStatus.badges(target(installed = false, inScope = false, supportsRoot = true))
        )
    }

    @Test
    fun countsInstalledAndScopedInstalledSeparately() {
        val targets = listOf(
            target(installed = true, inScope = true, supportsRoot = false),
            target(installed = true, inScope = false, supportsRoot = true),
            target(installed = false, inScope = false, supportsRoot = false)
        )
        assertEquals(2, SettingsScopeStatus.installedCount(targets))
        assertEquals(1, SettingsScopeStatus.scopedInstalledCount(targets))
    }
}
