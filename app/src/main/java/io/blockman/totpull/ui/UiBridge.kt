package io.blockman.totpull.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import io.blockman.totpull.R
import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TrashEntry
import io.blockman.totpull.backup.AutoBackupManager
import io.blockman.totpull.icons.DownloadProgress
import io.blockman.totpull.icons.UpdateCheckResult
import io.blockman.totpull.icons.UpdateCheckState

/** Why an app cannot be imported from right now, with the hint shown for it. */
enum class ExtractBlock(@param:StringRes @get:StringRes val hintRes: Int) {
    NOT_INSTALLED(R.string.app_not_installed),

    /** The framework is on, this app is just not ticked for the module. */
    NOT_IN_SCOPE(R.string.app_not_in_scope),
    NOT_IN_SCOPE_OR_ROOT(R.string.app_not_in_scope_or_root),

    /** No framework attached at all. */
    NO_XPOSED(R.string.app_requires_xposed),
    NO_XPOSED_OR_ROOT(R.string.app_requires_xposed_or_root)
}

/**
 * Picker category, declared in display priority order.
 *
 * Within an availability tier, apps are grouped as [NON_OTP_MANAGER], then
 * [LIMITED_EXPORT], then [EXPORTABLE], and alphabetically inside each group.
 */
enum class ExtractTargetCategory {
    /** Apps that are not OTP managers, such as Steam and Riot Mobile. */
    NON_OTP_MANAGER,

    /** Proprietary or limited-export authenticators. */
    LIMITED_EXPORT,

    /** Authenticators with native export capability; default for unknown packages. */
    EXPORTABLE
}

/**
 * Metadata about an app TOTPull can extract codes from, for UI pickers.
 *
 * [xposedAvailable] is about this very app being in the module's scope, while
 * [xposedServiceActive] only says that the framework has the module enabled.
 */
data class ExtractTargetInfo @JvmOverloads constructor(
    val packageName: String,
    val label: String,
    val installed: Boolean,
    val supportsRoot: Boolean,
    val xposedAvailable: Boolean = false,
    val rootAvailable: Boolean = false,
    val xposedServiceActive: Boolean = false,
    val category: ExtractTargetCategory = ExtractTargetCategory.EXPORTABLE
) {
    /** True when the app is present and at least one extraction transport is usable. */
    val canExtract: Boolean
        get() = installed && (xposedAvailable || rootAvailable)

    /** Null exactly when [canExtract] is true. */
    val block: ExtractBlock?
        get() = when {
            !installed -> ExtractBlock.NOT_INSTALLED
            canExtract -> null
            xposedServiceActive ->
                if (supportsRoot) ExtractBlock.NOT_IN_SCOPE_OR_ROOT else ExtractBlock.NOT_IN_SCOPE
            else ->
                if (supportsRoot) ExtractBlock.NO_XPOSED_OR_ROOT else ExtractBlock.NO_XPOSED
        }

    companion object {
        /**
         * Picker order:
         * 1. Availability tier: extractable apps first, then installed-but-blocked, then missing.
         * 2. [ExtractTargetCategory] in declaration order.
         * 3. Case-insensitive alphabetical order by label, preserving original relative
         *    order when labels match.
         */
        @JvmStatic
        fun sortForPicker(targets: List<ExtractTargetInfo>): List<ExtractTargetInfo> {
            return targets.sortedWith(
                compareBy<ExtractTargetInfo> { target ->
                    when {
                        target.canExtract -> 0
                        target.installed -> 1
                        else -> 2
                    }
                }
                    .thenBy { it.category }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            )
        }
    }
}

/**
 * Bridge between the legacy Java activity (business logic, store, dialogs) and the
 * Compose/miuix UI. All shared UI state lives here as Compose state objects so both
 * languages can read and write it, and recomposition is driven automatically.
 */
object UiBridge {
    /** Callbacks implemented by [MainActivity]. Business logic stays on the Java side. */
    interface Host {
        /** Snapshot of the vault list; may be mutated between calls, so always re-read. */
        fun entries(): List<TotpEntry>

        /** Card body tap: copy the code (HOTP advances its counter). */
        fun onEntryTap(entry: TotpEntry)

        /** Card body long-press: open the entry editor. */
        fun onEntryEdit(entry: TotpEntry)

        /** Three-bar handle tap: share menu for a single entry. */
        fun onEntryShareMenu(entry: TotpEntry)

        /** Group header long-press: open the group editor. */
        fun onGroupEdit(packageName: String)

        /** Floating "+" button. */
        fun onAdd()

        /** Bottom navigation tab change; keeps first-run / setup-done side effects on Java. */
        fun onTabChanged(tab: Int)

        /** Drag reorder: move {@code entry} to where {@code target} currently sits. */
        fun moveEntry(entry: TotpEntry, target: TotpEntry)

        /** Drag finished with at least one move: persist the vault order. */
        fun persistOrder()

        /** Long-press on the drag handle while a sort other than custom is active. */
        fun onReorderBlocked()

        /** Bake the current sort and grouping into the vault order, then switch to custom. */
        fun applyDisplayedOrder()

        /** Folder-header long-press: rename that folder on every entry in it. */
        fun onFolderEdit(folderName: String)

        // ---- Entry actions & batch operations ----

        fun onTogglePin(entry: TotpEntry)
        fun onEntryShareUri(entry: TotpEntry)
        fun onEntryShareQr(entry: TotpEntry)
        fun onEntryDeeplink(entry: TotpEntry)
        fun onEntryCopySteamSecret(entry: TotpEntry)
        fun onEntryDelete(entry: TotpEntry)
        fun onEntryMoveToFolder(entry: TotpEntry, folder: String)
        fun onBatchMoveToFolder(entries: List<TotpEntry>, folder: String)
        fun onBatchExport(entries: List<TotpEntry>)
        fun onBatchDelete(entries: List<TotpEntry>)
        fun onBatchSetPinned(entries: List<TotpEntry>, pinned: Boolean)

        // ---- Vault maintenance & import hubs ----

        fun onDeduplicateVault()
        fun onDissolveFolder(folderName: String)
        fun onImportFromApp(packageName: String)

        /**
         * Direct transport after the Compose Level-3 route page: module broadcast
         * when [useRoot] is false, otherwise the matching root reader.
         */
        fun onImportFromAppRoute(packageName: String, useRoot: Boolean)

        fun onImportScan()
        fun onImportClipboard()
        fun onImportFile()
        fun onImportManual()
        fun onCancelPendingProbe()
        fun onResumePendingProbe()

        // ---- Appearance, privacy & behavior settings ----

        fun onThemeModeChanged(mode: String)
        fun onDynamicColorChanged(enabled: Boolean)
        fun onAmoledDarkChanged(enabled: Boolean)
        fun onHideCodesChanged(enabled: Boolean)
        fun onNextCodePreviewChanged(enabled: Boolean)
        fun onSecureScreenChanged(enabled: Boolean)
        fun onHapticFeedbackChanged(enabled: Boolean)

        // ---- Metadata & capabilities ----

        fun extractTargets(): List<ExtractTargetInfo>
        fun appVersionName(): String
        fun supportedAppLabels(): List<String>

        // ---- InfoPage listener callbacks (re-exported by the Compose wrapper) ----

        fun onFastPathChanged(enabled: Boolean)

        /** Root row tap: ask the root manager again instead of showing the cached answer. */
        fun onRedetectRoot()

        /** Open LSPosed scope for every installed hook target that is not ticked yet. */
        fun onRequestModuleScope()

        /** Ask the framework to add one installed app to this module's scope. */
        fun onRequestSingleScope(packageName: String)

        /** Drop one app from this module's LSPosed scope. */
        fun onRemoveSingleScope(packageName: String)

        /** Force-stop every installed hook target that is already in LSPosed scope (needs root). */
        fun onRestartScopedApps()

        /** InfoPage "start" button: finish first-run setup and land on the codes page. */
        fun onSetupStart()
        fun onExportAll()
        /**
         * User picked an export format in the prism_ui sheet. [candidates] is the
         * snapshot offered to the sheet, or null to export the whole vault.
         */
        fun onExportWithFormat(mode: Int, candidates: List<TotpEntry>?)
        /** Confirm an in-sheet export selection without opening a second transfer sheet. */
        fun onDispatchExport(mode: Int, selected: List<TotpEntry>)
        fun onClearVault()
        fun onPickLanguage()

        /** Apply a per-app language tag (`""` = system, `"zh-CN"`, `"en"`). */
        fun onSelectLanguage(tag: String)

        /** Settings hot reload: refresh capabilities, vault, and scoped module processes. */
        fun onHotReload()

        fun onUndoBanner()
        fun onDismissUndoBanner()
        fun onSnoozeBackupReminder()
        fun onBackupNow()

        /** Persist a local auto-backup interval (`0` off, `1` daily, `3` every 3 days, `7` weekly). */
        fun onAutoBackupIntervalChanged(days: Int)

        /** Open the SAF tree picker so auto-backup can write into a local folder. */
        fun onPickAutoBackupFolder()

        /** Ask for the auto-backup passphrase with the prism_ui password sheet. */
        fun onSetAutoBackupPassphrase()

        /** Ask for the auto-backup passphrase, invoking [onSaved] only after a valid save. */
        fun onSetAutoBackupPassphraseThen(onSaved: HostAction)

        /** Run an immediate local auto-backup check through [io.blockman.totpull.backup.AutoBackupManager]. */
        fun onRunAutoBackupNow()

        /** Clear a custom SAF tree so auto-backup writes to the app-managed default folder. */
        fun onResetAutoBackupFolder()

        /** Persist how many local auto-backup files to keep (`3`, `5`, or `10`). */
        fun onAutoBackupRetentionChanged(count: Int)

        /** Drop the wrapped auto-backup passphrase and cancel scheduled jobs. */
        fun onClearAutoBackupPassphrase()

        /** Decrypt (trying the saved auto-backup passphrase first) and restore a backup snapshot. */
        fun onRestoreAutoBackup(snapshot: AutoBackupManager.BackupSnapshot)

        /** Delete a local or SAF auto-backup restore point. */
        fun onDeleteAutoBackup(snapshot: AutoBackupManager.BackupSnapshot)

        /** User-triggered HTTPS download of the official Aegis icon pack, with live progress. */
        fun onDownloadIconPack()

        /** User-triggered HTTPS check of the official Aegis icon pack release. */
        fun onCheckIconPackUpdate()

        /** Unexpired trash rows, newest first, after auto-purging items older than 30 days. */
        fun trashEntries(): List<TrashEntry>

        fun trashCount(): Int

        fun onRestoreTrash(id: String)

        fun onPermanentlyDeleteTrash(id: String)

        /** Empty Trash after confirmation; App Lock re-auth runs here when enabled. */
        fun onEmptyTrash()

        /** Replay the 3-page first-launch guide on demand. */
        fun onReplayOnboarding()
    }

    @Volatile
    var host: Host? = null

    /**
     * Pending prism_ui export sheet request from Java (empty-vault toast already shown).
     * [candidates] null means the whole vault snapshot at request time is resolved in Compose.
     */
    data class ExportSheetRequest(val candidates: List<TotpEntry>?)

    val exportSheetRequest = mutableStateOf<ExportSheetRequest?>(null)

    fun requestExportSheet(candidates: List<TotpEntry>?) {
        exportSheetRequest.value = ExportSheetRequest(candidates)
    }

    val languageSheetRequest = mutableStateOf(false)

    fun requestLanguageSheet() {
        languageSheetRequest.value = true
    }

    val iconPackSheetRequest = mutableStateOf(false)

    fun requestIconPackSheet() {
        iconPackSheetRequest.value = true
    }

    /** Bumped after an icon pack is installed or removed so codes and settings recompose. */
    val iconPackVersion = mutableIntStateOf(0)

    /** Installed pack summary (`name · count`), or empty when none is installed. */
    val iconPackSummary = mutableStateOf("")

    /** Live download/extract progress for the Icon Pack sheet. */
    val iconPackDownloadProgress = mutableStateOf(DownloadProgress())

    /** Last user-triggered official icon pack update check. */
    val iconPackCheckResult = mutableStateOf(UpdateCheckResult(UpdateCheckState.IDLE))

    /**
     * Pending prism_ui transfer-manager sheet. Java callers keep using
     * [TransferManagerDialog.show], which posts this request.
     */
    val transferSheetRequest = mutableStateOf<TransferSheetRequest?>(null)

    fun requestTransferSheet(request: TransferSheetRequest) {
        transferSheetRequest.value = request
    }

    /**
     * One-shot consume so dismissing the transfer sheet and later recreating
     * the activity (language switch) cannot replay a stale import/export picker.
     */
    fun consumeTransferSheetRequest(): TransferSheetRequest? {
        val pending = transferSheetRequest.value ?: return null
        transferSheetRequest.value = null
        return pending
    }

    /**
     * Import page that launched an Xposed probe. Consumed once when the
     * confirmation request returns so Back can restore that Import stack.
     */
    internal var pendingImportOrigin: ImportReturnOrigin? = null

    internal fun consumePendingImportOrigin(): ImportReturnOrigin? {
        val pending = pendingImportOrigin ?: return null
        pendingImportOrigin = null
        return pending
    }

    fun clearPendingImportOrigin() {
        pendingImportOrigin = null
    }

    /** Open Settings Level-2 page; survives activity recreation (language switch). */
    val settingsSubPage = mutableStateOf<SettingsL2Page?>(null)

    /** Snapshot captured just before a language-driven [android.app.Activity.recreate]. */
    val recreateCrossfadeBitmap = mutableStateOf<Bitmap?>(null)

    // ---------------------------------------------------------- drag reorder

    /**
     * Drag-reorder state shared between the codes page (which owns the list and the
     * swap logic) and the root-level gesture/overlay (which must see events even when
     * the finger leaves the list, and render the card above everything). All screen
     * coordinates here are in LIST-CONTAINER space unless noted; [containerTopInRoot]
     * is the conversion offset into root coordinates for the overlay.
     */
    val drag = DragVisualState()

    /** Bumped by the Java side whenever the vault list content or order changed. */
    val dataVersion = mutableIntStateOf(0)

    /** 0 = codes page, 1 = info page. */
    val tab = mutableIntStateOf(0)

    /** Search text; blank means no filter. */
    val query = mutableStateOf("")

    /**
     * Filter dimensions, multi-select: empty = unrestricted.
     * - [filterSources]: source package names ("" = hand-added entries).
     * - [filterFolders]: trimmed folder names ("" = ungrouped entries).
     * - [filterTypes]: supported TotpEntry types (TOTP / HOTP / STEAM).
     */
    val filterSources = mutableStateOf<Set<String>>(emptySet())
    val filterFolders = mutableStateOf<Set<String>>(emptySet())
    val filterTypes = mutableStateOf<Set<String>>(emptySet())

    /**
     * Sort modes for the codes page. Custom is the vault order and the only one that
     * can be drag-adjusted. The transfer manager keeps its own alphabetical order.
     */
    const val SORT_CUSTOM = "custom"
    const val SORT_NAME = "name"
    const val SORT_ACCOUNT = "account"
    const val SORT_RECENT = "recent"
    const val SORT_USAGE = "usage"
    const val SORT_GROUP = "group"

    /** How the codes page is sectioned. */
    const val GROUP_SOURCE = "source"
    const val GROUP_FOLDER = "folder"
    const val GROUP_NONE = "none"

    /**
     * How entries are ordered inside their section (or globally in [GROUP_NONE]):
     * vault order, issuer/name, account, last use, usage frequency, or folder name.
     */
    val sortMode = mutableStateOf(SORT_CUSTOM)

    /** Direction for non-custom sorts: false = ascending, true = descending. */
    val sortDescending = mutableStateOf(false)

    /** Source-app sections, user folder sections, or a single flat list. */
    val groupMode = mutableStateOf(GROUP_SOURCE)

    /** Id of the entry whose code was just copied; the card flashes until cleared. */
    val copiedId = mutableStateOf<String?>(null)

    /** Group keys the user folded; survives rebuilds and filters. Prefixed per mode. */
    val collapsed = mutableStateListOf<String>()

    /** Last known module readiness; null = not determined yet. Read by the info page. */
    val moduleReady = mutableStateOf<Boolean?>(null)

    /** True while a user-requested root check is waiting for the root manager. */
    val rootDetecting = mutableStateOf(false)

    /** True while a scope request or scoped-app restart is running. */
    val scopeActionBusy = mutableStateOf(false)

    /** Whether the first-run setup was finished. Read by the info page. */
    val setupDone = mutableStateOf(false)

    /** True when vault.bin exists on disk but failed decryption/parsing. */
    val vaultReadFailed = mutableStateOf(false)

    /**
     * Bumped to force the info page to re-read Capabilities (root state changed without
     * moduleReady flipping, so its own states would not trigger a repaint).
     */
    val infoVersion = mutableIntStateOf(0)

    /** Appearance, privacy & UX preferences mirrored from [AppPrefs]. */
    val themeMode = mutableStateOf(AppPrefs.THEME_SYSTEM)
    val dynamicColor = mutableStateOf(AppPrefs.supportsDynamicColor())
    val amoledDark = mutableStateOf(false)
    val hideCodes = mutableStateOf(false)
    val nextCodePreview = mutableStateOf(true)
    val secureScreen = mutableStateOf(false)
    val hapticFeedback = mutableStateOf(true)
    val vaultLocked = mutableStateOf(false)
    val appLockEnabled = mutableStateOf(false)
    val appLockBiometric = mutableStateOf(false)
    val appLockTimeoutMs = mutableStateOf(AppPrefs.APP_LOCK_TIMEOUT_DEFAULT_MS)
    val undoBanner = mutableStateOf<UndoBannerState?>(null)
    val backupReminderVisible = mutableStateOf(false)
    val lastEncryptedBackupAt = mutableStateOf(0L)
    /** Bumped after local auto-backup prefs change so Settings recomposes. */
    val autoBackupRevision = mutableIntStateOf(0)
    val autoBackupHasPassword = mutableStateOf(false)
    val trashRevision = mutableIntStateOf(0)
    val appLockSheetRequest = mutableStateOf<AppLockSetupMode?>(null)
    val appLockReauthRequest = mutableStateOf<AppLockReauthRequest?>(null)
    val biometricEnablePromptVisible = mutableStateOf(false)
    val passwordPromptRequest = mutableStateOf<PasswordPromptRequest?>(null)
    val workingVisible = mutableStateOf(false)
    val workingMessage = mutableStateOf("")
    val folderRenameRequest = mutableStateOf<FolderRenameRequest?>(null)
    val totpullRestoreRequest = mutableStateOf<TotpullRestoreRequest?>(null)
    val deeplinkBatchRequest = mutableStateOf<DeeplinkBatchRequest?>(null)
    val hostAlertRequest = mutableStateOf<HostAlertRequest?>(null)
    val onboardingDismissed = mutableStateOf(false)

    /** Full-screen first-launch guide; vault lock still takes priority in Compose. */
    val showFirstLaunchGuide = mutableStateOf(false)

    /** Whether the full-screen onboarding overlay (first-launch or replay) is open; survives recreate(). */
    val onboardingActive = mutableStateOf(false)

    /** Current onboarding pager step preserved across activity recreation (e.g. language switch). */
    val onboardingPageIndex = mutableIntStateOf(0)

    /**
     * Preserves settings-triggered replay state across activity recreation so switching
     * language during a replay keeps onboarding open instead of disappearing.
     */
    val onboardingReplayActive = mutableStateOf(false)

    /** Non-null while waiting for an external app broadcast probe to answer. */
    val pendingProbeLabel = mutableStateOf<String?>(null)
    /** Live waiting/reading text mirrored from the scoped source app. */
    val pendingProbeDetail = mutableStateOf<String?>(null)

    // ---------------------------------------------------------- Java-facing helpers

    /** Call after any change to the vault list (load, add, reorder, import). */
    fun notifyDataChanged() {
        dataVersion.intValue++
    }

    fun showTab(value: Int) {
        tab.intValue = value
    }

    fun readFilterSources(): Set<String> = filterSources.value

    fun setFilterSources(value: Set<String>) {
        filterSources.value = value
    }

    fun readFilterFolders(): Set<String> = filterFolders.value

    fun setFilterFolders(value: Set<String>) {
        filterFolders.value = value
    }

    fun readFilterTypes(): Set<String> = filterTypes.value

    fun setFilterTypes(value: Set<String>) {
        filterTypes.value = value
    }

    fun readSortMode(): String = sortMode.value

    fun setSortMode(value: String) {
        sortMode.value = value
    }

    fun readSortDescending(): Boolean = sortDescending.value

    fun setSortDescending(value: Boolean) {
        sortDescending.value = value
    }

    fun readGroupMode(): String = groupMode.value

    fun setGroupMode(value: String) {
        groupMode.value = value
    }

    fun clearFilters() {
        query.value = ""
        filterSources.value = emptySet()
        filterFolders.value = emptySet()
        filterTypes.value = emptySet()
    }

    fun markCopied(id: String) {
        copiedId.value = id
    }

    fun clearCopied(id: String) {
        if (copiedId.value == id) {
            copiedId.value = null
        }
    }

    fun setModuleReady(value: Boolean?) {
        moduleReady.value = value
    }

    fun setRootDetecting(value: Boolean) {
        rootDetecting.value = value
    }

    fun setScopeActionBusy(value: Boolean) {
        scopeActionBusy.value = value
    }

    fun setSetupDone(value: Boolean) {
        setupDone.value = value
    }

    fun setVaultReadFailed(value: Boolean) {
        vaultReadFailed.value = value
    }

    fun readThemeMode(): String = themeMode.value

    fun setThemeMode(value: String) {
        themeMode.value = value
    }

    fun readDynamicColor(): Boolean = dynamicColor.value

    fun setDynamicColor(value: Boolean) {
        dynamicColor.value = value
    }

    fun readAmoledDark(): Boolean = amoledDark.value

    fun setAmoledDark(value: Boolean) {
        amoledDark.value = value
    }

    fun readHideCodes(): Boolean = hideCodes.value

    fun setHideCodes(value: Boolean) {
        hideCodes.value = value
    }

    fun readNextCodePreview(): Boolean = nextCodePreview.value

    fun setNextCodePreview(value: Boolean) {
        nextCodePreview.value = value
    }

    fun readSecureScreen(): Boolean = secureScreen.value

    fun setSecureScreen(value: Boolean) {
        secureScreen.value = value
    }

    fun readHapticFeedback(): Boolean = hapticFeedback.value

    fun setHapticFeedback(value: Boolean) {
        hapticFeedback.value = value
    }

    fun setVaultLocked(value: Boolean) {
        vaultLocked.value = value
    }

    fun setAppLockEnabled(value: Boolean) {
        appLockEnabled.value = value
    }

    fun setAppLockBiometric(value: Boolean) {
        appLockBiometric.value = value
    }

    fun setAppLockTimeoutMs(value: Long) {
        appLockTimeoutMs.value = value
    }

    fun showUndoBanner(state: UndoBannerState) {
        undoBanner.value = state
    }

    fun clearUndoBanner() {
        undoBanner.value = null
    }

    fun setBackupReminderVisible(value: Boolean) {
        backupReminderVisible.value = value
    }

    fun setLastEncryptedBackupAt(value: Long) {
        lastEncryptedBackupAt.value = value
    }

    fun notifyTrashChanged() {
        trashRevision.intValue++
    }

    fun notifyAutoBackupChanged() {
        autoBackupRevision.intValue++
    }

    fun setAutoBackupHasPassword(value: Boolean) {
        autoBackupHasPassword.value = value
    }

    fun requestAppLockSheet(mode: AppLockSetupMode) {
        appLockSheetRequest.value = mode
    }

    fun requestBiometricEnablePrompt() {
        biometricEnablePromptVisible.value = true
    }

    fun dismissBiometricEnablePrompt() {
        biometricEnablePromptVisible.value = false
    }

    fun requestAppLockReauth(request: AppLockReauthRequest) {
        appLockReauthRequest.value = request
    }

    fun requestPasswordPrompt(request: PasswordPromptRequest) {
        passwordPromptRequest.value = request
    }

    fun setWorking(visible: Boolean, message: String?) {
        workingVisible.value = visible
        workingMessage.value = message ?: ""
    }

    fun requestFolderRename(request: FolderRenameRequest) {
        folderRenameRequest.value = request
    }

    fun requestTotpullRestore(request: TotpullRestoreRequest) {
        totpullRestoreRequest.value = request
    }

    fun requestDeeplinkBatch(request: DeeplinkBatchRequest?) {
        deeplinkBatchRequest.value = request
    }

    fun requestHostAlert(request: HostAlertRequest?) {
        hostAlertRequest.value = request
    }

    fun readPendingProbeLabel(): String? = pendingProbeLabel.value

    fun setPendingProbeLabel(value: String?) {
        pendingProbeLabel.value = value
    }

    fun readPendingProbeDetail(): String? = pendingProbeDetail.value

    fun setPendingProbeDetail(value: String?) {
        pendingProbeDetail.value = value
    }

    /** Java asks for an info-page repaint after re-detecting root / module state. */
    fun refreshInfo() {
        infoVersion.intValue++
    }

    /** Count of active structured filter selections (excluding search text). */
    fun activeFilterCount(): Int {
        return filterSources.value.size + filterFolders.value.size + filterTypes.value.size
    }

    /** True when any filter dimension or a non-blank query is set. */
    fun isFiltering(): Boolean {
        return query.value.isNotBlank() || activeFilterCount() > 0
    }
}

/**
 * State of an in-flight drag reorder. The root-level long-press gesture (MainScreen)
 * calls [probe], [moved] and [finish]; the codes page installs their implementations
 * (it owns the list) plus [slotOffset] and [containerTopInRoot] for the overlay.
 */
class DragVisualState {
    var activeKey by mutableStateOf<String?>(null)

    /** Accumulated finger movement relative to the grab point, in list coordinates. */
    var dy by mutableFloatStateOf(0f)

    /** The dragged item's slot offset at grab time (list coordinates). */
    var baseOffset by mutableFloatStateOf(0f)

    /**
     * Finger Y in list coordinates, kept between pointer events so the auto-scroll
     * loop keeps swapping rows while the finger rests in an edge zone. -1 when idle.
     */
    var lastFingerY by mutableFloatStateOf(-1f)

    /** Entry being dragged, for the floating overlay card. */
    var overlayEntry by mutableStateOf<TotpEntry?>(null)

    /** The list container's top edge in root coordinates (overlay placement). */
    var containerTopInRoot by mutableFloatStateOf(0f)

    /**
     * Top padding of the dragged item's list wrapper (4dp for the first row, else 0).
     * The overlay must mirror it or the handover after the fly-back jumps vertically.
     */
    var overlayTopPad by mutableStateOf(0.dp)

    /**
     * Card offset relative to its final slot at release time; the in-list card springs
     * from here back to 0 to match where the overlay card was when it vanished.
     */
    var releaseOffset by mutableFloatStateOf(0f)

    /**
     * True between finger-up and the overlay card finishing its fly-back into the slot.
     * The overlay stays visible (and topmost) through the flight; [settled] hands the
     * card over to the in-list twin, which is already in place by then.
     */
    var settling by mutableStateOf(false)

    /**
     * Fly-back progress 0→1. The floating overlay now owns independent scale/shadow
     * [androidx.compose.animation.core.Animatable]s; this field remains for diagnostics.
     */
    var settleProgress by mutableFloatStateOf(0f)

    /** Called by the overlay when its fly-back animation completes. */
    fun settled() {
        settling = false
        activeKey = null
        overlayEntry = null
        fabGone = false
    }

    /**
     * True from drag start until [settled] hands the card back to the list.
     * The + FAB and the bottom dock stay hidden through finger-up and the fly-back,
     * then return together after the card has reset into its slot.
     */
    var fabGone by mutableStateOf(false)

    // Installed by CodesPage; invoked from the root-level gesture in MainScreen.
    var probe: (x: Float, y: Float) -> Boolean = { _, _ -> false }
    var moved: (dy: Float, y: Float) -> Unit = { _, _ -> }
    var finish: () -> Unit = {}

    /** Live slot offset of the dragged item in list coordinates (set by CodesPage). */
    var slotOffset: () -> Float = { 0f }
}
