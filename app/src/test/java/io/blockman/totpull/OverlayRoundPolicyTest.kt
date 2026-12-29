package io.blockman.totpull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayRoundPolicyTest {
    private val round = 42L

    @Test
    fun `pause after success or restricted finishes the round`() {
        assertTrue(OverlayRoundPolicy.shouldFinishOnPause(TargetStatusOverlay.State.SUCCESS))
        assertTrue(OverlayRoundPolicy.shouldFinishOnPause(TargetStatusOverlay.State.RESTRICTED))
        assertFalse(OverlayRoundPolicy.shouldFinishOnPause(TargetStatusOverlay.State.READING))
        assertFalse(OverlayRoundPolicy.shouldFinishOnPause(TargetStatusOverlay.State.WAITING))
        assertFalse(OverlayRoundPolicy.shouldFinishOnPause(null))
    }

    @Test
    fun `restricted check proceeds only while the target is still resumed and foreground`() {
        assertTrue(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.SUCCESS, round, 0L, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.SUCCESS, round, 0L, false, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.SUCCESS, round, 0L, true, false
            )
        )
    }

    @Test
    fun `restricted check while backgrounded dismisses instead of arming fallback exit`() {
        assertTrue(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.SUCCESS, round, 0L, false, false
            )
        )
        assertTrue(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.SUCCESS, round, 0L, false, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.SUCCESS, round, 0L, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.READING, round, 0L, false, false
            )
        )
    }

    @Test
    fun `fallback exit requires restricted resumed foreground and unused round`() {
        assertTrue(
            OverlayRoundPolicy.canPerformExitFallback(
                TargetStatusOverlay.State.RESTRICTED, round, 0L, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canPerformExitFallback(
                TargetStatusOverlay.State.RESTRICTED, round, round, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canPerformExitFallback(
                TargetStatusOverlay.State.RESTRICTED, round, 0L, false, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canPerformExitFallback(
                TargetStatusOverlay.State.SUCCESS, round, 0L, true, true
            )
        )
    }

    @Test
    fun `dismissed round never re-enters restricted`() {
        assertFalse(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.SUCCESS, round, round, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.SUCCESS, round, round, false, false
            )
        )
    }

    @Test
    fun `finish dismisses both the extra id and the live overlay id`() {
        val extra = 1_700_000_000_000L
        val overlay = extra + 30L
        assertEquals(overlay, OverlayRoundPolicy.dismissedAfterFinish(extra, overlay))
        assertEquals(overlay, OverlayRoundPolicy.dismissedAfterFinish(overlay, extra))
        assertTrue(OverlayRoundPolicy.isRoundDismissed(extra, overlay))
        assertTrue(OverlayRoundPolicy.isRoundDismissed(overlay, overlay))
        assertFalse(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.SUCCESS, extra, overlay, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canPerformExitFallback(
                TargetStatusOverlay.State.RESTRICTED, extra, overlay, true, true
            )
        )
    }

    @Test
    fun `waiting stays hosted on pause and ignores a later reading update`() {
        assertTrue(OverlayRoundPolicy.shouldKeepHostedWindowOnPause(TargetStatusOverlay.State.WAITING))
        assertTrue(OverlayRoundPolicy.shouldKeepHostedWindowOnPause(TargetStatusOverlay.State.READING))
        assertTrue(OverlayRoundPolicy.shouldKeepHostedWindowOnPause(TargetStatusOverlay.State.ERROR))
        assertFalse(OverlayRoundPolicy.shouldKeepHostedWindowOnPause(TargetStatusOverlay.State.SUCCESS))
        assertFalse(OverlayRoundPolicy.shouldFinishOnPause(TargetStatusOverlay.State.WAITING))
        assertTrue(
            OverlayRoundPolicy.shouldIgnoreIncomingReading(
                TargetStatusOverlay.State.WAITING, TargetStatusOverlay.State.READING
            )
        )
        assertFalse(
            OverlayRoundPolicy.shouldIgnoreIncomingReading(
                TargetStatusOverlay.State.READING, TargetStatusOverlay.State.WAITING
            )
        )
        assertTrue(OverlayRoundPolicy.shouldRemoveWindowWhenBackgrounded(TargetStatusOverlay.State.WAITING))
    }

    @Test
    fun `later overlay round is not dismissed by an earlier finished timestamp`() {
        val finished = 1_700_000_000_000L
        val later = finished + 5_000L
        assertFalse(OverlayRoundPolicy.isRoundDismissed(later, finished))
        assertTrue(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.SUCCESS, later, finished, true, true
            )
        )
    }
}
