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

public final class AuthyExtractor implements TargetExtractor {

    public static final AuthyExtractor INSTANCE = new AuthyExtractor();

    private AuthyExtractor() {}

    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    public void handleProbe(Context context) {
        handleAuthyProbe(context);
    }


        public static final String PACKAGE = io.blockman.totpull.format.AuthyStore.PACKAGE;
    

    private static void handleAuthyProbe(Context context) {
        org.json.JSONArray uris = new org.json.JSONArray();
        try {
            android.content.SharedPreferences prefs = context.getSharedPreferences(
                    "com.authy.storage.tokens.authenticator", Context.MODE_PRIVATE);
            String json = prefs.getString(AuthyStore.PREFS_KEY, "");
            for (TotpEntry entry : AuthyStore.parseJsonArray(json)) {
                String uri = OtpAuth.fromEntry(entry);
                if (uri != null && !ExtractContext.hasUri(uris, uri)) {
                    uris.put(uri);
                }
            }
        } catch (Throwable t) {
            ExtractContext.log("authy read failed: " + t);
        }
        ExtractContext.finishBulkProbe(context, uris, "hook_authy_no_accounts");
    }


}
