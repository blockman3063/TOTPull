package io.blockman.totpull;

/**
 * Overlay lifecycle decisions that do not need an Android {@code Activity}.
 *
 * <p>Used by {@link TargetStatusOverlay} and covered by unit tests for pause-after-success,
 * restricted-check-while-backgrounded, and fallback-exit gating.
 */
final class OverlayRoundPolicy {
    private OverlayRoundPolicy() {
    }

    static boolean shouldFinishOnPause(TargetStatusOverlay.State state) {
        return state == TargetStatusOverlay.State.SUCCESS
                || state == TargetStatusOverlay.State.RESTRICTED;
    }

    /** READING / WAITING / CANCELLING / ERROR stay hosted across Activity pause. */
    static boolean shouldKeepHostedWindowOnPause(TargetStatusOverlay.State state) {
        return state == TargetStatusOverlay.State.READING
                || state == TargetStatusOverlay.State.WAITING
                || state == TargetStatusOverlay.State.CANCELLING
                || state == TargetStatusOverlay.State.ERROR;
    }

    /**
     * Once WAITING, retry probes must not flicker back to READING. Once CANCELLING, incoming
     * READING / WAITING / SUCCESS / ERROR updates must not overwrite the cancelling card.
     */
    static boolean shouldIgnoreIncomingReading(
            TargetStatusOverlay.State current, TargetStatusOverlay.State incoming) {
        if (current == TargetStatusOverlay.State.WAITING
                && incoming == TargetStatusOverlay.State.READING) {
            return true;
        }
        return current == TargetStatusOverlay.State.CANCELLING
                && (incoming == TargetStatusOverlay.State.READING
                        || incoming == TargetStatusOverlay.State.WAITING
                        || incoming == TargetStatusOverlay.State.SUCCESS
                        || incoming == TargetStatusOverlay.State.ERROR);
    }

    static boolean shouldRemoveWindowWhenBackgrounded(TargetStatusOverlay.State state) {
        return state == TargetStatusOverlay.State.READING
                || state == TargetStatusOverlay.State.WAITING
                || state == TargetStatusOverlay.State.ERROR;
    }

    /** A finished timestamp also covers a slightly earlier id from the same handshake. */
    static boolean isRoundDismissed(long roundId, long dismissedRoundId) {
        return roundId != 0L && dismissedRoundId != 0L && roundId <= dismissedRoundId;
    }

    /** Finish both the extra id and the overlay's own id so a few-ms skew cannot leave either live. */
    static long dismissedAfterFinish(long finishRoundId, long overlayRoundId) {
        if (overlayRoundId != 0L && finishRoundId != 0L) {
            return Math.max(finishRoundId, overlayRoundId);
        }
        return finishRoundId != 0L ? finishRoundId : overlayRoundId;
    }

    static boolean canEnterRestricted(
            TargetStatusOverlay.State state,
            long roundId,
            long dismissedRoundId,
            boolean activityResumed,
            boolean foreground) {
        if ((state != TargetStatusOverlay.State.SUCCESS
                && state != TargetStatusOverlay.State.CANCELLING
                && state != TargetStatusOverlay.State.RESTRICTED)
                || roundId == 0L
                || isRoundDismissed(roundId, dismissedRoundId)) {
            return false;
        }
        return activityResumed && foreground;
    }

    static boolean shouldDismissInsteadOfRestricted(
            TargetStatusOverlay.State state,
            long roundId,
            long dismissedRoundId,
            boolean activityResumed,
            boolean foreground) {
        if ((state != TargetStatusOverlay.State.SUCCESS
                && state != TargetStatusOverlay.State.CANCELLING
                && state != TargetStatusOverlay.State.RESTRICTED)
                || roundId == 0L
                || isRoundDismissed(roundId, dismissedRoundId)) {
            return false;
        }
        return !activityResumed || !foreground;
    }

    static boolean canPerformExitFallback(
            TargetStatusOverlay.State state,
            long roundId,
            long exitAttemptedRoundId,
            boolean activityResumed,
            boolean foreground) {
        return state == TargetStatusOverlay.State.RESTRICTED
                && roundId != 0L
                && !isRoundDismissed(roundId, exitAttemptedRoundId)
                && activityResumed
                && foreground;
    }

    /** True when cancelling from the overlay should notify TOTPull for {@code roundId}. */
    static boolean shouldCancelRound(long roundId, long dismissedRoundId) {
        return roundId != 0L && !isRoundDismissed(roundId, dismissedRoundId);
    }

    /** Preserve collapsed state only within the same active round; expand on a new round. */
    static boolean shouldKeepCollapsed(long incomingRoundId, long currentRoundId, boolean collapsed) {
        return incomingRoundId != 0L && incomingRoundId == currentRoundId && collapsed;
    }

    /** Preserve dragged coordinates only within the same active round; reset on a new round. */
    static boolean shouldPreservePosition(
            long incomingRoundId, long currentRoundId, boolean hasCustomPosition) {
        return incomingRoundId != 0L && incomingRoundId == currentRoundId && hasCustomPosition;
    }

    /** True once pointer displacement exceeds {@code touchSlop} (avoids swallowing button taps). */
    static boolean shouldStartDrag(float dx, float dy, float touchSlop) {
        float slop = Math.max(0f, touchSlop);
        return dx * dx + dy * dy > slop * slop;
    }

    /** Default horizontal start coordinate before the user drags the overlay. */
    static int defaultX(boolean collapsed, int viewWidth, int screenWidth, int horizontalMargin) {
        int safeMargin = Math.max(0, horizontalMargin);
        if (!collapsed) {
            return safeMargin;
        }
        int safeScreenW = Math.max(0, screenWidth);
        int safeViewW = Math.max(0, viewWidth);
        int centered = (safeScreenW - safeViewW) / 2;
        return Math.max(safeMargin, centered);
    }

    /**
     * Clamps overlay {@code (x, y)} inside visible screen bounds while respecting the top status
     * bar inset, bottom navigation bar inset, and horizontal margin.
     */
    static int[] clampPosition(
            int x,
            int y,
            int viewWidth,
            int viewHeight,
            int screenWidth,
            int screenHeight,
            int topInset,
            int bottomInset,
            int horizontalMargin) {
        int safeMargin = Math.max(0, horizontalMargin);
        int safeScreenW = Math.max(0, screenWidth);
        int safeScreenH = Math.max(0, screenHeight);
        int safeViewW = Math.max(0, viewWidth);
        int safeViewH = Math.max(0, viewHeight);
        int safeTop = Math.max(0, topInset);
        int safeBottom = Math.max(0, bottomInset);

        int minX = safeMargin;
        int maxX = safeScreenW - safeViewW - safeMargin;
        int clampedX;
        if (maxX < minX) {
            clampedX = Math.max(0, Math.min(safeMargin, safeScreenW - safeViewW));
        } else {
            clampedX = Math.max(minX, Math.min(x, maxX));
        }

        int minY = safeTop;
        int maxY = Math.max(minY, safeScreenH - safeViewH - safeBottom);
        int clampedY = Math.max(minY, Math.min(y, maxY));

        return new int[]{clampedX, clampedY};
    }
}
