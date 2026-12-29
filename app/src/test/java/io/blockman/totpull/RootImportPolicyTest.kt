package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Standalone root-import UI policy and fast-path snapshot packages. */
class RootImportPolicyTest {

    @Test
    fun standaloneRootImportOnlyForPlaintextLiveVaults() {
        assertTrue(Capabilities.supportsStandaloneRootImport("com.azure.authenticator"))
        assertTrue(Capabilities.supportsStandaloneRootImport("com.beemdevelopment.aegis"))
        assertTrue(Capabilities.supportsStandaloneRootImport("org.liberty.android.freeotpplus"))
        assertTrue(Capabilities.supportsStandaloneRootImport("com.stratumauth.app"))
        assertTrue(Capabilities.supportsStandaloneRootImport("com.bitwarden.authenticator"))

        assertFalse(Capabilities.supportsStandaloneRootImport("org.fedorahosted.freeotp"))
        assertFalse(Capabilities.supportsStandaloneRootImport("com.twofasapp"))
        assertFalse(Capabilities.supportsStandaloneRootImport("com.authy.authy"))
        assertFalse(Capabilities.supportsStandaloneRootImport("org.shadowice.flocke.andotp"))
        assertFalse(Capabilities.supportsStandaloneRootImport("com.riotgames.mobile.leagueconnect"))
        assertFalse(Capabilities.supportsStandaloneRootImport("com.x8bit.bitwarden"))
    }

    @Test
    fun fastPathSnapshotUsesSharedFileName() {
        assertEquals(".totp_snapshot", Capabilities.SNAPSHOT_NAME)
    }
}