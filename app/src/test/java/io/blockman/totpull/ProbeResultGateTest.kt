package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeResultGateTest {
    private val round = 1_700_000_000_000L

    @Test
    fun `waiting status never writes a terminal report and never closes the round`() {
        assertTrue(ProbeResultGate.isWaitingStatus(false, true, null))
        assertTrue(ProbeResultGate.isWaitingStatus(false, false, "waiting"))
        assertTrue(ProbeResultGate.isWaitingStatus(false, false, "reading"))
        assertFalse(ProbeResultGate.shouldWriteTerminalReport(false, true, "waiting"))
        assertFalse(ProbeResultGate.shouldWriteTerminalReport(false, false, "waiting"))
        assertFalse(ProbeResultGate.shouldCloseRoundOnWaiting())
        assertEquals(
            ProbeResultGate.Decision.WAITING_SYNC,
            ProbeResultGate.decideFailure(false, true, "waiting")
        )
    }

    @Test
    fun `hard failure still writes a terminal report`() {
        assertTrue(ProbeResultGate.shouldWriteTerminalReport(false, false, null))
        assertEquals(
            ProbeResultGate.Decision.TERMINAL_FAILURE,
            ProbeResultGate.decideFailure(false, false, null)
        )
    }

    @Test
    fun `direct bringBack intent and deferred broadcast with the same round id deduplicate`() {
        val first = ProbeResultGate.decideSuccess(round, round, round, 0L)
        assertEquals(ProbeResultGate.Decision.ACCEPT_SUCCESS, first)
        val consumed = ProbeResultGate.consumedRoundId(round, round)
        val second = ProbeResultGate.decideSuccess(round, 0L, round, consumed)
        assertEquals(ProbeResultGate.Decision.IGNORE_DUPLICATE, second)
    }

    @Test
    fun `success after showProbeReport still succeeds when round id matches active unconsumed round`() {
        val decision = ProbeResultGate.decideSuccess(round, 0L, round, 0L)
        assertEquals(ProbeResultGate.Decision.ACCEPT_SUCCESS, decision)
    }

    @Test
    fun `success without pending or matching round is dropped`() {
        val decision = ProbeResultGate.decideSuccess(round, 0L, 0L, 0L)
        assertEquals(ProbeResultGate.Decision.IGNORE_CLOSED, decision)
    }

    @Test
    fun `timeout measures silence from the later of pending start and last heartbeat`() {
        assertFalse(ProbeResultGate.timedOut(1_000L, 50_000L, 90_000L, 60_000L))
        assertTrue(ProbeResultGate.timedOut(1_000L, 10_000L, 80_001L, 60_000L))
        assertEquals(50_000L, ProbeResultGate.lastActivity(1_000L, 50_000L))
    }

    @Test
    fun `waiting after a consumed round must not reopen the import`() {
        val consumed = ProbeResultGate.consumedRoundId(round, round)
        assertEquals(round, consumed)
        assertEquals(
            ProbeResultGate.Decision.IGNORE_DUPLICATE,
            ProbeResultGate.decideSuccess(round, 0L, round, consumed)
        )
        assertFalse(ProbeResultGate.shouldWriteTerminalReport(false, true, "waiting"))
    }

    @Test
    fun `stale report from an earlier round is ignored`() {
        assertFalse(ProbeResultGate.reportMatchesRound(round - 5L, round, round))
        assertTrue(ProbeResultGate.reportMatchesRound(round, round, round))
        assertTrue(ProbeResultGate.reportMatchesRound(0L, round, round))
    }
}
