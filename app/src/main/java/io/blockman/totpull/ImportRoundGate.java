package io.blockman.totpull;

/**
 * Pure decisions for matching {@code ACTION_PROBE} broadcasts to an import round.
 *
 * <p>Kept free of Android types so unit tests can cover stale retries after a round is
 * disarmed, already-answered round ids, and the broadcast-only fallback that invents a
 * round timestamp when remote preferences are unavailable.
 *
 * <p>The vault now arms {@link ProbeRound} with the same timestamp as {@code pendingSince}.
 * Older rounds can still differ by a few milliseconds, so a finished or answered id also
 * covers any earlier timestamp from that same handshake. When remote prefs are available
 * they are the source of truth.
 */
final class ImportRoundGate {
    private ImportRoundGate() {
    }

    static final class Decision {
        final boolean ignore;
        final long roundId;
        final boolean invented;

        Decision(boolean ignore, long roundId, boolean invented) {
            this.ignore = ignore;
            this.roundId = roundId;
            this.invented = invented;
        }
    }

    /**
     * Resolves the round id for an incoming probe.
     *
     * @param extraRoundId {@code round_id} extra, or 0 when absent
     * @param remoteOpenSince {@link ProbeRound#openSince} result, or 0
     * @param hasRoundPrefs true when the module can read the vault's remote round prefs
     * @param lastProbeReceivedAt last accepted probe timestamp, or 0
     * @param now wall clock
     * @param answeredRound round already answered in this process
     * @param finishedRound round explicitly finished via {@code ACTION_ROUND_DONE} or overlay dismiss
     */
    static Decision resolveProbe(
            long extraRoundId,
            long remoteOpenSince,
            boolean hasRoundPrefs,
            long lastProbeReceivedAt,
            long now,
            long answeredRound,
            long finishedRound) {
        if (hasRoundPrefs) {
            // Remote prefs are the source of truth. After disarm, late retries must not
            // invent a new round or revive a finished one.
            if (remoteOpenSince == 0L) {
                return new Decision(true, extraRoundId, false);
            }
            if (isFinished(remoteOpenSince, answeredRound, finishedRound)) {
                return new Decision(true, remoteOpenSince, false);
            }
            return new Decision(false, remoteOpenSince, false);
        }

        long roundId = extraRoundId;
        if (roundId == 0L
                && lastProbeReceivedAt > 0L
                && now - lastProbeReceivedAt <= ProbeRound.TTL_MS) {
            roundId = lastProbeReceivedAt;
        }
        if (isFinished(roundId, answeredRound, finishedRound)) {
            return new Decision(true, roundId, false);
        }
        if (roundId == 0L) {
            return new Decision(false, now, true);
        }
        return new Decision(false, roundId, false);
    }

    static boolean isFinished(long roundId, long answeredRound, long finishedRound) {
        if (roundId == 0L) {
            return false;
        }
        if (answeredRound != 0L && roundId <= answeredRound) {
            return true;
        }
        return finishedRound != 0L && roundId <= finishedRound;
    }

    /** Never replace a newer answered round with an older or skewed {@code ROUND_DONE} extra. */
    static long keepAnsweredRound(long answeredRound, long extraRound) {
        if (extraRound == 0L) {
            return answeredRound;
        }
        if (answeredRound == 0L) {
            return extraRound;
        }
        return Math.max(answeredRound, extraRound);
    }

    static long mergeFinishedRound(
            long finishedRound, long roundId, long answeredRound, long activeRound) {
        return Math.max(finishedRound, Math.max(roundId, Math.max(answeredRound, activeRound)));
    }

    /** A just-succeeded round may still bring the vault back after disarm, until ROUND_DONE. */
    static boolean canBringBackSucceededRound(long roundId, long lastDoneRound) {
        return roundId != 0L && lastDoneRound < roundId;
    }
}
