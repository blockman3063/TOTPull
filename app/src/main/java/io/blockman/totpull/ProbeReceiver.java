package io.blockman.totpull;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Base64;
import android.util.Log;

import androidx.core.content.ContextCompat;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import io.blockman.totpull.ui.MainActivity;

/**
 * Receives the module's answer while this app is in the background.
 *
 * <p>Registered in the manifest rather than at runtime on purpose. The import flow now launches
 * the source app first, which puts us in the background where Android freezes the process within
 * about a second. A runtime receiver registered on a frozen process is not considered live, so the
 * system drops the broadcast ({@code Enqueued broadcast ... : 0}). A manifest receiver keeps the
 * answer queued instead. Some OEM freezers only deliver it once the user is back in this app, so
 * it can arrive just after the activity resumed; {@link #setForegroundListener} covers that.
 */
public class ProbeReceiver extends BroadcastReceiver {

    private static final String TAG = "ProbeReceiver";

    public static final String ACTION_RESULT = "io.blockman.totpull.action.RESULT";
    /** Waiting/reading heartbeat from the scoped app; same token rules as {@link #ACTION_RESULT}. */
    public static final String ACTION_SYNC = "io.blockman.totpull.action.SYNC";
    /** Sent by the module the moment it can answer, because we cannot reliably ask it ourselves. */
    public static final String ACTION_READY = "io.blockman.totpull.action.READY";
    /** Sent to the module to ask for the seed. */
    public static final String ACTION_PROBE = "io.blockman.totpull.action.PROBE";
    /**
     * Sent by {@link MainActivity} once TOTPull is back in the foreground and has consumed or
     * cancelled the round. Must not be sent from this receiver while TOTPull is still
     * backgrounded: the target app may still need its one-shot fallback exit.
     */
    public static final String ACTION_ROUND_DONE = "io.blockman.totpull.action.ROUND_DONE";
    public static final String EXTRA_ROUND_ID = "round_id";
    public static final String EXTRA_ROUND_TOKEN = "round_token";
    public static final String EXTRA_LOCALE = "app_locale";

    /** Binder-safe UTF-8 cap for attaching a success payload to the return Intent. */
    public static final int MAX_DIRECT_PAYLOAD_BYTES = 192 * 1024;

    /** How long an opened round may still react to the module waking up. */
    private static final long ROUND_TTL_MS = ProbeRound.TTL_MS;

    private static final String PREFS = "probe_state";
    /** JSON blob describing the last completed round; read by the UI on resume. */
    static final String KEY_REPORT = "report";
    /**
     * JSON array of entries pulled in the last round, waiting for the user to confirm them in
     * the import manager. Nothing touches the vault until the user ticks entries and confirms.
     */
    static final String KEY_INCOMING = "incoming_entries";
    static final String KEY_INCOMING_AT = "incoming_at";
    static final String KEY_INCOMING_KEY = "incoming_fallback_key";
    /** Wall-clock millis when the user started a round, 0 when idle. */
    static final String KEY_PENDING_SINCE = "pending_since";
    static final String KEY_ACTIVE_ROUND_ID = "active_round_id";
    static final String KEY_PENDING_PACKAGE = "pending_package";
    static final String KEY_ROUND_TOKEN = "round_token";
    static final String KEY_CONSUMED_ROUND_ID = "consumed_round_id";
    static final String KEY_SYNC_PHASE = "sync_phase";
    static final String KEY_SYNC_DETAIL = "sync_detail";
    static final String KEY_SYNC_AT = "sync_at";
    static final String KEY_SYNC_PACKAGE = "sync_package";
    static final String KEY_SYNC_LABEL = "sync_label";

    private static final String CHANNEL = "probe";

    /** Run when an answer lands while the UI is already in front. Main thread only. */
    private static Runnable sForegroundListener;

    public static void setForegroundListener(Runnable listener) {
        sForegroundListener = listener;
    }

    /**
     * The receiver is exported, so any app could post to this action. Only accept answers that
     * claim to come from a supported source; keep in sync with {@code MainActivity.EXTRACT_TARGETS}.
     */
    private static final String[] SOURCES = {
            "com.riotgames.mobile.leagueconnect",
            "com.valvesoftware.android.steam.community",
            "com.google.android.apps.authenticator2",
            "com.beemdevelopment.aegis",
            "com.azure.authenticator",
            "org.fedorahosted.freeotp",
            "org.liberty.android.freeotpplus",
            "com.twofasapp",
            "com.authy.authy",
            "org.shadowice.flocke.andotp",
            "com.stratumauth.app",
            "com.bitwarden.authenticator",
            "com.x8bit.bitwarden",
    };

    /** Live waiting/reading status mirrored from the scoped app. */
    public static final class SyncStatus {
        public final String phase;
        public final String detail;
        public final String packageName;
        public final String label;
        public final long at;

        SyncStatus(String phase, String detail, String packageName, String label, long at) {
            this.phase = phase;
            this.detail = detail;
            this.packageName = packageName;
            this.label = label;
            this.at = at;
        }

        public boolean isLive() {
            return at > 0L && ("waiting".equals(phase) || "reading".equals(phase));
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        if (ACTION_READY.equals(intent.getAction())) {
            onModuleReady(context, intent);
            return;
        }
        if (HotReloadManager.ACTION_HOT_RELOAD_ACK.equals(intent.getAction())) {
            onHotReloadAck(context, intent);
            return;
        }
        if (ACTION_SYNC.equals(intent.getAction())) {
            if (!acceptArmedAnswer(context, intent)) {
                return;
            }
            handleFailure(context, asWaitingSync(intent));
            return;
        }
        if (!ACTION_RESULT.equals(intent.getAction())) {
            return;
        }
        Log.i(TAG, "answer received, ok=" + intent.getBooleanExtra("ok", false)
                + " from=" + intent.getStringExtra("source_package"));
        if (!acceptArmedAnswer(context, intent)) {
            return;
        }

        if (!intent.getBooleanExtra("ok", false)) {
            if (isOverlayCancelled(intent)) {
                handleOverlayCancel(context, intent);
                return;
            }
            handleFailure(context, intent);
            return;
        }
        acceptSuccess(context, intent);
    }

    /**
     * Accepts a success or overlay-cancel payload carried on the {@code bringBack} Intent, so
     * ColorOS cannot defer the real answer behind a stale waiting report.
     */
    public static boolean acceptDirectResult(Context context, Intent intent) {
        if (context == null || intent == null) {
            return false;
        }
        if (isOverlayCancelled(intent)) {
            if (!acceptArmedAnswer(context, intent)) {
                return false;
            }
            handleOverlayCancel(context.getApplicationContext(), intent);
            intent.removeExtra("cancelled");
            intent.removeExtra("phase");
            intent.removeExtra("error");
            return true;
        }
        if (!intent.getBooleanExtra("ok", false)) {
            return false;
        }
        if (!acceptArmedAnswer(context, intent)) {
            return false;
        }
        if (intent.getStringExtra("entries") == null && intent.getStringExtra("otpauth") == null) {
            return false;
        }
        return acceptSuccess(context.getApplicationContext(), intent);
    }

    /** Overlay Cancel from {@code HookCore.cancelRoundFromOverlay}: {@code cancelled} / {@code phase=cancelled}. */
    static boolean isOverlayCancelled(Intent intent) {
        if (intent == null) {
            return false;
        }
        if (intent.getBooleanExtra("cancelled", false)) {
            return true;
        }
        return "cancelled".equals(intent.getStringExtra("phase"));
    }

    /**
     * User cancelled the round in the target-app overlay. Drop the waiting heartbeat so
     * {@link #takeReport} is not ignored as a live round, then wake the UI if it is in front.
     */
    private static void handleOverlayCancel(Context context, Intent intent) {
        if (hasIncoming(context)) {
            Log.i(TAG, "overlay cancel ignored, entries already buffered");
            return;
        }
        if (pendingSince(context) <= 0L) {
            Log.i(TAG, "overlay cancel ignored, round already closed");
            return;
        }
        String error = intent.getStringExtra("error");
        if (error == null || error.isEmpty()) {
            error = LocaleHelper.wrap(context).getString(R.string.probe_cancelled);
        }
        writeReport(context, false, null, null, error, false,
                intent.getLongExtra(EXTRA_ROUND_ID, 0L));
        clearPending(context);
        Log.i(TAG, "overlay cancel closed pending round");
        notifyForeground();
    }

    private static void handleFailure(Context context, Intent intent) {
        boolean waiting = intent.getBooleanExtra("waiting", false);
        String phase = intent.getStringExtra("phase");
        ProbeResultGate.Decision decision = ProbeResultGate.decideFailure(false, waiting, phase);
        if (decision == ProbeResultGate.Decision.WAITING_SYNC) {
            long roundId = intent.getLongExtra(EXTRA_ROUND_ID, 0L);
            long pending = pendingSince(context);
            long consumed = consumedRoundId(context);
            if (pending <= 0L || (roundId != 0L && roundId == consumed)) {
                Log.i(TAG, "waiting status ignored, round already closed");
                return;
            }
            writeSyncStatus(context, intent, phase);
            if (roundId == 0L) {
                roundId = activeRoundId(context);
            }
            String claimed = intent.getStringExtra("source_package");
            ProbeRound.heartbeat(HookStatus.SERVICE, claimed, roundId, System.currentTimeMillis());
            notifyForeground();
            return;
        }

        if (hasIncoming(context)) {
            Log.i(TAG, "hard failure ignored, entries already buffered");
            return;
        }
        String error = intent.getStringExtra("error");
        if (error != null && !error.isEmpty()) {
            writeReport(context, false, null, null, error, false,
                    intent.getLongExtra(EXTRA_ROUND_ID, 0L));
        }
    }

    private static boolean acceptSuccess(Context context, Intent intent) {
        long resultRoundId = intent.getLongExtra(EXTRA_ROUND_ID, 0L);
        ProbeResultGate.Decision decision = ProbeResultGate.decideSuccess(
                resultRoundId, pendingSince(context), activeRoundId(context),
                consumedRoundId(context));
        if (decision == ProbeResultGate.Decision.IGNORE_DUPLICATE) {
            Log.i(TAG, "duplicate success ignored, round already consumed");
            return true;
        }
        if (decision != ProbeResultGate.Decision.ACCEPT_SUCCESS) {
            Log.i(TAG, "successful answer ignored, round already closed");
            return false;
        }

        String bundled = intent.getStringExtra("entries");
        if (bundled != null) {
            return handleEntries(context, intent, bundled, resultRoundId);
        }

        String uri = intent.getStringExtra("otpauth");
        TotpEntry entry = uri == null ? null : TotpEntry.fromOtpauth(uri);
        if (entry == null) {
            writeReport(context, false, null, null,
                    LocaleHelper.wrap(context).getString(R.string.probe_parse_failed), false, resultRoundId);
            return false;
        }

        String sourcePackage = intent.getStringExtra("source_package");
        String sourceLabel = intent.getStringExtra("source_label");
        if (sourcePackage != null) {
            entry.sourcePackage = sourcePackage;
        }
        if (sourceLabel != null) {
            entry.sourceLabel = sourceLabel;
        }
        String note = intent.getStringExtra("note");
        if (note != null) {
            entry.note = note;
        }

        List<TotpEntry> one = new ArrayList<>();
        one.add(entry);
        bufferIncoming(context, one);
        Capabilities.setModuleReady(context, Boolean.TRUE);
        finishAcceptedRound(context, resultRoundId);
        notifyAndReturn(context);
        return true;
    }

    /**
     * Stores a whole batch of accounts from one answer.
     *
     * <p>Google Authenticator can return dozens of entries; going through the single-entry path
     * once per account would write the vault dozens of times and show as many reports.
     */
    private static boolean handleEntries(
            Context context, Intent intent, String bundled, long resultRoundId) {
        List<TotpEntry> incoming = new ArrayList<>();
        try {
            org.json.JSONArray array = new org.json.JSONArray(bundled);
            String sourcePackage = intent.getStringExtra("source_package");
            String sourceLabel = intent.getStringExtra("source_label");
            for (int i = 0; i < array.length(); i++) {
                TotpEntry entry = TotpEntry.fromOtpauth(array.optString(i));
                if (entry == null) {
                    continue;
                }
                if (sourcePackage != null) {
                    entry.sourcePackage = sourcePackage;
                }
                if (sourceLabel != null) {
                    entry.sourceLabel = sourceLabel;
                }
                incoming.add(entry);
            }
        } catch (Throwable t) {
            Log.w(TAG, "bad entries payload", t);
            writeReport(context, false, null, null,
                    LocaleHelper.wrap(context).getString(R.string.probe_parse_failed), false, resultRoundId);
            return false;
        }
        if (incoming.isEmpty()) {
            writeReport(context, false, null, null,
                    LocaleHelper.wrap(context).getString(R.string.probe_parse_failed), false, resultRoundId);
            return false;
        }

        try {
            bufferIncoming(context, incoming);
            Capabilities.setModuleReady(context, Boolean.TRUE);
            finishAcceptedRound(context, resultRoundId);
            notifyAndReturn(context);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "buffer failed", t);
            writeReport(context, false, null, null, String.valueOf(t), false, resultRoundId);
            return false;
        }
    }

    /**
     * The module has just come up inside the source app.
     *
     * <p>This is the reliable half of the handshake. Our side scheduled retries, but OEM power
     * management freezes this process a couple of seconds after it loses the foreground and those
     * retries never run — so the module speaks first instead. Its broadcast wakes us here, where
     * we are running again and can look at our own state.
     *
     * <p>Answers only while an import is actually open. Otherwise merely opening the source app
     * would pull the user into the vault.
     */
    private void onModuleReady(Context context, Intent intent) {
        String claimed = intent.getStringExtra("source_package");
        if (!acceptReadyOrAck(context, claimed)) {
            return;
        }
        long since = pendingSince(context);
        try {
            Intent probe = new Intent(ACTION_PROBE);
            probe.setPackage(claimed);
            probe.putExtra(EXTRA_ROUND_ID, since);
            String token = pendingRoundToken(context);
            if (token != null && !token.isEmpty()) {
                probe.putExtra(EXTRA_ROUND_TOKEN, token);
            }
            probe.putExtra(EXTRA_LOCALE, LocaleHelper.current(context));
            context.sendBroadcast(probe);
            Log.i(TAG, "module is up in " + claimed + ", asked for the seed");
        } catch (Throwable t) {
            Log.w(TAG, "probe failed", t);
        }
    }

    private void onHotReloadAck(Context context, Intent intent) {
        String claimed = intent.getStringExtra("source_package");
        if (!isSupported(claimed)) {
            return;
        }
        String pendingPackage = pendingPackage(context);
        if (pendingPackage != null && !pendingPackage.isEmpty()
                && !pendingPackage.equals(claimed)
                && (pendingSince(context) > 0L || activeRoundId(context) > 0L)) {
            return;
        }
    }

    /**
     * {@code ACTION_RESULT} / {@code ACTION_SYNC} / direct bring-back: source must be a known
     * scoped package, a round must be armed, and {@code round_token} must match.
     */
    static boolean acceptArmedAnswer(Context context, Intent intent) {
        if (context == null || intent == null) {
            return false;
        }
        String claimed = intent.getStringExtra("source_package");
        if (!isSupported(claimed)) {
            Log.w(TAG, "ignored answer claiming source " + claimed);
            return false;
        }
        String pendingPackage = pendingPackage(context);
        if (pendingPackage != null && !pendingPackage.isEmpty()
                && !pendingPackage.equals(claimed)) {
            Log.w(TAG, "ignored answer from unexpected package " + claimed);
            return false;
        }
        long pending = pendingSince(context);
        long active = activeRoundId(context);
        long consumed = consumedRoundId(context);
        boolean armed = pending > 0L || active > 0L;
        // Duplicate success can arrive after finishAcceptedRound cleared pending; keep the
        // token until the next markPending so the deferred broadcast still authenticates.
        boolean duplicateWindow = !armed && consumed > 0L;
        if (!armed && !duplicateWindow) {
            Log.i(TAG, "ignored answer, no armed round");
            return false;
        }
        String expected = pendingRoundToken(context);
        String offered = intent.getStringExtra(EXTRA_ROUND_TOKEN);
        if (!roundTokenAccepted(true, expected, offered)) {
            Log.w(TAG, "ignored answer with missing or wrong round token");
            return false;
        }
        if (duplicateWindow) {
            long roundId = intent.getLongExtra(EXTRA_ROUND_ID, 0L);
            if (roundId != 0L && roundId != consumed) {
                return false;
            }
        }
        return true;
    }

    /**
     * Unit-testable token gate. {@code armed} is false when no round is pending/active.
     */
    static boolean roundTokenAccepted(boolean armed, String expected, String offered) {
        if (!armed) {
            return false;
        }
        if (expected == null || expected.isEmpty() || offered == null || offered.isEmpty()) {
            return false;
        }
        return constantTimeEquals(expected, offered);
    }

    static boolean constantTimeEquals(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        byte[] a = left.getBytes(StandardCharsets.UTF_8);
        byte[] b = right.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }

    /** {@code ACTION_READY} / hot-reload ACK: known scoped package plus pending/active round. */
    static boolean acceptReadyOrAck(Context context, String claimed) {
        if (!isSupported(claimed)) {
            return false;
        }
        long since = pendingSince(context);
        long active = activeRoundId(context);
        if (since <= 0L && active <= 0L) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (since > 0L && now - since > ROUND_TTL_MS) {
            long lastSync = lastSyncAt(context);
            if (now - ProbeResultGate.lastActivity(since, lastSync) > ROUND_TTL_MS) {
                return false;
            }
        }
        String pendingPackage = pendingPackage(context);
        return pendingPackage == null || pendingPackage.isEmpty()
                || pendingPackage.equals(claimed);
    }

    private static Intent asWaitingSync(Intent intent) {
        Intent copy = new Intent(intent);
        copy.putExtra("ok", false);
        copy.putExtra("waiting", true);
        if (copy.getStringExtra("phase") == null) {
            copy.putExtra("phase", "waiting");
        }
        return copy;
    }

    static boolean isSupported(String claimed) {
        for (String source : SOURCES) {
            if (source.equals(claimed)) {
                return true;
            }
        }
        return false;
    }

    /** Package-visible copy of {@link #SOURCES} for the target-list parity test. */
    public static String[] sources() {
        return SOURCES.clone();
    }

    // ------------------------------------------------------------------ state

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void markPending(Context context) {
        markPending(context, null);
    }

    /**
     * Arms a round and returns the {@code round_token} that {@link ProbeRound#arm} must publish.
     *
     * <p>commit() rather than apply(): the caller is about to send us into the background, and
     * ColorOS freezes the process within a second or so. An apply() queued on the background
     * writer thread dies with the freeze and the round would look like it never started.
     */
    public static String markPending(Context context, String packageName) {
        long now = System.currentTimeMillis();
        String token = ProbeRound.newRoundToken();
        SharedPreferences.Editor editor = prefs(context).edit()
                .putLong(KEY_PENDING_SINCE, now)
                .putLong(KEY_ACTIVE_ROUND_ID, now)
                .putString(KEY_ROUND_TOKEN, token)
                .remove(KEY_CONSUMED_ROUND_ID)
                .remove(KEY_REPORT)
                .remove(KEY_INCOMING)
                .remove(KEY_INCOMING_AT)
                .remove(KEY_SYNC_PHASE)
                .remove(KEY_SYNC_DETAIL)
                .remove(KEY_SYNC_AT)
                .remove(KEY_SYNC_PACKAGE)
                .remove(KEY_SYNC_LABEL);
        if (packageName != null && !packageName.isEmpty()) {
            editor.putString(KEY_PENDING_PACKAGE, packageName);
        } else {
            editor.remove(KEY_PENDING_PACKAGE);
        }
        editor.commit();
        return token;
    }

    public static void clearPending(Context context) {
        consumeActiveRound(context);
        prefs(context).edit()
                .remove(KEY_PENDING_SINCE)
                .remove(KEY_SYNC_PHASE)
                .remove(KEY_SYNC_DETAIL)
                .remove(KEY_SYNC_AT)
                .remove(KEY_SYNC_PACKAGE)
                .remove(KEY_SYNC_LABEL)
                .commit();
        ProbeRound.disarm(HookStatus.SERVICE);
    }

    public static long pendingSince(Context context) {
        return prefs(context).getLong(KEY_PENDING_SINCE, 0L);
    }

    public static String pendingRoundToken(Context context) {
        String token = prefs(context).getString(KEY_ROUND_TOKEN, "");
        return token == null ? "" : token;
    }

    static String pendingPackage(Context context) {
        return prefs(context).getString(KEY_PENDING_PACKAGE, "");
    }

    public static long activeRoundId(Context context) {
        return prefs(context).getLong(KEY_ACTIVE_ROUND_ID, 0L);
    }

    public static long consumedRoundId(Context context) {
        return prefs(context).getLong(KEY_CONSUMED_ROUND_ID, 0L);
    }

    public static long lastSyncAt(Context context) {
        return prefs(context).getLong(KEY_SYNC_AT, 0L);
    }

    public static SyncStatus readSyncStatus(Context context) {
        SharedPreferences p = prefs(context);
        return new SyncStatus(
                p.getString(KEY_SYNC_PHASE, null),
                p.getString(KEY_SYNC_DETAIL, null),
                p.getString(KEY_SYNC_PACKAGE, null),
                p.getString(KEY_SYNC_LABEL, null),
                p.getLong(KEY_SYNC_AT, 0L));
    }

    /** Returns the last report and consumes it, so a dialog is shown exactly once. */
    public static JSONObject takeReport(Context context) {
        SharedPreferences p = prefs(context);
        String raw = p.getString(KEY_REPORT, null);
        if (raw == null) {
            return null;
        }
        p.edit().remove(KEY_REPORT).commit();
        try {
            JSONObject json = new JSONObject(raw);
            long reportRound = json.optLong("round_id", 0L);
            if (!ProbeResultGate.reportMatchesRound(
                    reportRound, activeRoundId(context), pendingSince(context))) {
                Log.i(TAG, "stale report ignored, round=" + reportRound);
                return null;
            }
            if (!json.optBoolean("ok", false) && pendingSince(context) > 0L
                    && readSyncStatus(context).isLive()) {
                Log.i(TAG, "waiting-era failure report ignored while round is still live");
                return null;
            }
            return json;
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------ incoming buffer

    private static boolean hasIncoming(Context context) {
        return readIncomingRaw(context) != null;
    }

    /** Stashes the entries of a finished round until the user confirms them in the manager. */
    private static void bufferIncoming(Context context, List<TotpEntry> entries) {
        try {
            org.json.JSONArray array = new org.json.JSONArray();
            for (TotpEntry entry : entries) {
                org.json.JSONObject item = new org.json.JSONObject();
                item.put("otpauth", entry.toOtpauthUri());
                item.put("note", entry.note == null ? "" : entry.note);
                item.put("source_package", entry.sourcePackage == null
                        ? "" : entry.sourcePackage);
                item.put("source_label", entry.sourceLabel == null
                        ? "" : entry.sourceLabel);
                array.put(item);
            }
            long now = System.currentTimeMillis();
            String sealed = IncomingBuffer.seal(array.toString(), incomingKey(context), now);
            boolean written = prefs(context).edit()
                    .putString(KEY_INCOMING, sealed)
                    .putLong(KEY_INCOMING_AT, now)
                    .commit();
            Log.i(TAG, "incoming buffered=" + written + " count=" + entries.size());
        } catch (Throwable t) {
            Log.w(TAG, "buffer write failed", t);
        }
    }

    /**
     * Returns the buffered entries of the last round and consumes them. Null when nothing is
     * waiting; an empty list means the buffer existed but nothing in it survived parsing.
     * The prefs keys are wiped before parsing so plaintext URIs never linger after the read.
     */
    public static List<TotpEntry> takeIncoming(Context context) {
        String raw = readIncomingRaw(context);
        wipeIncoming(context);
        if (raw == null) {
            return null;
        }
        List<TotpEntry> out = new ArrayList<>();
        try {
            org.json.JSONArray array = new org.json.JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                org.json.JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                TotpEntry entry = TotpEntry.fromOtpauth(item.optString("otpauth", ""));
                if (entry == null) {
                    continue;
                }
                entry.note = item.optString("note", "");
                entry.sourcePackage = item.optString("source_package", "");
                entry.sourceLabel = item.optString("source_label", "");
                out.add(entry);
            }
        } catch (Throwable t) {
            Log.w(TAG, "buffer read failed", t);
        }
        return out;
    }

    private static String readIncomingRaw(Context context) {
        SharedPreferences p = prefs(context);
        String stored = p.getString(KEY_INCOMING, null);
        if (stored == null) {
            return null;
        }
        long storedAt = p.getLong(KEY_INCOMING_AT, 0L);
        long now = System.currentTimeMillis();
        if (IncomingBuffer.expired(storedAt, now)) {
            wipeIncoming(context);
            return null;
        }
        String opened = IncomingBuffer.open(stored, incomingKey(context), now);
        if (opened == null) {
            wipeIncoming(context);
            return null;
        }
        return opened;
    }

    private static void wipeIncoming(Context context) {
        prefs(context).edit()
                .remove(KEY_INCOMING)
                .remove(KEY_INCOMING_AT)
                .commit();
    }

    /**
     * AES key for the incoming buffer. AndroidKeyStore keys are not extractable, so a random
     * key in private prefs is the unit-testable fallback that still AES-GCM seals the blob.
     */
    static byte[] incomingKey(Context context) {
        SharedPreferences p = prefs(context);
        String stored = p.getString(KEY_INCOMING_KEY, null);
        if (stored != null && !stored.isEmpty()) {
            try {
                byte[] decoded = Base64.decode(stored, Base64.DEFAULT);
                if (IncomingBuffer.usableKey(decoded)) {
                    return decoded;
                }
            } catch (Throwable ignored) {
            }
        }
        byte[] fresh = new byte[16];
        new java.security.SecureRandom().nextBytes(fresh);
        p.edit().putString(KEY_INCOMING_KEY, Base64.encodeToString(fresh, Base64.NO_WRAP)).commit();
        return fresh;
    }

    private static void writeSyncStatus(Context context, Intent intent, String phase) {
        String resolved = phase;
        if (resolved == null || resolved.isEmpty()) {
            resolved = "waiting";
        }
        String detail = intent.getStringExtra("error");
        if (detail == null) {
            detail = "";
        }
        String pkg = intent.getStringExtra("source_package");
        String label = intent.getStringExtra("source_label");
        long now = System.currentTimeMillis();
        boolean written = prefs(context).edit()
                .putString(KEY_SYNC_PHASE, resolved)
                .putString(KEY_SYNC_DETAIL, detail)
                .putLong(KEY_SYNC_AT, now)
                .putString(KEY_SYNC_PACKAGE, pkg == null ? "" : pkg)
                .putString(KEY_SYNC_LABEL, label == null ? "" : label)
                .commit();
        Log.i(TAG, "sync written=" + written + " phase=" + resolved);
    }

    private static void writeReport(Context context, boolean ok, String name, String issuer,
                                    String error, boolean duplicate, long roundId) {
        try {
            JSONObject json = new JSONObject();
            json.put("ok", ok);
            json.put("ts", System.currentTimeMillis());
            if (name != null) json.put("name", name);
            if (issuer != null) json.put("issuer", issuer);
            if (error != null) json.put("error", error);
            json.put("duplicate", duplicate);
            if (roundId != 0L) {
                json.put("round_id", roundId);
            }
            boolean written = prefs(context).edit().putString(KEY_REPORT, json.toString()).commit();
            Log.i(TAG, "report written=" + written + " ok=" + ok);
        } catch (Throwable t) {
            Log.w(TAG, "report failed", t);
        }
    }

    private static void finishAcceptedRound(Context context, long resultRoundId) {
        long consumed = ProbeResultGate.consumedRoundId(resultRoundId, pendingSince(context));
        prefs(context).edit()
                .putLong(KEY_CONSUMED_ROUND_ID, consumed)
                .remove(KEY_REPORT)
                .remove(KEY_SYNC_PHASE)
                .remove(KEY_SYNC_DETAIL)
                .remove(KEY_SYNC_AT)
                .remove(KEY_SYNC_PACKAGE)
                .remove(KEY_SYNC_LABEL)
                .commit();
        clearPending(context);
    }

    private static void consumeActiveRound(Context context) {
        long active = activeRoundId(context);
        long pending = pendingSince(context);
        long consumed = active != 0L ? active : pending;
        if (consumed != 0L) {
            prefs(context).edit().putLong(KEY_CONSUMED_ROUND_ID, consumed).commit();
        }
    }

    // ------------------------------------------------------------------ notify / come back

    private static void notifyForeground() {
        if (sForegroundListener != null) {
            sForegroundListener.run();
        }
    }

    private static void notifyAndReturn(Context context) {
        if (sForegroundListener != null) {
            sForegroundListener.run();
            return;
        }
        boolean shown = postNotification(context);
        if (shown) {
            // With a notification waiting, the user can always get back; do not fight the
            // background-activity-start restriction on top of it.
            return;
        }
        try {
            Intent back = new Intent(context, MainActivity.class);
            back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(back);
        } catch (Throwable ignored) {
            // Blocked on Android 10+ without overlay permission; the report still shows the
            // next time the user opens the app.
        }
    }

    private static boolean postNotification(Context context) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return false;
            }
            Context localized = LocaleHelper.wrap(context);
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL, localized.getString(R.string.notif_channel),
                        NotificationManager.IMPORTANCE_HIGH);
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }

            Intent open = new Intent(context, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getActivity(context, 0, open, flags);

            Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(context, CHANNEL)
                    : new Notification.Builder(context);
            builder.setSmallIcon(R.drawable.ic_nav_codes)
                    .setContentTitle(localized.getString(R.string.notif_title))
                    .setContentText(localized.getString(R.string.notif_text))
                    .setAutoCancel(true)
                    .setContentIntent(pi);
            nm.notify(1, builder.build());
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "notify failed", t);
            return false;
        }
    }
}
