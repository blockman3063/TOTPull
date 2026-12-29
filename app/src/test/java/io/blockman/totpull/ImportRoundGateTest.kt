package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportRoundGateTest {
    private val round = 1_700_000_000_000L
    private val now = round + 2_000L

    @Test
    fun `open remote round is accepted`() {
        val decision = ImportRoundGate.resolveProbe(
            0L, round, true, 0L, now, 0L, 0L
        )
        assertFalse(decision.ignore)
        assertEquals(round, decision.roundId)
        assertFalse(decision.invented)
    }

    @Test
    fun `mismatched round_id extra still uses the open remote round`() {
        // pendingSince and ProbeRound.arm are stamped independently and can differ by a few ms.
        val decision = ImportRoundGate.resolveProbe(
            round, round + 5L, true, 0L, now, 0L, 0L
        )
        assertFalse(decision.ignore)
        assertEquals(round + 5L, decision.roundId)
    }

    @Test
    fun `matching round_id extra is accepted while remote round is open`() {
        val decision = ImportRoundGate.resolveProbe(
            round, round, true, 0L, now, 0L, 0L
        )
        assertFalse(decision.ignore)
        assertEquals(round, decision.roundId)
    }

    @Test
    fun `already answered round is ignored`() {
        val decision = ImportRoundGate.resolveProbe(
            round, round, true, round, now, round, 0L
        )
        assertTrue(decision.ignore)
        assertEquals(round, decision.roundId)
    }

    @Test
    fun `explicitly finished round is ignored`() {
        val decision = ImportRoundGate.resolveProbe(
            round, 0L, true, 0L, now, 0L, round
        )
        assertTrue(decision.ignore)
    }

    @Test
    fun `stale retry after disarm does not invent a new round`() {
        val decision = ImportRoundGate.resolveProbe(
            0L, 0L, true, 0L, now, round, round
        )
        assertTrue(decision.ignore)
        assertEquals(0L, decision.roundId)
        assertFalse(decision.invented)
    }

    @Test
    fun `stale retry with leftover probe timestamp still ignored after finish`() {
        val decision = ImportRoundGate.resolveProbe(
            round, 0L, true, round, now, round, round
        )
        assertTrue(decision.ignore)
    }

    @Test
    fun `broadcast-only handshake may invent a round when remote prefs are missing`() {
        val decision = ImportRoundGate.resolveProbe(
            0L, 0L, false, 0L, now, 0L, 0L
        )
        assertFalse(decision.ignore)
        assertEquals(now, decision.roundId)
        assertTrue(decision.invented)
    }

    @Test
    fun `recent probe timestamp is reused when remote prefs have not published yet`() {
        val decision = ImportRoundGate.resolveProbe(
            0L, 0L, false, round, now, 0L, 0L
        )
        assertFalse(decision.ignore)
        assertEquals(round, decision.roundId)
        assertFalse(decision.invented)
    }

    @Test
    fun `skewed extra round id is finished when the answered timestamp is slightly later`() {
        val extra = round
        val armed = round + 25L
        assertTrue(ImportRoundGate.isFinished(extra, armed, 0L))
        assertTrue(ImportRoundGate.isFinished(extra, 0L, armed))
        val decision = ImportRoundGate.resolveProbe(
            extra, 0L, false, extra, now, armed, armed
        )
        assertTrue(decision.ignore)
    }

    @Test
    fun `round done extra never overwrites a newer answered timestamp`() {
        val extra = round
        val answered = round + 40L
        assertEquals(answered, ImportRoundGate.keepAnsweredRound(answered, extra))
        assertEquals(answered, ImportRoundGate.keepAnsweredRound(answered, 0L))
        assertEquals(
            answered,
            ImportRoundGate.mergeFinishedRound(0L, extra, answered, answered)
        )
    }

    @Test
    fun `succeeded round stays authorized to bring the vault back until round done`() {
        assertTrue(ImportRoundGate.canBringBackSucceededRound(round, 0L))
        assertFalse(ImportRoundGate.canBringBackSucceededRound(round, round))
        assertFalse(ImportRoundGate.canBringBackSucceededRound(round, round + 10L))
        assertFalse(ImportRoundGate.canBringBackSucceededRound(0L, 0L))
    }

    @Test
    fun `open remote round stays accepted while the target is waiting for unlock`() {
        val decision = ImportRoundGate.resolveProbe(
            round, round, true, round, now, 0L, 0L
        )
        assertFalse(decision.ignore)
        assertEquals(round, decision.roundId)
        assertFalse(ImportRoundGate.isFinished(round, 0L, 0L))
    }

    @Test
    fun `later import round is not treated as finished by an earlier timestamp`() {
        val later = round + 5_000L
        assertFalse(ImportRoundGate.isFinished(later, round, round))
        val decision = ImportRoundGate.resolveProbe(
            later, later, true, 0L, later + 1_000L, round, round
        )
        assertFalse(decision.ignore)
        assertEquals(later, decision.roundId)
    }
}
