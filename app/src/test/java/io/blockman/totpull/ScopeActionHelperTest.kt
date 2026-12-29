package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScopeActionHelperTest {
    @Test
    fun `missing scope is installed targets minus scoped`() {
        val installed = setOf(
            "com.riotgames.mobile.leagueconnect",
            "com.azure.authenticator",
            "com.twofasapp",
        )
        val scoped = setOf("com.azure.authenticator")
        val missing = ScopeActionHelper.packagesMissingScope(installed, scoped)
        assertEquals(
            listOf(
                "com.riotgames.mobile.leagueconnect",
                "com.twofasapp",
            ),
            missing,
        )
    }

    @Test
    fun `missing scope ignores apps that are not installed`() {
        val missing = ScopeActionHelper.packagesMissingScope(
            setOf("com.authy.authy"),
            emptySet(),
        )
        assertEquals(listOf("com.authy.authy"), missing)
        assertTrue(
            ScopeActionHelper.packagesMissingScope(emptySet(), emptySet()).isEmpty()
        )
    }

    @Test
    fun `restart targets are installed and scoped hook packages`() {
        val installed = setOf(
            "com.riotgames.mobile.leagueconnect",
            "com.azure.authenticator",
            "com.google.android.apps.authenticator2",
        )
        val scoped = setOf(
            "com.riotgames.mobile.leagueconnect",
            "com.google.android.apps.authenticator2",
        )
        val restart = ScopeActionHelper.packagesToRestart(installed, scoped)
        assertEquals(
            listOf(
                "com.riotgames.mobile.leagueconnect",
                "com.google.android.apps.authenticator2",
            ),
            restart,
        )
    }

    @Test
    fun `restart list preserves scope list order`() {
        val installed = ScopeActionHelper.MODULE_TARGET_PACKAGES.toSet()
        val scoped = setOf(
            Capabilities.BITWARDEN_PACKAGE,
            Capabilities.RIOT_PACKAGE,
        )
        val restart = ScopeActionHelper.packagesToRestart(installed, scoped)
        assertEquals(
            listOf(Capabilities.RIOT_PACKAGE, Capabilities.BITWARDEN_PACKAGE),
            restart,
        )
    }
}