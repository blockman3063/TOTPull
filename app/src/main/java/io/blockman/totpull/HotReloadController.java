package io.blockman.totpull;

import android.content.Context;

import io.blockman.totpull.ui.MainActivity;
import io.blockman.totpull.ui.UiBridge;

/**
 * One-tap hot reload entry for {@link MainActivity}: re-probes root and framework scope, reloads
 * the vault, clears probe caches, and broadcasts to every scoped target app.
 */
public final class HotReloadController {

    private final MainActivity activity;

    public HotReloadController(MainActivity activity) {
        this.activity = activity;
    }

    /** Runs off the main thread; repaints settings and the codes list on completion. */
    public void perform() {
        Context app = activity.getApplicationContext();
        activity.onCancelPendingProbe();
        HotReloadManager.clearInAppProbeCaches(app);
        UiBridge.INSTANCE.setRootDetecting(true);
        new Thread(() -> {
            HotReloadManager.HotReloadResult result = null;
            try {
                Capabilities.detectRoot(app);
                activity.refreshModuleStateForHotReload();
                result = HotReloadManager.sendAndCollectAcks(app);
            } finally {
                HotReloadManager.HotReloadResult finalResult = result;
                activity.runOnUiThread(() -> {
                    activity.syncModuleReadyFromHookStatusForHotReload();
                    activity.reloadVaultForHotReload();
                    UiBridge.INSTANCE.setRootDetecting(false);
                    UiBridge.INSTANCE.refreshInfo();
                    activity.toastForHotReloadDone(finalResult);
                });
            }
        }, "totpull-hot-reload").start();
    }
}