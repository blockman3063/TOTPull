package io.blockman.totpull.extract;


import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.UnsupportedEncodingException;
import java.lang.ref.WeakReference;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;
import io.blockman.totpull.format.OtpAuth;

import io.blockman.totpull.format.*;

public final class RiotExtractor implements TargetExtractor {

    public static final RiotExtractor INSTANCE = new RiotExtractor();

    private RiotExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    @Override
    public void handleProbe(Context context) {
        ExtractContext.log("probe received, instances=" + INSTANCES.size());
        String secret = null;
        String puuid = null;
        String created = null;
        for (WeakReference<android.content.SharedPreferences> ref : snapshot()) {
            android.content.SharedPreferences prefs = ref.get();
            if (prefs == null) {
                continue;
            }
            try {
                Map<String, ?> all = prefs.getAll();
                Object value = all.get(KEY_SECRET);
                if (value == null) {
                    value = prefs.getString(KEY_SECRET, null);
                }
                if (value != null && String.valueOf(value).length() > 0) {
                    secret = String.valueOf(value);
                    puuid = ExtractContext.stringify(all.get(KEY_PUUID));
                    created = ExtractContext.stringify(all.get(KEY_CREATED));
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        if (secret == null) {
            int seen = INSTANCES.size();
            ExtractContext.replyWaiting(context, seen == 0 ? "hook_riot_no_storage" : "hook_riot_no_codes");
            return;
        }
        secret = ExtractContext.normalizeSecret(secret);
        if (secret.isEmpty()) {
            ExtractContext.replyError(context, "hook_riot_bad_key");
            return;
        }
        String uri = buildOtpauth(secret);
        StringBuilder note = new StringBuilder();
        if (puuid != null) {
            note.append("puuid=").append(puuid);
        }
        if (created != null) {
            if (note.length() > 0) {
                note.append('\n');
            }
            note.append("created_at=").append(created);
        }
        ExtractContext.reply(context, true, uri, puuid, note.toString(), null);
    }


public static final String PACKAGE = "com.riotgames.mobile.leagueconnect";
private static final String ALGORITHM = "SHA256";
private static final int DIGITS = 6;
private static final int PERIOD = 30;
private static final String KEY_SECRET = "totp_seed_key";
private static final String KEY_PUUID = "totp_seed_puuid";
private static final String KEY_CREATED = "totp_seed_created_at";
private static final String FALLBACK_WRAPPER = "y43";
private static final java.util.List<java.lang.ref.WeakReference<android.content.SharedPreferences>> INSTANCES =
        new java.util.ArrayList<>();
private static final int MAX_INSTANCES = 16;
private static final ThreadLocal<Boolean> BUSY = new ThreadLocal<>();


    public static void remember(SharedPreferences prefs) {
        boolean isNew = false;
        synchronized (INSTANCES) {
            boolean known = false;
            for (WeakReference<SharedPreferences> ref : INSTANCES) {
                if (ref.get() == prefs) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                if (INSTANCES.size() >= MAX_INSTANCES) {
                    INSTANCES.remove(0);
                }
                INSTANCES.add(new WeakReference<>(prefs));
                isNew = true;
            }
        }
        if (isNew) {
            // A new store showed up. Only worth a look when we have not snapshotted yet, so a
            // settled app costs nothing beyond the reference we just kept.
            maybeSnapshot(prefs);
        }
    }

    /**
     * Leaves a snapshot of the seed in the source app's own private directory so the vault app can
     * read it through root without waking us up.
     *
     * <p>Written only when the value actually changes, so a running app does not keep touching the
     * disk. Nothing leaves the device and nothing is written anywhere the app could not already
     * write.
     */

    /**
     * Leaves a snapshot of the seed in the source app's own private directory so the vault app can
     * read it through root without waking us up.
     *
     * <p>Written only when the value actually changes, so a running app does not keep touching the
     * disk. Nothing leaves the device and nothing is written anywhere the app could not already
     * write.
     */
    private static void maybeSnapshot(SharedPreferences prefs) {
        if (Boolean.TRUE.equals(BUSY.get())) {
            return;
        }
        Application app = ExtractContext.application();
        if (app == null) {
            return;
        }
        BUSY.set(Boolean.TRUE);
        try {
            Map<String, ?> all;
            try {
                all = prefs.getAll();
            } catch (Throwable t) {
                return;
            }
            Object raw = all.get(KEY_SECRET);
            if (raw == null) {
                return;
            }
            String secret = ExtractContext.normalizeSecret(String.valueOf(raw));
            if (secret.isEmpty()) {
                return;
            }
            String body = "{\"v\":1"
                    + ",\"otpauth\":" + ExtractContext.quote(buildOtpauth(secret))
                    + ",\"puuid\":" + ExtractContext.quote(ExtractContext.stringify(all.get(KEY_PUUID)))
                    + ",\"created_at\":" + ExtractContext.quote(ExtractContext.stringify(all.get(KEY_CREATED)))
                    + ",\"ts\":" + System.currentTimeMillis()
                    + "}";
            if (body.equals(ExtractContext.getLastSnapshotBody())) {
                return;
            }
            if (ExtractContext.writeSnapshot(app, body)) {
                ExtractContext.setLastSnapshotBody(body);
            }
            if (ExtractContext.activeRoundId() != 0L) {
                ExtractContext.announce(app);
                ExtractContext.answerOpenRound(app);
            }
        } catch (Throwable t) {
            ExtractContext.log("snapshot failed: " + t);
        } finally {
            BUSY.set(null);
        }
    }

    /** Atomic write into the source app's own files dir; returns whether it landed. */

    /** Builds the otpauth URI so the vault app never has to know this app's TOTP parameters. */
    private static String buildOtpauth(String secret) {
        String issuer = "Riot Games";
        String label = "Riot Games";
        return "otpauth://totp/" + ExtractContext.encode(issuer) + ":" + ExtractContext.encode(label)
                + "?secret=" + secret
                + "&issuer=" + ExtractContext.encode(issuer)
                + "&algorithm=" + ALGORITHM
                + "&digits=" + DIGITS
                + "&period=" + PERIOD;
    }


    private static List<WeakReference<SharedPreferences>> snapshot() {
        synchronized (INSTANCES) {
            // Newest first: the store Riot touched most recently is the one we want.
            List<WeakReference<SharedPreferences>> copy = new ArrayList<>(INSTANCES);
            List<WeakReference<SharedPreferences>> reversed = new ArrayList<>(copy.size());
            for (int i = copy.size() - 1; i >= 0; i--) {
                reversed.add(copy.get(i));
            }
            return reversed;
        }
    }


}
