package io.blockman.totpull;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import io.blockman.totpull.backup.AutoBackupManager;
import io.blockman.totpull.ui.UiBridge;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** Seeds {@link AppStrings} so model/parser classes can resolve localized strings. */
public class App extends Application {
    private static final String TAG = "TOTPull";

    @Override
    public void onCreate() {
        super.onCreate();
        AppStrings.init(this);
        Capabilities.initShell();
        AutoBackupManager.INSTANCE.reschedule(this);
        // LSPosed rejects self-hooking, so module readiness cannot come from injecting this
        // process. The framework instead delivers an XposedService binder through our provider.
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(XposedService service) {
                HookStatus.onServiceBind(service);
                ProbeRound.syncLocale(service, LocaleHelper.current(App.this));
                Capabilities.setModuleReady(App.this, Boolean.TRUE);
                new Handler(Looper.getMainLooper()).post(() -> {
                    UiBridge.INSTANCE.setModuleReady(Boolean.TRUE);
                    UiBridge.INSTANCE.refreshInfo();
                });
                Log.i(TAG, "XposedService bound: api=" + service.getApiVersion()
                        + " framework=" + service.getFrameworkName()
                        + " scoped=" + HookStatus.getScopedPackages().size());
            }

            @Override
            public void onServiceDied(XposedService service) {
                HookStatus.onServiceDied(service);
                new Handler(Looper.getMainLooper()).post(UiBridge.INSTANCE::refreshInfo);
            }
        });
    }
}
