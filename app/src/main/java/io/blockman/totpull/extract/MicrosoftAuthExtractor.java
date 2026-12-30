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

public final class MicrosoftAuthExtractor implements TargetExtractor {

    public static final MicrosoftAuthExtractor INSTANCE = new MicrosoftAuthExtractor();

    private MicrosoftAuthExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleAzureProbe(context);
    }


        public static final String PACKAGE = "com.azure.authenticator";
    

    /**
     * Reads OATH accounts straight out of Microsoft Authenticator's own PhoneFactor database.
     *
     * <p>Unlike the other sources there is nothing to decrypt: {@code oath_secret_key} is plain
     * Base64 of the HMAC key. Running inside the app process means we can open its private
     * database directly with no root and no keystore access — this is the hook/flavour-free route
     * that works under LSPatch as well as LSPosed.
     */
    private static void handleAzureProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            File db = context.getDatabasePath("PhoneFactor");
            if (db.isFile()) {
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                try {
                    Cursor rows = database.rawQuery(
                            "select username, oath_secret_key from accounts "
                                    + "where oath_enabled=1 and oath_secret_key <> ''", null);
                    try {
                        while (rows.moveToNext()) {
                            byte[] raw = android.util.Base64.decode(rows.getString(1),
                                    android.util.Base64.DEFAULT);
                            if (raw.length < 10) {
                                continue;
                            }
                            String username = rows.getString(0);
                            String uri = "otpauth://totp/Microsoft:" + ExtractContext.encode(username)
                                    + "?secret=" + ExtractContext.base32Encode(raw)
                                    + "&issuer=Microsoft&digits=8&period=30&algorithm=SHA1";
                            if (!ExtractContext.hasUri(uris, uri)) {
                                uris.put(uri);
                            }
                        }
                    } finally {
                        rows.close();
                    }
                } finally {
                    database.close();
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("microsoft authenticator read failed: " + t);
        }
        if (uris.length() == 0) {
            ExtractContext.replyError(context, "hook_azure_no_accounts");
            return;
        }
        Application app = ExtractContext.application();
        if (app != null) {
            String body = "{\"v\":1,\"entries\":" + uris + ",\"ts\":"
                    + System.currentTimeMillis() + "}";
            if (ExtractContext.writeSnapshot(app, body)) {
                ExtractContext.setLastSnapshotBody(body);
            }
        }
        ExtractContext.replyEntries(context, uris);
    }

  /**
     * Reads Stratum / Authenticator Pro tokens from plaintext {@code authenticator.db3}
     * inside the host process (no root, no SQLCipher when no DB password is set).
     */

}
