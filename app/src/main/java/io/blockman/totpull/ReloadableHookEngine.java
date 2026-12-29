package io.blockman.totpull;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;

import io.blockman.totpull.format.FreeOtpStore;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedInterface.Hooker;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModule;

/**
 * Reloadable hook installer loaded through {@link io.blockman.totpull.shell.ChildFirstApkClassLoader}.
 * {@link MainHook} stays a thin shell; this class is replaced when the user hot-reloads the module APK.
 */
public final class ReloadableHookEngine {
    private static final String TAG = "TOTPull";

    private final XposedModule module;

    private static final String RIOT = "com.riotgames.mobile.leagueconnect";
    private static final String STEAM = "com.valvesoftware.android.steam.community";
    private static final String GA = "com.google.android.apps.authenticator2";
    private static final String AEGIS = "com.beemdevelopment.aegis";
    private static final String AZURE = "com.azure.authenticator";
    private static final String FREEOTP = "org.fedorahosted.freeotp";
    private static final String FREEOTP_PLUS = "org.liberty.android.freeotpplus";
    private static final String TWOFAS = "com.twofasapp";
    private static final String AUTHY = "com.authy.authy";
    private static final String ANDOTP = "org.shadowice.flocke.andotp";
    private static final String STRATUM = "com.stratumauth.app";
    private static final String BITWARDEN_AUTH = "com.bitwarden.authenticator";
    private static final String BITWARDEN = "com.x8bit.bitwarden";

    /** R8 name of Riot's androidx.security SharedPreferences wrapper. */
    private static final String RIOT_WRAPPER = "y43";

    private final List<HookHandle> handles = new ArrayList<>();
    private String targetPackage;

    public ReloadableHookEngine(XposedModule module) {
        this.module = module;
    }

  /**
     * Installs hooks for the injected app. Returns every {@link HookHandle} so the shell can
     * {@link HookHandle#unhook()} them on the next DEX reload.
     */
    public List<HookHandle> install(String packageName, ClassLoader appClassLoader) {
        handles.clear();
        if (!isTargetPackage(packageName)) {
            return handles;
        }
        targetPackage = packageName;
        moduleLog("installing hooks for " + packageName);

        hookApplication();
        if (RIOT.equals(packageName)) {
            hookRiot(appClassLoader);
        } else if (AEGIS.equals(packageName)) {
            hookAegis(appClassLoader);
        } else if (ANDOTP.equals(packageName)) {
            hookAndOtp(appClassLoader);
        } else if (TWOFAS.equals(packageName)) {
            hookTwoFas(appClassLoader);
        } else if (FREEOTP.equals(packageName)) {
            hookFreeOtp(appClassLoader);
        } else if (BITWARDEN.equals(packageName)) {
            hookBitwarden(appClassLoader);
        }
        ensureProbeReceiver();
        return new ArrayList<>(handles);
    }

    /**
     * {@link io.github.libxposed.api.XposedModuleInterface.PackageReadyParam} can arrive after the
     * host {@link Application#onCreate()} has already run, so the hooked onCreate path never
     * registers the probe receiver. Attach immediately when a live Application exists.
     */
    private void ensureProbeReceiver() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method current = at.getDeclaredMethod("currentApplication");
            current.setAccessible(true);
            Object app = current.invoke(null);
            if (app instanceof Application) {
                HookCore.onApplication((Application) app, targetPackage, label(targetPackage));
            }
        } catch (Throwable t) {
            moduleLog("ensureProbeReceiver failed: " + t);
        }
    }

    /** Registers the probe receiver through our own business layer. */
    private void hookApplication() {
        try {
            HookCore.setRoundPrefs(module.getRemotePreferences(ProbeRound.GROUP));
        } catch (Throwable t) {
            // Embedded frameworks have no remote preferences; the broadcast handshake remains.
            moduleLog("remote preferences unavailable: " + t);
        }
        int i = 0;
        for (Method method : methodsNamed(Application.class, "onCreate")) {
            final String id = "totpull-app-oncreate-" + (i++);
            hook(method, id, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof Context) {
                    HookCore.onApplication((Context) chain.getThisObject(), targetPackage,
                            label(targetPackage));
                }
                return result;
            });
        }
    }

    /** Remember Riot's decrypted SharedPreferences wrapper instances. */
    private void hookRiot(ClassLoader cl) {
        Class<?> wrapper;
        try {
            wrapper = Class.forName(RIOT_WRAPPER, false, cl);
        } catch (Throwable t) {
            moduleLog("Riot wrapper not found: " + t);
            return;
        }
        for (String name : new String[]{"getAll", "getString", "getStringSet", "contains"}) {
            int i = 0;
            for (Method method : methodsNamed(wrapper, name)) {
                final String id = "totpull-riot-" + name + "-" + (i++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    if (chain.getThisObject() instanceof SharedPreferences) {
                        HookCore.remember((SharedPreferences) chain.getThisObject());
                    }
                    return result;
                });
            }
        }
    }

    /**
     * Aegis 3.4.3 on this device is heavily R8-processed: VaultRepository is merged away and its
     * accessors are inlined. The AES/GCM doFinal that decrypts the vault is still a stable method,
     * so observe its plaintext and keep otpauth URIs in HookCore.
     */
    private void hookAegis(ClassLoader cl) {
        int i = 0;
        for (Method method : methodsNamed(Cipher.class, "doFinal")) {
            final String id = "totpull-aegis-cipher-" + (i++);
            hook(method, id, chain -> {
                Object result = chain.proceed();
                inspectCipher(result, chain.getArgs());
                return result;
            });
        }
        try {
            Class<?> activity = Class.forName(
                    "com.beemdevelopment.aegis.ui.AegisActivity", false, cl);
            int j = 0;
            for (Method method : methodsNamed(activity, "onResume")) {
                final String id = "totpull-aegis-resume-" + (j++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    if (chain.getThisObject() instanceof Context) {
                        HookCore.announceAegisIfReady((Context) chain.getThisObject());
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("Aegis onResume hook failed: " + t);
        }
    }

    /**
     * andOTP 0.9 decrypts {@code secrets.dat} through
     * {@code org.shadowice.flocke.andotp.Utilities.EncryptionHelper#decrypt}; observe the JSON
     * plaintext the app already derived from the keystore-wrapped key.
     */
    private void hookAndOtp(ClassLoader cl) {
        Class<?> helper;
        try {
            helper = Class.forName(
                    "org.shadowice.flocke.andotp.Utilities.EncryptionHelper", false, cl);
        } catch (Throwable t) {
            moduleLog("andOTP EncryptionHelper not found: " + t);
            return;
        }
        int i = 0;
        for (Method method : methodsNamed(helper, "decrypt")) {
            final String id = "totpull-andotp-decrypt-" + (i++);
            hook(method, id, chain -> {
                Object result = chain.proceed();
                if (result instanceof byte[]) {
                    HookCore.captureAndOtpVaultBytes((byte[]) result);
                }
                return result;
            });
        }
        try {
            Class<?> activity = Class.forName(
                    "org.shadowice.flocke.andotp.Activities.MainActivity", false, cl);
            int j = 0;
            for (Method method : methodsNamed(activity, "onResume")) {
                final String id = "totpull-andotp-resume-" + (j++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    if (chain.getThisObject() instanceof Context) {
                        HookCore.announceAndOtpIfReady((Context) chain.getThisObject());
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("andOTP onResume hook failed: " + t);
        }
        try {
            Class<?> dbHelper = Class.forName(
                    "org.shadowice.flocke.andotp.Utilities.DatabaseHelper", false, cl);
            int k = 0;
            for (Method method : methodsNamed(dbHelper, "loadDatabase")) {
                final String id = "totpull-andotp-loaddb-" + (k++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    HookCore.captureAndOtpLoadedEntries(result);
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("andOTP DatabaseHelper hook failed: " + t);
        }
    }

    /**
     * FreeOTP 2.0.6 imports otpauth secrets as {@link javax.crypto.spec.SecretKeySpec} then seals
     * them in AndroidKeyStore ({@code KeyProtection.Builder(PURPOSE_SIGN)}). Observe {@code Token}
     * import and {@code Adapter#add} while the raw key bytes still exist.
     */
    private void hookFreeOtp(ClassLoader cl) {
        hookFreeOtpEncryptedKeyDecrypt(cl);
        hookFreeOtpMasterKeyDecrypt(cl);
        hookFreeOtpKeyStoreMasterEntry(cl);
        hookFreeOtpTokenPairMethod(cl, "parse", String.class, "totpull-freeotp-parse-");
        hookFreeOtpTokenPairMethod(cl, "parseUnsafe", String.class, "totpull-freeotp-parse-str-");
        hookFreeOtpTokenPairMethod(cl, "parseUnsafe", Uri.class, "totpull-freeotp-parse-uri-");
        hookFreeOtpTokenPairMethod(cl, "compat", String.class, "totpull-freeotp-compat-");
        try {
            Class<?> adapter = Class.forName("org.fedorahosted.freeotp.main.Adapter", false, cl);
            int i = 0;
            for (Method method : methodsNamed(adapter, "add")) {
                Class<?>[] params = method.getParameterTypes();
                if (params.length != 2
                        || !"javax.crypto.SecretKey".equals(params[0].getName())
                        || !"org.fedorahosted.freeotp.Token".equals(params[1].getName())) {
                    continue;
                }
                final String id = "totpull-freeotp-add-" + (i++);
                hook(method, id, chain -> {
                    List<Object> args = chain.getArgs();
                    Object result = chain.proceed();
                    if (args.size() >= 2) {
                        HookCore.captureFreeOtpImport(args.get(0), args.get(1));
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("FreeOTP Adapter hook failed: " + t);
        }
        try {
            Class<?> activity = Class.forName(
                    "org.fedorahosted.freeotp.main.Activity", false, cl);
            int k = 0;
            for (Method method : methodsNamed(activity, "onResume")) {
                final String id = "totpull-freeotp-resume-" + (k++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    if (chain.getThisObject() instanceof Context) {
                        HookCore.announceFreeOtpIfReady((Context) chain.getThisObject());
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("FreeOTP onResume hook failed: " + t);
        }
    }

    private void hookFreeOtpEncryptedKeyDecrypt(ClassLoader cl) {
        try {
            Class<?> enc = Class.forName(
                    "org.fedorahosted.freeotp.encryptor.EncryptedKey", false, cl);
            int i = 0;
            for (Method method : methodsNamed(enc, "decrypt")) {
                if (method.getParameterTypes().length != 1) {
                    continue;
                }
                final String id = "totpull-freeotp-encryptedkey-" + (i++);
                hook(method, id, chain -> {
                    List<Object> args = chain.getArgs();
                    if (!args.isEmpty() && args.get(0) != null) {
                        HookCore.captureFreeOtpBackupMasterAes(args.get(0));
                    }
                    Object result = chain.proceed();
                    HookCore.captureFreeOtpBackupMasterAes(result);
                    HookCore.captureFreeOtpDecryptedHmacKey(result);
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("FreeOTP EncryptedKey hook failed: " + t);
        }
    }

    private void hookFreeOtpMasterKeyDecrypt(ClassLoader cl) {
        try {
            Class<?> master = Class.forName(
                    "org.fedorahosted.freeotp.encryptor.MasterKey", false, cl);
            for (Method method : methodsNamed(master, "decrypt")) {
                if (method.getParameterTypes().length != 1
                        || !String.class.equals(method.getParameterTypes()[0])) {
                    continue;
                }
                final String id = "totpull-freeotp-masterkey-decrypt";
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    HookCore.captureFreeOtpBackupMasterAes(result);
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("FreeOTP MasterKey hook failed: " + t);
        }
    }

  /** Observes {@code TokenPersistence#provision}/{@code restore} installing the software AES. */
    private void hookFreeOtpKeyStoreMasterEntry(ClassLoader cl) {
        try {
            Class<?> keyStore = java.security.KeyStore.class;
            int i = 0;
            for (Method method : keyStore.getDeclaredMethods()) {
                if (!"setEntry".equals(method.getName())
                        || method.getParameterTypes().length != 3) {
                    continue;
                }
                final String id = "totpull-freeotp-keystore-setentry-" + (i++);
                hook(method, id, chain -> {
                    List<Object> args = chain.getArgs();
                    if (args.size() >= 2
                            && FreeOtpStore.KEYSTORE_MASTER_ALIAS.equals(String.valueOf(args.get(0)))
                            && args.get(1) instanceof java.security.KeyStore.SecretKeyEntry) {
                        java.security.KeyStore.SecretKeyEntry entry =
                                (java.security.KeyStore.SecretKeyEntry) args.get(1);
                        HookCore.captureFreeOtpBackupMasterAes(entry.getSecretKey());
                    }
                    return chain.proceed();
                });
            }
        } catch (Throwable t) {
            moduleLog("FreeOTP KeyStore hook failed: " + t);
        }
    }

    private void hookFreeOtpTokenPairMethod(ClassLoader cl, String methodName,
                                          Class<?> paramType, String idPrefix) {
        try {
            Class<?> token = Class.forName("org.fedorahosted.freeotp.Token", false, cl);
            Method method = token.getDeclaredMethod(methodName, paramType);
            final String id = idPrefix + "0";
            hook(method, id, chain -> {
                Object result = chain.proceed();
                captureFreeOtpPair(result);
                return result;
            });
        } catch (Throwable t) {
            moduleLog("FreeOTP " + methodName + " hook failed: " + t);
        }
    }

    private static void captureFreeOtpPair(Object pair) {
        if (pair == null) {
            return;
        }
        try {
            Method first = pair.getClass().getMethod("first");
            Method second = pair.getClass().getMethod("second");
            HookCore.captureFreeOtpImport(first.invoke(pair), second.invoke(pair));
        } catch (Throwable ignored) {
        }
    }

    /**
     * 2FAS Auth 6.1 opens {@code database-2fas} through zetetic SQLCipher. Capture the Room
     * passphrase from {@code GetDatabaseMasterKey#execute} and live {@code SQLiteDatabase} handles.
     */
    private void hookTwoFas(ClassLoader cl) {
        try {
            Class<?> masterKey = Class.forName(
                    "com.twofasapp.storage.cipher.GetDatabaseMasterKey", false, cl);
            int i = 0;
            for (Method method : methodsNamed(masterKey, "execute")) {
                if (method.getParameterTypes().length != 0) {
                    continue;
                }
                final String id = "totpull-twofas-masterkey-" + (i++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    if (result instanceof String) {
                        HookCore.setTwoFasPassphrase((String) result);
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("2FAS GetDatabaseMasterKey hook failed: " + t);
        }
        try {
            Class<?> factory = Class.forName(
                    "net.zetetic.database.sqlcipher.SupportOpenHelperFactory", false, cl);
            int i = 0;
            for (Constructor<?> ctor : factory.getDeclaredConstructors()) {
                final String id = "totpull-twofas-sqlcipher-factory-" + (i++);
                hookConstructor(ctor, id, chain -> {
                    List<Object> args = chain.getArgs();
                    if (!args.isEmpty() && args.get(0) instanceof byte[]) {
                        HookCore.setTwoFasPassphraseBytes((byte[]) args.get(0));
                    }
                    return chain.proceed();
                });
            }
        } catch (Throwable t) {
            moduleLog("2FAS SupportOpenHelperFactory hook failed: " + t);
        }
        try {
            Class<?> sqlDb = Class.forName(
                    "net.zetetic.database.sqlcipher.SQLiteDatabase", false, cl);
            int i = 0;
            for (Method method : sqlDb.getDeclaredMethods()) {
                if (!"openDatabase".equals(method.getName())
                        || !Modifier.isStatic(method.getModifiers())) {
                    continue;
                }
                final String id = "totpull-twofas-opendb-" + (i++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    List<Object> args = chain.getArgs();
                    if (!args.isEmpty() && args.get(0) instanceof String) {
                        String path = (String) args.get(0);
                        if (io.blockman.totpull.format.TwoFasSqlCipher.pathLooksLikeTwoFas(path)) {
                            HookCore.rememberTwoFasSqlCipherDb(result);
                            if (!HookCore.isTwoFasSqlCipherReadBusy()) {
                                HookCore.captureTwoFasFromSqlCipherDb(result);
                            }
                        }
                    }
                    return result;
                });
            }
            int j = 0;
            for (Method method : methodsNamed(sqlDb, "rawQuery")) {
                final String id = "totpull-twofas-rawquery-" + (j++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    Object db = chain.getThisObject();
                    List<Object> args = chain.getArgs();
                    String sql = args.isEmpty() || !(args.get(0) instanceof String)
                            ? "" : (String) args.get(0);
                    HookCore.rememberTwoFasSqlCipherDb(db);
                    if (sql.contains("local_services") && !HookCore.isTwoFasSqlCipherReadBusy()) {
                        HookCore.captureTwoFasFromSqlCipherDb(db);
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("2FAS SQLCipher database hook failed: " + t);
        }
        try {
            Class<?> activity = Class.forName("com.twofasapp.ui.main.MainActivity", false, cl);
            int k = 0;
            for (Method method : methodsNamed(activity, "onResume")) {
                final String id = "totpull-twofas-resume-" + (k++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    if (chain.getThisObject() instanceof Context) {
                        HookCore.announceTwoFasIfReady((Context) chain.getThisObject());
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("2FAS onResume hook failed: " + t);
        }
    }

    private void hookConstructor(Constructor<?> ctor, String id, Hooker hooker) {
        try {
            handles.add(module.hook(ctor)
                    .setId(id)
                    .setExceptionMode(ExceptionMode.PASSTHROUGH)
                    .intercept(hooker));
        } catch (Throwable t) {
            moduleLog("hook " + id + " failed: " + t);
        }
    }

    /**
     * Bitwarden vault decryption flows through Kotlin {@code suspend} methods on
     * {@code com.bitwarden.sdk.CiphersClient}; hooking those sees {@code COROUTINE_SUSPENDED}.
     * Modern Bitwarden (2025+) decrypts the entire vault list into
     * {@code com.bitwarden.vault.DecryptCipherListResult} / {@code CipherListView} (whose
     * {@code CipherListViewType$Login -> LoginListView} carries the decrypted {@code totp}
     * secret), and only builds full {@code CipherView} objects when a single item is opened.
     * Hook both the list-level and single-item materialization paths.
     */
    private void hookBitwarden(ClassLoader cl) {
        hookBitwardenFfiFactories(cl,
                "com.bitwarden.vault.DecryptCipherListResult",
                HookCore::captureBitwardenDecryptResult,
                "com.bitwarden.vault.FfiConverterTypeDecryptCipherListResult");
        hookBitwardenConstructors(cl,
                "com.bitwarden.vault.DecryptCipherListResult",
                "totpull-bitwarden-decryptlist",
                HookCore::captureBitwardenDecryptResult);

        hookBitwardenFfiFactories(cl,
                "com.bitwarden.vault.DecryptCipherResult",
                HookCore::captureBitwardenDecryptResult,
                "com.bitwarden.vault.FfiConverterTypeDecryptCipherResult");
        hookBitwardenConstructors(cl,
                "com.bitwarden.vault.DecryptCipherResult",
                "totpull-bitwarden-decryptresult",
                HookCore::captureBitwardenDecryptResult);

        hookBitwardenFfiFactories(cl,
                "com.bitwarden.vault.CipherListView",
                HookCore::captureBitwardenCipherListView,
                "com.bitwarden.vault.FfiConverterTypeCipherListView");
        hookBitwardenConstructors(cl,
                "com.bitwarden.vault.CipherListView",
                "totpull-bitwarden-cipherlistview",
                HookCore::captureBitwardenCipherListView);

        hookBitwardenFfiFactories(cl,
                "com.bitwarden.vault.CipherView",
                HookCore::captureBitwardenCipherView,
                "com.bitwarden.vault.FfiConverterTypeCipherView",
                "com.bitwarden.sdk.FfiConverterTypeCipherView");
        try {
            Class<?> wrapper = Class.forName("com.bitwarden.sdk.CipherViewWrapper", false, cl);
            int w = 0;
            for (Method method : wrapper.getDeclaredMethods()) {
                if (method.getParameterCount() != 0
                        || !"com.bitwarden.vault.CipherView".equals(method.getReturnType().getName())) {
                    continue;
                }
                final String id = "totpull-bitwarden-wrapper-" + method.getName() + "-" + (w++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    HookCore.captureBitwardenCipherView(result);
                    return result;
                });
            }
            if (w > 0) {
                moduleLog("Bitwarden CipherViewWrapper hooks=" + w);
            }
        } catch (Throwable t) {
            moduleLog("Bitwarden CipherViewWrapper hook failed: " + t);
        }
        hookBitwardenConstructors(cl,
                "com.bitwarden.vault.CipherView",
                "totpull-bitwarden-cipherview",
                HookCore::captureBitwardenCipherView);
        try {
            Class<?> activity = Class.forName("com.x8bit.bitwarden.MainActivity", false, cl);
            int j = 0;
            for (Method method : methodsNamed(activity, "onResume")) {
                final String id = "totpull-bitwarden-resume-" + (j++);
                hook(method, id, chain -> {
                    Object result = chain.proceed();
                    if (chain.getThisObject() instanceof Context) {
                        HookCore.announceBitwardenIfReady((Context) chain.getThisObject());
                    }
                    return result;
                });
            }
        } catch (Throwable t) {
            moduleLog("Bitwarden onResume hook failed: " + t);
        }
    }

    /**
     * Uniffi may materialize vault views through FFI {@code read}/{@code lift} without a
     * reliably hookable Java constructor entry; hook those factories as well.
     */
    private void hookBitwardenFfiFactories(
            ClassLoader cl,
            String returnTypeName,
            java.util.function.Consumer<Object> sink,
            String... classNames) {
        for (String className : classNames) {
            try {
                Class<?> ffi = Class.forName(className, false, cl);
                int n = 0;
                for (Method method : ffi.getDeclaredMethods()) {
                    if (method.getParameterCount() != 1
                            || !returnTypeName.equals(method.getReturnType().getName())) {
                        continue;
                    }
                    String mn = method.getName();
                    if (!"read".equals(mn) && !"lift".equals(mn) && !"liftFromRustBuffer".equals(mn)) {
                        continue;
                    }
                    final String id = "totpull-bitwarden-ffi-" + className + "-" + mn + "-" + (n++);
                    hook(method, id, chain -> {
                        Object result = chain.proceed();
                        sink.accept(result);
                        return result;
                    });
                }
                if (n > 0) {
                    moduleLog("Bitwarden FFI hooks " + className + "=" + n);
                }
            } catch (Throwable t) {
                moduleLog("Bitwarden FFI hook " + className + " failed: " + t);
            }
        }
    }

    private void hookBitwardenConstructors(
            ClassLoader cl,
            String className,
            String idPrefix,
            java.util.function.Consumer<Object> sink) {
        try {
            Class<?> target = Class.forName(className, false, cl);
            int i = 0;
            for (Constructor<?> ctor : target.getDeclaredConstructors()) {
                final String id = idPrefix + "-" + ctor.getParameterCount() + "-" + (i++);
                hookConstructor(ctor, id, chain -> {
                    Object result = chain.proceed();
                    Object created = result != null ? result : chain.getThisObject();
                    sink.accept(created);
                    return result;
                });
            }
            if (i > 0) {
                moduleLog("Bitwarden ctor hooks " + className + "=" + i);
            }
        } catch (Throwable t) {
            moduleLog("Bitwarden ctor hook " + className + " failed: " + t);
        }
    }

    private void inspectCipher(Object result, List<Object> args) {
        if (result instanceof byte[]) {
            HookCore.captureAegisVaultBytes((byte[]) result);
            return;
        }
        if (args == null) {
            return;
        }
        for (Object arg : args) {
            if (arg instanceof byte[]) {
                HookCore.captureAegisVaultBytes((byte[]) arg);
            } else if (arg instanceof ByteBuffer) {
                ByteBuffer copy = ((ByteBuffer) arg).duplicate();
                copy.clear();
                byte[] bytes = new byte[copy.remaining()];
                copy.get(bytes);
                HookCore.captureAegisVaultBytes(bytes);
            }
        }
    }

    private void hook(Method method, String id, Hooker hooker) {
        try {
            handles.add(module.hook(method)
                    .setId(id)
                    .setExceptionMode(ExceptionMode.PASSTHROUGH)
                    .intercept(hooker));
        } catch (Throwable t) {
            moduleLog("hook " + id + " failed: " + t);
        }
    }

    private static List<Method> methodsNamed(Class<?> type, String name) {
        List<Method> result = new ArrayList<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                if (method.getName().equals(name)) {
                    result.add(method);
                }
            }
        }
        return result;
    }

    static boolean isTargetPackage(String pkg) {
        return RIOT.equals(pkg) || STEAM.equals(pkg) || GA.equals(pkg)
                || AEGIS.equals(pkg) || AZURE.equals(pkg)
                || FREEOTP.equals(pkg) || FREEOTP_PLUS.equals(pkg)
                || TWOFAS.equals(pkg) || AUTHY.equals(pkg) || ANDOTP.equals(pkg)
                || STRATUM.equals(pkg)
                || BITWARDEN_AUTH.equals(pkg)
                || BITWARDEN.equals(pkg);
    }

    public static String targetLabel(String pkg) {
        return label(pkg);
    }

    private static String label(String pkg) {
        if (RIOT.equals(pkg)) return "Riot Mobile";
        if (STEAM.equals(pkg)) return "Steam";
        if (GA.equals(pkg)) return "Google Authenticator";
        if (AEGIS.equals(pkg)) return "Aegis";
        if (AZURE.equals(pkg)) return "Microsoft Authenticator";
        if (FREEOTP.equals(pkg)) return "FreeOTP";
        if (FREEOTP_PLUS.equals(pkg)) return "FreeOTP+";
        if (TWOFAS.equals(pkg)) return "2FAS";
        if (AUTHY.equals(pkg)) return "Authy";
        if (ANDOTP.equals(pkg)) return "andOTP";
        if (STRATUM.equals(pkg)) return "Stratum";
        if (BITWARDEN_AUTH.equals(pkg)) return "Bitwarden Authenticator";
        if (BITWARDEN.equals(pkg)) return "Bitwarden";
        return pkg;
    }

    private void moduleLog(String msg) {
        module.log(Log.INFO, TAG, msg);
    }
}
