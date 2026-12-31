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

    @Test
    fun `cancel round notifies only for active non-dismissed round`() {
        assertTrue(OverlayRoundPolicy.shouldCancelRound(round, 0L))
        assertTrue(OverlayRoundPolicy.shouldCancelRound(round + 10L, round))
        assertFalse(OverlayRoundPolicy.shouldCancelRound(0L, 0L))
        assertFalse(OverlayRoundPolicy.shouldCancelRound(round, round))
        assertFalse(OverlayRoundPolicy.shouldCancelRound(round - 1L, round))
    }

    @Test
    fun `cancelling waits for finishRound instead of dismissing on pause or stop`() {
        assertFalse(OverlayRoundPolicy.shouldFinishOnPause(TargetStatusOverlay.State.CANCELLING))
        assertTrue(OverlayRoundPolicy.shouldKeepHostedWindowOnPause(TargetStatusOverlay.State.CANCELLING))
        assertFalse(OverlayRoundPolicy.shouldRemoveWindowWhenBackgrounded(TargetStatusOverlay.State.CANCELLING))
        // Once TOTPull sends round-done, finishRound dismisses the round immediately.
        val dismissed = OverlayRoundPolicy.dismissedAfterFinish(round, round)
        assertTrue(OverlayRoundPolicy.isRoundDismissed(round, dismissed))
    }

    @Test
    fun `cancelling never regresses to reading waiting success or error`() {
        assertTrue(
            OverlayRoundPolicy.shouldIgnoreIncomingReading(
                TargetStatusOverlay.State.CANCELLING, TargetStatusOverlay.State.READING
            )
        )
        assertTrue(
            OverlayRoundPolicy.shouldIgnoreIncomingReading(
                TargetStatusOverlay.State.CANCELLING, TargetStatusOverlay.State.WAITING
            )
        )
        assertTrue(
            OverlayRoundPolicy.shouldIgnoreIncomingReading(
                TargetStatusOverlay.State.CANCELLING, TargetStatusOverlay.State.SUCCESS
            )
        )
        assertTrue(
            OverlayRoundPolicy.shouldIgnoreIncomingReading(
                TargetStatusOverlay.State.CANCELLING, TargetStatusOverlay.State.ERROR
            )
        )
        assertFalse(
            OverlayRoundPolicy.shouldIgnoreIncomingReading(
                TargetStatusOverlay.State.CANCELLING, TargetStatusOverlay.State.RESTRICTED
            )
        )
    }

    @Test
    fun `cancelling escalates to restricted when foreground and allows exit fallback`() {
        assertTrue(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.CANCELLING, round, 0L, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.CANCELLING, round, 0L, false, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.CANCELLING, round, 0L, true, false
            )
        )
        assertFalse(
            OverlayRoundPolicy.canEnterRestricted(
                TargetStatusOverlay.State.CANCELLING, round, round, true, true
            )
        )
        assertTrue(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.CANCELLING, round, 0L, false, false
            )
        )
        assertTrue(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.CANCELLING, round, 0L, false, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.CANCELLING, round, 0L, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.shouldDismissInsteadOfRestricted(
                TargetStatusOverlay.State.CANCELLING, round, round, false, false
            )
        )
        // After escalating to RESTRICTED, exit fallback is allowed once while foreground.
        assertTrue(
            OverlayRoundPolicy.canPerformExitFallback(
                TargetStatusOverlay.State.RESTRICTED, round, 0L, true, true
            )
        )
        assertFalse(
            OverlayRoundPolicy.canPerformExitFallback(
                TargetStatusOverlay.State.CANCELLING, round, 0L, true, true
            )
        )
    }

    @Test
    fun `collapsed state and custom position persist within same round and reset on new round`() {
        assertTrue(OverlayRoundPolicy.shouldKeepCollapsed(round, round, true))
        assertFalse(OverlayRoundPolicy.shouldKeepCollapsed(round, round, false))
        assertFalse(OverlayRoundPolicy.shouldKeepCollapsed(round + 1L, round, true))
        assertFalse(OverlayRoundPolicy.shouldKeepCollapsed(0L, round, true))

        assertTrue(OverlayRoundPolicy.shouldPreservePosition(round, round, true))
        assertFalse(OverlayRoundPolicy.shouldPreservePosition(round, round, false))
        assertFalse(OverlayRoundPolicy.shouldPreservePosition(round + 1L, round, true))
        assertFalse(OverlayRoundPolicy.shouldPreservePosition(0L, round, true))
    }

    @Test
    fun `drag detection respects touch slop so normal taps are not swallowed`() {
        val slop = 24f
        assertFalse(OverlayRoundPolicy.shouldStartDrag(0f, 0f, slop))
        assertFalse(OverlayRoundPolicy.shouldStartDrag(10f, 10f, slop))
        assertFalse(OverlayRoundPolicy.shouldStartDrag(24f, 0f, slop))
        assertTrue(OverlayRoundPolicy.shouldStartDrag(25f, 0f, slop))
        assertTrue(OverlayRoundPolicy.shouldStartDrag(0f, -25f, slop))
        assertTrue(OverlayRoundPolicy.shouldStartDrag(18f, 18f, slop))
        assertTrue(OverlayRoundPolicy.shouldStartDrag(1f, 0f, -5f))
    }

    @Test
    fun `clampPosition keeps overlay within visible bounds respecting system insets`() {
        val screenW = 1080
        val screenH = 2400
        val topInset = 110
        val bottomInset = 126
        val marginH = 42
        val viewW = 420
        val viewH = 160

        // Inside bounds stays unchanged
        val inside = OverlayRoundPolicy.clampPosition(
            300, 800, viewW, viewH, screenW, screenH, topInset, bottomInset, marginH
        )
        assertEquals(300, inside[0])
        assertEquals(800, inside[1])

        // Far top-left clamps to horizontal margin and status bar inset
        val topLeft = OverlayRoundPolicy.clampPosition(
            -500, -200, viewW, viewH, screenW, screenH, topInset, bottomInset, marginH
        )
        assertEquals(marginH, topLeft[0])
        assertEquals(topInset, topLeft[1])

        // Far bottom-right clamps away from right margin and navigation bar inset
        val bottomRight = OverlayRoundPolicy.clampPosition(
            5000, 5000, viewW, viewH, screenW, screenH, topInset, bottomInset, marginH
        )
        assertEquals(screenW - viewW - marginH, bottomRight[0])
        assertEquals(screenH - viewH - bottomInset, bottomRight[1])
    }

    @Test
    fun `clampPosition handles full-width expanded card and oversized views gracefully`() {
        val screenW = 1080
        val screenH = 2400
        val topInset = 96
        val bottomInset = 48
        val marginH = 42
        val expandedW = screenW - marginH * 2
        val expandedH = 380

        val dragged = OverlayRoundPolicy.clampPosition(
            -100, 1200, expandedW, expandedH, screenW, screenH, topInset, bottomInset, marginH
        )
        assertEquals(marginH, dragged[0])
        assertEquals(1200, dragged[1])

        val oversized = OverlayRoundPolicy.clampPosition(
            50, 9999, 1200, 3000, screenW, screenH, topInset, bottomInset, marginH
        )
        assertEquals(0, oversized[0])
        assertEquals(topInset, oversized[1])
    }

    @Test
    fun `defaultX aligns expanded card to margin and centers collapsed pill`() {
        assertEquals(42, OverlayRoundPolicy.defaultX(false, 996, 1080, 42))
        assertEquals(330, OverlayRoundPolicy.defaultX(true, 420, 1080, 42))
        assertEquals(42, OverlayRoundPolicy.defaultX(true, 1050, 1080, 42))
    }
}
