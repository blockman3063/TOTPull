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

    /** READING / WAITING / ERROR stay hosted across Activity pause so unlock UI can appear. */
    static boolean shouldKeepHostedWindowOnPause(TargetStatusOverlay.State state) {
        return state == TargetStatusOverlay.State.READING
                || state == TargetStatusOverlay.State.WAITING
                || state == TargetStatusOverlay.State.ERROR;
    }

    /** Once WAITING, retry probes and Activity resumes must not flicker back to READING. */
    static boolean shouldIgnoreIncomingReading(
            TargetStatusOverlay.State current, TargetStatusOverlay.State incoming) {
        return current == TargetStatusOverlay.State.WAITING
                && incoming == TargetStatusOverlay.State.READING;
    }

    static boolean shouldRemoveWindowWhenBackgrounded(TargetStatusOverlay.State state) {
        return shouldKeepHostedWindowOnPause(state);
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
}
