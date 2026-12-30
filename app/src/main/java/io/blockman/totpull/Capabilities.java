package io.blockman.totpull;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import com.topjohnwu.superuser.Shell;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * What this device lets us do.
 *
 * <p>Two independent capabilities:
 *
 * <ul>
 *   <li><b>Module</b> - the Xposed module runs inside the source app and can decrypt. Without it
 *       there is no way to read another app's codes at all: the stores are encrypted with keys
 *       bound to the owning uid, so no amount of privilege on our side helps.</li>
 *   <li><b>Root</b> - not a replacement, only a faster transport. The module drops a snapshot in
 *       the source app's private directory and we read it directly, instead of asking over a
 *       broadcast that Android may defer for minutes.</li>
 * </ul>
 *
 * <p>Root goes through libsu, which owns the shell process and knows how to reach Magisk, KernelSU
 * and APatch. Nothing about it is persisted: root is granted and revoked in another app, so only
 * the shell held by this process says anything about right now.
 */
public final class Capabilities {
    /** Package we know how to extract from today. */
    public static final String RIOT_PACKAGE = "com.riotgames.mobile.leagueconnect";

    /** Microsoft Authenticator: OATH seeds live in the PhoneFactor SQLite database. */
    public static final String AZURE_PACKAGE = "com.azure.authenticator";
    public static final String FREEOTP_PACKAGE = "org.fedorahosted.freeotp";
    public static final String FREEOTP_PLUS_PACKAGE = "org.liberty.android.freeotpplus";
    public static final String TWOFAS_PACKAGE = "com.twofasapp";
    public static final String AUTHY_PACKAGE = "com.authy.authy";
    public static final String ANDOTP_PACKAGE = "org.shadowice.flocke.andotp";
    /** Stratum / Authenticator Pro: plaintext {@code authenticator.db3}. */
    public static final String STRATUM_PACKAGE = "com.stratumauth.app";
    /** Bitwarden Authenticator: plaintext {@code databases/authenticator_database}. */
    public static final String BITWARDEN_AUTH_PACKAGE = "com.bitwarden.authenticator";
    /** Bitwarden password manager: vault ciphertext on disk; extract after unlock via module. */
    public static final String BITWARDEN_PACKAGE = "com.x8bit.bitwarden";

    /** Snapshot the module leaves behind inside the source app's private directory. */
    public static final String SNAPSHOT_NAME = ".totp_snapshot";
    /** Plaintext snapshots older than this are rejected by the root fast path. */
    public static final long SNAPSHOT_TTL_MS = 10 * 60 * 1000L;
    private static final int PER_USER_RANGE = 100_000;

    public static final int ROOT_UNKNOWN = -1;
    public static final int ROOT_DENIED = 0;
    public static final int ROOT_GRANTED = 1;
    /** The root manager never answered within the shell timeout - usually it is frozen. */
    public static final int ROOT_TIMEOUT = 2;

    /** How long libsu waits for one {@code su} to answer, consent prompt included. */
    public static final int SHELL_TIMEOUT_SECONDS = 10;

    private static final String TAG = "TOTPull";
    private static final String PREFS = "capabilities";
    private static final String KEY_MODULE = "module_ready";
    private static final String KEY_SETUP_DONE = "setup_done";
    private static final String KEY_FAST_PATH = "fast_path";

    /** Shell convention for "cannot execute"; reported when there is no root shell to run in. */
    private static final int EXIT_NO_ROOT = 126;

    /** Outcome of the last check that did not end in root. In memory only, see the class doc. */
    private static volatile int lastRefusal = ROOT_UNKNOWN;

    private Capabilities() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String brief(String text, int max) {
        if (text == null) return "";
        String value = text.trim();
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    public static boolean isSetupDone(Context context) {
        return prefs(context).getBoolean(KEY_SETUP_DONE, false);
    }

    public static void markSetupDone(Context context) {
        prefs(context).edit().putBoolean(KEY_SETUP_DONE, true).apply();
    }

    public static boolean fastPathEnabled(Context context) {
        return prefs(context).getBoolean(KEY_FAST_PATH, true);
    }

    public static void setFastPathEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_FAST_PATH, enabled).apply();
    }

    /**
     * Whether the UI should offer a standalone on-device root import (not the post-module
     * {@link #readSnapshot} fast path). Only apps whose live vault is plaintext on disk qualify.
     */
    public static boolean supportsStandaloneRootImport(String packageName) {
        return AZURE_PACKAGE.equals(packageName)
                || "com.beemdevelopment.aegis".equals(packageName)
                || FREEOTP_PLUS_PACKAGE.equals(packageName)
                || STRATUM_PACKAGE.equals(packageName)
                || BITWARDEN_AUTH_PACKAGE.equals(packageName);
    }

    /** Configures the shared shell. Has to run before anything asks libsu for one. */
    public static void initShell() {
        Shell.setDefaultBuilder(Shell.Builder.create()
                // Global mount namespace: ours only shows our own directory under /data/data.
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(SHELL_TIMEOUT_SECONDS));
    }

    /** What we know without asking; {@link #ROOT_UNKNOWN} until this process has checked. */
    public static int cachedRootState(Context context) {
        return hasRoot(context) ? ROOT_GRANTED : lastRefusal;
    }

    public static boolean isRootDecided(Context context) {
        int state = cachedRootState(context);
        return state == ROOT_GRANTED || state == ROOT_DENIED;
    }

    /** Never blocks. False until {@link #detectRoot} has obtained a root shell. */
    public static boolean hasRoot(Context context) {
        return Boolean.TRUE.equals(Shell.isAppGrantedRoot());
    }

    /**
     * Whether the module was last seen to be live inside the target app.
     *
     * <p>Independent of root: LSPatch and other root-free loaders put the module in place just as
     * well. Cached so the info page keeps reporting it across restarts; a probe is the only way to
     * refresh it, and only root can read the snapshot to check passively.
     *
     * @return null when we have never had a usable answer
     */
    public static Boolean cachedModuleReady(Context context) {
        int value = prefs(context).getInt(KEY_MODULE, -1);
        return value < 0 ? null : value == 1;
    }

    public static void setModuleReady(Context context, Boolean ready) {
        // commit(): this is also written from ProbeReceiver, right before the process gets
        // frozen, where a queued apply() would never reach the disk.
        prefs(context).edit()
                .putInt(KEY_MODULE, ready == null ? -1 : (ready ? 1 : 0))
                .commit();
    }

    // ------------------------------------------------------------------ root

    /**
     * Asks for a root shell and records the result. Blocking; call it off the main thread.
     *
     * <p>libsu falls back to a plain {@code sh} when root is refused and keeps handing that shell
     * out for as long as it lives, so it is closed first: otherwise a grant made since then would
     * go unnoticed until the process restarts.
     */
    /**
     * Drops the in-process libsu shell and last refusal so the next {@link #detectRoot} asks
     * again. Used by hot reload when the user may have changed root grant in another app.
     */
    public static void invalidateRootShell() {
        lastRefusal = ROOT_UNKNOWN;
        lastDiagnostic = "";
        try {
            Shell cached = Shell.getCachedShell();
            if (cached != null) {
                cached.close();
            }
        } catch (Throwable t) {
            Log.w(TAG, "invalidate root shell", t);
        }
    }

    public static synchronized int detectRoot(Context context) {
        long started = SystemClock.elapsedRealtime();
        boolean root = false;
        try {
            Shell cached = Shell.getCachedShell();
            // isAlive() also discards a root shell whose process was killed meanwhile.
            if (cached != null && cached.isAlive() && !cached.isRoot()) {
                cached.close();
            }
            root = Shell.getShell().isRoot();
        } catch (Throwable t) {
            Log.w(TAG, "no shell", t);
        }
        int state = rootStateOf(root, SystemClock.elapsedRealtime() - started);
        lastRefusal = state == ROOT_GRANTED ? ROOT_UNKNOWN : state;
        Log.i(TAG, "root state=" + state + " isAppGrantedRoot=" + Shell.isAppGrantedRoot());
        return state;
    }

    /**
     * libsu reports a silent root manager and a refusal the same way, as a shell without root.
     * Only the time it took tells them apart, and only a refusal is an answer.
     */
    static int rootStateOf(boolean rootShell, long elapsedMs) {
        if (rootShell) {
            return ROOT_GRANTED;
        }
        return elapsedMs >= SHELL_TIMEOUT_SECONDS * 1000L ? ROOT_TIMEOUT : ROOT_DENIED;
    }

    /** Stops an app through root so that its next launch gets a fresh, hooked process. */
    public static boolean forceStop(String packageName) {
        if (packageName == null || !packageName.matches("[A-Za-z0-9_.]+")) {
            return false;
        }
        ShellResult result = su("am force-stop --user current " + packageName, 8000);
        return result != null && result.exitCode == 0;
    }

    /**
     * Prefixes under which the snapshot may be reachable for {@code uid}.
     *
     * <p>{@code /data/data} is a symlink to {@code /data/user/0}. A root shell handed out to an
     * app can land in a mount namespace where that symlink is not present, which shows up as a
     * confusing "No such file or directory" even though the file is right there from adb.
     * Secondary users and work profiles live under {@code /data/user/<userId>/}.
     */
    static String[] dataPrefixesForUid(int uid) {
        int userId = uid / PER_USER_RANGE;
        if (userId < 0) {
            userId = 0;
        }
        if (userId == 0) {
            return new String[] {"/data/user/0/", "/data/data/"};
        }
        return new String[] {"/data/user/" + userId + "/"};
    }

    static String[] dataPrefixes() {
        int uid;
        try {
            uid = Process.myUid();
        } catch (Throwable t) {
            uid = 0;
        }
        return dataPrefixesForUid(uid);
    }

    /**
     * Root copy into TOTPull's private directory: {@code chown} to our uid, directory
     * {@code 700}, files {@code 600}. Never {@code chmod 666}.
     */
    static String privateCopyCommand(String srcGlob, String dstDir, int uid) {
        return "cp -f " + srcGlob + " " + dstDir + "/ 2>/dev/null; "
                + "chown -R " + uid + ":" + uid + " " + dstDir + " 2>/dev/null; "
                + "chmod 700 " + dstDir + " 2>/dev/null; "
                + "chmod 600 " + dstDir + "/* 2>/dev/null";
    }

    static int currentUid() {
        try {
            return Process.myUid();
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * True when {@code body} is a snapshot created within {@link #SNAPSHOT_TTL_MS}.
     * Prefers JSON {@code ts}; falls back to {@code fileMtimeMs} when the body has no timestamp.
     */
    static boolean snapshotFresh(String body, long fileMtimeMs, long now) {
        long created = snapshotCreatedAt(body, fileMtimeMs);
        if (created <= 0L || now < created) {
            return false;
        }
        return now - created <= SNAPSHOT_TTL_MS;
    }

    static long snapshotCreatedAt(String body, long fileMtimeMs) {
        if (body != null) {
            try {
                org.json.JSONObject json = new org.json.JSONObject(body);
                long ts = json.optLong("ts", 0L);
                if (ts > 0L) {
                    return ts;
                }
            } catch (Throwable ignored) {
            }
        }
        return fileMtimeMs;
    }

    /**
     * Reads the module's snapshot straight out of the source app's private storage. Returns null
     * when root is unavailable, the file is missing, or the read failed.
     */
    public static String readSnapshot(Context context, String packageName) {
        StringBuilder attempts = new StringBuilder();
        for (String prefix : dataPrefixes()) {
            String path = prefix + packageName + "/files/" + SNAPSHOT_NAME;
            ShellResult result = su("cat " + path, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            attempts.append(path).append(": exit=").append(result.exitCode).append('\n');
            if (result.exitCode == 0) {
                String trimmed = result.output.trim();
                if (!trimmed.isEmpty()) {
                    long mtimeMs = snapshotMtimeMs(path);
                    if (!snapshotFresh(trimmed, mtimeMs, System.currentTimeMillis())) {
                        attempts.append(path).append(": stale snapshot\n");
                        deleteSnapshot(packageName);
                        continue;
                    }
                    lastDiagnostic = "";
                    return trimmed;
                }
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    public static String readAegisVault() {
        StringBuilder attempts = new StringBuilder();
        for (String prefix : dataPrefixes()) {
            String path = prefix + "com.beemdevelopment.aegis/files/aegis.json";
            ShellResult result = su("cat " + path, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            String detail = brief(result.output, 200);
            attempts.append(path).append(": exit=").append(result.exitCode);
            if (!detail.isEmpty()) {
                attempts.append(" out=").append(detail);
            }
            attempts.append('\n');
            if (result.exitCode == 0 && !result.output.trim().isEmpty()) {
                lastDiagnostic = "";
                return result.output.trim();   // 这就是加密 vault JSON
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    /**
     * Copies Microsoft Authenticator's PhoneFactor database (plus its WAL/SHM siblings) into our
     * own files directory so the app can open it with Android's SQLite. The original is only
     * reachable with root, and a running Authenticator keeps the freshest rows in the WAL, so all
     * three files must travel together.
     */
    public static File copyAzureDatabase(Context context) {
        File dir = new File(context.getFilesDir(), "azure_tmp");
        if (!dir.exists() && !dir.mkdirs()) {
            lastDiagnostic = AppStrings.get(R.string.diag_temp_dir);
            return null;
        }
        StringBuilder attempts = new StringBuilder();
        for (String prefix : dataPrefixes()) {
            String src = prefix + AZURE_PACKAGE + "/databases/PhoneFactor";
            String dstDir = dir.getAbsolutePath();
            // cp with a trailing * grabs PhoneFactor, -wal and -shm in one shot. Redirect stderr
            // so an absent WAL/SHM on a quiescent app does not count as a failure.
            String cmd = privateCopyCommand(src + "*", dstDir, currentUid());
            ShellResult result = su(cmd, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            File db = new File(dir, "PhoneFactor");
            attempts.append(src).append(": exit=").append(result.exitCode)
                    .append(" size=").append(db.exists() ? db.length() : 0).append('\n');
            if (db.exists() && db.length() > 0) {
                lastDiagnostic = "";
                return db;
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    /** Reads FreeOTP / FreeOTP+ {@code shared_prefs/tokens.xml} through root. */
    public static String readFreeOtpTokens(String packageName) {
        return readPrivateFile(packageName, "shared_prefs/tokens.xml");
    }

    /**
     * Copies FreeOTP+ 3.8 {@code databases/otp-token-db} (plus WAL/SHM) into our
     * files directory. Legacy {@code tokens.xml} is gone after the Room migration.
     */
    public static File copyFreeOtpPlusDatabase(Context context) {
        File dir = new File(context.getFilesDir(), "freeotpplus_tmp");
        if (!dir.exists() && !dir.mkdirs()) {
            lastDiagnostic = AppStrings.get(R.string.diag_temp_dir);
            return null;
        }
        StringBuilder attempts = new StringBuilder();
        for (String prefix : dataPrefixes()) {
            String src = prefix + FREEOTP_PLUS_PACKAGE + "/databases/"
                    + io.blockman.totpull.format.FreeOtpStore.PLUS_DATABASE;
            String dstDir = dir.getAbsolutePath();
            String cmd = privateCopyCommand(src + "*", dstDir, currentUid());
            ShellResult result = su(cmd, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            File db = new File(dir, io.blockman.totpull.format.FreeOtpStore.PLUS_DATABASE);
            attempts.append(src).append(": exit=").append(result.exitCode)
                    .append(" size=").append(db.exists() ? db.length() : 0).append('\n');
            if (db.exists() && db.length() > 0) {
                lastDiagnostic = "";
                return db;
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    /** Reads Authy's authenticator token SharedPreferences XML through root. */
    public static String readAuthyTokens() {
        return readPrivateFile(AUTHY_PACKAGE,
                "shared_prefs/com.authy.storage.tokens.authenticator.xml");
    }

    /**
     * Reads andOTP vault bytes. Prefers legacy {@code files/otp.json}, then the
     * real 0.9 store {@code files/secrets.dat}. Returns the file body even when
     * it is encrypted so the caller can distinguish missing vs encrypted.
     */
    public static String readAndOtpJson() {
        String json = readPrivateFile(ANDOTP_PACKAGE, "files/otp.json");
        if (json != null) {
            return json;
        }
        return readPrivateFile(ANDOTP_PACKAGE, "files/secrets.dat");
    }

    /**
     * Copies 2FAS Auth's Room database (plus WAL/SHM) into our files directory,
     * mirroring {@link #copyAzureDatabase(Context)}.
     */
    public static File copyTwoFasDatabase(Context context) {
        File dir = new File(context.getFilesDir(), "twofas_tmp");
        if (!dir.exists() && !dir.mkdirs()) {
            lastDiagnostic = AppStrings.get(R.string.diag_temp_dir);
            return null;
        }
        StringBuilder attempts = new StringBuilder();
        for (String prefix : dataPrefixes()) {
            String src = prefix + TWOFAS_PACKAGE + "/databases/database-2fas";
            String dstDir = dir.getAbsolutePath();
            String cmd = privateCopyCommand(src + "*", dstDir, currentUid());
            ShellResult result = su(cmd, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            File db = new File(dir, "database-2fas");
            attempts.append(src).append(": exit=").append(result.exitCode)
                    .append(" size=").append(db.exists() ? db.length() : 0).append('\n');
            if (db.exists() && db.length() > 0) {
                lastDiagnostic = "";
                return db;
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    /**
     * Copies Stratum's {@code databases/authenticator.db3} (plus WAL/SHM) into our files
     * directory so the app can open it with Android's SQLite.
     */
    public static File copyStratumDatabase(Context context) {
        File dir = new File(context.getFilesDir(), "stratum_tmp");
        if (!dir.exists() && !dir.mkdirs()) {
            lastDiagnostic = AppStrings.get(R.string.diag_temp_dir);
            return null;
        }
        StringBuilder attempts = new StringBuilder();
        String dbName = io.blockman.totpull.format.StratumStore.DATABASE;
        for (String prefix : dataPrefixes()) {
            String src = prefix + STRATUM_PACKAGE + "/databases/" + dbName;
            String dstDir = dir.getAbsolutePath();
            String cmd = privateCopyCommand(src + "*", dstDir, currentUid());
            ShellResult result = su(cmd, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            File db = new File(dir, dbName);
            attempts.append(src).append(": exit=").append(result.exitCode)
                    .append(" size=").append(db.exists() ? db.length() : 0).append('\n');
            if (db.exists() && db.length() > 0) {
                lastDiagnostic = "";
                return db;
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    /**
     * Copies Bitwarden Authenticator's {@code databases/authenticator_database} (plus WAL/SHM)
     * into our files directory.
     */
    public static File copyBitwardenAuthenticatorDatabase(Context context) {
        File dir = new File(context.getFilesDir(), "bitwarden_auth_tmp");
        if (!dir.exists() && !dir.mkdirs()) {
            lastDiagnostic = AppStrings.get(R.string.diag_temp_dir);
            return null;
        }
        StringBuilder attempts = new StringBuilder();
        String dbName = io.blockman.totpull.format.BitwardenAuthStore.DATABASE;
        for (String prefix : dataPrefixes()) {
            String src = prefix + BITWARDEN_AUTH_PACKAGE + "/databases/" + dbName;
            String dstDir = dir.getAbsolutePath();
            String cmd = privateCopyCommand(src + "*", dstDir, currentUid());
            ShellResult result = su(cmd, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            File db = new File(dir, dbName);
            attempts.append(src).append(": exit=").append(result.exitCode)
                    .append(" size=").append(db.exists() ? db.length() : 0).append('\n');
            if (db.exists() && db.length() > 0) {
                lastDiagnostic = "";
                return db;
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    private static String readPrivateFile(String packageName, String relativePath) {
        StringBuilder attempts = new StringBuilder();
        for (String prefix : dataPrefixes()) {
            String path = prefix + packageName + "/" + relativePath;
            ShellResult result = su("cat " + path, 8000);
            if (result == null) {
                lastDiagnostic = AppStrings.get(R.string.diag_su_timeout);
                return null;
            }
            attempts.append(path).append(": exit=").append(result.exitCode).append('\n');
            if (result.exitCode == 0 && !result.output.trim().isEmpty()) {
                lastDiagnostic = "";
                return result.output;
            }
        }
        lastDiagnostic = attempts.toString().trim();
        return null;
    }

    /** Last reason a snapshot read failed, surfaced in the capability sheet for diagnosis. */
    public static volatile String lastDiagnostic = "";

    public static boolean snapshotExists(Context context) {
        return readSnapshot(context, RIOT_PACKAGE) != null;
    }

    /** Best-effort root delete of {@code .totp_snapshot} after a successful import. */
    public static void deleteSnapshot(String packageName) {
        if (packageName == null || !packageName.matches("[A-Za-z0-9_.]+")) {
            return;
        }
        for (String prefix : dataPrefixes()) {
            String path = prefix + packageName + "/files/" + SNAPSHOT_NAME;
            su("rm -f " + path + " " + path + ".tmp", 4000);
        }
    }

    static long snapshotMtimeMs(String path) {
        ShellResult result = su("stat -c %Y " + path, 4000);
        if (result == null || result.exitCode != 0) {
            return 0L;
        }
        try {
            String first = result.output.trim().split("\\s+")[0];
            return Long.parseLong(first) * 1000L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** Deletes a root-copied temp database and its sibling WAL/SHM files. */
    public static void deleteCopiedDatabase(File db) {
        if (db == null) {
            return;
        }
        File dir = db.getParentFile();
        if (dir == null || !dir.isDirectory()) {
            db.delete();
            return;
        }
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                child.delete();
            }
        }
        dir.delete();
    }

    // ------------------------------------------------------------------ root shell

    /** Result of one root command; stdout and stderr are merged. */
    public static final class ShellResult {
        public final int exitCode;
        public final String output;

        ShellResult(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }
    }

    /**
     * Runs a command in the shared root shell. Blocking; call it off the main thread.
     *
     * @return null when the command did not finish in time, which callers report as "no answer"
     */
    public static ShellResult su(String command, int timeoutMs) {
        Shell shell;
        try {
            shell = Shell.getShell();
        } catch (Throwable t) {
            return new ShellResult(EXIT_NO_ROOT, String.valueOf(t.getMessage()));
        }
        // Without root libsu would quietly run the command as ourselves.
        if (!shell.isRoot()) {
            return new ShellResult(EXIT_NO_ROOT, "no root shell");
        }
        List<String> output = Collections.synchronizedList(new ArrayList<>());
        // exec() waits forever; the future is the same job with a deadline.
        Future<Shell.Result> job = shell.newJob().add(command).to(output, output).enqueue();
        try {
            int exitCode = job.get(timeoutMs, TimeUnit.MILLISECONDS).getCode();
            return new ShellResult(exitCode, String.join("\n", output));
        } catch (TimeoutException stuck) {
            // Commands run one at a time, so a stuck one would block every later call.
            try {
                shell.close();
            } catch (IOException ignored) {
            }
            return null;
        } catch (Throwable t) {
            Log.w(TAG, "root command failed", t);
            return new ShellResult(EXIT_NO_ROOT, String.valueOf(t.getMessage()));
        }
    }
}
