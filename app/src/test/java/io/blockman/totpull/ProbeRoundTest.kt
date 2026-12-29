package io.blockman.totpull

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeRoundTest {
    private val steam = "com.valvesoftware.android.steam.community"

    private fun hooked(process: String, uid: Int = 10394, current: Boolean = true) =
        ProbeRound.Hooked(process, uid, current)

    @Test
    fun `round is open only for the armed package within its lifetime`() {
        assertTrue(ProbeRound.isOpen(steam, 1_000L, steam, 1_000L))
        assertTrue(ProbeRound.isOpen(steam, 1_000L, steam, 1_000L + ProbeRound.TTL_MS))
        assertFalse(ProbeRound.isOpen(steam, 1_000L, steam, 1_001L + ProbeRound.TTL_MS))
        assertFalse(ProbeRound.isOpen(steam, 1_000L, "com.azure.authenticator", 1_000L))
    }

    @Test
    fun `missing or future round is closed`() {
        assertFalse(ProbeRound.isOpen(null, 0L, steam, 5_000L))
        assertFalse(ProbeRound.isOpen(steam, 0L, steam, 5_000L))
        assertFalse(ProbeRound.isOpen(steam, 9_000L, steam, 5_000L))
    }

    @Test
    fun `heartbeat keeps the round alive without mutating since`() {
        val since = 1_000L
        val heartbeat = since + ProbeRound.TTL_MS - 1_000L
        val now = since + ProbeRound.TTL_MS + 5_000L
        assertFalse(ProbeRound.isOpen(steam, since, steam, now))
        assertTrue(ProbeRound.isOpen(steam, since, heartbeat, steam, now))
        assertFalse(
            ProbeRound.isOpen(steam, since, heartbeat, steam, heartbeat + ProbeRound.TTL_MS + 1L)
        )
    }

    @Test
    fun `current main process does not need a restart`() {
        assertFalse(ProbeRound.needsRestart(listOf(hooked(steam)), steam, 0))
    }

    @Test
    fun `unhooked process needs a restart`() {
        assertTrue(ProbeRound.needsRestart(emptyList(), steam, 0))
        assertTrue(ProbeRound.needsRestart(listOf(hooked("com.azure.authenticator")), steam, 0))
    }

    @Test
    fun `process running an older module needs a restart`() {
        assertTrue(ProbeRound.needsRestart(listOf(hooked(steam, current = false)), steam, 0))
    }

    @Test
    fun `hooked secondary process does not count`() {
        assertTrue(ProbeRound.needsRestart(listOf(hooked("$steam:auth")), steam, 0))
    }

    @Test
    fun `clone in another user does not count`() {
        assertTrue(ProbeRound.needsRestart(listOf(hooked(steam, uid = 99_910_394)), steam, 0))
    }
}
