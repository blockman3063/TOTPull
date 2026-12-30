package io.blockman.totpull

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeReceiverTokenTest {
    private val token = "0123456789abcdef0123456789abcdef"

    @Test
    fun validTokenAcceptedWhenRoundArmed() {
        assertTrue(ProbeReceiver.roundTokenAccepted(true, token, token))
    }

    @Test
    fun missingTokenRejected() {
        assertFalse(ProbeReceiver.roundTokenAccepted(true, token, null))
        assertFalse(ProbeReceiver.roundTokenAccepted(true, token, ""))
        assertFalse(ProbeReceiver.roundTokenAccepted(true, null, token))
        assertFalse(ProbeReceiver.roundTokenAccepted(true, "", token))
    }

    @Test
    fun wrongTokenRejected() {
        assertFalse(
            ProbeReceiver.roundTokenAccepted(
                true,
                token,
                "ffffffffffffffffffffffffffffffff"
            )
        )
    }

    @Test
    fun unarmedRoundRejectedEvenWithMatchingToken() {
        assertFalse(ProbeReceiver.roundTokenAccepted(false, token, token))
    }

    @Test
    fun constantTimeEqualsRequiresExactMatch() {
        assertTrue(ProbeReceiver.constantTimeEquals(token, token))
        assertFalse(ProbeReceiver.constantTimeEquals(token, token.uppercase()))
        assertFalse(ProbeReceiver.constantTimeEquals(token, null))
    }

    @Test
    fun sourcesAccessorMatchesKnownScopedPackages() {
        val sources = ProbeReceiver.sources().toSet()
        assertTrue(sources.contains("com.valvesoftware.android.steam.community"))
        assertTrue(sources.contains("com.bitwarden.authenticator"))
        assertFalse(sources.contains("com.example.spoof"))
        assertTrue(ProbeReceiver.isSupported("com.azure.authenticator"))
        assertFalse(ProbeReceiver.isSupported("com.example.spoof"))
    }
}
