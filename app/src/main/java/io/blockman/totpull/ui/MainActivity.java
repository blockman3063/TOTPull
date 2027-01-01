package io.blockman.totpull.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import io.blockman.totpull.Capabilities;
import io.blockman.totpull.HookStatus;
import io.blockman.totpull.HotReloadController;
import io.blockman.totpull.HotReloadManager;
import io.blockman.totpull.ProbeReceiver;
import io.blockman.totpull.ProbeResultGate;
import io.blockman.totpull.ProbeRound;
import io.blockman.totpull.R;
import io.blockman.totpull.ScopeActionHelper;
import io.github.libxposed.service.XposedService;
import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;
import io.blockman.totpull.TotpStore;
import io.blockman.totpull.TrashEntry;
import io.blockman.totpull.TrashStore;
import io.blockman.totpull.backup.AutoBackupManager;
import io.blockman.totpull.backup.AutoBackupPolicy;
import io.blockman.totpull.backup.AutoBackupPrefs;
import io.blockman.totpull.icons.DownloadProgress;
import io.blockman.totpull.icons.DownloadStage;
import io.blockman.totpull.icons.IconPackManager;
import io.blockman.totpull.icons.UpdateCheckResult;
import io.blockman.totpull.icons.UpdateCheckState;
import io.blockman.totpull.format.AegisVault;
import io.blockman.totpull.format.AndOtpStore;
import io.blockman.totpull.format.AuthyStore;
import io.blockman.totpull.format.ExportEngine;
import io.blockman.totpull.format.FreeOtpStore;
import io.blockman.totpull.format.ImportEngine;
import io.blockman.totpull.format.TotpullBackup;
import io.blockman.totpull.format.TwoFasStore;
import io.blockman.totpull.format.TwoFasVault;

/**
 * All business logic lives here; every piece of UI is Compose (see CodesScreen.kt) and talks
 * back through {@link UiBridge.Host}. The activity no longer owns any views of its own.
 */
public class MainActivity extends AppCompatActivity implements UiBridge.Host {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(io.blockman.totpull.LocaleHelper.wrap(base));
    }

    /** Optional extras so an extractor can stamp the originating app onto the entry. */
    public static final String EXTRA_SOURCE_PACKAGE = "source_package";
    public static final String EXTRA_SOURCE_LABEL = "source_label";

    private static final int REQ_OPEN_FILE = 1001;
    /** Asked right before we leave for the source app, so the answer can call us back. */
    private static final int REQ_NOTIFY = 1002;
    /** EditGroupActivity answered: re-import that source group. */
    private static final int REQ_EDIT_GROUP = 1003;

    private static final int REQ_SCAN = 1004;
    private static final int REQ_SAVE_FILE = 1005;
    private static final int REQ_OPEN_TREE = 1006;

    /** Broadcast exchanged with the Xposed module running inside the source app. */
    static final String ACTION_PROBE = "io.blockman.totpull.action.PROBE";
    static final String ACTION_RESULT = "io.blockman.totpull.action.RESULT";
    static final String ACTION_ROUND_DONE = ProbeReceiver.ACTION_ROUND_DONE;

    /** Retry schedule while the source app boots up; all of them fire only if still waiting. */
    private static final int[] PROBE_RETRY_MS = {1200, 3000, 5500, 9000};
    private static final Object PROBE_RETRY_TOKEN = new Object();

    /** How long a round stays open before the UI calls it a timeout. */
    private static final long PROBE_TIMEOUT_MS = 60_000L;

    /**
     * Apps we know how to pull codes out of. Each entry needs a matching extractor on the module
     * side; the module answers with a ready-made otpauth URI so this side stays format-agnostic.
     */
    private static final String AEGIS_PACKAGE = "com.beemdevelopment.aegis";
    private static final String AZURE_PACKAGE = "com.azure.authenticator";
    private static final String FREEOTP_PACKAGE = "org.fedorahosted.freeotp";
    private static final String FREEOTP_PLUS_PACKAGE = "org.liberty.android.freeotpplus";
    private static final String TWOFAS_PACKAGE = "com.twofasapp";
    private static final String AUTHY_PACKAGE = "com.authy.authy";
    private static final String ANDOTP_PACKAGE = "org.shadowice.flocke.andotp";
    private static final String STRATUM_PACKAGE = Capabilities.STRATUM_PACKAGE;
    private static final String BITWARDEN_AUTH_PACKAGE = Capabilities.BITWARDEN_AUTH_PACKAGE;
    private static final String BITWARDEN_PACKAGE = Capabilities.BITWARDEN_PACKAGE;

    static final ExtractTarget[] EXTRACT_TARGETS = {
            new ExtractTarget("com.valvesoftware.android.steam.community", "Steam",
                    ExtractTargetCategory.NON_OTP_MANAGER),
            new ExtractTarget("com.riotgames.mobile.leagueconnect", "Riot Mobile",
                    ExtractTargetCategory.NON_OTP_MANAGER),
            new ExtractTarget("com.google.android.apps.authenticator2", "Google Authenticator",
                    ExtractTargetCategory.LIMITED_EXPORT),
            new ExtractTarget(AUTHY_PACKAGE, "Authy", ExtractTargetCategory.LIMITED_EXPORT),
            new ExtractTarget(AZURE_PACKAGE, "Microsoft Authenticator",
                    ExtractTargetCategory.LIMITED_EXPORT),
            new ExtractTarget(FREEOTP_PACKAGE, "FreeOTP", ExtractTargetCategory.LIMITED_EXPORT),
            new ExtractTarget(TWOFAS_PACKAGE, "2FAS", ExtractTargetCategory.EXPORTABLE),
            new ExtractTarget(AEGIS_PACKAGE, "Aegis", ExtractTargetCategory.EXPORTABLE),
            new ExtractTarget(ANDOTP_PACKAGE, "andOTP", ExtractTargetCategory.EXPORTABLE),
            new ExtractTarget(BITWARDEN_PACKAGE, R.string.extract_bitwarden,
                    ExtractTargetCategory.EXPORTABLE),
            new ExtractTarget(BITWARDEN_AUTH_PACKAGE, R.string.extract_bitwarden_authenticator,
                    ExtractTargetCategory.EXPORTABLE),
            new ExtractTarget(FREEOTP_PLUS_PACKAGE, "FreeOTP+", ExtractTargetCategory.EXPORTABLE),
            new ExtractTarget(STRATUM_PACKAGE, "Stratum", ExtractTargetCategory.EXPORTABLE),
    };

    /** Package names of {@link #EXTRACT_TARGETS}, for the target-list parity unit test. */
    public static String[] extractTargetPackages() {
        String[] out = new String[EXTRACT_TARGETS.length];
        for (int i = 0; i < EXTRACT_TARGETS.length; i++) {
            out[i] = EXTRACT_TARGETS[i].packageName;
        }
        return out;
    }

    static final class ExtractTarget {
        final String packageName;
        final String label;
        final int labelRes;
        final ExtractTargetCategory category;

        ExtractTarget(String packageName, String label, ExtractTargetCategory category) {
            this(packageName, label, 0, category);
        }

        ExtractTarget(String packageName, int labelRes, ExtractTargetCategory category) {
            this(packageName, "", labelRes, category);
        }

        private ExtractTarget(String packageName, String label, int labelRes,
                ExtractTargetCategory category) {
            this.packageName = packageName;
            this.label = label;
            this.labelRes = labelRes;
            this.category = category;
        }

        /** Resolved display name; use this everywhere instead of the raw field. */
        String label(Activity activity) {
            return labelRes == 0 ? label : activity.getString(labelRes);
        }
    }

    private TotpStore _store;
    private TrashStore _trash;
    private final List<TotpEntry> _entries = new ArrayList<>();

    /** Pending undo payload; only one banner is live at a time. */
    private List<DeletedSlot> _undoDeleted;
    private String _undoHotpId;
    private long _undoHotpPreviousCounter;
    private long _undoToken;

    /** Filename of the in-flight SAF export, used to stamp encrypted .totpull backups. */
    private String _pendingSaveFilename;
    private boolean _pendingEncryptedTotpull;

    /** Mirrors UiBridge.tab; only read here to know whether the info page is in front. */
    private int _tab;

    /** Non-null while we are waiting for the module to answer a probe. */
    private ExtractTarget _pendingProbe;
    /** null = not yet determined, TRUE = the module has usable data, FALSE = it does not. */
    private Boolean _moduleReady = null;

    /**
     * Minimum gap between automatic root checks while root is missing. Short, because coming back
     * from the root manager with a fresh grant has to be noticed right away.
     */
    private static final long ROOT_REFRESH_MS = 3_000L;

    /**
     * Elapsed-realtime of the last root answer, 0 when this process has none yet. Static so that
     * recreating the activity (theme, language) does not ask the root manager again.
     */
    private static volatile long _lastRootAttempt;
    private static final AtomicBoolean _rootChecking = new AtomicBoolean();

    /** The source app needed a restart to load the module and we had no root to do it. */
    private volatile boolean _restartAdvised;

    /** Package and round timestamp of the in-flight (or just-finished) import, for ROUND_DONE. */
    private String _lastProbePackage;
    private long _lastProbeRoundId;

    /** Keeps the "vault is unreadable" warning to once per process. */
    private boolean _vaultWarnShown;

    /** Set immediately before explicit locale-switch recreate() so onStop() does not lock. */
    private boolean recreatingForLocale = false;

    private final Handler _handler = new Handler(Looper.getMainLooper());

    /** Pending file body for SAF ACTION_CREATE_DOCUMENT export save. */
    private String _pendingSaveContent;

    /** Warnings collected while parsing a snapshot / root import batch. */
    private List<String> _pendingImportWarnings;

    /** scrypt can take seconds; never run it on the main thread. */
    private final ExecutorService _importIo = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppPrefs.nightMode(this));
        super.onCreate(savedInstanceState);

        _store = new TotpStore(this);
        _trash = new TrashStore(this);
        _trash.purgeExpired();
        // One-off repair of legacy Google Authenticator secrets, before the list is built.
        _store.migrateCanonicalSecrets();

        // Restored before the first composition so the list does not flash the default order.
        UiBridge.INSTANCE.setSortMode(ListPrefs.sortMode(this));
        UiBridge.INSTANCE.setSortDescending(ListPrefs.sortDescending(this));
        UiBridge.INSTANCE.setGroupMode(ListPrefs.groupMode(this));
        UiBridge.INSTANCE.getCollapsed().clear();
        UiBridge.INSTANCE.getCollapsed().addAll(ListPrefs.collapsedSections(this));

        UiBridge.INSTANCE.setThemeMode(AppPrefs.themeMode(this));
        UiBridge.INSTANCE.setDynamicColor(AppPrefs.dynamicColor(this));
        UiBridge.INSTANCE.setAmoledDark(AppPrefs.amoledDark(this));
        UiBridge.INSTANCE.setHideCodes(AppPrefs.hideCodes(this));
        UiBridge.INSTANCE.setNextCodePreview(AppPrefs.nextCodePreview(this));
        UiBridge.INSTANCE.setSecureScreen(AppPrefs.secureScreen(this));
        UiBridge.INSTANCE.setHapticFeedback(AppPrefs.hapticFeedback(this));
        AppLockManager.INSTANCE.load(this);
        UiBridge.INSTANCE.setAppLockBiometric(AppPrefs.appLockBiometric(this));
        UiBridge.INSTANCE.setLastEncryptedBackupAt(AppPrefs.lastEncryptedBackupAt(this));
        UiBridge.INSTANCE.notifyAutoBackupChanged();
        io.blockman.totpull.icons.IconPackManager.INSTANCE.publish(this);
        syncAutoBackupEnabled();
        AutoBackupManager.INSTANCE.reschedule(this);
        UiBridge.INSTANCE.getOnboardingDismissed().setValue(AppPrefs.onboardingDismissed(this));
        cleanupShareQrCache();
        AppLockManager.INSTANCE.handleUiColdStart(this);
        if (AppLockManager.INSTANCE.isLocked()) {
            UiBridge.INSTANCE.setVaultLocked(true);
        }

        // Swaps the View layout for Compose and binds this activity as the UiBridge.Host.
        AppUiKt.installUi(this, this);
        // Apply FLAG_SECURE after Compose/back-dispatcher setup so a cold-start clearFlags()
        // cannot race ViewRootImpl attach / OnBackInvokedCallback registration.
        applySecureScreen(AppPrefs.secureScreen(this));
        PredictiveBackWindow.refreshProgressDispatch(getWindow());

        // Module readiness survives restarts; a live XposedService bind also proves it immediately.
        _moduleReady = Capabilities.cachedModuleReady(this);
        UiBridge.INSTANCE.setModuleReady(_moduleReady);
        syncModuleReadyFromHookStatus();
        UiBridge.INSTANCE.setSetupDone(Capabilities.isSetupDone(this));
        reload();
        refreshBackupReminder();
        boolean replayActive = Boolean.TRUE.equals(
                UiBridge.INSTANCE.getOnboardingReplayActive().getValue());
        boolean showGuide = replayActive || OnboardingPolicy.INSTANCE.shouldShowFirstLaunchGuide(
                AppPrefs.firstLaunchGuideDone(this), !_entries.isEmpty(), Capabilities.isSetupDone(this));
        UiBridge.INSTANCE.getShowFirstLaunchGuide().setValue(showGuide);

        handleIntent(getIntent());

        if (!showGuide && !Capabilities.isSetupDone(this)) {
            _handler.postDelayed(this::startFirstRun, 350);
        }
    }

    // ------------------------------------------------------------------ UiBridge.Host

    @Override
    public List<TotpEntry> entries() {
        return _entries;
    }

    @Override
    public void onEntryTap(TotpEntry entry) {
        onEntryClicked(entry);
    }

    @Override
    public void onEntryEdit(TotpEntry entry) {
        // Straight into the editor - no intermediate menu. Delete lives in the editor.
        openEditor(entry.id);
    }

    @Override
    public void onEntryShareMenu(TotpEntry entry) {
        showEntryMenu(entry);
    }

    @Override
    public void onGroupEdit(String packageName) {
        Intent intent = new Intent(this, EditGroupActivity.class);
        intent.putExtra(EditGroupActivity.EXTRA_PACKAGE, packageName == null ? "" : packageName);
        AppLockManager.INSTANCE.suppressNextBackgroundLock();
        startActivityForResult(intent, REQ_EDIT_GROUP);
    }

    @Override
    public void onAdd() {
        // The Compose dock opens the Import sheet directly.
    }

    @Override
    public void onTabChanged(int tab) {
        _tab = tab;
        if (tab == 1) {
            refreshRootIfDue();
        }
    }

    private void commitSort(String mode, boolean descending) {
        UiBridge.INSTANCE.setSortMode(mode);
        UiBridge.INSTANCE.setSortDescending(descending);
        ListPrefs.setSortMode(this, mode);
        ListPrefs.setSortDescending(this, descending);
    }

    @Override
    public void moveEntry(TotpEntry entry, TotpEntry target) {
        int from = _entries.indexOf(entry);
        int to = _entries.indexOf(target);
        if (from < 0 || to < 0 || from == to) {
            return;
        }
        boolean down = to > from;
        _entries.remove(from);
        int insertAt = _entries.indexOf(target);
        if (insertAt < 0) {
            // Target vanished mid-drag; put the entry back where it was.
            _entries.add(Math.min(from, _entries.size()), entry);
            UiBridge.INSTANCE.notifyDataChanged();
            return;
        }
        // Moving down: land right after the target (its index shifted up by the removal).
        // Moving up: land right on it.
        int landedAt = down ? insertAt + 1 : insertAt;
        _entries.add(landedAt, entry);
        Log.i("UITouch", "move " + from + " -> " + landedAt);
        UiBridge.INSTANCE.notifyDataChanged();
    }

    /** The vault stores entries as one list; the display order follows it. */
    @Override
    public void persistOrder() {
        _store.save(_entries);
    }

    @Override
    public void onReorderBlocked() {
        toast(getString(R.string.sort_drag_paused));
    }

    /**
     * Rewrites the vault into the order the codes page would show with the current sort
     * and grouping, ignoring search and filters, then switches to custom so the result
     * can be drag-adjusted. Unsupported entries stay at the end, still in the vault.
     */
    @Override
    public void applyDisplayedOrder() {
        if (UiBridge.SORT_CUSTOM.equals(UiBridge.INSTANCE.readSortMode())) {
            toast(getString(R.string.apply_order_already));
            return;
        }
        List<TotpEntry> ordered = CodesOrder.displayOrder(
                _entries,
                UiBridge.INSTANCE.readSortMode(),
                UiBridge.INSTANCE.readSortDescending(),
                UiBridge.INSTANCE.readGroupMode());
        List<TotpEntry> next = new ArrayList<>(ordered);
        for (TotpEntry entry : _entries) {
            if (!entry.isSupported()) {
                next.add(entry);
            }
        }
        if (!_store.save(next)) {
            toast(getString(R.string.probe_save_failed));
            return;
        }
        _entries.clear();
        _entries.addAll(next);
        commitSort(UiBridge.SORT_CUSTOM, false);
        UiBridge.INSTANCE.notifyDataChanged();
        toast(getString(R.string.apply_order_done));
    }

    @Override
    public void onFolderEdit(String folderName) {
        String current = folderName == null ? "" : folderName.trim();
        int count = 0;
        for (TotpEntry entry : _entries) {
            if (folderOf(entry).equals(current)) {
                count++;
            }
        }
        if (count == 0) {
            return;
        }
        UiBridge.INSTANCE.requestFolderRename(new FolderRenameRequest(
                current,
                current.isEmpty(),
                to -> renameFolder(current, to == null ? "" : to.trim()),
                () -> { /* cancelled */ }
        ));
    }

    /** Moves every entry in {@code from} into {@code to}. An existing {@code to} absorbs them. */
    private void renameFolder(String from, String to) {
        if (from.equals(to)) {
            return;
        }
        boolean merged = false;
        if (!to.isEmpty()) {
            for (TotpEntry entry : _entries) {
                if (to.equals(folderOf(entry))) {
                    merged = true;
                    break;
                }
            }
        }
        for (TotpEntry entry : _entries) {
            if (from.equals(folderOf(entry))) {
                entry.group = to;
            }
        }
        if (!_store.save(_entries)) {
            reload();
            toast(getString(R.string.probe_save_failed));
            return;
        }
        UiBridge.INSTANCE.notifyDataChanged();
        if (merged) {
            toast(getString(R.string.folder_merged));
        }
    }

    private static String folderOf(TotpEntry entry) {
        return entry.group == null ? "" : entry.group.trim();
    }

    @Override
    public void onFastPathChanged(boolean enabled) {
        Capabilities.setFastPathEnabled(this, enabled);
    }

    @Override
    public void onRedetectRoot() {
        checkRoot(true);
    }

    @Override
    public void onRequestModuleScope() {
        if (UiBridge.INSTANCE.getScopeActionBusy().getValue()) {
            return;
        }
        XposedService service = HookStatus.SERVICE;
        if (service == null) {
            toast(getString(R.string.scope_service_unbound));
            return;
        }
        Set<String> installed = installedModuleTargets();
        Set<String> scoped = HookStatus.getScopedPackages();
        List<String> missing = ScopeActionHelper.packagesMissingScope(installed, scoped);
        if (missing.isEmpty()) {
            toast(getString(R.string.scope_all_scoped));
            return;
        }
        UiBridge.INSTANCE.setScopeActionBusy(true);
        try {
            boolean sent = HookStatus.requestScopeForPackages(missing, new XposedService.OnScopeEventListener() {
                @Override
                public void onScopeRequestApproved(List<String> approved) {
                    runOnUiThread(() -> {
                        UiBridge.INSTANCE.setScopeActionBusy(false);
                        refreshInfo();
                        int count = approved != null ? approved.size() : missing.size();
                        toast(getString(R.string.scope_request_ok, count));
                    });
                }

                @Override
                public void onScopeRequestFailed(String message) {
                    runOnUiThread(() -> {
                        UiBridge.INSTANCE.setScopeActionBusy(false);
                        refreshInfo();
                        String detail = message == null || message.isEmpty()
                                ? getString(R.string.scope_request_failed_generic)
                                : message;
                        toast(getString(R.string.scope_request_failed, detail));
                    });
                }
            });
            if (!sent) {
                UiBridge.INSTANCE.setScopeActionBusy(false);
                toast(getString(R.string.scope_service_unbound));
            }
        } catch (Throwable t) {
            UiBridge.INSTANCE.setScopeActionBusy(false);
            Log.w("TOTPull", "requestScope failed", t);
            toast(getString(R.string.scope_service_unbound));
        }
    }

    @Override
    public void onRequestSingleScope(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return;
        }
        if (UiBridge.INSTANCE.getScopeActionBusy().getValue()) {
            return;
        }
        if (HookStatus.SERVICE == null) {
            toast(getString(R.string.scope_service_unbound));
            return;
        }
        if (HookStatus.isPackageInScope(packageName)) {
            refreshInfo();
            toast(getString(R.string.scope_request_one_already, labelForPackage(packageName)));
            return;
        }
        final String label = labelForPackage(packageName);
        UiBridge.INSTANCE.setScopeActionBusy(true);
        try {
            boolean sent = HookStatus.requestScopeForPackages(
                    Collections.singletonList(packageName),
                    new XposedService.OnScopeEventListener() {
                        @Override
                        public void onScopeRequestApproved(List<String> approved) {
                            runOnUiThread(() -> {
                                UiBridge.INSTANCE.setScopeActionBusy(false);
                                refreshInfo();
                                toast(getString(R.string.scope_request_one_ok, label));
                            });
                        }

                        @Override
                        public void onScopeRequestFailed(String message) {
                            runOnUiThread(() -> {
                                UiBridge.INSTANCE.setScopeActionBusy(false);
                                refreshInfo();
                                String detail = message == null || message.isEmpty()
                                        ? getString(R.string.scope_request_failed_generic)
                                        : message;
                                toast(getString(R.string.scope_request_failed, detail));
                            });
                        }
                    });
            if (!sent) {
                UiBridge.INSTANCE.setScopeActionBusy(false);
                toast(getString(R.string.scope_service_unbound));
            }
        } catch (Throwable t) {
            UiBridge.INSTANCE.setScopeActionBusy(false);
            Log.w("TOTPull", "requestScope failed", t);
            toast(getString(R.string.scope_service_unbound));
        }
    }

    @Override
    public void onRemoveSingleScope(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return;
        }
        if (HookStatus.SERVICE == null) {
            toast(getString(R.string.scope_service_unbound));
            return;
        }
        String label = labelForPackage(packageName);
        if (!HookStatus.removeScopeForPackage(packageName)) {
            toast(getString(R.string.scope_remove_one_failed, label));
            refreshInfo();
            return;
        }
        refreshInfo();
        toast(getString(R.string.scope_remove_one_ok, label));
    }

    @Override
    public void onDownloadIconPack() {
        DownloadProgress current = UiBridge.INSTANCE.getIconPackDownloadProgress().getValue();
        if (current != null && current.getStage() != DownloadStage.IDLE) {
            return;
        }
        UiBridge.INSTANCE.getIconPackDownloadProgress().setValue(
                new DownloadProgress(DownloadStage.DOWNLOADING, 0L, -1L));
        new Thread(() -> {
            IconPackManager.ImportResult result = IconPackManager.INSTANCE.downloadOfficialPack(
                    this, progress -> {
                        runOnUiThread(() ->
                                UiBridge.INSTANCE.getIconPackDownloadProgress().setValue(progress));
                        return kotlin.Unit.INSTANCE;
                    });
            runOnUiThread(() -> {
                UiBridge.INSTANCE.getIconPackDownloadProgress().setValue(new DownloadProgress());
                if (result != null && result.getOk()) {
                    if (result.getAlreadyUpToDate()) {
                        toast(getString(R.string.icon_pack_skip_download));
                    } else if (result.getUpdatedFromVersion() != null
                            && !result.getUpdatedFromVersion().isEmpty()) {
                        toast(getString(R.string.icon_pack_updated));
                    } else {
                        toast(getString(R.string.icon_pack_installed));
                    }
                } else {
                    toast(getString(R.string.icon_pack_download_failed));
                }
            });
        }, "icon-pack-download").start();
    }

    @Override
    public void onCheckIconPackUpdate() {
        UpdateCheckResult current = UiBridge.INSTANCE.getIconPackCheckResult().getValue();
        if (current != null && current.getState() == UpdateCheckState.CHECKING) {
            return;
        }
        DownloadProgress download = UiBridge.INSTANCE.getIconPackDownloadProgress().getValue();
        if (download != null && download.getStage() != DownloadStage.IDLE) {
            return;
        }
        UiBridge.INSTANCE.getIconPackCheckResult().setValue(
                new UpdateCheckResult(
                        UpdateCheckState.CHECKING, "", "", "", "",
                        IconPackManager.OFFICIAL_PACK_URL, ""));
        new Thread(() -> {
            UpdateCheckResult result = IconPackManager.INSTANCE.checkOfficialPackUpdate(this);
            runOnUiThread(() -> {
                UiBridge.INSTANCE.getIconPackCheckResult().setValue(result);
                if (result == null) {
                    toast(getString(R.string.icon_pack_check_failed));
                    return;
                }
                UpdateCheckState state = result.getState();
                if (state == UpdateCheckState.UP_TO_DATE) {
                    toast(iconPackUpToDateMessage(result));
                } else if (state == UpdateCheckState.UPDATE_AVAILABLE) {
                    String remote = result.getRemoteVersion();
                    if (remote == null || remote.isEmpty()) {
                        remote = result.getRemoteSha256();
                    }
                    toast(getString(R.string.icon_pack_update_available, remote));
                } else if (state == UpdateCheckState.NOT_INSTALLED) {
                    toast(getString(R.string.icon_pack_status_none));
                } else {
                    String detail = result.getError();
                    if (detail == null || detail.isEmpty()) {
                        toast(getString(R.string.icon_pack_check_failed));
                    } else {
                        toast(getString(R.string.icon_pack_check_failed_detail, detail));
                    }
                }
            });
        }, "icon-pack-check").start();
    }

    private String iconPackUpToDateMessage(UpdateCheckResult result) {
        String version = result.getLocalVersion();
        if (version == null || version.isEmpty()) {
            version = result.getRemoteVersion();
        }
        String hash = shortSha256(result.getLocalSha256());
        if (hash.isEmpty()) {
            hash = shortSha256(result.getRemoteSha256());
        }
        if ((version == null || version.isEmpty()) && hash.isEmpty()) {
            return getString(R.string.icon_pack_up_to_date);
        }
        if (hash.isEmpty()) {
            return getString(R.string.icon_pack_up_to_date_version, version);
        }
        if (version == null || version.isEmpty()) {
            return getString(R.string.icon_pack_up_to_date_hash, hash);
        }
        return getString(R.string.icon_pack_up_to_date_detail, version, hash);
    }

    private static String shortSha256(String sha256) {
        if (sha256 == null) {
            return "";
        }
        String trimmed = sha256.trim();
        if (trimmed.length() <= 12) {
            return trimmed;
        }
        return trimmed.substring(0, 12);
    }

    private String labelForPackage(String packageName) {
        ExtractTarget target = findTarget(packageName);
        if (target != null) {
            return target.label(this);
        }
        return packageName;
    }

    @Override
    public void onRestartScopedApps() {
        if (UiBridge.INSTANCE.getScopeActionBusy().getValue()) {
            return;
        }
        if (!Capabilities.hasRoot(this)) {
            toast(getString(R.string.scope_restart_needs_root));
            return;
        }
        Set<String> installed = installedModuleTargets();
        Set<String> scoped = HookStatus.getScopedPackages();
        List<String> targets = ScopeActionHelper.packagesToRestart(installed, scoped);
        if (targets.isEmpty()) {
            toast(getString(R.string.scope_restart_none));
            return;
        }
        UiBridge.INSTANCE.setScopeActionBusy(true);
        new Thread(() -> {
            int stopped = 0;
            try {
                for (String pkg : targets) {
                    if (Capabilities.forceStop(pkg)) {
                        stopped++;
                    }
                }
            } finally {
                int finalStopped = stopped;
                runOnUiThread(() -> {
                    UiBridge.INSTANCE.setScopeActionBusy(false);
                    refreshInfo();
                    toast(getString(R.string.scope_restart_ok, finalStopped));
                });
            }
        }).start();
    }

    private Set<String> installedModuleTargets() {
        Set<String> out = new LinkedHashSet<>();
        for (String pkg : ScopeActionHelper.MODULE_TARGET_PACKAGES) {
            if (isInstalled(pkg)) {
                out.add(pkg);
            }
        }
        return out;
    }

    @Override
    public void onHotReload() {
        new HotReloadController(this).perform();
    }

    public void reloadVaultForHotReload() {
        reload();
    }

    public void syncModuleReadyFromHookStatusForHotReload() {
        syncModuleReadyFromHookStatus();
    }

    public void refreshModuleStateForHotReload() {
        refreshModuleStateBlocking();
    }

    public void toastForHotReloadDone(HotReloadManager.HotReloadResult result) {
        if (result == null) {
            toast(getString(R.string.hot_reload_done));
            return;
        }
        toast(getString(R.string.hot_reload_done_detail, result.ackCount, result.targetCount));
    }

    @Override
    public void onSetupStart() {
        markSetup();
        UiBridge.INSTANCE.showTab(0);
    }

    @Override
    public void onExportAll() {
        if (_entries.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        requireAppLockThen(R.string.app_lock_reauth_export, this::exportAll);
    }

    @Override
    public void onClearVault() {
        requireAppLockThen(R.string.app_lock_reauth_clear, this::confirmClearVault);
    }

    @Override
    public void onPickLanguage() {
        UiBridge.INSTANCE.requestLanguageSheet();
    }

    @Override
    public void onSelectLanguage(String tag) {
        String normalized = tag == null ? "" : tag;
        String current = io.blockman.totpull.LocaleHelper.current(this);
        if (normalized.equals(current)) {
            return;
        }
        if (OnboardingPolicy.shouldRestoreSettingsAfterLocaleChange(
                Boolean.TRUE.equals(UiBridge.INSTANCE.getOnboardingActive().getValue()))) {
            UiBridge.INSTANCE.showTab(1);
            UiBridge.INSTANCE.getSettingsSubPage().setValue(SettingsL2Page.APPEARANCE);
        }
        captureRecreateCrossfade();
        io.blockman.totpull.LocaleHelper.set(this, normalized);
        ProbeRound.syncLocale(HookStatus.SERVICE, normalized);
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
        } else {
            overridePendingTransition(0, 0);
        }
        recreatingForLocale = true;
        recreate();
        if (Build.VERSION.SDK_INT < 34) {
            overridePendingTransition(0, 0);
        }
    }

    private void captureRecreateCrossfade() {
        try {
            View decor = getWindow().getDecorView();
            int width = decor.getWidth();
            int height = decor.getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            decor.draw(canvas);
            UiBridge.INSTANCE.getRecreateCrossfadeBitmap().setValue(bitmap);
        } catch (Throwable ignored) {
            // Skip the snapshot; Appearance & language L2 still restores after recreate.
        }
    }

    // ---- Entry actions & batch operations ----

    @Override
    public void onTogglePin(TotpEntry entry) {
        if (entry == null) {
            return;
        }
        List<TotpEntry> previous = copyVault(_entries);
        entry.pinned = !entry.pinned;
        for (TotpEntry e : _entries) {
            if (e.id.equals(entry.id)) {
                e.pinned = entry.pinned;
                break;
            }
        }
        saveEntriesAsync(previous);
        UiBridge.INSTANCE.notifyDataChanged();
    }

    @Override
    public void onBatchSetPinned(List<? extends TotpEntry> entries, boolean pinned) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        List<TotpEntry> previous = copyVault(_entries);
        Set<String> ids = new HashSet<>();
        for (TotpEntry entry : entries) {
            if (entry != null && entry.id != null) {
                ids.add(entry.id);
            }
        }
        boolean changed = false;
        for (TotpEntry entry : _entries) {
            if (ids.contains(entry.id) && entry.pinned != pinned) {
                entry.pinned = pinned;
                changed = true;
            }
        }
        if (!changed) {
            return;
        }
        saveEntriesAsync(previous);
        UiBridge.INSTANCE.notifyDataChanged();
    }

    @Override
    public void onEntryShareUri(TotpEntry entry) {
        if (entry != null) {
            shareText(entry.displayName(), entry.toOtpauthUri());
        }
    }

    @Override
    public void onEntryShareQr(TotpEntry entry) {
        if (entry != null) {
            shareQrImage(entry);
        }
    }

    @Override
    public void onEntryDeeplink(TotpEntry entry) {
        if (entry != null) {
            sendDeeplink(entry.toOtpauthUri());
        }
    }

    @Override
    public void onEntryCopySteamSecret(TotpEntry entry) {
        if (entry != null) {
            copySteamSecret(entry);
        }
    }

    @Override
    public void onEntryDelete(TotpEntry entry) {
        if (entry == null) {
            return;
        }
        List<DeletedSlot> deleted = new ArrayList<>();
        for (int i = _entries.size() - 1; i >= 0; i--) {
            if (_entries.get(i).id.equals(entry.id)) {
                deleted.add(new DeletedSlot(i, copyEntry(_entries.get(i))));
                _entries.remove(i);
                break;
            }
        }
        if (deleted.isEmpty()) {
            return;
        }
        if (!_store.save(_entries)) {
            reload();
            toast(getString(R.string.probe_save_failed));
            return;
        }
        moveDeletedToTrash(deleted);
        UiBridge.INSTANCE.notifyDataChanged();
        showDeleteUndo(deleted);
        refreshBackupReminder();
    }

    @Override
    public void onEntryMoveToFolder(TotpEntry entry, String folder) {
        if (entry == null) {
            return;
        }
        String target = folder == null ? "" : folder.trim();
        entry.group = target;
        for (TotpEntry e : _entries) {
            if (e.id.equals(entry.id)) {
                e.group = target;
                break;
            }
        }
        if (!_store.save(_entries)) {
            reload();
            toast(getString(R.string.probe_save_failed));
            return;
        }
        UiBridge.INSTANCE.notifyDataChanged();
    }

    @Override
    public void onBatchMoveToFolder(List<? extends TotpEntry> entries, String folder) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        String target = folder == null ? "" : folder.trim();
        Set<String> ids = new HashSet<>();
        for (TotpEntry e : entries) {
            if (e != null && e.id != null) {
                ids.add(e.id);
            }
        }
        for (TotpEntry e : _entries) {
            if (ids.contains(e.id)) {
                e.group = target;
            }
        }
        if (!_store.save(_entries)) {
            reload();
            toast(getString(R.string.probe_save_failed));
            return;
        }
        UiBridge.INSTANCE.notifyDataChanged();
    }

    @Override
    public void onBatchExport(List<? extends TotpEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        final List<TotpEntry> snapshot = new ArrayList<>(entries);
        requireAppLockThen(R.string.app_lock_reauth_export, () -> requestExportSheet(snapshot));
    }

    @Override
    public void onBatchDelete(List<? extends TotpEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        Set<String> ids = new HashSet<>();
        for (TotpEntry e : entries) {
            if (e != null && e.id != null) {
                ids.add(e.id);
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        List<DeletedSlot> deleted = new ArrayList<>();
        for (int i = _entries.size() - 1; i >= 0; i--) {
            if (ids.contains(_entries.get(i).id)) {
                deleted.add(new DeletedSlot(i, copyEntry(_entries.get(i))));
                _entries.remove(i);
            }
        }
        if (deleted.isEmpty()) {
            return;
        }
        if (!_store.save(_entries)) {
            reload();
            toast(getString(R.string.probe_save_failed));
            return;
        }
        moveDeletedToTrash(deleted);
        UiBridge.INSTANCE.notifyDataChanged();
        showDeleteUndo(deleted);
        refreshBackupReminder();
    }

    // ---- Vault maintenance & import hubs ----

    @Override
    public void onDeduplicateVault() {
        Set<String> dupIds = CodesOrder.findDuplicateIds(_entries);
        if (dupIds.isEmpty()) {
            toast(getString(R.string.dedup_none));
            return;
        }
        int removed = 0;
        for (int i = _entries.size() - 1; i >= 0; i--) {
            if (dupIds.contains(_entries.get(i).id)) {
                _entries.remove(i);
                removed++;
            }
        }
        if (!_store.save(_entries)) {
            reload();
            toast(getString(R.string.probe_save_failed));
            return;
        }
        UiBridge.INSTANCE.notifyDataChanged();
        toast(getString(R.string.dedup_done, removed));
    }

    @Override
    public void onDissolveFolder(String folderName) {
        String target = folderName == null ? "" : folderName.trim();
        if (target.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (TotpEntry entry : _entries) {
            if (target.equals(folderOf(entry))) {
                entry.group = "";
                changed = true;
            }
        }
        if (!changed) {
            return;
        }
        if (!_store.save(_entries)) {
            reload();
            toast(getString(R.string.probe_save_failed));
            return;
        }
        UiBridge.INSTANCE.notifyDataChanged();
    }

    @Override
    public void onImportFromApp(String packageName) {
        ExtractTarget target = packageName == null ? null : findTarget(packageName);
        if (target != null) {
            if (refuseExtractIfUnprivileged(target)) {
                return;
            }
            startProbe(target);
        }
    }

    @Override
    public void onImportFromAppRoute(String packageName, boolean useRoot) {
        ExtractTarget target = packageName == null ? null : findTarget(packageName);
        if (target == null) {
            return;
        }
        if (refuseExtractIfUnprivileged(target)) {
            return;
        }
        if (!useRoot) {
            probeIfInScope(target);
            return;
        }
        if (!Capabilities.hasRoot(this)) {
            toast(getString(R.string.app_requires_xposed_or_root));
            return;
        }
        if (!Capabilities.supportsStandaloneRootImport(target.packageName)) {
            toast(getString(R.string.app_requires_xposed));
            return;
        }
        if (AEGIS_PACKAGE.equals(target.packageName)) {
            readAegisByRoot(target);
        } else if (AZURE_PACKAGE.equals(target.packageName)) {
            readAzureByRoot(target);
        } else {
            readTargetByRoot(target);
        }
    }

    @Override
    public void onImportScan() {
        scanQr();
    }

    @Override
    public void onImportClipboard() {
        importFromClipboard();
    }

    @Override
    public void onImportFile() {
        openFilePicker();
    }

    @Override
    public void onImportManual() {
        openEditor(null);
    }

    @Override
    public void onCancelPendingProbe() {
        cancelPendingProbeQuietly();
    }

    @Override
    public void onResumePendingProbe() {
        ExtractTarget target = _pendingProbe;
        if (target == null && _lastProbePackage != null) {
            target = findTarget(_lastProbePackage);
        }
        if (target == null) {
            ProbeReceiver.SyncStatus sync = ProbeReceiver.readSyncStatus(this);
            if (sync.packageName != null && !sync.packageName.isEmpty()) {
                target = findTarget(sync.packageName);
            }
        }
        if (target == null || ProbeReceiver.pendingSince(this) <= 0L) {
            return;
        }
        _pendingProbe = target;
        launchTarget(target);
    }

    private void cancelPendingProbeQuietly() {
        String targetPackage = _pendingProbe != null ? _pendingProbe.packageName : _lastProbePackage;
        long roundId = _lastProbeRoundId != 0L
                ? _lastProbeRoundId : ProbeReceiver.pendingSince(this);
        _pendingProbe = null;
        _handler.removeCallbacks(_probeTimeout);
        _handler.removeCallbacksAndMessages(PROBE_RETRY_TOKEN);
        ProbeReceiver.clearPending(this);
        clearPendingProbeUi();
        UiBridge.INSTANCE.clearPendingImportOrigin();
        sendRoundDone(targetPackage, roundId);
    }

    private void clearPendingProbeUi() {
        UiBridge.INSTANCE.setPendingProbeLabel(null);
        UiBridge.INSTANCE.setPendingProbeDetail(null);
    }

    private void syncPendingProbeUi() {
        long since = ProbeReceiver.pendingSince(this);
        if (since <= 0L && _pendingProbe == null) {
            return;
        }
        ProbeReceiver.SyncStatus sync = ProbeReceiver.readSyncStatus(this);
        ExtractTarget target = _pendingProbe;
        if (target == null && _lastProbePackage != null) {
            target = findTarget(_lastProbePackage);
        }
        if (target == null && sync.packageName != null && !sync.packageName.isEmpty()) {
            target = findTarget(sync.packageName);
        }
        if (target != null) {
            _pendingProbe = target;
            UiBridge.INSTANCE.setPendingProbeLabel(target.label(this));
        } else if (sync.label != null && !sync.label.isEmpty()) {
            UiBridge.INSTANCE.setPendingProbeLabel(sync.label);
        }
        if (sync.detail != null && !sync.detail.isEmpty()) {
            UiBridge.INSTANCE.setPendingProbeDetail(sync.detail);
        }
        scheduleProbeTimeout();
    }

    private void scheduleProbeTimeout() {
        _handler.removeCallbacks(_probeTimeout);
        long since = ProbeReceiver.pendingSince(this);
        if (since <= 0L) {
            return;
        }
        long last = ProbeResultGate.lastActivity(since, ProbeReceiver.lastSyncAt(this));
        long elapsed = System.currentTimeMillis() - last;
        long remain = PROBE_TIMEOUT_MS - elapsed;
        _handler.postDelayed(_probeTimeout, Math.max(250L, remain));
    }

    /**
     * Tells the scoped target app that this round is over. Only sent while TOTPull is in the
     * foreground so a blocked {@code startActivity(back)} can still use the target's fallback exit.
     */
    private void sendRoundDone(String targetPackage, long roundId) {
        if (targetPackage == null || targetPackage.isEmpty()) {
            return;
        }
        try {
            Intent done = new Intent(ACTION_ROUND_DONE);
            done.setPackage(targetPackage);
            if (roundId != 0L) {
                done.putExtra(ProbeReceiver.EXTRA_ROUND_ID, roundId);
            }
            sendBroadcast(done);
        } catch (Throwable t) {
            Log.w("TOTPull", "round-done broadcast failed", t);
        }
    }

    // ---- Appearance, privacy & behavior settings ----

    @Override
    public void onThemeModeChanged(String mode) {
        AppPrefs.setThemeMode(this, mode);
        UiBridge.INSTANCE.setThemeMode(AppPrefs.themeMode(this));
        AppCompatDelegate.setDefaultNightMode(AppPrefs.nightMode(this));
    }

    @Override
    public void onDynamicColorChanged(boolean enabled) {
        AppPrefs.setDynamicColor(this, enabled);
        UiBridge.INSTANCE.setDynamicColor(enabled);
    }

    @Override
    public void onAmoledDarkChanged(boolean enabled) {
        AppPrefs.setAmoledDark(this, enabled);
        UiBridge.INSTANCE.setAmoledDark(enabled);
    }

    @Override
    public void onHideCodesChanged(boolean enabled) {
        AppPrefs.setHideCodes(this, enabled);
        UiBridge.INSTANCE.setHideCodes(enabled);
    }

    @Override
    public void onNextCodePreviewChanged(boolean enabled) {
        AppPrefs.setNextCodePreview(this, enabled);
        UiBridge.INSTANCE.setNextCodePreview(enabled);
    }

    @Override
    public void onSecureScreenChanged(boolean enabled) {
        AppPrefs.setSecureScreen(this, enabled);
        UiBridge.INSTANCE.setSecureScreen(enabled);
        applySecureScreen(enabled);
        rebindPredictiveBackDispatchers();
        PredictiveBackWindow.refreshProgressDispatch(getWindow());
    }

    @Override
    public void onHapticFeedbackChanged(boolean enabled) {
        AppPrefs.setHapticFeedback(this, enabled);
        UiBridge.INSTANCE.setHapticFeedback(enabled);
    }

    @Override
    public void onUndoBanner() {
        if (_undoDeleted != null && !_undoDeleted.isEmpty()) {
            List<TotpEntry> previous = copyVault(_entries);
            UndoActions.INSTANCE.restoreDeleted(_entries, _undoDeleted);
            if (!_store.save(_entries)) {
                _entries.clear();
                _entries.addAll(previous);
                toast(getString(R.string.probe_save_failed));
                UiBridge.INSTANCE.notifyDataChanged();
                return;
            }
            removeUndoIdsFromTrash(_undoDeleted);
            _undoDeleted = null;
            UiBridge.INSTANCE.clearUndoBanner();
            UiBridge.INSTANCE.notifyDataChanged();
            refreshBackupReminder();
            return;
        }
        if (_undoHotpId != null) {
            List<TotpEntry> previous = copyVault(_entries);
            for (TotpEntry entry : _entries) {
                if (_undoHotpId.equals(entry.id)) {
                    entry.counter = _undoHotpPreviousCounter;
                    break;
                }
            }
            if (!_store.save(_entries)) {
                _entries.clear();
                _entries.addAll(previous);
                toast(getString(R.string.probe_save_failed));
                UiBridge.INSTANCE.notifyDataChanged();
                return;
            }
            _undoHotpId = null;
            UiBridge.INSTANCE.clearUndoBanner();
            UiBridge.INSTANCE.notifyDataChanged();
        }
    }

    @Override
    public void onDismissUndoBanner() {
        _undoDeleted = null;
        _undoHotpId = null;
        UiBridge.INSTANCE.clearUndoBanner();
    }

    @Override
    public void onSnoozeBackupReminder() {
        long until = BackupReminderPolicy.INSTANCE.snoozeUntil(System.currentTimeMillis());
        AppPrefs.setBackupReminderSnoozedUntil(this, until);
        UiBridge.INSTANCE.setBackupReminderVisible(false);
    }

    @Override
    public void onBackupNow() {
        onExportAll();
    }

    @Override
    public void onAutoBackupIntervalChanged(int days) {
        AutoBackupPrefs.setIntervalDays(this, days);
        syncAutoBackupEnabled();
        AutoBackupManager.INSTANCE.reschedule(this);
        UiBridge.INSTANCE.notifyAutoBackupChanged();
        toast(getString(R.string.auto_backup_saved));
    }

    @Override
    public void onPickAutoBackupFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        AppLockManager.INSTANCE.suppressNextBackgroundLock();
        startActivityForResult(intent, REQ_OPEN_TREE);
    }

    @Override
    public void onSetAutoBackupPassphrase() {
        promptAutoBackupPassphrase(null);
    }

    @Override
    public void onSetAutoBackupPassphraseThen(HostAction onSaved) {
        promptAutoBackupPassphrase(onSaved);
    }

    private void promptAutoBackupPassphrase(HostAction onSaved) {
        promptPassword(R.string.auto_backup_password_title, R.string.auto_backup_password_hint, true,
                typed -> {
                    char[] password = typed.toCharArray();
                    try {
                        AutoBackupPrefs.setWrappedBackupPassword(this, password);
                        syncAutoBackupEnabled();
                        AutoBackupManager.INSTANCE.reschedule(this);
                        UiBridge.INSTANCE.notifyAutoBackupChanged();
                        toast(getString(R.string.auto_backup_saved));
                        if (onSaved != null) {
                            onSaved.run();
                        }
                    } catch (Exception e) {
                        toast(getString(R.string.auto_backup_failed));
                    } finally {
                        Arrays.fill(password, '\0');
                    }
                });
    }

    @Override
    public void onRunAutoBackupNow() {
        if (!AutoBackupPrefs.hasWrappedPassword(this)) {
            toast(getString(R.string.auto_backup_need_setup));
            return;
        }
        requireAppLockThen(R.string.app_lock_reauth_backup, this::runAutoBackupNowAfterAuth);
    }

    private void runAutoBackupNowAfterAuth() {
        showWorking(R.string.import_aegis_working);
        _importIo.execute(() -> {
            AutoBackupManager.RunResult result = AutoBackupManager.INSTANCE.runBackupNow(this);
            runOnUiThread(() -> {
                hideWorking();
                UiBridge.INSTANCE.notifyAutoBackupChanged();
                refreshBackupReminder();
                toastAutoBackupResult(result);
            });
        });
    }

    @Override
    public void onResetAutoBackupFolder() {
        Uri previous = AutoBackupPrefs.treeUri(this);
        if (previous != null) {
            try {
                getContentResolver().releasePersistableUriPermission(previous,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException e) {
                Log.w("TOTPull", "release auto-backup folder permission failed", e);
            }
        }
        AutoBackupPrefs.setTreeUri(this, null);
        syncAutoBackupEnabled();
        AutoBackupManager.INSTANCE.reschedule(this);
        UiBridge.INSTANCE.notifyAutoBackupChanged();
        toast(getString(R.string.auto_backup_folder_reset));
    }

    @Override
    public void onAutoBackupRetentionChanged(int count) {
        AutoBackupPrefs.setRetentionCount(this, count);
        UiBridge.INSTANCE.notifyAutoBackupChanged();
        toast(getString(R.string.auto_backup_saved));
    }

    @Override
    public void onClearAutoBackupPassphrase() {
        AutoBackupPrefs.clearWrappedBackupPassword(this);
        syncAutoBackupEnabled();
        AutoBackupManager.INSTANCE.reschedule(this);
        UiBridge.INSTANCE.notifyAutoBackupChanged();
        toast(getString(R.string.auto_backup_passphrase_cleared));
    }

    @Override
    public void onRestoreAutoBackup(AutoBackupManager.BackupSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        showWorking(R.string.import_aegis_working);
        _importIo.execute(() -> {
            final String text;
            try {
                text = AutoBackupManager.readBackupText(this, snapshot);
            } catch (Exception e) {
                runOnUiThread(() -> {
                    hideWorking();
                    toast(getString(R.string.auto_backup_restore_read_failed));
                });
                return;
            }
            if (!TotpullBackup.isEncrypted(text)) {
                runOnUiThread(() -> {
                    hideWorking();
                    applyImport(text);
                });
                return;
            }
            char[] saved = null;
            String decryptedPlain = null;
            boolean needManualPassword = false;
            TotpullBackup.Reason fatalFailure = null;
            try {
                if (AutoBackupPrefs.hasWrappedPassword(this)) {
                    try {
                        saved = AutoBackupPrefs.unwrapBackupPassword(this);
                    } catch (Exception e) {
                        needManualPassword = true;
                    }
                    if (!needManualPassword && saved != null && saved.length > 0) {
                        try {
                            TotpullBackup.Decoded decoded =
                                    TotpullBackup.decodeEncrypted(text, saved);
                            decryptedPlain = TotpullBackup.encodePlain(
                                    decoded.entries,
                                    decoded.layout,
                                    decoded.prefs,
                                    decoded.appVersion);
                        } catch (TotpullBackup.TotpullException e) {
                            if (e.reason == TotpullBackup.Reason.WRONG_PASSWORD) {
                                needManualPassword = true;
                            } else {
                                fatalFailure = e.reason;
                            }
                        } catch (Exception e) {
                            fatalFailure = TotpullBackup.Reason.BAD_FORMAT;
                        }
                    } else {
                        needManualPassword = true;
                    }
                } else {
                    needManualPassword = true;
                }
            } finally {
                if (saved != null && saved.length > 0) {
                    Arrays.fill(saved, '\0');
                }
            }
            final String finalDecrypted = decryptedPlain;
            final boolean finalNeedPassword = needManualPassword;
            final TotpullBackup.Reason finalError = fatalFailure;
            runOnUiThread(() -> {
                hideWorking();
                if (finalDecrypted != null) {
                    applyImport(finalDecrypted);
                } else if (finalNeedPassword) {
                    askTotpullPassword(text);
                } else {
                    showHostAlert(getString(R.string.import_totpull_title),
                            totpullErrorMessage(finalError));
                }
            });
        });
    }

    @Override
    public void onDeleteAutoBackup(AutoBackupManager.BackupSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        _importIo.execute(() -> {
            boolean deleted = AutoBackupManager.deleteBackup(this, snapshot);
            runOnUiThread(() -> {
                if (deleted) {
                    UiBridge.INSTANCE.notifyAutoBackupChanged();
                    toast(getString(R.string.auto_backup_deleted));
                } else {
                    toast(getString(R.string.auto_backup_delete_failed));
                }
            });
        });
    }

    private void toastAutoBackupResult(AutoBackupManager.RunResult result) {
        if (result.getSuccess()) {
            toast(getString(R.string.auto_backup_ok));
            return;
        }
        AutoBackupManager.ErrorCode code = result.getErrorCode();
        if (code == AutoBackupManager.ErrorCode.KEYSTORE_INVALIDATED) {
            toast(getString(R.string.auto_backup_error_keystore));
        } else if (code == AutoBackupManager.ErrorCode.SAF_PERMISSION_REVOKED) {
            toast(getString(R.string.auto_backup_error_saf));
        } else if (code == AutoBackupManager.ErrorCode.EMPTY_VAULT) {
            toast(getString(R.string.auto_backup_error_empty));
        } else if (code == AutoBackupManager.ErrorCode.NO_PASSWORD) {
            toast(getString(R.string.auto_backup_error_no_password));
        } else if (code == AutoBackupManager.ErrorCode.VAULT_READ_FAILED) {
            toast(getString(R.string.auto_backup_error_vault_read));
        } else if (code == AutoBackupManager.ErrorCode.IO_ERROR) {
            toast(getString(R.string.auto_backup_error_io));
        } else if (result.getSkipped()) {
            toast(getString(R.string.auto_backup_skipped));
        } else {
            toast(getString(R.string.auto_backup_failed));
        }
    }

    private void syncAutoBackupEnabled() {
        boolean hasPassword = AutoBackupPrefs.hasWrappedPassword(this);
        UiBridge.INSTANCE.setAutoBackupHasPassword(hasPassword);
        boolean ready = AutoBackupPrefs.intervalDays(this) > AutoBackupPolicy.INTERVAL_OFF
                && hasPassword;
        AutoBackupPrefs.setEnabled(this, ready);
    }

    private void requireAppLockThen(int subtitleRes, Runnable action) {
        if (!AppLockManager.INSTANCE.isEnabled(this)) {
            action.run();
            return;
        }
        UiBridge.INSTANCE.requestAppLockReauth(new AppLockReauthRequest(
                getString(R.string.app_lock_reauth_title),
                getString(subtitleRes),
                action::run,
                () -> { /* cancelled */ }
        ));
    }

    private void applySecureScreen(boolean enabled) {
        int flags = getWindow().getAttributes().flags;
        boolean currentlySecure = (flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
        if (currentlySecure == enabled) {
            return;
        }
        if (enabled) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    /** Re-tags the decor after window attribute changes so predictive back stays attached. */
    private void rebindPredictiveBackDispatchers() {
        AppUiKt.installBackDispatcherOwners(this);
        getOnBackPressedDispatcher();
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        rebindPredictiveBackDispatchers();
        // ColorOS 17 freezes TYPE_CALLBACK progress at 0 until attributes are pushed again.
        PredictiveBackWindow.refreshProgressDispatch(getWindow());
    }

    private void saveEntriesAsync(List<TotpEntry> previous) {
        final List<TotpEntry> snapshot = copyVault(_entries);
        final List<TotpEntry> rollback = previous == null ? copyVault(_entries) : previous;
        _importIo.execute(() -> {
            if (_store.save(snapshot)) {
                return;
            }
            runOnUiThread(() -> {
                _entries.clear();
                _entries.addAll(rollback);
                UiBridge.INSTANCE.notifyDataChanged();
                toast(getString(R.string.probe_save_failed));
            });
        });
    }

    // ---- Metadata & capabilities ----

    @Override
    public List<ExtractTargetInfo> extractTargets() {
        List<ExtractTargetInfo> out = new ArrayList<>(EXTRACT_TARGETS.length);
        // Asked once for the whole list: every query is a call into the framework.
        Set<String> scope = HookStatus.getScopedPackages();
        for (ExtractTarget target : EXTRACT_TARGETS) {
            out.add(targetInfo(target, scope.contains(target.packageName)));
        }
        return out;
    }

    private ExtractTargetInfo targetInfo(ExtractTarget target, boolean inScope) {
        boolean supportsRoot = Capabilities.supportsStandaloneRootImport(target.packageName);
        return new ExtractTargetInfo(
                target.packageName,
                target.label(this),
                isInstalled(target.packageName),
                supportsRoot,
                inScope,
                supportsRoot && Capabilities.hasRoot(this),
                HookStatus.isServiceBound(),
                target.category);
    }

    @Override
    public String appVersionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Throwable t) {
            return "";
        }
    }

    @Override
    public List<String> supportedAppLabels() {
        List<String> labels = new ArrayList<>(EXTRACT_TARGETS.length);
        for (ExtractTarget target : EXTRACT_TARGETS) {
            labels.add(target.label(this));
        }
        return labels;
    }

    private Set<String> existingVaultKeys() {
        Set<String> keys = new HashSet<>(_entries.size());
        for (TotpEntry e : _entries) {
            keys.add(e.key());
        }
        return keys;
    }

    private void confirmClearVault() {
        if (_store == null || !_store.clear()) {
            toast(getString(R.string.clear_vault_failed));
            return;
        }
        _entries.clear();
        _vaultWarnShown = false;
        UiBridge.INSTANCE.clearFilters();
        UiBridge.INSTANCE.setVaultReadFailed(false);
        UiBridge.INSTANCE.notifyDataChanged();
        toast(getString(R.string.clear_vault_done));
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onDestroy() {
        _pendingProbe = null;
        _handler.removeCallbacks(_probeTimeout);
        _handler.removeCallbacksAndMessages(PROBE_RETRY_TOKEN);
        clearPendingProbeUi();
        UiBridge.INSTANCE.clearPendingImportOrigin();
        _importIo.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Sub-activities (group editor, entry editor) may have changed the vault; the
        // in-memory list must be re-read or the list keeps showing stale rows.
        reload();

        // The answer is delivered to ProbeReceiver, possibly while this activity was not running.
        // Show whatever came back as soon as we are back in front of the user.
        showProbeReport();
        // A frozen process gets its queued answer only after this resume.
        ProbeReceiver.setForegroundListener(this::showProbeReport);
        if (_restartAdvised && _pendingProbe != null) {
            _handler.postDelayed(this::adviseRestartIfStillUnhooked, 2500);
        }

        // Back from the deeplink chooser: mark the batch green and re-offer the menu, so a
        // multi-batch export keeps going without rebuilding the whole flow. Fires only when
        // a send was actually handed off (_deeplinkPending is set right before the chooser).
        if (_deeplinkPending >= 0 && _deeplinkBatches != null && _deeplinkSent != null) {
            if (_deeplinkPending < _deeplinkSent.length) {
                _deeplinkSent[_deeplinkPending] = true;
            }
            _deeplinkPending = -1;
            boolean allSent = true;
            for (boolean b : _deeplinkSent) {
                allSent = allSent && b;
            }
            if (allSent) {
                clearDeeplinkState();
                toast(getString(R.string.deeplink_all_sent));
            } else if (!isFinishing()) {
                showDeeplinkBatchMenu();
            }
        }

        syncModuleReadyFromHookStatus();

        if (_moduleReady == null && Capabilities.hasRoot(this) && !HookStatus.isActive()) {
            new Thread(() -> {
                Boolean ready = Capabilities.snapshotExists(this);
                runOnUiThread(() -> {
                    setModuleReady(ready);
                    refreshInfo();
                });
            }).start();
        }

        refreshRootIfDue();

        AppLockManager.INSTANCE.ensureLoaded(this);
        if (AppLockManager.INSTANCE.shouldLockOnResume(SystemClock.elapsedRealtime())) {
            AppLockManager.INSTANCE.lock();
        }
        refreshBackupReminder();

        refreshInfo();
    }

    @Override
    protected void onPause() {
        ProbeReceiver.setForegroundListener(null);
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (AppLockManager.INSTANCE.shouldRecordBackgroundOnStop(
                isChangingConfigurations(), recreatingForLocale)) {
            AppLockManager.INSTANCE.recordBackground(SystemClock.elapsedRealtime());
        }
        super.onStop();
    }

    @Override
    public void finish() {
        // recreate() for theme/language does not call finish(); still skip a
        // configuration-driven teardown so an in-flight editor/picker window
        // is not dropped while the same task is coming back.
        if (!isChangingConfigurations()) {
            AppLockManager.INSTANCE.clearBackgroundSuppression();
        }
        super.finish();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        reload();
        showProbeReport();
    }

    /** Single place that records module readiness, in memory and across restarts. */
    private void setModuleReady(Boolean ready) {
        _moduleReady = ready;
        Capabilities.setModuleReady(this, ready);
        UiBridge.INSTANCE.setModuleReady(ready);
    }

    /**
     * If the framework already bound {@code XposedService}, publish ready immediately so the
     * settings page and extract gating cannot race {@link App#onCreate}.
     */
    private void syncModuleReadyFromHookStatus() {
        if (!HookStatus.isActive()) {
            return;
        }
        _moduleReady = Boolean.TRUE;
        Capabilities.setModuleReady(this, Boolean.TRUE);
        UiBridge.INSTANCE.setModuleReady(Boolean.TRUE);
        UiBridge.INSTANCE.refreshInfo();
    }

    /** Single place that records first-run completion. */
    private void markSetup() {
        Capabilities.markSetupDone(this);
        UiBridge.INSTANCE.setSetupDone(true);
    }

    /** Asks the Compose side to repaint the info page (root/module state may have changed). */
    private void refreshInfo() {
        UiBridge.INSTANCE.refreshInfo();
    }

    private void reload() {
        if (_store == null) {
            return;
        }
        _entries.clear();
        _entries.addAll(_store.load());
        boolean failed = _store.readFailed();
        UiBridge.INSTANCE.setVaultReadFailed(failed);
        if (failed && !_vaultWarnShown) {
            _vaultWarnShown = true;
            toast(getString(R.string.probe_vault_unreadable));
        }
        UiBridge.INSTANCE.notifyDataChanged();
        refreshBackupReminder();
        io.blockman.totpull.widget.TotpWidgetProvider.refreshAll(this);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        boolean handledImport = false;
        if (isCancelledProbeIntent(intent)) {
            closeCancelledRoundFromOverlay(intent);
            intent.removeExtra("cancelled");
            intent.removeExtra("phase");
            handledImport = true;
        }
        if (ProbeReceiver.acceptDirectResult(this, intent)) {
            intent.removeExtra("entries");
            intent.removeExtra("otpauth");
            intent.removeExtra("ok");
            handledImport = true;
        }
        String action = intent.getAction();
        Uri data = intent.getData();

        // 1) otpauth:// 深链
        if (data != null && "otpauth".equals(data.getScheme())) {
            String uri = data.toString();
            intent.setData(null);

            if (uri.startsWith("otpauth-migration://")) {
                applyImport(uri);
                consumeHandledImportIntent();
                return;
            }

            if (ImportEngine.isUnsupportedOtpauth(uri)) {
                toast(getString(R.string.warn_skip_unsupported_type));
                consumeHandledImportIntent();
                return;
            }
            TotpEntry entry = TotpEntry.fromOtpauth(uri);
            if (entry == null) {
                toast(getString(R.string.bad_uri));
                consumeHandledImportIntent();
                return;
            }

            String sourcePackage = intent.getStringExtra(EXTRA_SOURCE_PACKAGE);
            String sourceLabel = intent.getStringExtra(EXTRA_SOURCE_LABEL);
            if (sourcePackage != null) {
                entry.sourcePackage = sourcePackage;
            }
            if (sourceLabel != null) {
                entry.sourceLabel = sourceLabel;
            }
            addEntry(entry);
            consumeHandledImportIntent();
            return;
        }

        // 2) 从别处分享进来
        if (Intent.ACTION_SEND.equals(action)) {
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) {
                importFromUri(stream);
                consumeHandledImportIntent();
                return;
            }
            CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (shared != null && shared.length() > 0) {
                applyImport(shared.toString());
            }
            consumeHandledImportIntent();
            return;
        }

        // 3) 用本应用打开备份文件
        if (Intent.ACTION_VIEW.equals(action) && data != null) {
            String scheme = data.getScheme();
            if ("file".equals(scheme) || "content".equals(scheme)) {
                importFromUri(data);
                handledImport = true;
            }
        }
        if (handledImport) {
            consumeHandledImportIntent();
        }
    }

    /** Drop a handled import payload so {@link #recreate()} cannot replay it. */
    private void consumeHandledImportIntent() {
        setIntent(new Intent(Intent.ACTION_MAIN));
    }

    /** Single-entry imports (deeplinks, module snapshots) also confirm through the manager. */
    private void addEntry(TotpEntry entry) {
        String source = entry.displaySource();
        if (source.isEmpty()) {
            source = getString(R.string.local_source);
        }
        List<TotpEntry> single = new ArrayList<>();
        single.add(entry);
        TransferManagerDialog.show(this, getString(R.string.transfer_import_title),
                getString(R.string.transfer_summary_import, 1, source),
                single, false, null, existingVaultKeys(), null, selected -> {
                    if (!selected.isEmpty()) {
                        insertEntry(entry);
                    }
                });
    }

    /** Previous addEntry body: adopt matching hand-added rows, then append and save. */
    private void insertEntry(TotpEntry entry) {
        List<TotpEntry> current = _store.load();

        // An entry the user added by hand earlier can be the same code we just pulled from an
        // app. Adopt the source metadata onto the existing row instead of creating a twin: their
        // custom name/group survives, and the row simply moves into the app's group.
        String incomingSource = entry.sourcePackage == null ? "" : entry.sourcePackage;
        if (!incomingSource.isEmpty()) {
            for (TotpEntry existing : current) {
                String existingSource =
                        existing.sourcePackage == null ? "" : existing.sourcePackage;
                if (!existingSource.isEmpty() || !existing.secret.equals(entry.secret)) {
                    continue;
                }
                existing.sourcePackage = entry.sourcePackage;
                existing.sourceLabel = entry.sourceLabel;
                existing.algorithm = entry.algorithm;
                existing.digits = entry.digits;
                existing.period = entry.period;
                if (existing.note == null || existing.note.isEmpty()) {
                    existing.note = entry.note;
                }
                _store.save(current);
                reload();
                toast(getString(R.string.imported, 1));
                return;
            }
        }

        current.add(entry);
        _store.save(current);
        reload();
        toast(getString(R.string.imported, 1));
    }

    /** Groups the entries' sources into one short line for the manager header. */
    private String summarizeSources(List<TotpEntry> entries) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (TotpEntry e : entries) {
            String source = e.displaySource();
            set.add(source.isEmpty() ? getString(R.string.local_source) : source);
        }
        return set.isEmpty() ? getString(R.string.local_source)
                : android.text.TextUtils.join(getString(R.string.list_separator), set);
    }

    /**
     * The three-bar handle, tapped: offers the share options. Copy and edit live on the card
     * body - tap copies, long-press opens the editor.
     */
    private void showEntryMenu(TotpEntry entry) {
        List<String> labels = new ArrayList<>();
        List<Integer> actions = new ArrayList<>();
        labels.add(getString(R.string.entry_menu_share_uri));
        actions.add(1);
        labels.add(getString(R.string.entry_menu_share_qr));
        actions.add(4);
        labels.add(getString(R.string.entry_menu_deeplink));
        actions.add(2);
        if (entry.isSteam()) {
            // Bitwarden cannot import Steam through any otpauth deeplink: its parser
            // ignores the otpauth://steam host, and otpauth://totp with issuer=Steam
            // yields WRONG numeric codes. Its only Steam entry point is a hand-typed
            // steam://SECRET in the key field, so offer that exact text for pasting.
            labels.add(getString(R.string.entry_menu_bw_secret));
            actions.add(3);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(entry.displayName())
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    int action = actions.get(which);
                    if (action == 1) {
                        shareText(entry.displayName(), entry.toOtpauthUri());
                    } else if (action == 4) {
                        shareQrImage(entry);
                    } else if (action == 2) {
                        // Hand the single otpauth URI straight to another validator app.
                        sendDeeplink(entry.toOtpauthUri());
                    } else {
                        copySteamSecret(entry);
                    }
                })
                .show();
    }

    /** Renders the entry's otpauth URI as a QR PNG and hands it to the share sheet. */
    private void shareQrImage(TotpEntry entry) {
        try {
            android.graphics.Bitmap bmp = renderQr(entry.toOtpauthUri(), 720);
            if (bmp == null) {
                toast(getString(R.string.export_failed));
                return;
            }
            cleanupShareQrCache();
            java.io.File dir = new java.io.File(getCacheDir(), "captured");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            java.io.File file = new java.io.File(dir, "share_" + entry.id + ".png");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            }
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", file);
            android.content.Intent share = new android.content.Intent(
                    android.content.Intent.ACTION_SEND);
            share.setType("image/png");
            share.putExtra(android.content.Intent.EXTRA_STREAM, uri);
            share.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(android.content.Intent.createChooser(
                    share, entry.displayName()));
        } catch (Exception e) {
            android.util.Log.e("TOTPull", "qr share failed", e);
            toast(getString(R.string.export_failed_detail, String.valueOf(e.getMessage())));
        }
    }

    private void cleanupShareQrCache() {
        java.io.File dir = new java.io.File(getCacheDir(), "captured");
        java.io.File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (java.io.File file : files) {
            String name = file.getName();
            if (name.startsWith("share_") && name.endsWith(".png")) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    /** Puts the Bitwarden-style steam:// key on the clipboard for manual pasting. */
    private void copySteamSecret(TotpEntry entry) {
        copySensitiveText("TOTP", "steam://" + TotpGenerator.canonicalSecret(entry.secret));
        toast(getString(R.string.steam_secret_copied));
    }

    private void copySensitiveText(String label, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            ClipData clip = ClipData.newPlainText(label, text);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            ClipboardAutoClear.INSTANCE.schedule(this, text);
        }
    }

    private void shareText(String subject, String text) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        if (subject != null && !subject.isEmpty()) {
            send.putExtra(Intent.EXTRA_SUBJECT, subject);
        }
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, getString(R.string.entry_menu_share)));
    }

    // ------------------------------------------------------------------ export all

    /**
     * Whole-vault export, offered from the info page. The format (mode) is picked first because
     * it decides which entries can leave — the Google migration modes cannot carry Steam tokens;
     * the manager then greys out whatever the chosen mode does not support.
     */
    private void exportAll() {
        if (_entries.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        requestExportSheet(new ArrayList<>(_entries));
    }

    private void requestExportSheet(List<TotpEntry> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        UiBridge.INSTANCE.requestExportSheet(candidates);
    }

    @Override
    public void onExportWithFormat(int mode, List<? extends TotpEntry> candidates) {
        List<TotpEntry> list = candidates == null
                ? new ArrayList<>(_entries)
                : new ArrayList<TotpEntry>(candidates);
        if (list.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        // Google migration (deep link / QR) has no Steam representation; TOTPull,
        // otpauth text and Aegis JSON carry everything we can generate a code for.
        java.util.Set<TotpEntry> unsupported = new LinkedHashSet<>();
        int supported = 0;
        for (TotpEntry e : list) {
            boolean ok = ExportFormats.INSTANCE.isExportable(e, mode);
            if (ok) {
                supported++;
            } else {
                unsupported.add(e);
            }
        }
        if (supported == 0) {
            toast(getString(R.string.export_empty));
            return;
        }
        String summary = getString(R.string.transfer_summary_export_full,
                list.size(), supported);
        TransferManagerDialog.show(this, getString(R.string.transfer_export_title),
                summary, list, true, unsupported,
                selected -> dispatchExport(mode, selected));
    }

    @Override
    public void onDispatchExport(int mode, List<? extends TotpEntry> selected) {
        dispatchExport(mode, selected == null ? new ArrayList<TotpEntry>() : new ArrayList<TotpEntry>(selected));
    }

    /** Runs the export the user confirmed in the manager, with the mode picked earlier. */
    private void dispatchExport(int which, List<TotpEntry> selected) {
        if (selected.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        try {
            String subject = getString(R.string.export_subject, selected.size());
            if (which == 0) {
                promptEncryptedTotpullExport(selected, subject);
            } else if (which == 1) {
                String json = ExportEngine.toTotpullJson(selected, currentLayoutState(),
                        currentPrefsState(), appVersionName());
                offerSaveOrShare("application/json", "totpull-backup.totpull.json", subject, json);
            } else if (which == 2) {
                promptEncryptedAegisExport(selected, subject);
            } else if (which == 3) {
                String json = ExportEngine.toAegisJson(selected);
                offerSaveOrShare("application/json", "totpull-aegis.json", subject, json);
            } else if (which == 4) {
                String text = ExportEngine.toOtpauthText(selected);
                offerSaveOrShare("text/plain", "totpull-otpauth.txt", subject, text);
            } else if (which == 5) {
                shareDeeplink(selected);
            } else if (which == ExportFormats.TWOFAS_ENCRYPTED) {
                promptEncryptedTwoFasExport(selected, subject);
            } else if (which == ExportFormats.TWOFAS_PLAIN) {
                String json = ExportEngine.toTwoFasPlain(selected);
                offerSaveOrShare("application/json", "totpull-2fas.2fas", subject, json);
            } else {
                showMigrationQrDialog(selected);
            }
        } catch (Exception e) {
            android.util.Log.e("TOTPull", "export failed", e);
            toast(getString(R.string.export_failed_detail, String.valueOf(e.getMessage())));
        }
    }

    private TotpullBackup.LayoutState currentLayoutState() {
        TotpullBackup.LayoutState layout = new TotpullBackup.LayoutState();
        layout.groupMode = UiBridge.INSTANCE.readGroupMode();
        layout.sortMode = UiBridge.INSTANCE.readSortMode();
        layout.sortDescending = UiBridge.INSTANCE.readSortDescending();
        layout.collapsedSections.addAll(UiBridge.INSTANCE.getCollapsed());
        return layout;
    }

    private TotpullBackup.PrefsState currentPrefsState() {
        TotpullBackup.PrefsState prefs = new TotpullBackup.PrefsState();
        prefs.themeMode = AppPrefs.themeMode(this);
        prefs.dynamicColor = AppPrefs.dynamicColor(this);
        prefs.amoledDark = AppPrefs.amoledDark(this);
        prefs.hideCodes = AppPrefs.hideCodes(this);
        prefs.nextCodePreview = AppPrefs.nextCodePreview(this);
        prefs.secureScreen = AppPrefs.secureScreen(this);
        prefs.hapticFeedback = AppPrefs.hapticFeedback(this);
        return prefs;
    }

    private void promptEncryptedTotpullExport(List<TotpEntry> selected, String subject) {
        promptPassword(R.string.export_password_title, R.string.export_password_hint, true, typed -> {
            encryptAndExportTotpull(selected, typed.toCharArray(), subject);
        });
    }

    private void encryptAndExportTotpull(List<TotpEntry> selected, char[] password, String subject) {
        showWorking(R.string.import_aegis_working);

        final TotpullBackup.LayoutState layout = currentLayoutState();
        final TotpullBackup.PrefsState prefs = currentPrefsState();
        final String version = appVersionName();
        _importIo.execute(() -> {
            String encrypted = null;
            Exception error = null;
            try {
                encrypted = ExportEngine.toEncryptedTotpull(selected, layout, prefs, version,
                        password);
            } catch (Exception e) {
                error = e;
            } finally {
                Arrays.fill(password, '\0');
            }
            final String body = encrypted;
            final Exception failure = error;
            runOnUiThread(() -> {
                hideWorking();
                if (body != null) {
                    offerSaveOrShare("application/octet-stream", "totpull-backup.totpull",
                            subject, body);
                } else {
                    android.util.Log.e("TOTPull", "encrypted TOTPull export failed", failure);
                    toast(failure == null
                            ? getString(R.string.export_failed)
                            : getString(R.string.export_failed_detail, String.valueOf(failure.getMessage())));
                }
            });
        });
    }

    private void promptEncryptedAegisExport(List<TotpEntry> selected, String subject) {
        promptPassword(R.string.export_password_title, R.string.export_password_hint, true, typed -> {
            encryptAndExportAegis(selected, typed.toCharArray(), subject);
        });
    }

    private void promptEncryptedTwoFasExport(List<TotpEntry> selected, String subject) {
        promptPassword(R.string.export_password_title, R.string.export_password_hint, true, typed -> {
            encryptAndExportTwoFas(selected, typed.toCharArray(), subject);
        });
    }

    private void encryptAndExportTwoFas(List<TotpEntry> selected, char[] password, String subject) {
        showWorking(R.string.import_aegis_working);

        _importIo.execute(() -> {
            String encrypted = null;
            Exception error = null;
            try {
                encrypted = ExportEngine.toTwoFasEncrypted(selected, password);
            } catch (Exception e) {
                error = e;
            } finally {
                Arrays.fill(password, '\0');
            }
            final String body = encrypted;
            final Exception failure = error;
            runOnUiThread(() -> {
                hideWorking();
                if (body != null) {
                    offerSaveOrShare("application/json", "totpull-2fas-encrypted.2fas",
                            subject, body);
                } else {
                    android.util.Log.e("TOTPull", "encrypted 2FAS export failed", failure);
                    toast(failure == null
                            ? getString(R.string.export_failed)
                            : getString(R.string.export_failed_detail, String.valueOf(failure.getMessage())));
                }
            });
        });
    }

    private void encryptAndExportAegis(List<TotpEntry> selected, char[] password, String subject) {
        showWorking(R.string.import_aegis_working);

        _importIo.execute(() -> {
            String encrypted = null;
            Exception error = null;
            try {
                encrypted = io.blockman.totpull.format.ExportEngine
                        .toEncryptedAegisJson(selected, password);
            } catch (Exception e) {
                error = e;
            } finally {
                Arrays.fill(password, '\0');
            }
            final String body = encrypted;
            final Exception failure = error;
            runOnUiThread(() -> {
                hideWorking();
                if (body != null) {
                    offerSaveOrShare("application/json", "totpull-aegis-encrypted.json",
                            subject, body);
                } else {
                    android.util.Log.e("TOTPull", "encrypted export failed", failure);
                    toast(failure == null
                            ? getString(R.string.export_failed)
                            : getString(R.string.export_failed_detail, String.valueOf(failure.getMessage())));
                }
            });
        });
    }

    private void offerSaveOrShare(String mime, String filename, String subject, String body) {
        String[] actions = {
                getString(R.string.export_save_file),
                getString(R.string.export_share),
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.export_title)
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        _pendingSaveContent = body;
                        _pendingSaveFilename = filename;
                        _pendingEncryptedTotpull = isEncryptedTotpullFilename(filename);
                        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        create.addCategory(Intent.CATEGORY_OPENABLE);
                        create.setType(mime);
                        create.putExtra(Intent.EXTRA_TITLE, filename);
                        AppLockManager.INSTANCE.suppressNextBackgroundLock();
                        startActivityForResult(create, REQ_SAVE_FILE);
                    } else {
                        shareExport(mime, subject, body);
                        if (isEncryptedTotpullFilename(filename)) {
                            recordEncryptedBackup();
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void shareExport(String mime, String subject, String body) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType(mime);
        share.putExtra(Intent.EXTRA_SUBJECT, subject);
        share.putExtra(Intent.EXTRA_TEXT, body);
        startActivity(Intent.createChooser(share, getString(R.string.export_title)));
    }

    private static boolean isEncryptedTotpullFilename(String filename) {
        return filename != null && filename.endsWith(".totpull")
                && !filename.endsWith(".totpull.json");
    }

    private void recordEncryptedBackup() {
        long now = System.currentTimeMillis();
        AppPrefs.setLastEncryptedBackupAt(this, now);
        AppPrefs.setBackupReminderSnoozedUntil(this, 0L);
        UiBridge.INSTANCE.setLastEncryptedBackupAt(now);
        refreshBackupReminder();
    }

    // ------------------------------------------------------------------ migration deeplink / QR

    /**
     * In-progress deeplink batch export; null when idle. Kept across the chooser hand-off so
     * that onResume can re-offer the batch menu — the same flow the scan screen uses for
     * multi-page Google migration QRs: send one batch, come back, keep going.
     */
    private List<String> _deeplinkBatches;
    private boolean[] _deeplinkSent;
    private int _deeplinkPending = -1;
    private int _deeplinkTotalEntries;

    /**
     * Sends the whole vault as otpauth-migration deeplink INTENTS. Unlike sharing the link as
     * text, an ACTION_VIEW hand-off puts the URI straight into another validator's import flow.
     * The migration format carries at most ten entries per link; more than that asks which batch
     * to send first, then returns to the same menu after every send (sent batches turn green).
     */
    private void shareDeeplink(List<TotpEntry> entries) {
        List<String> uris = io.blockman.totpull.format.MigrationExporter.toMigrationUris(entries);
        if (uris.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        if (uris.size() == 1) {
            sendDeeplink(uris.get(0));
            return;
        }
        _deeplinkBatches = uris;
        _deeplinkSent = new boolean[uris.size()];
        _deeplinkPending = -1;
        _deeplinkTotalEntries = entries.size();
        showDeeplinkBatchMenu();
    }

    /**
     * The batch picker. Rebuilt (with fresh green marks) on every re-show, so the state in
     * {@code _deeplinkSent} is the single source of truth. Sent batches stay clickable: that
     * is the "re-send" path in case the target app dropped the import.
     */
    private void showDeeplinkBatchMenu() {
        final List<String> batches = _deeplinkBatches;
        if (batches == null) {
            return;
        }
        int total = batches.size();
        java.util.ArrayList<DeeplinkBatchItem> items = new java.util.ArrayList<>();
        for (int i = 0; i < total; i++) {
            int from = i * 10 + 1;
            int to = Math.min((i + 1) * 10, _deeplinkTotalEntries);
            boolean sent = _deeplinkSent != null && i < _deeplinkSent.length && _deeplinkSent[i];
            items.add(new DeeplinkBatchItem(
                    getString(R.string.deeplink_batch_item, i + 1, total, from, to),
                    sent));
        }
        UiBridge.INSTANCE.requestDeeplinkBatch(new DeeplinkBatchRequest(
                items,
                which -> {
                    _deeplinkPending = which;
                    if (which >= 0 && which < batches.size()) {
                        sendDeeplink(batches.get(which));
                    }
                },
                () -> clearDeeplinkState()
        ));
    }

    private void clearDeeplinkState() {
        _deeplinkBatches = null;
        _deeplinkSent = null;
        _deeplinkPending = -1;
        UiBridge.INSTANCE.requestDeeplinkBatch(null);
    }

    private void sendDeeplink(String uri) {
        // Native chooser, nothing excluded: TOTPull itself is always an option (it imports the
        // link back into the vault), and whatever validators the device has appear alongside.
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        startActivity(Intent.createChooser(view, getString(R.string.deeplink_pick_title)));
    }

    /** Shows the migration export as scannable QR code(s), one page per ten entries. */
    private void showMigrationQrDialog(List<TotpEntry> entries) {
        List<String> uris = io.blockman.totpull.format.MigrationExporter.toMigrationUris(entries);
        StringBuilder sizes = new StringBuilder();
        for (String u : uris) {
            sizes.append(u.length()).append(" ");
        }
        android.util.Log.i("TOTPull", "migration uris: entries=" + entries.size()
                + " pages=" + uris.size() + " lens=[" + sizes + "]");
        if (uris.isEmpty()) {
            toast(getString(R.string.export_empty));
            return;
        }
        View view = getLayoutInflater().inflate(R.layout.dialog_qr, null);
        ImageView image = view.findViewById(R.id.qr_image);
        TextView page = view.findViewById(R.id.qr_page);
        TextView hint = view.findViewById(R.id.qr_hint);
        View pager = view.findViewById(R.id.qr_pager);

        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
                new MaterialAlertDialogBuilder(this)
                        .setTitle(getString(R.string.export_qr_title)
                                + (uris.size() > 1
                                ? getString(R.string.qr_pages_suffix, uris.size()) : ""))
                        .setView(view)
                        .setPositiveButton(R.string.close, null);

        final androidx.appcompat.app.AlertDialog dialog = builder.create();
        dialog.show();

        final int[] index = {0};
        Runnable render = () -> {
            android.graphics.Bitmap bmp = renderQr(uris.get(index[0]), 720);
            if (bmp == null) {
                dialog.dismiss();
                toast(getString(R.string.export_failed));
                return;
            }
            image.setImageBitmap(bmp);
            page.setText(getString(R.string.qr_page, index[0] + 1, uris.size()));
            hint.setText(uris.size() > 1 ? R.string.qr_hint_multi : R.string.qr_hint);
        };
        view.findViewById(R.id.btn_qr_prev).setOnClickListener(v -> {
            if (index[0] > 0) {
                index[0]--;
                render.run();
            }
        });
        view.findViewById(R.id.btn_qr_next).setOnClickListener(v -> {
            if (index[0] < uris.size() - 1) {
                index[0]++;
                render.run();
            }
        });
        pager.setVisibility(uris.size() > 1 ? View.VISIBLE : View.GONE);
        render.run();
    }

    /** Renders one QR code; null when the payload is too big for the format. */
    private android.graphics.Bitmap renderQr(String content, int size) {
        try {
            java.util.EnumMap<com.google.zxing.EncodeHintType, Object> hints =
                    new java.util.EnumMap<>(com.google.zxing.EncodeHintType.class);
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 1);
            com.google.zxing.common.BitMatrix matrix = new com.google.zxing.qrcode.QRCodeWriter()
                    .encode(content, com.google.zxing.BarcodeFormat.QR_CODE, size, size, hints);
            int width = matrix.getWidth();
            int[] pixels = new int[width * width];
            for (int y = 0; y < width; y++) {
                for (int x = 0; x < width; x++) {
                    pixels[y * width + x] = matrix.get(x, y)
                            ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                    width, width, android.graphics.Bitmap.Config.ARGB_8888);
            bmp.setPixels(pixels, 0, width, 0, 0, width, width);
            return bmp;
        } catch (Exception e) {
            android.util.Log.e("TOTPull", "qr render failed for "
                    + content.length() + " chars", e);
            return null;
        }
    }

    private void onEntryClicked(TotpEntry entry) {
        if (!entry.isSupported()) {
            toast(getString(R.string.unsupported_type));
            return;
        }
        List<TotpEntry> previous = copyVault(_entries);
        long previousCounter = entry.counter;
        if (entry.isHotp()) {
            entry.counter = entry.counter + 1;
        }
        entry.usageCount = entry.usageCount + 1;
        entry.lastUsedAt = System.currentTimeMillis();

        for (TotpEntry e : _entries) {
            if (e.id.equals(entry.id)) {
                e.counter = entry.counter;
                e.usageCount = entry.usageCount;
                e.lastUsedAt = entry.lastUsedAt;
                break;
            }
        }
        saveEntriesAsync(previous);

        String code = TotpGenerator.generate(entry);
        if (code.isEmpty()) {
            toast(getString(R.string.unsupported_type));
            return;
        }
        copySensitiveText("TOTP", code);
        UiBridge.INSTANCE.markCopied(entry.id);
        UiBridge.INSTANCE.notifyDataChanged();
        toast(getString(R.string.copied));
        if (entry.isHotp()) {
            showHotpUndo(entry.id, previousCounter);
        }
    }

    /** Looks up the known extract sources; shared with EditGroupActivity. */
    static ExtractTarget findTarget(String packageName) {
        for (ExtractTarget target : EXTRACT_TARGETS) {
            if (target.packageName.equals(packageName)) {
                return target;
            }
        }
        return null;
    }

    /** Dialog rows showing a label plus the LSPosed and root capability icons. */
    private ArrayAdapter<String> iconRowAdapter(String[] labels, boolean[] lsposed, boolean[] root) {
        boolean[] enabled = new boolean[labels.length];
        boolean[] xposedAvailable = new boolean[labels.length];
        boolean[] rootAvailable = new boolean[labels.length];
        for (int i = 0; i < labels.length; i++) {
            enabled[i] = true;
            xposedAvailable[i] = lsposed[i];
            rootAvailable[i] = root[i];
        }
        return iconRowAdapter(labels, null, lsposed, root, enabled, xposedAvailable, rootAvailable);
    }

    private ArrayAdapter<String> iconRowAdapter(
            String[] labels,
            String[] statuses,
            boolean[] lsposed,
            boolean[] root,
            boolean[] enabled,
            boolean[] xposedAvailable,
            boolean[] rootAvailable) {
        return new ArrayAdapter<String>(this, R.layout.item_extract_target, labels) {
            @Override
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                return position >= 0 && position < enabled.length && enabled[position];
            }

            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View row = convertView;
                if (row == null) {
                    row = LayoutInflater.from(getContext())
                            .inflate(R.layout.item_extract_target, parent, false);
                }
                boolean rowEnabled = isEnabled(position);
                TextView labelView = row.findViewById(R.id.target_label);
                labelView.setText(getItem(position));
                labelView.setTextColor(getColor(rowEnabled
                        ? R.color.text_primary : R.color.text_tertiary));
                labelView.setAlpha(rowEnabled ? 1f : 0.52f);

                TextView statusView = row.findViewById(R.id.target_status);
                String status = statuses != null && position < statuses.length
                        ? statuses[position] : null;
                if (status == null || status.isEmpty()) {
                    statusView.setVisibility(View.GONE);
                } else {
                    statusView.setText(status);
                    statusView.setVisibility(View.VISIBLE);
                    statusView.setTextColor(getColor(R.color.status_warn_fg));
                    statusView.setAlpha(0.85f);
                }

                bindCapabilityIcon(row.findViewById(R.id.target_lsposed),
                        lsposed[position], xposedAvailable[position]);
                bindCapabilityIcon(row.findViewById(R.id.target_root),
                        root[position], rootAvailable[position]);
                row.setEnabled(rowEnabled);
                row.setAlpha(rowEnabled ? 1f : 0.72f);
                return row;
            }
        };
    }

    private void bindCapabilityIcon(ImageView icon, boolean visible, boolean available) {
        if (!visible) {
            icon.setVisibility(View.GONE);
            return;
        }
        icon.setVisibility(View.VISIBLE);
        int color = getColor(available ? R.color.accent : R.color.text_tertiary);
        icon.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        icon.setAlpha(available ? 1f : 0.35f);
    }

    /**
     * Defense-in-depth: refuse extraction when the source app is missing, or when it is neither
     * in the module's scope nor readable with root.
     *
     * @return true when the caller must stop
     */
    private boolean refuseExtractIfUnprivileged(ExtractTarget target) {
        ExtractBlock block =
                targetInfo(target, HookStatus.isPackageInScope(target.packageName)).getBlock();
        if (block == null) {
            return false;
        }
        toast(block == ExtractBlock.NOT_INSTALLED
                ? getString(R.string.probe_not_installed, target.label(this))
                : getString(block.getHintRes()));
        UiBridge.INSTANCE.clearPendingImportOrigin();
        return true;
    }

    /** Module route of a route dialog; the scope may have changed while the dialog was open. */
    private void probeIfInScope(ExtractTarget target) {
        if (!HookStatus.isPackageInScope(target.packageName)) {
            toast(getString(HookStatus.isServiceBound()
                    ? R.string.app_not_in_scope : R.string.app_requires_xposed));
            UiBridge.INSTANCE.clearPendingImportOrigin();
            return;
        }
        tryFastPathThenBroadcast(target);
    }

    /**
     * Xposed import with optional root fast path: read {@link Capabilities#SNAPSHOT_NAME}
     * first when root and the setting are on, else wake the source for a module broadcast.
     */
    private void tryFastPathThenBroadcast(ExtractTarget target) {
        if (_pendingProbe != null) {
            cancelPendingProbeQuietly();
        }
        if (Capabilities.hasRoot(this) && Capabilities.fastPathEnabled(this)) {
            toast(getString(R.string.probe_requesting, target.label(this)));
            new Thread(() -> {
                String body = Capabilities.readSnapshot(this, target.packageName);
                runOnUiThread(() -> {
                    if (body != null && applySnapshot(target, body)) {
                        setModuleReady(Boolean.TRUE);
                        if (Capabilities.hasRoot(this)) {
                            new Thread(() -> Capabilities.deleteSnapshot(target.packageName)).start();
                        }
                        refreshInfo();
                        return;
                    }
                    // Missing or unreadable snapshot only means fall back to broadcast this round.
                    refreshInfo();
                    probeViaBroadcast(target);
                });
            }).start();
            return;
        }
        probeViaBroadcast(target);
    }

    // ------------------------------------------------------------------ capabilities

    /**
     * Re-runs detection and repaints the info page.
     *
     * <p>"No answer" is reported as such instead of being cached as a refusal. Only a check the
     * user asked for waits long enough for a consent prompt and announces its result.
     */
    private void checkRoot(boolean userInitiated) {
        if (!_rootChecking.compareAndSet(false, true)) {
            return;
        }
        if (userInitiated) {
            UiBridge.INSTANCE.setRootDetecting(true);
        }
        boolean before = Capabilities.hasRoot(this);
        new Thread(() -> {
            try {
                // The previous answer stays visible until the new one overwrites it.
                int state = Capabilities.detectRoot(this);
                boolean granted = state == Capabilities.ROOT_GRANTED;
                if (userInitiated || (granted && !before)) {
                    refreshModuleStateBlocking();
                }
                runOnUiThread(() -> {
                    if (userInitiated && !granted) {
                        toast(getString(state == Capabilities.ROOT_TIMEOUT
                                ? R.string.root_timeout_hint : R.string.root_denied_hint));
                    }
                });
            } finally {
                // Counted from the answer: a consent prompt pauses and resumes this activity, and
                // that resume must not ask all over again.
                _lastRootAttempt = SystemClock.elapsedRealtime();
                _rootChecking.set(false);
                runOnUiThread(() -> {
                    UiBridge.INSTANCE.setRootDetecting(false);
                    refreshInfo();
                });
            }
        }).start();
    }

    /**
     * Root is granted in another app. Asked once per process; while it is missing, every later
     * resume asks again.
     */
    private void refreshRootIfDue() {
        boolean due = _lastRootAttempt == 0
                || (!Capabilities.hasRoot(this)
                && SystemClock.elapsedRealtime() - _lastRootAttempt > ROOT_REFRESH_MS);
        if (due) {
            checkRoot(false);
        }
    }

    /** Only root can answer this; without it we leave {@link #_moduleReady} unknown. */
    private void refreshModuleStateBlocking() {
        if (HookStatus.isActive()) {
            setModuleReady(Boolean.TRUE);
            return;
        }
        if (!Capabilities.hasRoot(this)) {
            return;
        }
        for (ExtractTarget target : EXTRACT_TARGETS) {
            if (Capabilities.readSnapshot(this, target.packageName) != null) {
                setModuleReady(Boolean.TRUE);
                return;
            }
        }
        if (!Boolean.TRUE.equals(_moduleReady)) {
            setModuleReady(Boolean.FALSE);
        }
    }

    // ------------------------------------------------------------------ on-demand extraction

    /**
     * Shows the outcome of the last round. The answer itself is handled by {@link ProbeReceiver},
     * which survives this activity being backgrounded or killed.
     */
    private void showProbeReport() {
        // Entries pulled in the last round wait here for the user's selection; the manager
        // replaces the plain report dialog, because it already shows everything the report
        // carried (count, source) plus per-entry control.
        List<TotpEntry> incoming = ProbeReceiver.takeIncoming(this);
        List<String> probeWarnings = new ArrayList<>();
        if (incoming != null && !incoming.isEmpty()) {
            List<TotpEntry> supported = new ArrayList<>();
            for (TotpEntry entry : incoming) {
                if (entry != null && entry.isSupported()) {
                    supported.add(entry);
                } else if (entry != null) {
                    probeWarnings.add(getString(R.string.warn_skip_unsupported_type));
                }
            }
            incoming = supported;
        }
        if (incoming != null && incoming.isEmpty() && !probeWarnings.isEmpty()) {
            toast(getString(R.string.import_skipped_unsupported, probeWarnings.size()));
            incoming = null;
        }
        if (incoming != null && !incoming.isEmpty()) {
            String targetPackage = incoming.get(0).sourcePackage;
            if (targetPackage == null || targetPackage.isEmpty()) {
                targetPackage = _pendingProbe != null ? _pendingProbe.packageName : _lastProbePackage;
            }
            long roundId = _lastProbeRoundId != 0L
                    ? _lastProbeRoundId : ProbeReceiver.pendingSince(this);
            _pendingProbe = null;
            _handler.removeCallbacks(_probeTimeout);
            _handler.removeCallbacksAndMessages(PROBE_RETRY_TOKEN);
            ProbeReceiver.clearPending(this);
            clearPendingProbeUi();
            sendRoundDone(targetPackage, roundId);
            setModuleReady(Boolean.TRUE);
            reload();

            String source = summarizeSources(incoming);
            TransferManagerDialog.show(this, getString(R.string.transfer_import_title),
                    getString(R.string.transfer_summary_import, incoming.size(), source),
                    incoming, false, null, existingVaultKeys(),
                    probeWarnings.isEmpty() ? null : probeWarnings, selected -> {
                        if (selected.isEmpty()) {
                            return;
                        }
                        List<TotpEntry> all = _store.load();
                        if (_store.readFailed()) {
                            toast(getString(R.string.probe_vault_unreadable));
                            return;
                        }
                        TotpStore.uniquifyIncomingIds(all, selected);
                        all.addAll(selected);
                        if (!_store.save(all)) {
                            toast(getString(R.string.probe_save_failed));
                            return;
                        }
                        reload();
                        toast(getString(R.string.import_ok, source, selected.size()));
                    });
            refreshInfo();
            return;
        }

        JSONObject report = ProbeReceiver.takeReport(this);
        if (report != null) {
            String targetPackage = _pendingProbe != null
                    ? _pendingProbe.packageName : _lastProbePackage;
            long roundId = _lastProbeRoundId != 0L
                    ? _lastProbeRoundId : ProbeReceiver.pendingSince(this);
            if (roundId == 0L) {
                roundId = report.optLong("round_id", 0L);
            }
            if (roundId == 0L) {
                roundId = ProbeReceiver.activeRoundId(this);
            }
            _pendingProbe = null;
            _handler.removeCallbacks(_probeTimeout);
            _handler.removeCallbacksAndMessages(PROBE_RETRY_TOKEN);
            ProbeReceiver.clearPending(this);
            clearPendingProbeUi();
            sendRoundDone(targetPackage, roundId);
            UiBridge.INSTANCE.clearPendingImportOrigin();

            boolean ok = report.optBoolean("ok", false);
            boolean duplicate = report.optBoolean("duplicate", false);
            String name = report.optString("name", "");
            String error = report.optString("error", "");
            String custom = report.optString("message", "");
            String message;
            if (!custom.isEmpty()) {
                message = custom;
            } else if (ok) {
                message = getString(duplicate ? R.string.report_duplicate : R.string.report_ok,
                        name);
            } else {
                message = getString(R.string.report_failed, error);
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.report_title)
                    .setMessage(message)
                    .setPositiveButton(R.string.report_stay, null)
                    .show();

            setModuleReady(Boolean.TRUE);
            reload();
            refreshInfo();
            return;
        }

        // Nothing came back and the round has been silent for too long: tell the user instead of
        // leaving them wondering why they were bounced into the other app. A live waiting
        // heartbeat from the scoped app keeps the round open.
        long since = ProbeReceiver.pendingSince(this);
        long lastSync = ProbeReceiver.lastSyncAt(this);
        if (since > 0 && ProbeResultGate.timedOut(
                since, lastSync, System.currentTimeMillis(), PROBE_TIMEOUT_MS)) {
            String targetPackage = _pendingProbe != null
                    ? _pendingProbe.packageName : _lastProbePackage;
            ProbeReceiver.clearPending(this);
            String label = _pendingProbe == null ? getString(R.string.app_name) : _pendingProbe.label(this);
            _pendingProbe = null;
            sendRoundDone(targetPackage, since);
            _handler.removeCallbacks(_probeTimeout);
            _handler.removeCallbacksAndMessages(PROBE_RETRY_TOKEN);
            clearPendingProbeUi();
            UiBridge.INSTANCE.clearPendingImportOrigin();
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.report_title)
                    .setMessage(getString(R.string.report_timeout, label))
                    .setPositiveButton(R.string.report_stay, null)
                    .show();
            return;
        }
        if (since > 0L) {
            syncPendingProbeUi();
            return;
        }
        // Overlay cancel (or another closer) already dropped the pending round while this
        // activity was paused; clear the leftover waiting banner instead of leaving it stuck.
        if (_pendingProbe != null
                || UiBridge.INSTANCE.readPendingProbeLabel() != null) {
            closeCancelledRoundFromOverlay(null);
        }
    }

    /** Overlay Cancel extras on a bring-back Intent: {@code cancelled} / {@code phase=cancelled}. */
    private static boolean isCancelledProbeIntent(Intent intent) {
        if (intent == null) {
            return false;
        }
        if (intent.getBooleanExtra("cancelled", false)) {
            return true;
        }
        return "cancelled".equals(intent.getStringExtra("phase"));
    }

    /**
     * Overlay cancel reached TOTPull: drop the waiting banner and confirm ROUND_DONE so the
     * target overlay can dismiss.
     */
    private void closeCancelledRoundFromOverlay(Intent intent) {
        String targetPackage = _pendingProbe != null ? _pendingProbe.packageName : _lastProbePackage;
        if ((targetPackage == null || targetPackage.isEmpty()) && intent != null) {
            targetPackage = intent.getStringExtra("source_package");
        }
        long roundId = _lastProbeRoundId != 0L
                ? _lastProbeRoundId : ProbeReceiver.pendingSince(this);
        if (roundId == 0L && intent != null) {
            roundId = intent.getLongExtra(ProbeReceiver.EXTRA_ROUND_ID, 0L);
        }
        if (roundId == 0L) {
            roundId = ProbeReceiver.activeRoundId(this);
        }
        _pendingProbe = null;
        _handler.removeCallbacks(_probeTimeout);
        _handler.removeCallbacksAndMessages(PROBE_RETRY_TOKEN);
        ProbeReceiver.clearPending(this);
        clearPendingProbeUi();
        UiBridge.INSTANCE.clearPendingImportOrigin();
        sendRoundDone(targetPackage, roundId);
    }

    /**
     * Starts an import from a source app.
     *
     * <p>Two transports, picked automatically. With root we read the snapshot the module left in
     * the source app's private directory: instant, no wake-up, works whether or not that app is
     * running. Without root we have to ask over a broadcast, which Android defers for apps that
     * have been in the background for a while, hence the wake dialog further down.
     */
    private void startProbe(ExtractTarget target) {
        if (refuseExtractIfUnprivileged(target)) {
            return;
        }
        if (AEGIS_PACKAGE.equals(target.packageName)) {
            showAegisRouteDialog(target);
            return;
        }
        if (AZURE_PACKAGE.equals(target.packageName)) {
            showAzureRouteDialog(target);
            return;
        }
        if (Capabilities.supportsStandaloneRootImport(target.packageName)) {
            showGenericRouteDialog(target);
            return;
        }
        tryFastPathThenBroadcast(target);
    }

    /** Aegis has two valid transports: the unlocked in-memory vault, or the encrypted file. */
    private void showAegisRouteDialog(ExtractTarget target) {
        showRouteDialog(target, R.string.route_aegis_title, R.string.route_root_file,
                this::readAegisByRoot);
    }

    private void showRouteDialog(ExtractTarget target, int titleRes, int rootLabelRes,
            java.util.function.Consumer<ExtractTarget> rootAction) {
        boolean xposed = HookStatus.isPackageInScope(target.packageName);
        boolean root = Capabilities.hasRoot(this);
        boolean[] enabled = new boolean[]{xposed, root};
        new MaterialAlertDialogBuilder(this)
                .setTitle(titleRes)
                .setAdapter(iconRowAdapter(
                        new String[]{getString(R.string.route_module_read),
                                getString(rootLabelRes)},
                        null,
                        new boolean[]{true, false},
                        new boolean[]{false, true},
                        enabled,
                        new boolean[]{xposed, false},
                        new boolean[]{false, root}), (dialog, which) -> {
                    if (which == 0) {
                        probeIfInScope(target);
                    } else if (which == 1) {
                        if (!Capabilities.hasRoot(this)) {
                            toast(getString(R.string.app_requires_xposed_or_root));
                            return;
                        }
                        rootAction.accept(target);
                    }
                })
                .show();
    }

    private void readAegisByRoot(ExtractTarget target) {
        // Root state may have been cached before KernelSU/Magisk granted us. Re-check on demand
        // instead of trusting a stale "denied" value. Do the blocking su probe off the UI thread.
        new Thread(() -> {
            int rootState = Capabilities.detectRoot(this);
            if (rootState != Capabilities.ROOT_GRANTED) {
                runOnUiThread(() -> toast(rootState == Capabilities.ROOT_TIMEOUT
                        ? getString(R.string.root_timeout_hint)
                        : getString(R.string.root_needed_aegis)));
                return;
            }
            String vault = Capabilities.readAegisVault();
            runOnUiThread(() -> {
                if (vault == null) {
                    toast(getString(R.string.aegis_vault_unreadable, Capabilities.lastDiagnostic));
                } else {
                    askAegisPassword(vault);
                }
            });
        }).start();
    }

    /** Module read vs Root read for apps whose private files are plaintext on disk. */
    private void showGenericRouteDialog(ExtractTarget target) {
        boolean xposed = HookStatus.isPackageInScope(target.packageName);
        boolean root = Capabilities.hasRoot(this);
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.route_app_title, target.label(this)))
                .setAdapter(iconRowAdapter(
                        new String[]{getString(R.string.route_module_read),
                                getString(R.string.route_root_file)},
                        null,
                        new boolean[]{true, false},
                        new boolean[]{false, true},
                        new boolean[]{xposed, root},
                        new boolean[]{xposed, false},
                        new boolean[]{false, root}), (dialog, which) -> {
                    if (which == 0) {
                        probeIfInScope(target);
                    } else if (which == 1) {
                        if (!Capabilities.hasRoot(this)) {
                            toast(getString(R.string.app_requires_xposed_or_root));
                            return;
                        }
                        readTargetByRoot(target);
                    }
                })
                .show();
    }

    private void readTargetByRoot(ExtractTarget target) {
        new Thread(() -> {
            int rootState = Capabilities.detectRoot(this);
            if (rootState != Capabilities.ROOT_GRANTED) {
                runOnUiThread(() -> toast(rootState == Capabilities.ROOT_TIMEOUT
                        ? getString(R.string.root_timeout_hint)
                        : getString(R.string.root_needed_app, target.label(this))));
                return;
            }
            List<TotpEntry> entries = null;
            String error = null;
            File copiedDb = null;
            try {
                if (FreeOtpStore.isFreeOtpPackage(target.packageName)) {
                    String xml = Capabilities.readFreeOtpTokens(target.packageName);
                    if (xml != null) {
                        entries = FreeOtpStore.parseTokensXml(xml, target.packageName,
                                target.label(this));
                    }
                    if ((entries == null || entries.isEmpty())
                            && FREEOTP_PLUS_PACKAGE.equals(target.packageName)) {
                        copiedDb = Capabilities.copyFreeOtpPlusDatabase(this);
                        entries = copiedDb == null ? null : readFreeOtpPlusAccounts(copiedDb,
                                target.packageName, target.label(this));
                    }
                    if (entries == null) {
                        error = getString(R.string.app_data_unreadable,
                                target.label(this), Capabilities.lastDiagnostic);
                    }
                } else if (TWOFAS_PACKAGE.equals(target.packageName)) {
                    copiedDb = Capabilities.copyTwoFasDatabase(this);
                    entries = copiedDb == null ? null : readTwoFasAccounts(copiedDb);
                    if (entries == null) {
                        error = getString(R.string.app_data_unreadable,
                                target.label(this), Capabilities.lastDiagnostic);
                    }
                } else if (AUTHY_PACKAGE.equals(target.packageName)) {
                    String xml = Capabilities.readAuthyTokens();
                    if (xml == null) {
                        error = getString(R.string.app_data_unreadable,
                                target.label(this), Capabilities.lastDiagnostic);
                    } else if (AuthyStore.looksEncrypted(xml)) {
                        error = getString(R.string.authy_encrypted);
                    } else {
                        entries = AuthyStore.parseXml(xml);
                    }
                } else if (ANDOTP_PACKAGE.equals(target.packageName)) {
                    String json = Capabilities.readAndOtpJson();
                    if (json == null) {
                        error = getString(R.string.andotp_missing, Capabilities.lastDiagnostic);
                    } else if (AndOtpStore.looksEncrypted(json)) {
                        error = getString(R.string.andotp_encrypted);
                    } else {
                        entries = AndOtpStore.parse(json);
                    }
                } else if (STRATUM_PACKAGE.equals(target.packageName)) {
                    copiedDb = Capabilities.copyStratumDatabase(this);
                    if (copiedDb == null) {
                        error = getString(R.string.app_data_unreadable,
                                target.label(this), Capabilities.lastDiagnostic);
                    } else {
                        io.blockman.totpull.format.StratumStore.ParseResult parsed =
                                io.blockman.totpull.format.StratumStore.parse(
                                        copiedDb, target.packageName, target.label(this));
                        if (!parsed.warnings.isEmpty() && parsed.entries.isEmpty()) {
                            error = parsed.warnings.get(0);
                        } else {
                            entries = parsed.entries;
                            _pendingImportWarnings = parsed.warnings.isEmpty()
                                    ? null : new ArrayList<>(parsed.warnings);
                        }
                    }
                } else if (BITWARDEN_AUTH_PACKAGE.equals(target.packageName)) {
                    copiedDb = Capabilities.copyBitwardenAuthenticatorDatabase(this);
                    if (copiedDb == null) {
                        error = getString(R.string.app_data_unreadable,
                                target.label(this), Capabilities.lastDiagnostic);
                    } else {
                        io.blockman.totpull.format.BitwardenAuthStore.ParseResult parsed =
                                io.blockman.totpull.format.BitwardenAuthStore.parse(
                                        copiedDb, target.packageName, target.label(this));
                        if (!parsed.warnings.isEmpty()) {
                            error = parsed.warnings.get(0);
                        } else {
                            entries = parsed.entries;
                        }
                    }
                }
            } catch (Exception e) {
                error = getString(R.string.app_data_unreadable,
                        target.label(this), String.valueOf(e.getMessage()));
            } finally {
                Capabilities.deleteCopiedDatabase(copiedDb);
            }
            final List<TotpEntry> parsed = entries;
            final String failure = error;
            runOnUiThread(() -> {
                if (failure != null) {
                    toast(failure);
                } else if (parsed == null || parsed.isEmpty()) {
                    toast(getString(R.string.probe_empty, target.label(this)));
                } else {
                    applyExtractedEntries(target, parsed);
                }
            });
        }).start();
    }

    private List<TotpEntry> readFreeOtpPlusAccounts(File db, String packageName, String label) {
        List<TotpEntry> out = new ArrayList<>();
        SQLiteDatabase sql = null;
        Cursor rows = null;
        try {
            sql = SQLiteDatabase.openDatabase(db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
            rows = sql.rawQuery("SELECT * FROM " + FreeOtpStore.PLUS_TABLE, null);
            while (rows.moveToNext()) {
                TotpEntry entry = FreeOtpStore.fromOtpTokenRow(
                        cursorString(rows, "secret"),
                        cursorString(rows, "issuer"),
                        cursorString(rows, "label"),
                        firstCursor(rows, "tokenType", "type"),
                        firstCursor(rows, "algorithm", "algo"),
                        cursorInt(rows, "digits", 6),
                        cursorInt(rows, "period", 30),
                        cursorLong(rows, "counter", 0),
                        cursorString(rows, "encryptionType"),
                        cursorString(rows, "categories"),
                        packageName, label);
                if (entry != null) {
                    out.add(entry);
                }
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (rows != null) {
                rows.close();
            }
            if (sql != null) {
                sql.close();
            }
        }
        return out;
    }

    private List<TotpEntry> readTwoFasAccounts(File db) {
        List<TotpEntry> out = new ArrayList<>();
        SQLiteDatabase sql = null;
        Cursor groupsCursor = null;
        Cursor rows = null;
        try {
            byte[] header = new byte[16];
            java.io.FileInputStream in = new java.io.FileInputStream(db);
            try {
                int read = in.read(header);
                if (read < 16 || !TwoFasStore.isPlainSqlite(header)) {
                    return null;
                }
            } finally {
                in.close();
            }
            sql = SQLiteDatabase.openDatabase(db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
            java.util.Map<String, String> groups = new java.util.HashMap<>();
            try {
                groupsCursor = sql.rawQuery("SELECT id, name FROM groups", null);
                int idIdx = groupsCursor.getColumnIndex("id");
                int nameIdx = groupsCursor.getColumnIndex("name");
                while (groupsCursor.moveToNext()) {
                    if (idIdx >= 0 && nameIdx >= 0) {
                        groups.put(groupsCursor.getString(idIdx), groupsCursor.getString(nameIdx));
                    }
                }
            } catch (Exception ignored) {
            }
            rows = sql.rawQuery("SELECT * FROM local_services", null);
            while (rows.moveToNext()) {
                TotpEntry entry = twoFasEntryFromCursor(rows, groups);
                if (entry != null) {
                    out.add(entry);
                }
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (groupsCursor != null) {
                groupsCursor.close();
            }
            if (rows != null) {
                rows.close();
            }
            if (sql != null) {
                sql.close();
            }
        }
        return out;
    }

    private static TotpEntry twoFasEntryFromCursor(Cursor rows, java.util.Map<String, String> groups) {
        String secret = cursorString(rows, "secret");
        String name = cursorString(rows, "name");
        String account = firstCursor(rows, "otpAccount", "account");
        String issuer = firstCursor(rows, "otpIssuer", "issuer");
        int digits = cursorInt(rows, "otpDigits", 6);
        int period = cursorInt(rows, "otpPeriod", 30);
        String algorithm = firstCursor(rows, "otpAlgorithm", "algorithm");
        String type = firstCursor(rows, "authType", "type", "tokenType");
        long counter = cursorLong(rows, "hotpCounter", cursorLong(rows, "otpCounter", 0));
        String groupId = cursorString(rows, "groupId");
        int deletedIdx = rows.getColumnIndex("isDeleted");
        if (deletedIdx >= 0 && !rows.isNull(deletedIdx) && rows.getInt(deletedIdx) != 0) {
            return null;
        }
        return TwoFasStore.fromRow(secret, name, account, issuer, digits, period,
                algorithm, type, counter, TwoFasStore.groupName(groups, groupId));
    }

    private static String firstCursor(Cursor rows, String... names) {
        for (String name : names) {
            String value = cursorString(rows, name);
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String cursorString(Cursor rows, String column) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return "";
        }
        return rows.getString(idx);
    }

    private static int cursorInt(Cursor rows, String column, int fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getInt(idx);
    }

    private static long cursorLong(Cursor rows, String column, long fallback) {
        int idx = rows.getColumnIndex(column);
        if (idx < 0 || rows.isNull(idx)) {
            return fallback;
        }
        return rows.getLong(idx);
    }

    /** Azure has two transports: module read (no root) or root database read. */
    private void showAzureRouteDialog(ExtractTarget target) {
        showRouteDialog(target, R.string.route_azure_title, R.string.route_root_db,
                this::readAzureByRoot);
    }

    private void readAzureByRoot(ExtractTarget target) {
        new Thread(() -> {
            int rootState = Capabilities.detectRoot(this);
            if (rootState != Capabilities.ROOT_GRANTED) {
                runOnUiThread(() -> toast(rootState == Capabilities.ROOT_TIMEOUT
                        ? getString(R.string.root_timeout_hint)
                        : getString(R.string.root_needed_azure)));
                return;
            }
            File db = null;
            org.json.JSONArray uris = null;
            try {
                db = Capabilities.copyAzureDatabase(this);
                uris = db == null ? null : readAzureAccounts(db);
            } finally {
                Capabilities.deleteCopiedDatabase(db);
            }
            final org.json.JSONArray parsed = uris;
            runOnUiThread(() -> {
                if (parsed == null || parsed.length() == 0) {
                    toast(getString(R.string.azure_db_unreadable, Capabilities.lastDiagnostic));
                } else {
                    applySnapshotBatch(target, parsed);
                }
            });
        }).start();
    }

    /**
     * Reads OATH accounts out of the copied PhoneFactor database and returns ready-made otpauth
     * URIs. {@code oath_secret_key} is Base64 of the raw HMAC key; re-encode as base32 so the rest
     * of TOTPull sees the same shape as every other importer.
     *
     * <p>Microsoft's software OATH tokens are TOTP/SHA1 with an 8-digit code, so we pin those
     * parameters here instead of relying on the otpauth defaults.
     */
    private org.json.JSONArray readAzureAccounts(File db) {
        org.json.JSONArray out = new org.json.JSONArray();
        SQLiteDatabase sql = null;
        Cursor c = null;
        try {
            sql = SQLiteDatabase.openDatabase(db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
            c = sql.rawQuery("SELECT username, oath_secret_key FROM accounts "
                    + "WHERE oath_enabled=1 AND oath_secret_key <> ''", null);
            int userIdx = c.getColumnIndex("username");
            int keyIdx = c.getColumnIndex("oath_secret_key");
            while (c.moveToNext()) {
                byte[] raw = TotpGenerator.base64Decode(c.getString(keyIdx));
                if (raw.length < 10) {
                    continue;
                }
                String secret = TotpGenerator.base32Encode(raw);
                String username = userIdx >= 0 ? c.getString(userIdx) : "";
                String uri = "otpauth://totp/Microsoft:" + android.net.Uri.encode(username)
                        + "?secret=" + secret + "&issuer=Microsoft"
                        + "&digits=8&period=30&algorithm=SHA1";
                out.put(uri);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) {
                c.close();
            }
            if (sql != null) {
                sql.close();
            }
        }
        return out;
    }

    /** Turns the module's snapshot into entries. Returns false when it carried nothing usable. */
    private boolean applySnapshot(ExtractTarget target, String body) {
        try {
            JSONObject json = new JSONObject(body);

            // Bitwarden snapshots written from single-item CipherView hooks are partial; only
            // accept fast-path snapshots produced from a full vault decrypt batch.
            if (BITWARDEN_PACKAGE.equals(target.packageName)
                    && !json.optBoolean("complete", false)) {
                return false;
            }

            // Google Authenticator (and any other bulk source) drops every account into one
            // "entries" array. Fold the whole batch in with a single vault write.
            org.json.JSONArray entries = json.optJSONArray("entries");
            if (entries != null) {
                return applySnapshotBatch(target, entries);
            }

            String uri = json.optString("otpauth", "");
            TotpEntry entry = uri.isEmpty() ? null : TotpEntry.fromOtpauth(uri);
            if (entry == null) {
                return false;
            }
            entry.sourcePackage = target.packageName;
            entry.sourceLabel = target.label(this);

            String puuid = json.optString("puuid", "");
            String created = json.optString("created_at", "");
            StringBuilder note = new StringBuilder();
            if (!puuid.isEmpty()) {
                note.append("puuid=").append(puuid);
            }
            if (!created.isEmpty()) {
                if (note.length() > 0) {
                    note.append('\n');
                }
                note.append("created_at=").append(created);
            }
            if (note.length() > 0) {
                entry.note = note.toString();
            }
            addEntry(entry);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Stores a whole snapshot batch in one pass, mirroring ProbeReceiver.handleEntries(). */
    private boolean applySnapshotBatch(ExtractTarget target, org.json.JSONArray array) {
        List<TotpEntry> incoming = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String uri = array.optString(i);
            if (ImportEngine.isUnsupportedOtpauth(uri)) {
                warnings.add(getString(R.string.warn_skip_unsupported_type));
                continue;
            }
            TotpEntry entry = TotpEntry.fromOtpauth(uri);
            if (entry == null) {
                continue;
            }
            entry.sourcePackage = target.packageName;
            entry.sourceLabel = target.label(this);
            incoming.add(entry);
        }
        if (incoming.isEmpty()) {
            if (!warnings.isEmpty()) {
                toast(getString(R.string.import_skipped_unsupported, warnings.size()));
            }
            return false;
        }
        _pendingImportWarnings = warnings.isEmpty() ? null : warnings;
        applyExtractedEntries(target, incoming);
        return true;
    }

    /** Confirms a parsed batch in the transfer manager, preserving group/note when present. */
    private void applyExtractedEntries(ExtractTarget target, List<TotpEntry> incoming) {
        for (TotpEntry entry : incoming) {
            entry.sourcePackage = target.packageName;
            entry.sourceLabel = target.label(this);
        }
        // Nothing touches the vault yet; the manager decides which rows come in. Returning
        // true even when the user declines: the snapshot was parsed fine, so falling back to
        // the broadcast probe would only pull the same batch again.
        List<String> warnings = _pendingImportWarnings;
        _pendingImportWarnings = null;
        TransferManagerDialog.show(this, getString(R.string.transfer_import_title),
                getString(R.string.transfer_summary_import, incoming.size(), target.label(this)),
                incoming, false, null, existingVaultKeys(), warnings, selected -> {
                    if (selected.isEmpty()) {
                        return;
                    }
                    List<TotpEntry> all = _store.load();
                    if (_store.readFailed()) {
                        toast(getString(R.string.probe_vault_unreadable));
                        return;
                    }
                    // Keep every answer as a separate row. De-duplication is a deliberate
                    // maintenance action in the manager, never something an import does silently.
                    TotpStore.uniquifyIncomingIds(all, selected);
                    all.addAll(selected);
                    if (!_store.save(all)) {
                        toast(getString(R.string.probe_save_failed));
                        return;
                    }
                    reload();
                    toast(getString(R.string.import_ok, target.label(this), selected.size()));
                });
    }

    /**
     * Asks the source app for the seed while keeping it in front of the user.
     *
     * <p>The module only answers from a live process, so the source app is launched right away
     * instead of waiting for it to time out in the background. Retries cover the few seconds that
     * process needs to boot and register its receiver. Answers land in {@link ProbeReceiver},
     * which is manifest-declared and therefore still receives them after this activity is
     * backgrounded.
     */
    private void probeViaBroadcast(ExtractTarget target) {
        _pendingProbe = target;
        ProbeReceiver.markPending(this, target.packageName);
        _lastProbePackage = target.packageName;
        _lastProbeRoundId = ProbeReceiver.pendingSince(this);

        // The answer arrives while this activity is in the background, and Android 10+ blocks a
        // receiver from bringing us back. A notification carrying the return trip is the reliable
        // path, so the permission is worth asking for before we leave rather than after the fact.
        if (needsNotificationPermission()) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIFY);
            return;
        }
        startProbeRound(target);
    }

    /** Launches the source app and starts asking it for the seed. */
    private void startProbeRound(ExtractTarget target) {
        UiBridge.INSTANCE.setPendingProbeLabel(target.label(this));
        UiBridge.INSTANCE.setPendingProbeDetail(null);
        toast(getString(R.string.probe_go_hint, target.label(this)));
        new Thread(() -> {
            boolean restartAdvised = false;
            try {
                long since = _lastProbeRoundId != 0L
                        ? _lastProbeRoundId : ProbeReceiver.pendingSince(this);
                ProbeRound.arm(HookStatus.SERVICE, target.packageName, since,
                        io.blockman.totpull.LocaleHelper.current(this),
                        ProbeReceiver.pendingRoundToken(this));
                // If the target process is already hooked with an older module generation,
                // prefer an in-place libxposed API 102 hot reload over killing the process.
                boolean hotReloaded = HotReloadManager.hotReloadTargetIfStale(
                        HookStatus.SERVICE, target.packageName);
                boolean restart = !hotReloaded
                        && ProbeRound.needsRestart(HookStatus.SERVICE, target.packageName);
                boolean stopped = restart && Capabilities.hasRoot(this)
                        && Capabilities.forceStop(target.packageName);
                restartAdvised = restart && !stopped;
            } catch (Throwable t) {
                android.util.Log.w("TOTPull", "prepare probe round failed", t);
            }
            final boolean advised = restartAdvised;
            runOnUiThread(() -> {
                _restartAdvised = advised;
                if (_pendingProbe != target) {
                    // Cancelled meanwhile; take back what we just published.
                    ProbeRound.disarm(HookStatus.SERVICE);
                    return;
                }
                launchProbeRound(target);
            });
        }).start();
    }

    private void launchProbeRound(ExtractTarget target) {
        // Asked before leaving: we may be frozen by the time the first retry is due. A live
        // process gets this one as soon as it is in front.
        sendProbe(target);
        launchTarget(target);
        long now = SystemClock.uptimeMillis();
        for (int delay : PROBE_RETRY_MS) {
            _handler.postAtTime(() -> {
                if (_pendingProbe != target) {
                    return;
                }
                sendProbe(target);
            }, PROBE_RETRY_TOKEN, now + delay);
        }
        scheduleProbeTimeout();
    }

    /** Without root only the user can restart the source app, so take them to where that is. */
    private void adviseRestartIfStillUnhooked() {
        ExtractTarget target = _pendingProbe;
        if (target == null || !_restartAdvised) {
            return;
        }
        new Thread(() -> {
            // It has been launched since, so "not hooked" now really means a leftover process.
            boolean unhooked = ProbeRound.needsRestart(HookStatus.SERVICE, target.packageName);
            runOnUiThread(() -> {
                if (!unhooked || _pendingProbe != target || isFinishing() || isDestroyed()) {
                    return;
                }
                _restartAdvised = false;
                onCancelPendingProbe();
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.report_title)
                        .setMessage(getString(R.string.report_restart_needed, target.label(this)))
                        .setPositiveButton(R.string.report_open_app_info, (d, w) -> startActivity(
                                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", target.packageName, null))))
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            });
        }).start();
    }

    private boolean needsNotificationPermission() {
        return Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm
                .PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                          int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIFY) {
            return;
        }
        // Either answer lets the round go ahead; without the permission we simply fall back to
        // trying to start the activity and, failing that, to the report on next launch.
        ExtractTarget target = _pendingProbe;
        if (target != null) {
            startProbeRound(target);
        }
    }

    private void sendProbe(ExtractTarget target) {
        Intent probe = new Intent(ACTION_PROBE);
        probe.setPackage(target.packageName);
        long roundId = _lastProbeRoundId != 0L
                ? _lastProbeRoundId : ProbeReceiver.pendingSince(this);
        if (roundId != 0L) {
            probe.putExtra(ProbeReceiver.EXTRA_ROUND_ID, roundId);
        }
        String roundToken = ProbeReceiver.pendingRoundToken(this);
        if (roundToken != null && !roundToken.isEmpty()) {
            probe.putExtra(ProbeReceiver.EXTRA_ROUND_TOKEN, roundToken);
        }
        probe.putExtra(ProbeReceiver.EXTRA_LOCALE, io.blockman.totpull.LocaleHelper.current(this));
        sendBroadcast(probe);
    }

    /** Stops waiting quietly. The dialog itself is driven by the pending timestamp on resume. */
    private final Runnable _probeTimeout = () -> {
        long since = ProbeReceiver.pendingSince(this);
        long lastSync = ProbeReceiver.lastSyncAt(this);
        if (since > 0L && !ProbeResultGate.timedOut(
                since, lastSync, System.currentTimeMillis(), PROBE_TIMEOUT_MS)) {
            scheduleProbeTimeout();
            syncPendingProbeUi();
            return;
        }
        _pendingProbe = null;
        _handler.removeCallbacksAndMessages(PROBE_RETRY_TOKEN);
        clearPendingProbeUi();
        UiBridge.INSTANCE.clearPendingImportOrigin();
    };

    /**
     * Wakes the source app so its module can answer.
     *
     * <p>Rebuilding around the resolved component (with {@code ACTION_MAIN} and without
     * {@code CATEGORY_LAUNCHER}) avoids OEM dual-app choosers on ColorOS. Launching without
     * {@code FLAG_ACTIVITY_NEW_TASK} first places standard target activities directly on top of
     * TOTPull's task, so exiting the target app (manually or via our fallback) returns straight
     * back to TOTPull instead of the home screen.
     */
    private void launchTarget(ExtractTarget target) {
        android.content.pm.PackageManager pm = getPackageManager();
        Intent base = pm.getLaunchIntentForPackage(target.packageName);
        if (base == null) {
            android.util.Log.w("TOTPull", "no launch intent for " + target.packageName);
            return;
        }
        AppLockManager.INSTANCE.suppressNextBackgroundLock();
        android.content.ComponentName component = base.getComponent();
        if (component != null) {
            try {
                Intent inTask = new Intent(Intent.ACTION_MAIN);
                inTask.setComponent(component);
                startActivity(inTask);
                return;
            } catch (Throwable t) {
                android.util.Log.w("TOTPull", "in-task launch failed for "
                        + target.packageName + ", trying new task", t);
            }
            try {
                Intent direct = new Intent(Intent.ACTION_MAIN);
                direct.setComponent(component);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(direct);
                return;
            } catch (Throwable t) {
                android.util.Log.w("TOTPull", "direct launch failed for "
                        + target.packageName + ", falling back", t);
            }
        }
        try {
            base.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(base);
        } catch (Throwable t) {
            android.util.Log.w("TOTPull", "fallback launch failed for " + target.packageName, t);
        }
    }

    private boolean isInstalled(String packageName) {
        try {
            getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void scanQr() {
        AppLockManager.INSTANCE.suppressNextBackgroundLock();
        startActivityForResult(new Intent(this, ScanActivity.class), REQ_SCAN);
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        AppLockManager.INSTANCE.suppressNextBackgroundLock();
        startActivityForResult(intent, REQ_OPEN_FILE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SCAN && resultCode == RESULT_OK && data != null) {
            String text = data.getStringExtra(ScanActivity.EXTRA_TEXT);
            if (text != null && !text.isEmpty()) {
                applyImport(text);
            }
            return;
        }
        if (requestCode == REQ_OPEN_FILE && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            importFromUri(data.getData());
            return;
        }
        if (requestCode == REQ_OPEN_TREE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri treeUri = data.getData();
                int flags = data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (flags == 0) {
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                }
                try {
                    getContentResolver().takePersistableUriPermission(treeUri, flags);
                } catch (SecurityException e) {
                    Log.w("TOTPull", "persist auto-backup folder permission failed", e);
                }
                AutoBackupPrefs.setTreeUri(this, treeUri);
                syncAutoBackupEnabled();
                AutoBackupManager.INSTANCE.reschedule(this);
                UiBridge.INSTANCE.notifyAutoBackupChanged();
                toast(getString(R.string.auto_backup_saved));
            }
            return;
        }
        if (requestCode == REQ_SAVE_FILE) {
            final String content = _pendingSaveContent;
            final boolean encryptedTotpull = _pendingEncryptedTotpull;
            _pendingSaveContent = null;
            _pendingSaveFilename = null;
            _pendingEncryptedTotpull = false;
            if (resultCode == RESULT_OK && data != null && data.getData() != null
                    && content != null) {
                final Uri targetUri = data.getData();
                _importIo.execute(() -> {
                    boolean saved = false;
                    try (OutputStream os = getContentResolver().openOutputStream(targetUri)) {
                        if (os != null) {
                            os.write(content.getBytes(StandardCharsets.UTF_8));
                            os.flush();
                            saved = true;
                        }
                    } catch (Exception e) {
                        android.util.Log.e("TOTPull", "save export failed", e);
                    }
                    final boolean ok = saved;
                    runOnUiThread(() -> {
                        toast(getString(ok
                                ? R.string.export_saved : R.string.export_failed));
                        if (ok && encryptedTotpull) {
                            recordEncryptedBackup();
                        }
                    });
                });
            }
            return;
        }
        if (requestCode == REQ_EDIT_GROUP && resultCode == RESULT_OK
                && data != null) {
            String pkg = data.getStringExtra(EditGroupActivity.EXTRA_PACKAGE);
            if (data.getBooleanExtra(EditGroupActivity.EXTRA_EXPORT_GROUP, false)) {
                String targetPkg = pkg == null ? "" : pkg;
                List<TotpEntry> groupEntries = new ArrayList<>();
                for (TotpEntry e : _entries) {
                    String rowKey = e.sourcePackage == null ? "" : e.sourcePackage;
                    if (rowKey.equals(targetPkg)) {
                        groupEntries.add(e);
                    }
                }
                if (groupEntries.isEmpty()) {
                    toast(getString(R.string.group_export_empty));
                } else {
                    requireAppLockThen(R.string.app_lock_reauth_export,
                            () -> requestExportSheet(groupEntries));
                }
                return;
            }
            ExtractTarget target = pkg == null ? null : findTarget(pkg);
            if (target != null) {
                // Re-import from the source app; the probe flow owns the dialogs from here.
                startProbe(target);
            }
        }
    }

    private void importFromUri(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) {
                toast(getString(R.string.import_failed));
                return;
            }
            // Read to EOF: a single read() from a DocumentsProvider pipe may return fewer
            // bytes than the file holds, which used to truncate large vaults into garbage.
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[64 * 1024];
            int read;
            while ((read = is.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            if (buffer.size() <= 0) {
                toast(getString(R.string.import_failed));
                return;
            }
            applyImport(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            toast(getString(R.string.import_failed));
        }
    }

    private void applyImport(String text) {
        // All import paths funnel here, so this is the single place to catch encrypted
        // backups: ask for the password off-thread, then feed the decrypted JSON back
        // through the unchanged ImportEngine pipeline.
        if (TotpullBackup.isEncrypted(text)) {
            askTotpullPassword(text);
            return;
        }
        if (AegisVault.isEncrypted(text)) {
            askAegisPassword(text);
            return;
        }
        if (TwoFasVault.isEncrypted(text)) {
            askTwoFasPassword(text);
            return;
        }
        ImportEngine.Result result = ImportEngine.importText(text);
        if (result.needPassword) {
            showHostAlert(
                    getString(R.string.import_ente_title),
                    getString(R.string.import_ente_encrypted));
            return;
        }
        if (result.isEmpty()) {
            toast(emptyImportMessage(result));
            return;
        }

        // Nothing touches the vault yet: the manager lists what was parsed and the user
        // picks which rows come in. Duplicate secrets are allowed to coexist - cleaning
        // them up stays a separate, explicit operation.
        StringBuilder format = new StringBuilder(result.detectedFormat.isEmpty()
                ? getString(R.string.format_plain_text) : result.detectedFormat);
        StringBuilder hint = new StringBuilder();
        if (result.migrationSize > 1) {
            // Google exports split accounts across pages; show the collected progress and
            // remind the user that missing pages still need importing.
            format.append(getString(R.string.migration_collected_suffix,
                    result.migrationPages, result.migrationSize));
            if (result.migrationPages < result.migrationSize) {
                hint.append(getString(R.string.migration_remaining_prefix,
                        result.migrationSize - result.migrationPages));
            }
        }
        final String formatLabel = format.toString();
        final String afterHint = hint.toString();
        final TotpullBackup.LayoutState layoutState = result.layoutState;
        final TotpullBackup.PrefsState prefsState = result.prefsState;
        TransferManagerDialog.show(this, getString(R.string.transfer_import_title),
                getString(R.string.transfer_summary_import, result.entries.size(), formatLabel),
                result.entries, false, null, existingVaultKeys(), result.warnings,
                selected -> {
                    if (layoutState != null) {
                        offerTotpullRestore(selected, formatLabel, afterHint, layoutState,
                                prefsState);
                    } else {
                        saveImported(selected, formatLabel, afterHint);
                    }
                });
    }

    /**
     * After the user confirms TOTPull backup rows, ask whether grouping, sorting,
     * collapsed sections and vault order should come back with the entries.
     */
    private void offerTotpullRestore(List<TotpEntry> selected, String format, String afterHint,
            TotpullBackup.LayoutState layout, TotpullBackup.PrefsState prefs) {
        if (selected.isEmpty()) {
            return;
        }
        UiBridge.INSTANCE.requestTotpullRestore(new TotpullRestoreRequest(
                () -> { saveImportedTotpull(selected, format, afterHint, layout, prefs, true); },
                () -> { saveImportedTotpull(selected, format, afterHint, layout, prefs, false); }
        ));
    }

    private void saveImportedTotpull(List<TotpEntry> selected, String format, String afterHint,
            TotpullBackup.LayoutState layout, TotpullBackup.PrefsState prefs,
            boolean restoreLayout) {
        if (selected.isEmpty()) {
            return;
        }
        List<TotpEntry> current = _store.load();
        if (_store.readFailed()) {
            toast(getString(R.string.probe_vault_unreadable));
            return;
        }
        boolean vaultWasEmpty = current.isEmpty();
        // Selected rows already follow the backup order (the manager iterates the parsed
        // list, not its alphabetical view). An empty vault therefore lands 1:1; a merge
        // appends the imported rows in that same backup order.
        TotpStore.uniquifyIncomingIds(current, selected);
        current.addAll(selected);
        if (!_store.save(current)) {
            toast(getString(R.string.probe_save_failed));
            return;
        }
        if (restoreLayout && layout != null) {
            applyTotpullLayout(layout);
            if (prefs != null) {
                applyTotpullPrefs(prefs);
            }
            if (vaultWasEmpty) {
                commitSort(layout.sortMode, layout.sortDescending);
            }
        }
        reload();
        toast(getString(R.string.import_ok, format, selected.size()) + afterHint);
    }

    private void applyTotpullLayout(TotpullBackup.LayoutState layout) {
        String groupMode = layout.groupMode == null ? UiBridge.GROUP_SOURCE : layout.groupMode;
        String sortMode = layout.sortMode == null ? UiBridge.SORT_CUSTOM : layout.sortMode;
        UiBridge.INSTANCE.setGroupMode(groupMode);
        UiBridge.INSTANCE.setSortMode(sortMode);
        UiBridge.INSTANCE.setSortDescending(layout.sortDescending);
        ListPrefs.setGroupMode(this, groupMode);
        ListPrefs.setSortMode(this, sortMode);
        ListPrefs.setSortDescending(this, layout.sortDescending);

        UiBridge.INSTANCE.getCollapsed().clear();
        Set<String> collapsed = new LinkedHashSet<>();
        if (layout.collapsedSections != null) {
            collapsed.addAll(layout.collapsedSections);
        }
        UiBridge.INSTANCE.getCollapsed().addAll(collapsed);
        ListPrefs.setCollapsedSections(this, collapsed);
    }

    private void applyTotpullPrefs(TotpullBackup.PrefsState prefs) {
        onThemeModeChanged(prefs.themeMode);
        onDynamicColorChanged(prefs.dynamicColor);
        onAmoledDarkChanged(prefs.amoledDark);
        onHideCodesChanged(prefs.hideCodes);
        onNextCodePreviewChanged(prefs.nextCodePreview);
        onSecureScreenChanged(prefs.secureScreen);
        onHapticFeedbackChanged(prefs.hapticFeedback);
    }

    /** Writes the manager's selection into the vault and reports the outcome. */
    private void saveImported(List<TotpEntry> selected, String format, String afterHint) {
        if (selected.isEmpty()) {
            return;
        }
        List<TotpEntry> current = _store.load();
        if (_store.readFailed()) {
            // Never write over something we could not read: the import would look like it
            // worked and every existing entry would be gone.
            toast(getString(R.string.probe_vault_unreadable));
            return;
        }
        TotpStore.uniquifyIncomingIds(current, selected);
        current.addAll(selected);
        if (!_store.save(current)) {
            toast(getString(R.string.probe_save_failed));
            return;
        }
        reload();
        toast(getString(R.string.import_ok, format, selected.size()) + afterHint);
    }

    private void askTotpullPassword(String text) {
        promptPassword(R.string.import_totpull_title, R.string.export_password_hint, false, typed -> {
            decryptTotpull(text, typed.toCharArray());
        });
    }

    private void decryptTotpull(String text, char[] password) {
        showWorking(R.string.import_aegis_working);

        _importIo.execute(() -> {
            String result = null;
            TotpullBackup.Reason failure = null;
            try {
                TotpullBackup.Decoded decoded = TotpullBackup.decodeEncrypted(text, password);
                result = TotpullBackup.encodePlain(decoded.entries, decoded.layout, decoded.prefs,
                        decoded.appVersion);
            } catch (TotpullBackup.TotpullException e) {
                failure = e.reason;
            } catch (Exception e) {
                failure = TotpullBackup.Reason.BAD_FORMAT;
            } finally {
                Arrays.fill(password, '\0');
            }
            final String decrypted = result;
            final TotpullBackup.Reason error = failure;
            runOnUiThread(() -> {
                hideWorking();
                if (decrypted != null) {
                    applyImport(decrypted);
                } else {
                    showHostAlert(getString(R.string.import_totpull_title), totpullErrorMessage(error));
                }
            });
        });
    }

    private String totpullErrorMessage(TotpullBackup.Reason reason) {
        if (reason == TotpullBackup.Reason.WRONG_PASSWORD) {
            return getString(R.string.import_totpull_wrong_password);
        }
        if (reason == TotpullBackup.Reason.UNSUPPORTED_VERSION) {
            return getString(R.string.import_totpull_unsupported);
        }
        return getString(R.string.import_totpull_bad_format);
    }

    private void askAegisPassword(String text) {
        promptPassword(R.string.import_aegis_title, R.string.export_password_hint, false, typed -> {
            decryptAegis(text, typed.toCharArray());
        });
    }

    private void decryptAegis(String text, char[] password) {
        showWorking(R.string.import_aegis_working);

        _importIo.execute(() -> {
            String result = null;
            AegisVault.Reason failure = null;
            try {
                String content = AegisVault.decrypt(text, password);
                // Wrap as {"db": {...}} so parseAegis() consumes it unchanged.
                result = new JSONObject().put("db", new JSONObject(content)).toString();
            } catch (AegisVault.AegisException e) {
                failure = e.reason;
            } catch (Exception e) {
                failure = AegisVault.Reason.BAD_FORMAT;
            } finally {
                Arrays.fill(password, '\0');
            }
            final String decrypted = result;
            final AegisVault.Reason error = failure;
            runOnUiThread(() -> {
                hideWorking();
                if (decrypted != null) {
                    applyImport(decrypted);
                } else {
                    showHostAlert(getString(R.string.import_aegis_title), aegisErrorMessage(error));
                }
            });
        });
    }

    private String aegisErrorMessage(AegisVault.Reason reason) {
        if (reason == AegisVault.Reason.WRONG_PASSWORD) {
            return getString(R.string.import_aegis_wrong_password);
        }
        if (reason == AegisVault.Reason.BIOMETRIC_ONLY) {
            return getString(R.string.import_aegis_biometric_only);
        }
        if (reason == AegisVault.Reason.UNSUPPORTED) {
            return getString(R.string.import_aegis_unsupported);
        }
        return getString(R.string.import_aegis_bad_format);
    }

    private void askTwoFasPassword(String text) {
        promptPassword(R.string.import_twofas_title, R.string.export_password_hint, false, typed -> {
            decryptTwoFas(text, typed.toCharArray());
        });
    }

    private void decryptTwoFas(String text, char[] password) {
        showWorking(R.string.import_aegis_working);

        _importIo.execute(() -> {
            String result = null;
            TwoFasVault.Reason failure = null;
            try {
                result = TwoFasVault.decrypt(text, password);
            } catch (TwoFasVault.TwoFasException e) {
                failure = e.reason;
            } catch (Exception e) {
                failure = TwoFasVault.Reason.BAD_FORMAT;
            } finally {
                Arrays.fill(password, '\0');
            }
            final String decrypted = result;
            final TwoFasVault.Reason error = failure;
            runOnUiThread(() -> {
                hideWorking();
                if (decrypted != null) {
                    applyImport(decrypted);
                } else {
                    showHostAlert(
                            getString(R.string.import_twofas_title),
                            error == TwoFasVault.Reason.WRONG_PASSWORD
                                    ? getString(R.string.import_twofas_wrong_password)
                                    : getString(R.string.import_twofas_bad_format));
                }
            });
        });
    }

    private void importFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                || cm.getPrimaryClip().getItemCount() == 0) {
            toast(getString(R.string.nothing_in_clipboard));
            return;
        }
        CharSequence text = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (text == null || text.toString().trim().isEmpty()) {
            toast(getString(R.string.nothing_in_clipboard));
            return;
        }
        applyImport(text.toString());
    }

    private void openEditor(@Nullable String entryId) {
        Intent intent = new Intent(this, EditEntryActivity.class);
        if (entryId != null) {
            intent.putExtra(EditEntryActivity.EXTRA_ID, entryId);
        }
        AppLockManager.INSTANCE.suppressNextBackgroundLock();
        startActivity(intent);
    }

    /**
     * First launch: land on the info tab and detect privileges instead of popping a dialog.
     * The tier the user lands in decides which features are even shown from then on.
     */
    private void startFirstRun() {
        UiBridge.INSTANCE.showTab(1);
        if (!Capabilities.isRootDecided(this)) {
            checkRoot(true);
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private interface PasswordConsumer {
        void accept(String typed);
    }

    private void promptPassword(int titleRes, int hintRes, boolean requireNonEmpty,
            PasswordConsumer consumer) {
        UiBridge.INSTANCE.requestPasswordPrompt(new PasswordPromptRequest(
                getString(titleRes),
                getString(hintRes),
                requireNonEmpty,
                requireNonEmpty,
                typed -> {
                    String value = typed == null ? "" : typed;
                    if (requireNonEmpty && value.isEmpty()) {
                        toast(getString(R.string.export_password_empty));
                        return;
                    }
                    consumer.accept(value);
                },
                () -> { /* cancelled */ }
        ));
    }

    private void showWorking(int messageRes) {
        UiBridge.INSTANCE.setWorking(true, getString(messageRes));
    }

    private void hideWorking() {
        UiBridge.INSTANCE.setWorking(false, null);
    }

    private void showHostAlert(String title, String message) {
        UiBridge.INSTANCE.requestHostAlert(new HostAlertRequest(
                title,
                message,
                getString(R.string.report_stay)
        ));
    }

    private void showDeleteUndo(List<DeletedSlot> deleted) {
        _undoHotpId = null;
        _undoDeleted = deleted;
        _undoToken++;
        UiBridge.INSTANCE.showUndoBanner(
                new UndoBannerState(UndoKind.DELETE, deleted.size(), _undoToken));
    }

    private void showHotpUndo(String entryId, long previousCounter) {
        _undoDeleted = null;
        _undoHotpId = entryId;
        _undoHotpPreviousCounter = previousCounter;
        _undoToken++;
        UiBridge.INSTANCE.showUndoBanner(
                new UndoBannerState(UndoKind.HOTP, 1, _undoToken));
    }

    private void refreshBackupReminder() {
        boolean vaultNonEmpty = false;
        for (TotpEntry entry : _entries) {
            if (entry != null && entry.isSupported()) {
                vaultNonEmpty = true;
                break;
            }
        }
        boolean remind = BackupReminderPolicy.INSTANCE.shouldRemind(
                vaultNonEmpty,
                AppPrefs.lastEncryptedBackupAt(this),
                AppPrefs.backupReminderSnoozedUntil(this),
                System.currentTimeMillis());
        UiBridge.INSTANCE.setBackupReminderVisible(remind);
        UiBridge.INSTANCE.setLastEncryptedBackupAt(AppPrefs.lastEncryptedBackupAt(this));
    }

    private String emptyImportMessage(ImportEngine.Result result) {
        int skipped = 0;
        if (result != null && result.warnings != null) {
            String marker = getString(R.string.warn_skip_unsupported_type);
            for (String warning : result.warnings) {
                if (marker.equals(warning)) {
                    skipped++;
                }
            }
        }
        if (skipped > 0) {
            return getString(R.string.import_skipped_unsupported, skipped);
        }
        if (result != null && result.warnings != null && !result.warnings.isEmpty()) {
            return result.warnings.get(0);
        }
        return getString(R.string.import_failed);
    }

    private static List<TotpEntry> copyVault(List<TotpEntry> source) {
        List<TotpEntry> out = new ArrayList<>(source.size());
        for (TotpEntry entry : source) {
            out.add(copyEntry(entry));
        }
        return out;
    }

    private static TotpEntry copyEntry(TotpEntry entry) {
        try {
            return TotpEntry.fromJson(entry.toJson());
        } catch (Exception e) {
            TotpEntry copy = new TotpEntry();
            copy.id = entry.id;
            copy.name = entry.name;
            copy.issuer = entry.issuer;
            copy.group = entry.group;
            copy.note = entry.note;
            copy.secret = entry.secret;
            copy.type = entry.type;
            copy.algorithm = entry.algorithm;
            copy.digits = entry.digits;
            copy.period = entry.period;
            copy.counter = entry.counter;
            copy.pin = entry.pin;
            copy.usageCount = entry.usageCount;
            copy.lastUsedAt = entry.lastUsedAt;
            copy.pinned = entry.pinned;
            copy.sourcePackage = entry.sourcePackage;
            copy.sourceLabel = entry.sourceLabel;
            copy.iconKey = entry.iconKey;
            return copy;
        }
    }

    @Override
    public List<TrashEntry> trashEntries() {
        if (_trash == null) {
            return new ArrayList<>();
        }
        _trash.purgeExpired();
        List<TrashEntry> loaded = _trash.load();
        return TrashStore.purgeExpired(loaded, System.currentTimeMillis());
    }

    @Override
    public int trashCount() {
        if (_trash == null) {
            return 0;
        }
        return _trash.count();
    }

    @Override
    public void onRestoreTrash(String id) {
        if (_trash == null || id == null || id.isEmpty()) {
            return;
        }
        Set<String> ids = new HashSet<>();
        ids.add(id);
        List<TotpEntry> restored = _trash.restoreByIds(ids);
        if (restored.isEmpty()) {
            UiBridge.INSTANCE.notifyTrashChanged();
            return;
        }
        List<TotpEntry> previous = copyVault(_entries);
        Set<String> existingIds = new HashSet<>();
        for (TotpEntry entry : _entries) {
            if (entry != null && entry.id != null) {
                existingIds.add(entry.id);
            }
        }
        for (TotpEntry entry : restored) {
            if (entry == null) {
                continue;
            }
            if (entry.id != null && existingIds.contains(entry.id)) {
                continue;
            }
            _entries.add(entry);
            if (entry.id != null) {
                existingIds.add(entry.id);
            }
        }
        if (!_store.save(_entries)) {
            _entries.clear();
            _entries.addAll(previous);
            _trash.moveToTrash(restored);
            toast(getString(R.string.probe_save_failed));
            UiBridge.INSTANCE.notifyDataChanged();
            UiBridge.INSTANCE.notifyTrashChanged();
            return;
        }
        UiBridge.INSTANCE.notifyDataChanged();
        UiBridge.INSTANCE.notifyTrashChanged();
        refreshBackupReminder();
        toast(getString(R.string.trash_restored));
    }

    @Override
    public void onPermanentlyDeleteTrash(String id) {
        if (_trash == null || id == null || id.isEmpty()) {
            return;
        }
        Set<String> ids = new HashSet<>();
        ids.add(id);
        _trash.deletePermanently(ids);
        UiBridge.INSTANCE.notifyTrashChanged();
        toast(getString(R.string.trash_deleted));
    }

    @Override
    public void onEmptyTrash() {
        requireAppLockThen(R.string.app_lock_reauth_empty_trash, this::emptyTrashAfterAuth);
    }

    private void emptyTrashAfterAuth() {
        if (_trash == null || !_trash.clearAll()) {
            toast(getString(R.string.probe_save_failed));
            return;
        }
        UiBridge.INSTANCE.notifyTrashChanged();
        toast(getString(R.string.trash_emptied));
    }

    @Override
    public void onReplayOnboarding() {
        UiBridge.INSTANCE.getOnboardingReplayActive().setValue(true);
        UiBridge.INSTANCE.getOnboardingPageIndex().setIntValue(0);
        UiBridge.INSTANCE.getOnboardingActive().setValue(true);
        UiBridge.INSTANCE.getShowFirstLaunchGuide().setValue(true);
    }

    private void moveDeletedToTrash(List<DeletedSlot> deleted) {
        if (_trash == null || deleted == null || deleted.isEmpty()) {
            return;
        }
        List<TotpEntry> copies = new ArrayList<>(deleted.size());
        for (DeletedSlot slot : deleted) {
            if (slot != null && slot.getEntry() != null) {
                copies.add(slot.getEntry());
            }
        }
        _trash.moveToTrash(copies);
        UiBridge.INSTANCE.notifyTrashChanged();
    }

    private void removeUndoIdsFromTrash(List<DeletedSlot> deleted) {
        if (_trash == null || deleted == null || deleted.isEmpty()) {
            return;
        }
        Set<String> ids = new HashSet<>();
        for (DeletedSlot slot : deleted) {
            if (slot != null && slot.getEntry() != null && slot.getEntry().id != null) {
                ids.add(slot.getEntry().id);
            }
        }
        if (!ids.isEmpty()) {
            _trash.deletePermanently(ids);
            UiBridge.INSTANCE.notifyTrashChanged();
        }
    }
}
