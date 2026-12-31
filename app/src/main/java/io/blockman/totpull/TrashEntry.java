package io.blockman.totpull;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * A soft-deleted {@link TotpEntry} paired with its deletion timestamp. Items expire after
 * {@link #RETENTION_MS} (30 days) and are automatically purged on subsequent trash operations.
 */
public final class TrashEntry {
    public static final int RETENTION_DAYS = 30;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;
    public static final long RETENTION_MS = RETENTION_DAYS * DAY_MS;

    public final TotpEntry entry;
    public final long deletedAt;

    public TrashEntry(TotpEntry entry, long deletedAt) {
        if (entry == null) {
            throw new IllegalArgumentException("entry must not be null");
        }
        this.entry = entry;
        this.deletedAt = deletedAt;
    }

    /** Returns true once at least {@link #RETENTION_MS} has elapsed since {@link #deletedAt}. */
    public boolean isExpired(long nowMs) {
        return nowMs - deletedAt >= RETENTION_MS;
    }

    /**
     * Returns whole days remaining before automatic purge, rounded up: clamped to {@code 1..30}
     * while unexpired, and {@code 0} once expired.
     */
    public int remainingDays(long nowMs) {
        if (isExpired(nowMs)) {
            return 0;
        }
        long elapsedMs = nowMs - deletedAt;
        if (elapsedMs <= 0L) {
            return RETENTION_DAYS;
        }
        long remainingMs = RETENTION_MS - elapsedMs;
        int days = (int) ((remainingMs + DAY_MS - 1L) / DAY_MS);
        return Math.max(1, Math.min(RETENTION_DAYS, days));
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("deletedAt", deletedAt);
        o.put("entry", entry.toJson());
        return o;
    }

    /** Parses a JSON object produced by {@link #toJson()}, or returns null if malformed. */
    public static TrashEntry fromJson(JSONObject o) {
        if (o == null) {
            return null;
        }
        JSONObject entryObj = o.optJSONObject("entry");
        if (entryObj == null) {
            return null;
        }
        TotpEntry parsed = TotpEntry.fromJson(entryObj);
        long deletedAt = o.optLong("deletedAt", 0L);
        return new TrashEntry(parsed, deletedAt);
    }
}
