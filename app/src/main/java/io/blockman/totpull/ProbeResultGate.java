package io.blockman.totpull;

/**
 * Pure decisions for accepting module answers, waiting heartbeats, and duplicate handoff.
 *
 * <p>Kept free of Android types so unit tests can cover the ColorOS race where a waiting
 * status used to close the round before the real success payload arrived.
 */
public final class ProbeResultGate {
    public enum Decision {
        WAITING_SYNC,
        TERMINAL_FAILURE,
        ACCEPT_SUCCESS,
        IGNORE_DUPLICATE,
        IGNORE_CLOSED
    }

    private ProbeResultGate() {
    }

    public static boolean isWaitingStatus(boolean ok, boolean waitingExtra, String phase) {
        if (ok) {
            return false;
        }
        if (waitingExtra) {
            return true;
        }
        return "waiting".equals(phase) || "reading".equals(phase);
    }

    public static boolean shouldWriteTerminalReport(boolean ok, boolean waitingExtra, String phase) {
        return !ok && !isWaitingStatus(ok, waitingExtra, phase);
    }

    public static boolean shouldCloseRoundOnWaiting() {
        return false;
    }

    /**
     * Accepts a successful payload from either the {@code bringBack} Intent or the deferred
     * {@code ACTION_RESULT} broadcast.
     */
    public static Decision decideSuccess(
            long resultRoundId,
            long pendingSince,
            long activeRoundId,
            long consumedRoundId) {
        if (resultRoundId != 0L && resultRoundId == consumedRoundId) {
            return Decision.IGNORE_DUPLICATE;
        }
        if (pendingSince > 0L) {
            return Decision.ACCEPT_SUCCESS;
        }
        if (resultRoundId != 0L
                && resultRoundId == activeRoundId
                && resultRoundId != consumedRoundId) {
            return Decision.ACCEPT_SUCCESS;
        }
        return Decision.IGNORE_CLOSED;
    }

    public static Decision decideFailure(boolean ok, boolean waitingExtra, String phase) {
        if (isWaitingStatus(ok, waitingExtra, phase)) {
            return Decision.WAITING_SYNC;
        }
        return Decision.TERMINAL_FAILURE;
    }

    public static long consumedRoundId(long resultRoundId, long pendingSince) {
        return resultRoundId != 0L ? resultRoundId : pendingSince;
    }

    public static boolean reportMatchesRound(long reportRoundId, long activeRoundId, long pendingSince) {
        if (reportRoundId == 0L) {
            return true;
        }
        if (activeRoundId != 0L && reportRoundId == activeRoundId) {
            return true;
        }
        return pendingSince != 0L && reportRoundId == pendingSince;
    }

    public static long lastActivity(long pendingSince, long lastSyncAt) {
        return Math.max(pendingSince, lastSyncAt);
    }

    public static boolean timedOut(long pendingSince, long lastSyncAt, long now, long timeoutMs) {
        long last = lastActivity(pendingSince, lastSyncAt);
        return last > 0L && now - last > timeoutMs;
    }
}
