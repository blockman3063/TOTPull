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

public final class StratumExtractor implements TargetExtractor {

    public static final StratumExtractor INSTANCE = new StratumExtractor();

    private StratumExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleStratumProbe(context);
    }


        public static final String PACKAGE = io.blockman.totpull.format.StratumStore.PACKAGE;
    

  /**
     * Reads Stratum / Authenticator Pro tokens from plaintext {@code authenticator.db3}
     * inside the host process (no root, no SQLCipher when no DB password is set).
     */
    private static void handleStratumProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath(StratumStore.DATABASE);
            if (db.isFile()) {
                try (java.io.FileInputStream in = new java.io.FileInputStream(db)) {
                    byte[] header = new byte[16];
                    if (in.read(header) >= 16 && !TwoFasStore.isPlainSqlite(header)) {
                        ExtractContext.replyError(context, "hook_stratum_encrypted");
                        return;
                    }
                }
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try {
                    StratumStore.ParseResult parsed = StratumStore.parseOpenDatabase(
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
            ExtractContext.log("stratum read failed: " + t);
        }
        ExtractContext.finishBulkProbe(context, uris, "hook_stratum_no_accounts");
    }


}
