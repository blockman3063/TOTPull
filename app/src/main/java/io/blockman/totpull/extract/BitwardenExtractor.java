package io.blockman.totpull.extract;


import android.app.Application;
import android.content.Context;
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

public final class BitwardenExtractor implements TargetExtractor {

    public static final BitwardenExtractor INSTANCE = new BitwardenExtractor();

    private BitwardenExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE_AUTH.equals(pkg) || PACKAGE_VAULT.equals(pkg);
    }

    public void handleProbe(Context context) {
        if (PACKAGE_AUTH.equals(ExtractContext.packageName())) {
            handleBitwardenAuthProbe(context);
        } else {
            handleBitwardenVaultProbe(context);
        }
    }


        public static final String PACKAGE_AUTH = io.blockman.totpull.format.BitwardenAuthStore.PACKAGE;
        public static final String PACKAGE_VAULT = io.blockman.totpull.format.BitwardenVaultParser.PACKAGE;
        private static final Object BITWARDEN_LOCK = new Object();
        private static final java.util.LinkedHashMap<String, String> _bitwardenEntriesByKey =
                new java.util.LinkedHashMap<>();
        private static volatile org.json.JSONArray _bitwardenUris = new org.json.JSONArray();
        private static volatile boolean _bitwardenDirty;
        private static volatile boolean _bitwardenBatchSeen;
        private static long _lastBitwardenAnnounce;
        private static final long BITWARDEN_DEBOUNCE_MS = 450L;
        private static volatile android.os.Handler _bitwardenHandler;
        private static final Runnable BITWARDEN_FLUSH_TASK = BitwardenExtractor::flushBitwardenCaptured;
    

    private static void handleBitwardenAuthProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath(BitwardenAuthStore.DATABASE);
            if (db.isFile()) {
                try (java.io.FileInputStream in = new java.io.FileInputStream(db)) {
                    byte[] header = new byte[16];
                    if (in.read(header) >= 16 && !TwoFasStore.isPlainSqlite(header)) {
                        ExtractContext.replyError(context, "hook_bitwarden_auth_encrypted");
                        return;
                    }
                }
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try {
                    BitwardenAuthStore.ParseResult parsed = BitwardenAuthStore.parseOpenDatabase(
                            database, ExtractContext.packageName(), ExtractContext.label());
                    for (TotpEntry entry : parsed.entries) {
                        String uri = OtpAuth.fromEntry(entry);
                        if (uri != null && !ExtractContext.hasUri(uris, uri)) {
                            uris.put(uri);
                        }
                    }
                } finally {
                    database.close();
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("bitwarden authenticator read failed: " + t);
        }
        ExtractContext.finishBulkProbe(context, uris, "hook_bitwarden_auth_no_accounts");
    }


    private static void handleBitwardenVaultProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        boolean complete = false;
        try {
            synchronized (BITWARDEN_LOCK) {
                if (_bitwardenUris.length() > 0) {
                    uris = new org.json.JSONArray(_bitwardenUris.toString());
                    complete = _bitwardenBatchSeen;
                }
            }
            if (uris.length() == 0) {
                org.json.JSONArray fromSnap = ExtractContext.urisFromCompleteSnapshotFile(context);
                if (fromSnap.length() > 0) {
                    ExtractContext.mergeProbeUris(uris, fromSnap);
                    complete = true;
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("bitwarden vault probe merge failed: " + t);
        }
        if (uris.length() == 0) {
            ExtractContext.replyWaiting(context, "hook_bitwarden_vault_locked");
            return;
        }
        Application app = ExtractContext.application();
        if (app != null) {
            writeBitwardenSnapshot(app, uris, complete);
        }
        ExtractContext.replyEntries(context, uris);
    }

    /**
     * Observes a full decrypted batch ({@code DecryptCipherListResult} /
     * {@code DecryptCipherResult}) so every TOTP item in the unlocked vault is captured atomically
     * instead of racing on the first item.
     */

    /**
     * Observes a full decrypted batch ({@code DecryptCipherListResult} /
     * {@code DecryptCipherResult}) so every TOTP item in the unlocked vault is captured atomically
     * instead of racing on the first item.
     */
    public static void captureBitwardenDecryptResult(Object decryptResult) {
        if (decryptResult == null) {
            return;
        }
        try {
            java.util.List<BitwardenVaultParser.CapturedEntry> captured =
                    BitwardenVaultParser.extractFromDecryptResult(decryptResult);
            if (captured.isEmpty()) {
                return;
            }
            org.json.JSONArray snapshotUris = null;
            int total;
            boolean changed = false;
            synchronized (BITWARDEN_LOCK) {
                for (BitwardenVaultParser.CapturedEntry item : captured) {
                    if (putBitwardenEntryLocked(item)) {
                        changed = true;
                    }
                }
                boolean newlyComplete = !_bitwardenBatchSeen;
                _bitwardenBatchSeen = true;
                total = _bitwardenUris.length();
                if (total > 0 && (changed || newlyComplete || _bitwardenDirty)) {
                    _bitwardenDirty = false;
                    snapshotUris = new org.json.JSONArray(_bitwardenUris.toString());
                }
            }
            Application app = ExtractContext.application();
            if (app != null && snapshotUris != null) {
                writeBitwardenSnapshot(app, snapshotUris, true);
            }
            if (changed || snapshotUris != null) {
                scheduleBitwardenFlush();
                ExtractContext.log("captured Bitwarden batch size=" + captured.size() + " total=" + total);
            }
        } catch (Throwable t) {
            ExtractContext.log("bitwarden batch capture failed: " + t);
        }
    }

    /**
     * Observes decrypted {@code CipherListView} items produced while listing the unlocked vault.
     * Flushes/announces are debounced so a multi-item decryption loop never answers early with a
     * single entry.
     */

    /**
     * Observes decrypted {@code CipherListView} items produced while listing the unlocked vault.
     * Flushes/announces are debounced so a multi-item decryption loop never answers early with a
     * single entry.
     */
    public static void captureBitwardenCipherListView(Object cipherListView) {
        captureBitwardenSingleCipher(cipherListView);
    }

    /**
     * Observes fully decrypted {@code CipherView} instances from the Bitwarden SDK (e.g. when a
     * single login item is opened or on older SDK paths).
     */

    /**
     * Observes fully decrypted {@code CipherView} instances from the Bitwarden SDK (e.g. when a
     * single login item is opened or on older SDK paths).
     */
    public static void captureBitwardenCipherView(Object cipherView) {
        captureBitwardenSingleCipher(cipherView);
    }


    private static void captureBitwardenSingleCipher(Object cipher) {
        if (cipher == null) {
            return;
        }
        try {
            BitwardenVaultParser.CapturedEntry item =
                    BitwardenVaultParser.extractFromCipherObject(cipher);
            if (item == null) {
                return;
            }
            int total;
            boolean changed;
            synchronized (BITWARDEN_LOCK) {
                changed = putBitwardenEntryLocked(item);
                if (changed) {
                    _bitwardenDirty = true;
                }
                total = _bitwardenUris.length();
            }
            if (changed) {
                scheduleBitwardenFlush();
                ExtractContext.log("captured Bitwarden TOTP total=" + total + " totpLen=" + item.rawTotpLength);
            }
        } catch (Throwable t) {
            ExtractContext.log("bitwarden cipher capture failed: " + t);
        }
    }


    private static boolean putBitwardenEntryLocked(BitwardenVaultParser.CapturedEntry item) {
        if (item == null || item.entry == null) {
            return false;
        }
        String uri = OtpAuth.fromEntry(item.entry);
        if (uri == null || uri.isEmpty()) {
            return false;
        }
        String key = item.dedupeKey;
        if (key == null || key.isEmpty()) {
            key = uri;
        }
        String prev = _bitwardenEntriesByKey.get(key);
        if (uri.equals(prev)) {
            return false;
        }
        _bitwardenEntriesByKey.put(key, uri);
        org.json.JSONArray uris = new org.json.JSONArray();
        for (String value : _bitwardenEntriesByKey.values()) {
            if (!ExtractContext.hasUri(uris, value)) {
                uris.put(value);
            }
        }
        _bitwardenUris = uris;
        return true;
    }


    private static void scheduleBitwardenFlush() {
        Handler handler = _bitwardenHandler;
        if (handler == null) {
            Looper main = Looper.getMainLooper();
            if (main == null) {
                flushBitwardenCaptured();
                return;
            }
            handler = new Handler(main);
            _bitwardenHandler = handler;
        }
        handler.removeCallbacks(BITWARDEN_FLUSH_TASK);
        handler.postDelayed(BITWARDEN_FLUSH_TASK, BITWARDEN_DEBOUNCE_MS);
    }


    private static void flushBitwardenCaptured() {
        org.json.JSONArray snapshotUris = null;
        boolean complete = false;
        boolean hasAny;
        synchronized (BITWARDEN_LOCK) {
            hasAny = _bitwardenUris.length() > 0;
            if (hasAny && _bitwardenDirty) {
                _bitwardenDirty = false;
                complete = _bitwardenBatchSeen;
                try {
                    snapshotUris = new org.json.JSONArray(_bitwardenUris.toString());
                } catch (Throwable ignored) {
                }
            }
        }
        Application app = ExtractContext.application();
        if (app == null || !hasAny) {
            return;
        }
        if (snapshotUris != null) {
            writeBitwardenSnapshot(app, snapshotUris, complete);
        }
        announceBitwarden(app);
    }


    private static void writeBitwardenSnapshot(
            Application app, org.json.JSONArray uris, boolean complete) {
        String body = "{\"v\":1,\"complete\":" + complete
                + ",\"entries\":" + uris
                + ",\"ts\":" + System.currentTimeMillis() + "}";
        if (ExtractContext.writeSnapshot(app, body)) {
            ExtractContext.setLastSnapshotBody(body);
        }
    }


    private static void announceBitwarden(Context context) {
        long now = System.currentTimeMillis();
        if (now - _lastBitwardenAnnounce < 3000L) {
            return;
        }
        _lastBitwardenAnnounce = now;
        ExtractContext.announce(context);
        ExtractContext.answerOpenRound(context);
    }


    public static void announceBitwardenIfReady(Context context) {
        if (_bitwardenUris.length() > 0) {
            announceBitwarden(context);
        }
    }


}
