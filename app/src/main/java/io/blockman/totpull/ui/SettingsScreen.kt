package io.blockman.totpull.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.blockman.totpull.Capabilities
import io.blockman.totpull.HookStatus
import io.blockman.totpull.LocaleHelper
import io.blockman.totpull.R
import io.blockman.totpull.TrashEntry
import io.blockman.totpull.backup.AutoBackupManager
import io.blockman.totpull.backup.AutoBackupPolicy
import io.blockman.totpull.backup.AutoBackupPrefs
import io.blockman.totpull.icons.DownloadProgress
import io.blockman.totpull.icons.DownloadStage
import io.blockman.totpull.icons.IconPackManager
import io.blockman.totpull.icons.UpdateCheckState
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private enum class AutoBackupSheet {
    SETTINGS,
    RESTORE_POINTS
}

private sealed class SettingsLocalConfirm {
    data object ClearVault : SettingsLocalConfirm()
    data class Deduplicate(
        val duplicateCount: Int,
        val keeperCount: Int,
        val keeperPreview: String
    ) : SettingsLocalConfirm()
}

enum class SettingsL2Page {
    APPEARANCE,
    PRIVACY,
    XPOSED,
    DATA
}

private const val SETTINGS_PUSH_STIFFNESS = 438.65f
private const val SETTINGS_PUSH_SPEED = 9f
private const val SETTINGS_COVERED_SLIDE = 0.18f

/**
 * Pure Compose FlClash-style Settings hub: a concise L1 overview plus prism_ui L2 subpages.
 */
@Composable
fun SettingsScreen(
    onOpenFolderManager: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    onRequestClearVault: (() -> Unit)? = null,
    onRequestDeduplicate: (() -> Unit)? = null,
    tabActive: Boolean = true,
    overlayBlockingBack: Boolean = false,
    onSubPageChanged: (Boolean) -> Unit = {},
    onSubPageProgressChanged: (Float) -> Unit = {}
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current
    val ltr = layoutDirection == LayoutDirection.Ltr
    val dir = if (ltr) 1f else -1f

    var localConfirm by remember { mutableStateOf<SettingsLocalConfirm?>(null) }
    var displayedLocalConfirm by remember { mutableStateOf<SettingsLocalConfirm?>(null) }
    if (localConfirm != null) {
        displayedLocalConfirm = localConfirm
    }

    var autoBackupSheet by remember { mutableStateOf<AutoBackupSheet?>(null) }
    var displayedAutoBackupSheet by remember { mutableStateOf<AutoBackupSheet?>(null) }
    var autoBackupSheetBackProgress by remember { mutableFloatStateOf(0f) }
    var autoBackupSheetCover by remember { mutableFloatStateOf(0f) }
    var confirmClearPassphrase by remember { mutableStateOf(false) }
    var pendingDeleteSnapshot by remember { mutableStateOf<AutoBackupManager.BackupSnapshot?>(null) }
    var trashSheet by remember { mutableStateOf(false) }
    var displayedTrashSheet by remember { mutableStateOf(false) }
    var trashSheetBackProgress by remember { mutableFloatStateOf(0f) }
    var trashSheetCover by remember { mutableFloatStateOf(0f) }
    var trashEntries by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var healthSheet by remember { mutableStateOf(false) }
    var displayedHealthSheet by remember { mutableStateOf(false) }
    var healthSheetBackProgress by remember { mutableFloatStateOf(0f) }
    var healthSheetCover by remember { mutableFloatStateOf(0f) }
    var healthReport by remember { mutableStateOf<VaultHealthReport?>(null) }
    var displayedDeleteSnapshot by remember { mutableStateOf<AutoBackupManager.BackupSnapshot?>(null) }
    if (autoBackupSheet != null) {
        displayedAutoBackupSheet = autoBackupSheet
    }
    if (pendingDeleteSnapshot != null) {
        displayedDeleteSnapshot = pendingDeleteSnapshot
    }
    if (trashSheet) {
        displayedTrashSheet = true
    }
    if (healthSheet) {
        displayedHealthSheet = true
    }
    val trashRevision = UiBridge.trashRevision.intValue
    LaunchedEffect(trashSheet, trashRevision) {
        if (trashSheet) {
            trashEntries = UiBridge.host?.trashEntries() ?: emptyList()
        }
    }
    LaunchedEffect(autoBackupSheet) {
        if (autoBackupSheet == null) {
            autoBackupSheetBackProgress = 0f
            snapshotFlow { autoBackupSheetCover <= 0.005f }.first { it }
            displayedAutoBackupSheet = null
        }
    }
    LaunchedEffect(trashSheet) {
        if (!trashSheet) {
            trashSheetBackProgress = 0f
            snapshotFlow { trashSheetCover <= 0.005f }.first { it }
            displayedTrashSheet = false
        }
    }
    LaunchedEffect(healthSheet) {
        if (!healthSheet) {
            healthSheetBackProgress = 0f
            snapshotFlow { healthSheetCover <= 0.005f }.first { it }
            displayedHealthSheet = false
        }
    }

    val infoVersion = UiBridge.infoVersion.intValue
    val dataVersion = UiBridge.dataVersion.intValue
    val setupDone = UiBridge.setupDone.value

    val hasRoot = remember(infoVersion) { Capabilities.hasRoot(context) }
    val rootState = remember(infoVersion) { Capabilities.cachedRootState(context) }
    val rootDecided = remember(infoVersion) { Capabilities.isRootDecided(context) }
    val moduleOk = HookStatus.isActive()
    val scopedCount = remember(infoVersion) { HookStatus.getScopedPackages().size }
    val scopeActionBusy = UiBridge.scopeActionBusy.value
    var fastPath by remember(infoVersion) { mutableStateOf(Capabilities.fastPathEnabled(context)) }

    val themeMode = UiBridge.themeMode.value
    val dynamicColor = UiBridge.dynamicColor.value
    val amoledDark = UiBridge.amoledDark.value
    val secureScreen = UiBridge.secureScreen.value
    val hideCodes = UiBridge.hideCodes.value
    val nextCodePreview = UiBridge.nextCodePreview.value
    val hapticFeedback = UiBridge.hapticFeedback.value
    val entryCount = remember(dataVersion) { UiBridge.host?.entries()?.size ?: 0 }
    val extractTargets = remember(infoVersion) {
        ExtractTargetInfo.sortForPicker(UiBridge.host?.extractTargets() ?: emptyList())
    }
    val installedTargetCount = remember(extractTargets) {
        SettingsScopeStatus.installedCount(extractTargets)
    }
    val scopedInstalledCount = remember(extractTargets) {
        SettingsScopeStatus.scopedInstalledCount(extractTargets)
    }

    val restoredSubPage = UiBridge.settingsSubPage.value
    var activeSubPage by remember { mutableStateOf(restoredSubPage) }
    var displayedSubPage by remember { mutableStateOf(restoredSubPage) }
    var progress by remember { mutableFloatStateOf(if (restoredSubPage != null) 1f else 0f) }
    var navJob by remember { mutableStateOf<Job?>(null) }
    var backCommitInFlight by remember { mutableStateOf(false) }
    val appearanceScroll = rememberScrollState()
    val privacyScroll = rememberScrollState()
    val xposedScroll = rememberScrollState()
    val dataScroll = rememberScrollState()

    val onSubPageChangedState = rememberUpdatedState(onSubPageChanged)
    val onSubPageProgressChangedState = rememberUpdatedState(onSubPageProgressChanged)
    val subPageOpen = displayedSubPage != null
    SideEffect {
        onSubPageChangedState.value(subPageOpen)
        onSubPageProgressChangedState.value(if (tabActive) progress else 0f)
    }

    suspend fun animateProgress(to: Float, initialVelocity: Float) {
        val from = progress
        if (abs(from - to) < 0.0005f) {
            progress = to
            return
        }
        val motion = AnalyticalSpring(
            stiffness = SETTINGS_PUSH_STIFFNESS,
            dampingRatio = 1f,
            from = from,
            to = to,
            initialVelocity = initialVelocity
        )
        var lastNanos = 0L
        var elapsed = 0f
        while (!motion.isDone(elapsed) && elapsed < 1.2f) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    elapsed += (now - lastNanos) / 1_000_000_000f
                }
                lastNanos = now
                progress = motion.x(elapsed)
            }
        }
        progress = to
    }

    fun settleClosed() {
        activeSubPage = null
        displayedSubPage = null
        progress = 0f
        backCommitInFlight = false
        UiBridge.settingsSubPage.value = null
    }

    fun openSubPage(page: SettingsL2Page) {
        if (activeSubPage == page && progress >= 0.999f) return
        navJob?.cancel()
        activeSubPage = page
        displayedSubPage = page
        UiBridge.settingsSubPage.value = page
        progress = 0f
        navJob = scope.launch {
            animateProgress(1f, SETTINGS_PUSH_SPEED)
        }
    }

    fun popSubPage() {
        if (displayedSubPage == null) return
        navJob?.cancel()
        navJob = scope.launch {
            val from = progress
            animateProgress(0f, -SETTINGS_PUSH_SPEED * from)
            settleClosed()
        }
    }

    LaunchedEffect(tabActive) {
        if (!tabActive) {
            navJob?.cancel()
            settleClosed()
            localConfirm = null
            autoBackupSheet = null
            autoBackupSheetBackProgress = 0f
            confirmClearPassphrase = false
            pendingDeleteSnapshot = null
            trashSheet = false
            trashSheetBackProgress = 0f
            confirmEmptyTrash = false
            healthSheet = false
            healthSheetBackProgress = 0f
        }
    }

    PredictiveBackHandler(
        enabled = tabActive &&
            trashSheet &&
            !overlayBlockingBack &&
            !confirmEmptyTrash
    ) { progressFlow ->
        var committed = false
        try {
            progressFlow.collect { event ->
                trashSheetBackProgress = event.progress.coerceIn(0f, 1f)
            }
            committed = true
            trashSheet = false
        } catch (_: CancellationException) {
            if (!committed) {
                trashSheetBackProgress = 0f
            }
        }
    }

    PredictiveBackHandler(
        enabled = tabActive &&
            healthSheet &&
            !overlayBlockingBack &&
            !trashSheet
    ) { progressFlow ->
        var committed = false
        try {
            progressFlow.collect { event ->
                healthSheetBackProgress = event.progress.coerceIn(0f, 1f)
            }
            committed = true
            healthSheet = false
        } catch (_: CancellationException) {
            if (!committed) {
                healthSheetBackProgress = 0f
            }
        }
    }

    PredictiveBackHandler(
        enabled = tabActive &&
            autoBackupSheet != null &&
            !overlayBlockingBack &&
            !confirmClearPassphrase &&
            pendingDeleteSnapshot == null &&
            !trashSheet &&
            !healthSheet
    ) { progressFlow ->
        var committed = false
        try {
            progressFlow.collect { event ->
                autoBackupSheetBackProgress = event.progress.coerceIn(0f, 1f)
            }
            committed = true
            autoBackupSheet = null
        } catch (_: CancellationException) {
            if (!committed) {
                autoBackupSheetBackProgress = 0f
            }
        }
    }

    PredictiveBackHandler(
        enabled = tabActive &&
            displayedSubPage != null &&
            !overlayBlockingBack &&
            localConfirm == null &&
            autoBackupSheet == null &&
            !confirmClearPassphrase &&
            pendingDeleteSnapshot == null &&
            !trashSheet &&
            !healthSheet &&
            !confirmEmptyTrash &&
            !backCommitInFlight
    ) { progressFlow ->
        navJob?.cancel()
        var committed = false
        try {
            progressFlow.collect { event ->
                progress = (1f - event.progress).coerceIn(0f, 1f)
            }
            committed = true
            backCommitInFlight = true
            navJob = scope.launch {
                try {
                    val from = progress
                    animateProgress(0f, -SETTINGS_PUSH_SPEED * from)
                    settleClosed()
                } finally {
                    backCommitInFlight = false
                }
            }
        } catch (_: CancellationException) {
            if (!committed) {
                withContext(NonCancellable) {
                    animateProgress(1f, 0f)
                }
            }
        }
    }

    val langTag = LocaleHelper.current(context)
    val langLabel = when (langTag) {
        "zh-CN" -> stringResource(R.string.language_zh)
        "en" -> stringResource(R.string.language_en)
        else -> stringResource(R.string.language_system)
    }
    val themeSummary = when (themeMode) {
        AppPrefs.THEME_LIGHT -> stringResource(R.string.settings_theme_light)
        AppPrefs.THEME_DARK -> stringResource(R.string.settings_theme_dark)
        else -> stringResource(R.string.settings_theme_system)
    }
    val privacyOnCount = listOf(secureScreen, hideCodes, nextCodePreview, hapticFeedback).count { it }
    val privacySummary = if (privacyOnCount == 0) {
        stringResource(R.string.settings_privacy_none)
    } else {
        stringResource(R.string.settings_privacy_on_count, privacyOnCount)
    }
    val entriesSummary = if (entryCount == 1) {
        stringResource(R.string.settings_entries_count_one)
    } else {
        stringResource(R.string.settings_entries_count, entryCount)
    }
    val xposedSummary = if (moduleOk) {
        stringResource(R.string.row_xposed_ready_scoped, scopedCount)
    } else {
        stringResource(R.string.row_lsposed_off)
    }

    val rootDetecting = UiBridge.rootDetecting.value
    val rootValueText: String
    val rootValueColor: Color
    when {
        rootDetecting -> {
            rootValueText = stringResource(R.string.cap_detecting)
            rootValueColor = colors.onSurfaceSecondary
        }
        rootState == Capabilities.ROOT_GRANTED -> {
            rootValueText = stringResource(R.string.row_root_granted)
            rootValueColor = colors.success
        }
        rootState == Capabilities.ROOT_TIMEOUT -> {
            rootValueText = stringResource(R.string.row_root_timeout)
            rootValueColor = colors.danger
        }
        rootDecided -> {
            rootValueText = stringResource(R.string.row_root_denied)
            rootValueColor = colors.onSurfaceSecondary
        }
        else -> {
            rootValueText = stringResource(R.string.row_root_unknown)
            rootValueColor = colors.onSurfaceSecondary
        }
    }

    Box(Modifier.fillMaxSize().background(colors.page)) {
        val covered = progress.coerceIn(0f, 1f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = covered
                    translationX = -dir * SETTINGS_COVERED_SLIDE * size.width * p
                    val scale = 1f - 0.04f * p
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin.Center
                }
                .background(colors.page)
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            BasicText(
                text = stringResource(R.string.nav_settings),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 27.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp, bottom = 14.dp, start = 4.dp)
            )

            StatusModeCard(
                hasRoot = hasRoot,
                rootState = rootState,
                rootDecided = rootDecided,
                moduleOk = moduleOk,
                setupDone = setupDone,
                onSetupStart = { UiBridge.host?.onSetupStart() }
            )

            Spacer(Modifier.height(18.dp))

            FlSectionGroup(title = stringResource(R.string.settings_group_preferences)) {
                SettingsClickableRow(
                    title = stringResource(R.string.settings_appearance_language),
                    value = themeSummary,
                    onClick = { openSubPage(SettingsL2Page.APPEARANCE) }
                )
                FlSectionDivider()
                SettingsClickableRow(
                    title = stringResource(R.string.settings_privacy),
                    value = privacySummary,
                    onClick = { openSubPage(SettingsL2Page.PRIVACY) }
                )
            }

            Spacer(Modifier.height(18.dp))

            FlSectionGroup(title = stringResource(R.string.settings_group_capabilities)) {
                SettingsValueRow(
                    iconRes = R.drawable.ic_root_hash,
                    title = stringResource(R.string.row_root),
                    value = rootValueText,
                    valueColor = rootValueColor,
                    iconTint = if (hasRoot) colors.success else colors.onSurfaceTertiary.copy(alpha = 0.35f),
                    onClickLabel = stringResource(R.string.cap_detect),
                    onClick = { if (!rootDetecting) UiBridge.host?.onRedetectRoot() }
                )
                FlSectionDivider()
                SettingsClickableRow(
                    iconRes = R.drawable.ic_lsposed,
                    title = stringResource(R.string.row_lsposed),
                    value = xposedSummary,
                    valueColor = if (moduleOk) colors.success else colors.onSurfaceSecondary,
                    iconTint = if (moduleOk) colors.success else colors.onSurfaceTertiary.copy(alpha = 0.35f),
                    onClick = { openSubPage(SettingsL2Page.XPOSED) }
                )
            }

            Spacer(Modifier.height(18.dp))

            FlSectionGroup(title = stringResource(R.string.settings_data_backup)) {
                SettingsClickableRow(
                    title = stringResource(R.string.settings_data_backup),
                    value = entriesSummary,
                    onClick = { openSubPage(SettingsL2Page.DATA) }
                )
            }

            Spacer(Modifier.height(18.dp))

            FlSectionGroup {
                SettingsClickableRow(
                    title = stringResource(R.string.settings_replay_onboarding),
                    showChevron = false,
                    onClick = { UiBridge.host?.onReplayOnboarding() }
                )
            }

            Spacer(Modifier.height(18.dp))

            FlSectionGroup(title = stringResource(R.string.info_section_about)) {
                val version = remember { UiBridge.host?.appVersionName() ?: "1.0" }
                SettingsValueRow(
                    title = stringResource(R.string.row_version),
                    value = version,
                    valueColor = colors.onSurfaceSecondary
                )
                FlSectionDivider()
                SettingsClickableRow(
                    title = stringResource(R.string.row_project_repository),
                    subtitle = stringResource(R.string.row_project_repository_url),
                    showChevron = false,
                    onClick = { openProjectRepository(context) }
                )
            }

            Spacer(Modifier.height(116.dp))
            Spacer(Modifier.navigationBarsPadding())
        }

        if (covered > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.10f * covered))
            )
        }

        val page = displayedSubPage
        if (page != null) {
            val pageScroll = when (page) {
                SettingsL2Page.APPEARANCE -> appearanceScroll
                SettingsL2Page.PRIVACY -> privacyScroll
                SettingsL2Page.XPOSED -> xposedScroll
                SettingsL2Page.DATA -> dataScroll
            }
            val pageTitle = when (page) {
                SettingsL2Page.APPEARANCE -> stringResource(R.string.settings_appearance_language)
                SettingsL2Page.PRIVACY -> stringResource(R.string.settings_privacy)
                SettingsL2Page.XPOSED -> stringResource(R.string.row_lsposed)
                SettingsL2Page.DATA -> stringResource(R.string.settings_data_backup)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .graphicsLayer {
                        translationX = dir * size.width * (1f - covered)
                    }
                    .background(colors.page)
            ) {
                SettingsL2Header(
                    title = pageTitle,
                    onBack = { popSubPage() }
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(pageScroll)
                        .padding(horizontal = 16.dp)
                ) {
                    when (page) {
                        SettingsL2Page.APPEARANCE -> AppearanceL2(
                            themeMode = themeMode,
                            dynamicColor = dynamicColor,
                            amoledDark = amoledDark,
                            langLabel = langLabel
                        )
                        SettingsL2Page.PRIVACY -> PrivacyL2(
                            secureScreen = secureScreen,
                            hideCodes = hideCodes,
                            nextCodePreview = nextCodePreview,
                            hapticFeedback = hapticFeedback,
                            appLockEnabled = UiBridge.appLockEnabled.value,
                            appLockBiometric = UiBridge.appLockBiometric.value,
                            appLockTimeoutMs = UiBridge.appLockTimeoutMs.value,
                            clipboardClearTimeoutMs = AppPrefs.clipboardClearTimeoutMs(context)
                        )
                        SettingsL2Page.XPOSED -> XposedL2(
                            moduleOk = moduleOk,
                            apiLevel = HookStatus.API,
                            scopedCount = scopedCount,
                            scopedInstalledCount = scopedInstalledCount,
                            installedTargetCount = installedTargetCount,
                            hasRoot = hasRoot,
                            scopeActionBusy = scopeActionBusy,
                            fastPath = fastPath,
                            onFastPathChange = { enabled ->
                                fastPath = enabled
                                UiBridge.host?.onFastPathChanged(enabled)
                            },
                            targets = extractTargets
                        )
                        SettingsL2Page.DATA -> DataBackupL2(
                            onOpenFolderManager = onOpenFolderManager,
                            onOpenAutoBackupSettings = {
                                autoBackupSheetBackProgress = 0f
                                autoBackupSheet = AutoBackupSheet.SETTINGS
                            },
                            onOpenRestorePoints = {
                                autoBackupSheetBackProgress = 0f
                                autoBackupSheet = AutoBackupSheet.RESTORE_POINTS
                            },
                            onRequestDeduplicate = {
                                if (onRequestDeduplicate != null) {
                                    onRequestDeduplicate()
                                } else {
                                    val dups = CodesOrder.findDuplicateIds(
                                        UiBridge.host?.entries() ?: emptyList()
                                    )
                                    if (dups.isEmpty()) {
                                        UiBridge.host?.onDeduplicateVault()
                                    } else {
                                        val keepers = CodesOrder.duplicateKeepers(
                                        UiBridge.host?.entries() ?: emptyList()
                                    )
                                    localConfirm = SettingsLocalConfirm.Deduplicate(
                                        dups.size,
                                        keepers.size,
                                        keepers.take(3).joinToString(", ") { it.displayName() }
                                            .ifBlank { "—" }
                                    )
                                    }
                                }
                            },
                            onRequestClearVault = {
                                if (onRequestClearVault != null) {
                                    onRequestClearVault()
                                } else {
                                    localConfirm = SettingsLocalConfirm.ClearVault
                                }
                            },
                            onOpenTrash = {
                                trashEntries = UiBridge.host?.trashEntries() ?: emptyList()
                                trashSheetBackProgress = 0f
                                trashSheet = true
                            },
                            onOpenVaultHealth = {
                                val lastBackupAt = UiBridge.lastEncryptedBackupAt.value
                                val autoOn = AutoBackupPrefs.enabled(context) ||
                                    (AutoBackupPrefs.intervalDays(context) > AutoBackupPolicy.INTERVAL_OFF &&
                                        AutoBackupPrefs.hasWrappedPassword(context))
                                healthReport = VaultHealthPolicy.audit(
                                    entries = UiBridge.host?.entries() ?: emptyList(),
                                    appLockEnabled = UiBridge.appLockEnabled.value,
                                    hasRecentEncryptedBackup = VaultHealthPolicy.hasRecentEncryptedBackup(
                                        lastBackupAt,
                                        System.currentTimeMillis()
                                    ),
                                    autoBackupEnabled = autoOn
                                )
                                healthSheetBackProgress = 0f
                                healthSheet = true
                            }
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }

        if (displayedTrashSheet) {
            Box(Modifier.fillMaxSize().zIndex(2f)) {
                TrashSheet(
                    visible = trashSheet,
                    backProgress = trashSheetBackProgress,
                    entries = trashEntries,
                    onDismiss = { trashSheet = false },
                    onRestore = { item ->
                        val id = item.entry.id
                        if (!id.isNullOrEmpty()) {
                            UiBridge.host?.onRestoreTrash(id)
                        }
                    },
                    onDeletePermanently = { item ->
                        val id = item.entry.id
                        if (!id.isNullOrEmpty()) {
                            UiBridge.host?.onPermanentlyDeleteTrash(id)
                        }
                    },
                    onEmptyTrash = { confirmEmptyTrash = true },
                    onCoverProgress = { trashSheetCover = it },
                    labels = TrashSheetLabels(
                        title = stringResource(R.string.trash_title),
                        subtitle = stringResource(R.string.trash_subtitle),
                        emptyTitle = stringResource(R.string.trash_empty_title),
                        emptySubtitle = stringResource(R.string.trash_empty_subtitle),
                        restore = stringResource(R.string.trash_restore),
                        deletePermanently = stringResource(R.string.trash_delete_permanently),
                        emptyTrash = stringResource(R.string.trash_empty),
                        unnamed = stringResource(R.string.trash_unnamed),
                        countFormat = { count ->
                            if (count == 1) {
                                context.getString(R.string.trash_count_one)
                            } else {
                                context.getString(R.string.trash_count, count)
                            }
                        },
                        remainingDaysFormat = { days ->
                            when {
                                days <= 0 -> context.getString(R.string.trash_expiring)
                                days == 1 -> context.getString(R.string.trash_days_left_one)
                                else -> context.getString(R.string.trash_days_left, days)
                            }
                        }
                    )
                )
            }
        }

        val displayedHealthReport = healthReport
        if (displayedHealthSheet && displayedHealthReport != null) {
            Box(Modifier.fillMaxSize().zIndex(2f)) {
                VaultHealthSheet(
                    visible = healthSheet,
                    report = displayedHealthReport,
                    backProgress = healthSheetBackProgress,
                    onDismiss = { healthSheet = false },
                    onDeduplicate = {
                        healthSheet = false
                        if (onRequestDeduplicate != null) {
                            onRequestDeduplicate()
                        } else {
                            UiBridge.host?.onDeduplicateVault()
                        }
                    },
                    onOpenAppLock = {
                        healthSheet = false
                        openSubPage(SettingsL2Page.PRIVACY)
                    },
                    onBackupNow = {
                        healthSheet = false
                        UiBridge.host?.onBackupNow()
                    },
                    onCoverProgress = { healthSheetCover = it }
                )
            }
        }

        if (displayedAutoBackupSheet != null) {
            Box(Modifier.fillMaxSize().zIndex(2f)) {
                FlSheetContainer(
                    visible = autoBackupSheet != null,
                    backProgress = autoBackupSheetBackProgress,
                    onDismiss = { autoBackupSheet = null },
                    onCoverProgress = { autoBackupSheetCover = it }
                ) {
                    when (displayedAutoBackupSheet) {
                        AutoBackupSheet.SETTINGS -> AutoBackupSettingsSheetContent(
                            onRequestClearPassphrase = { confirmClearPassphrase = true }
                        )
                        AutoBackupSheet.RESTORE_POINTS -> AutoBackupRestorePointsSheetContent(
                            onApplySnapshot = { snapshot ->
                                autoBackupSheet = null
                                UiBridge.host?.onRestoreAutoBackup(snapshot)
                            },
                            onRequestDeleteSnapshot = { snapshot ->
                                pendingDeleteSnapshot = snapshot
                            }
                        )
                        null -> Unit
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize().zIndex(4f)) {
            FlAlertDialog(
                visible = confirmEmptyTrash,
                title = stringResource(R.string.trash_empty_confirm_title),
                message = stringResource(R.string.trash_empty_confirm_message),
                confirmText = stringResource(R.string.trash_empty),
                cancelText = stringResource(R.string.cancel),
                destructive = true,
                onConfirm = {
                    confirmEmptyTrash = false
                    UiBridge.host?.onEmptyTrash()
                },
                onDismiss = { confirmEmptyTrash = false }
            )
        }

        FlAlertDialog(
            visible = confirmClearPassphrase,
            title = stringResource(R.string.auto_backup_clear_passphrase),
            message = stringResource(R.string.auto_backup_passphrase),
            confirmText = stringResource(R.string.auto_backup_clear_passphrase),
            cancelText = stringResource(R.string.cancel),
            destructive = true,
            onConfirm = {
                confirmClearPassphrase = false
                UiBridge.host?.onClearAutoBackupPassphrase()
            },
            onDismiss = { confirmClearPassphrase = false }
        )

        val deleteTarget = displayedDeleteSnapshot
        FlAlertDialog(
            visible = pendingDeleteSnapshot != null,
            title = stringResource(R.string.auto_backup_restore_delete_title),
            message = deleteTarget?.let {
                stringResource(R.string.auto_backup_restore_delete_message, it.displayName)
            },
            confirmText = stringResource(R.string.delete),
            cancelText = stringResource(R.string.cancel),
            destructive = true,
            onConfirm = {
                val target = pendingDeleteSnapshot ?: displayedDeleteSnapshot
                pendingDeleteSnapshot = null
                if (target != null) {
                    UiBridge.host?.onDeleteAutoBackup(target)
                }
            },
            onDismiss = { pendingDeleteSnapshot = null }
        )

        if (onRequestClearVault == null || onRequestDeduplicate == null) {
            val titleText: String
            val messageText: String?
            val confirmBtnText: String
            when (val d = displayedLocalConfirm) {
                SettingsLocalConfirm.ClearVault -> {
                    titleText = stringResource(R.string.clear_vault_title)
                    messageText = stringResource(
                        if (UiBridge.vaultReadFailed.value) {
                            R.string.clear_vault_message_corrupted
                        } else {
                            R.string.clear_vault_message
                        }
                    )
                    confirmBtnText = stringResource(R.string.clear_vault_confirm)
                }
                is SettingsLocalConfirm.Deduplicate -> {
                    titleText = stringResource(R.string.dedup_confirm_title)
                    messageText = stringResource(
                        R.string.dedup_confirm_message_keepers,
                        d.duplicateCount,
                        d.keeperCount,
                        d.keeperPreview
                    )
                    confirmBtnText = stringResource(R.string.delete)
                }
                null -> {
                    titleText = ""
                    messageText = null
                    confirmBtnText = stringResource(R.string.delete)
                }
            }
            FlAlertDialog(
                visible = localConfirm != null,
                title = titleText,
                message = messageText,
                confirmText = confirmBtnText,
                cancelText = stringResource(R.string.cancel),
                destructive = true,
                onConfirm = {
                    val target = localConfirm ?: displayedLocalConfirm
                    localConfirm = null
                    when (target) {
                        SettingsLocalConfirm.ClearVault -> UiBridge.host?.onClearVault()
                        is SettingsLocalConfirm.Deduplicate -> UiBridge.host?.onDeduplicateVault()
                        null -> Unit
                    }
                },
                onDismiss = { localConfirm = null }
            )
        }
    }
}

@Composable
private fun SettingsL2Header(
    title: String,
    onBack: () -> Unit
) {
    val colors = FlTheme.colors
    val backDesc = stringResource(R.string.import_back)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .flElasticPress()
                .clip(CircleShape)
                .background(colors.card)
                .flPressSurface(shape = CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBack
                )
                .semantics { contentDescription = backDesc },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onSurface),
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = 180f }
            )
        }
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AppearanceL2(
    themeMode: String,
    dynamicColor: Boolean,
    amoledDark: Boolean,
    langLabel: String
) {
    FlSectionGroup {
        ThemeModeRow(
            selectedMode = themeMode,
            onSelectMode = { mode -> UiBridge.host?.onThemeModeChanged(mode) }
        )
        if (AppPrefs.supportsDynamicColor()) {
            FlSectionDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.settings_dynamic_color),
                subtitle = stringResource(R.string.settings_dynamic_color_hint),
                checked = dynamicColor,
                onCheckedChange = { UiBridge.host?.onDynamicColorChanged(it) }
            )
        }
        FlSectionDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.settings_amoled_dark),
            subtitle = stringResource(R.string.settings_amoled_hint),
            checked = amoledDark,
            onCheckedChange = { UiBridge.host?.onAmoledDarkChanged(it) }
        )
        FlSectionDivider()
        SettingsClickableRow(
            title = stringResource(R.string.language),
            value = langLabel,
            showChevron = false,
            onClick = { UiBridge.requestLanguageSheet() }
        )
        FlSectionDivider()
        val packVersion = UiBridge.iconPackVersion.intValue
        val packContext = LocalContext.current
        val packMeta = remember(packVersion) { IconPackManager.meta(packContext) }
        val packValue = if (packMeta == null) {
            stringResource(R.string.icon_pack_none)
        } else {
            stringResource(R.string.icon_pack_summary, packMeta.name, packMeta.iconCount)
        }
        SettingsClickableRow(
            title = stringResource(R.string.icon_pack_title),
            value = packValue,
            showChevron = true,
            onClick = { UiBridge.requestIconPackSheet() }
        )
    }
}

@Composable
internal fun IconPackSheetContent(onDismiss: () -> Unit) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packVersion = UiBridge.iconPackVersion.intValue
    val meta = remember(packVersion) { IconPackManager.meta(context) }
    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val downloadProgress = UiBridge.iconPackDownloadProgress.value
    val downloading = downloadProgress.stage != DownloadStage.IDLE
    val checkResult = UiBridge.iconPackCheckResult.value
    val checking = checkResult.state == UpdateCheckState.CHECKING
    val actionsEnabled = !busy && !downloading && !checking
    val importFailed = stringResource(R.string.icon_pack_import_failed)
    val installedToast = stringResource(R.string.icon_pack_installed)
    val removedToast = stringResource(R.string.icon_pack_removed)
    val checkingLabel = stringResource(R.string.icon_pack_checking)
    val upToDateLabel = stringResource(R.string.icon_pack_up_to_date)
    val checkFailedLabel = stringResource(R.string.icon_pack_check_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        errorMessage = null
        statusMessage = context.getString(R.string.icon_pack_importing)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.importFromUri(context, uri)
            }
            busy = false
            statusMessage = null
            if (result.ok) {
                errorMessage = null
                Toast.makeText(context, installedToast, Toast.LENGTH_SHORT).show()
            } else {
                errorMessage = importFailed
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp)
    ) {
        BasicText(
            text = stringResource(R.string.icon_pack_title),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.block)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            BasicText(
                text = if (meta == null) {
                    stringResource(R.string.icon_pack_status_none)
                } else if (meta.sha256.isNotBlank()) {
                    stringResource(
                        R.string.icon_pack_status_installed_hash,
                        meta.name,
                        meta.releaseTag.ifBlank { meta.version },
                        meta.iconCount,
                        stringResource(R.string.icon_pack_short_hash, shortIconPackHash(meta.sha256))
                    )
                } else {
                    stringResource(
                        R.string.icon_pack_status_installed,
                        meta.name,
                        meta.releaseTag.ifBlank { meta.version },
                        meta.iconCount
                    )
                },
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.sp
                )
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = stringResource(R.string.icon_pack_hint),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    letterSpacing = 0.sp
                )
            )
        }
        Spacer(Modifier.height(10.dp))
        val checkStatusText = when (checkResult.state) {
            UpdateCheckState.CHECKING -> checkingLabel
            UpdateCheckState.UP_TO_DATE -> iconPackUpToDateText(
                version = checkResult.localVersion.ifBlank { checkResult.remoteVersion },
                sha256 = checkResult.localSha256.ifBlank { checkResult.remoteSha256 },
                fallback = upToDateLabel
            )
            UpdateCheckState.UPDATE_AVAILABLE -> stringResource(
                R.string.icon_pack_update_available,
                checkResult.remoteVersion.ifBlank { shortIconPackHash(checkResult.remoteSha256) }
            )
            UpdateCheckState.ERROR -> if (checkResult.error.isBlank()) {
                checkFailedLabel
            } else {
                stringResource(R.string.icon_pack_check_failed_detail, checkResult.error)
            }
            UpdateCheckState.NOT_INSTALLED -> stringResource(R.string.icon_pack_status_none)
            UpdateCheckState.IDLE -> null
        }
        if (statusMessage != null) {
            BasicText(
                text = statusMessage ?: "",
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 13.sp,
                    letterSpacing = 0.sp
                )
            )
            Spacer(Modifier.height(8.dp))
        }
        if (checkStatusText != null && statusMessage == null) {
            BasicText(
                text = checkStatusText,
                style = TextStyle(
                    color = if (checkResult.state == UpdateCheckState.ERROR) {
                        colors.danger
                    } else {
                        colors.onSurfaceSecondary
                    },
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    letterSpacing = 0.sp
                )
            )
            Spacer(Modifier.height(8.dp))
        }
        if (errorMessage != null) {
            BasicText(
                text = errorMessage ?: "",
                style = TextStyle(
                    color = colors.danger,
                    fontSize = 13.sp,
                    letterSpacing = 0.sp
                )
            )
            Spacer(Modifier.height(8.dp))
        }
        if (downloading) {
            IconPackProgressCard(progress = downloadProgress)
            Spacer(Modifier.height(10.dp))
        }
        if (meta != null) {
            IconPackActionRow(
                iconRes = R.drawable.ic_check,
                label = stringResource(R.string.icon_pack_check_update),
                enabled = actionsEnabled,
                onClick = {
                    errorMessage = null
                    statusMessage = null
                    UiBridge.host?.onCheckIconPackUpdate()
                }
            )
        }
        IconPackActionRow(
            iconRes = R.drawable.ic_download,
            label = stringResource(R.string.icon_pack_download),
            enabled = actionsEnabled,
            onClick = {
                errorMessage = null
                statusMessage = null
                UiBridge.host?.onDownloadIconPack()
            }
        )
        IconPackActionRow(
            iconRes = R.drawable.ic_folder,
            label = stringResource(R.string.icon_pack_import),
            enabled = actionsEnabled,
            onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
        )
        if (meta != null) {
            IconPackActionRow(
                iconRes = R.drawable.ic_delete,
                label = stringResource(R.string.icon_pack_remove),
                enabled = actionsEnabled,
                danger = true,
                onClick = {
                    IconPackManager.clearPack(context)
                    UiBridge.iconPackCheckResult.value =
                        io.blockman.totpull.icons.UpdateCheckResult(UpdateCheckState.IDLE)
                    errorMessage = null
                    Toast.makeText(context, removedToast, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

@Composable
private fun IconPackActionRow(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val tint = if (danger) colors.danger else colors.onSurface
    val iconTint = if (danger) colors.danger else colors.onSurfaceSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(iconTint),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(14.dp))
        BasicText(
            text = label,
            style = TextStyle(
                color = tint,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun IconPackProgressCard(progress: DownloadProgress) {
    val colors = FlTheme.colors
    val extracting = progress.stage == DownloadStage.EXTRACTING
    val fraction = progress.fraction
    val determinate = !extracting && fraction != null
    val animatedFraction by animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = tween(durationMillis = 180),
        label = "iconPackDownloadFraction"
    )
    val infinite = rememberInfiniteTransition(label = "iconPackDownloadIndeterminate")
    val indeterminateShift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "iconPackDownloadShift"
    )
    val label = when {
        extracting -> stringResource(R.string.icon_pack_progress_extracting)
        progress.percent != null && progress.totalBytes > 0L -> stringResource(
            R.string.icon_pack_progress_downloading,
            progress.percent ?: 0,
            formatIconPackBytes(progress.bytesRead),
            formatIconPackBytes(progress.totalBytes)
        )
        else -> stringResource(
            R.string.icon_pack_progress_downloading_unknown,
            formatIconPackBytes(progress.bytesRead)
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.block)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.inset)
        ) {
            if (determinate) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primary)
                )
            } else {
                val barFraction = 0.34f
                val start = (indeterminateShift * (1f + barFraction)) - barFraction
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barFraction)
                        .height(6.dp)
                        .align(Alignment.CenterStart)
                        .graphicsLayer {
                            translationX = start * size.width / barFraction
                        }
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primary)
                )
            }
        }
    }
}

private fun shortIconPackHash(sha256: String): String {
    val trimmed = sha256.trim()
    return if (trimmed.length <= 12) trimmed else trimmed.substring(0, 12)
}

@Composable
private fun iconPackUpToDateText(version: String, sha256: String, fallback: String): String {
    val hash = shortIconPackHash(sha256)
    return when {
        version.isNotBlank() && hash.isNotBlank() ->
            stringResource(R.string.icon_pack_up_to_date_detail, version, hash)
        version.isNotBlank() ->
            stringResource(R.string.icon_pack_up_to_date_version, version)
        hash.isNotBlank() ->
            stringResource(R.string.icon_pack_up_to_date_hash, hash)
        else -> fallback
    }
}

private fun formatIconPackBytes(bytes: Long): String {
    val safe = if (bytes < 0L) 0L else bytes
    if (safe < 1024L) {
        return "$safe B"
    }
    val kb = safe / 1024.0
    if (kb < 1024.0) {
        return String.format(Locale.US, "%.1f KB", kb)
    }
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}

@Composable
private fun PrivacyL2(
    secureScreen: Boolean,
    hideCodes: Boolean,
    nextCodePreview: Boolean,
    hapticFeedback: Boolean,
    appLockEnabled: Boolean,
    appLockBiometric: Boolean,
    appLockTimeoutMs: Long,
    clipboardClearTimeoutMs: Long
) {
    val context = LocalContext.current
    val biometricAvailable = AppLockBiometrics.isAvailable(context)
    var timeoutSheet by remember { mutableStateOf(false) }
    var clipboardSheet by remember { mutableStateOf(false) }
    var clipboardTimeout by remember { mutableStateOf(clipboardClearTimeoutMs) }
    FlSectionGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_secure_screen),
            subtitle = stringResource(R.string.settings_secure_screen_hint),
            checked = secureScreen,
            onCheckedChange = { UiBridge.host?.onSecureScreenChanged(it) }
        )
        FlSectionDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.settings_hide_codes),
            subtitle = stringResource(R.string.settings_hide_codes_hint),
            checked = hideCodes,
            onCheckedChange = { UiBridge.host?.onHideCodesChanged(it) }
        )
        FlSectionDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.settings_next_code),
            subtitle = stringResource(R.string.settings_next_code_hint),
            checked = nextCodePreview,
            onCheckedChange = { UiBridge.host?.onNextCodePreviewChanged(it) }
        )
        FlSectionDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.settings_haptic),
            subtitle = stringResource(R.string.settings_haptic_hint),
            checked = hapticFeedback,
            onCheckedChange = { UiBridge.host?.onHapticFeedbackChanged(it) }
        )
        FlSectionDivider()
        SettingsClickableRow(
            title = stringResource(R.string.settings_clipboard_clear),
            subtitle = stringResource(R.string.settings_clipboard_clear_hint),
            value = clipboardClearLabel(clipboardTimeout),
            onClick = { clipboardSheet = true }
        )
    }
    Spacer(Modifier.height(18.dp))
    FlSectionGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_app_lock),
            subtitle = stringResource(R.string.settings_app_lock_hint),
            checked = appLockEnabled,
            onCheckedChange = { enabled ->
                if (enabled) {
                    UiBridge.requestAppLockSheet(AppLockSetupMode.ENABLE)
                } else {
                    UiBridge.requestAppLockSheet(AppLockSetupMode.DISABLE)
                }
            }
        )
        if (appLockEnabled) {
            FlSectionDivider()
            SettingsClickableRow(
                title = stringResource(R.string.settings_app_lock_change_pin),
                onClick = { UiBridge.requestAppLockSheet(AppLockSetupMode.CHANGE) }
            )
            if (biometricAvailable) {
                FlSectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_app_lock_biometric),
                    subtitle = stringResource(R.string.settings_app_lock_biometric_hint),
                    checked = appLockBiometric,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            AppLockManager.setBiometric(context, false)
                            UiBridge.setAppLockBiometric(AppPrefs.appLockBiometric(context))
                        } else {
                            val activity = context as? Activity
                            if (activity == null) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.settings_app_lock_biometric_enable_failed),
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                AppLockBiometrics.verifyToEnable(
                                    activity = activity,
                                    title = context.getString(
                                        R.string.settings_app_lock_biometric_enable_title
                                    ),
                                    subtitle = context.getString(
                                        R.string.settings_app_lock_biometric_enable_subtitle
                                    ),
                                    negative = context.getString(R.string.cancel),
                                    onVerified = {
                                        AppLockManager.setBiometric(context, true)
                                        UiBridge.setAppLockBiometric(
                                            AppPrefs.appLockBiometric(context)
                                        )
                                    },
                                    onFailedOrCanceled = {
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                R.string.settings_app_lock_biometric_enable_failed
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                            }
                        }
                    }
                )
            }
            FlSectionDivider()
            SettingsClickableRow(
                title = stringResource(R.string.settings_app_lock_timeout),
                value = appLockTimeoutLabel(appLockTimeoutMs),
                onClick = { timeoutSheet = true }
            )
        }
    }
    if (timeoutSheet) {
        AppLockTimeoutSheet(
            selectedMs = appLockTimeoutMs,
            onSelect = { ms ->
                AppLockManager.setTimeoutMs(context, ms)
                timeoutSheet = false
            },
            onDismiss = { timeoutSheet = false }
        )
    }
    if (clipboardSheet) {
        ClipboardClearTimeoutSheet(
            selectedMs = clipboardTimeout,
            onSelect = { ms ->
                AppPrefs.setClipboardClearTimeoutMs(context, ms)
                clipboardTimeout = AppPrefs.clipboardClearTimeoutMs(context)
                clipboardSheet = false
            },
            onDismiss = { clipboardSheet = false }
        )
    }
}

@Composable
private fun clipboardClearLabel(timeoutMs: Long): String {
    return stringResource(
        when (timeoutMs) {
            AppPrefs.CLIPBOARD_CLEAR_OFF_MS -> R.string.settings_clipboard_clear_off
            AppPrefs.CLIPBOARD_CLEAR_60S_MS -> R.string.settings_clipboard_clear_60s
            else -> R.string.settings_clipboard_clear_30s
        }
    )
}

@Composable
private fun ClipboardClearTimeoutSheet(
    selectedMs: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlTheme.colors
    val options = listOf(
        AppPrefs.CLIPBOARD_CLEAR_OFF_MS to R.string.settings_clipboard_clear_off,
        AppPrefs.CLIPBOARD_CLEAR_30S_MS to R.string.settings_clipboard_clear_30s,
        AppPrefs.CLIPBOARD_CLEAR_60S_MS to R.string.settings_clipboard_clear_60s
    )
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FlCorners.Dialog))
                .background(colors.sheet)
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            BasicText(
                text = stringResource(R.string.settings_clipboard_clear),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
            for ((ms, label) in options) {
                SettingsClickableRow(
                    title = stringResource(label),
                    value = if (ms == selectedMs) "✓" else null,
                    showChevron = false,
                    onClick = { onSelect(ms) }
                )
            }
        }
    }
}

@Composable
private fun appLockTimeoutLabel(timeoutMs: Long): String {
    return stringResource(
        when (timeoutMs) {
            AppPrefs.APP_LOCK_TIMEOUT_IMMEDIATE_MS -> R.string.settings_app_lock_timeout_immediate
            AppPrefs.APP_LOCK_TIMEOUT_30S_MS -> R.string.settings_app_lock_timeout_30s
            AppPrefs.APP_LOCK_TIMEOUT_300S_MS -> R.string.settings_app_lock_timeout_300s
            else -> R.string.settings_app_lock_timeout_60s
        }
    )
}

@Composable
private fun AppLockTimeoutSheet(
    selectedMs: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlTheme.colors
    val options = listOf(
        AppPrefs.APP_LOCK_TIMEOUT_IMMEDIATE_MS to R.string.settings_app_lock_timeout_immediate,
        AppPrefs.APP_LOCK_TIMEOUT_30S_MS to R.string.settings_app_lock_timeout_30s,
        AppPrefs.APP_LOCK_TIMEOUT_60S_MS to R.string.settings_app_lock_timeout_60s,
        AppPrefs.APP_LOCK_TIMEOUT_300S_MS to R.string.settings_app_lock_timeout_300s
    )
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FlCorners.Dialog))
                .background(colors.sheet)
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            BasicText(
                text = stringResource(R.string.settings_app_lock_timeout),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
            for ((ms, label) in options) {
                SettingsClickableRow(
                    title = stringResource(label),
                    value = if (ms == selectedMs) "✓" else null,
                    showChevron = false,
                    onClick = { onSelect(ms) }
                )
            }
        }
    }
}

@Composable
private fun XposedL2(
    moduleOk: Boolean,
    apiLevel: Int,
    scopedCount: Int,
    scopedInstalledCount: Int,
    installedTargetCount: Int,
    hasRoot: Boolean,
    scopeActionBusy: Boolean,
    fastPath: Boolean,
    onFastPathChange: (Boolean) -> Unit,
    targets: List<ExtractTargetInfo>
) {
    val colors = FlTheme.colors
    val statusTitle = if (moduleOk) {
        stringResource(R.string.row_lsposed_on)
    } else {
        stringResource(R.string.row_lsposed_off)
    }
    val statusDetail = if (moduleOk) {
        stringResource(R.string.row_lsposed_detail, apiLevel, scopedCount)
    } else {
        stringResource(R.string.scope_service_unbound)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FlCorners.Section))
            .background(if (moduleOk) colors.successContainer else colors.warningContainer)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        BasicText(
            text = stringResource(R.string.settings_xposed_status),
            style = TextStyle(
                color = (if (moduleOk) colors.success else colors.warning).copy(alpha = 0.85f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = statusTitle,
            style = TextStyle(
                color = if (moduleOk) colors.success else colors.warning,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = statusDetail,
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = stringResource(
                R.string.settings_xposed_scope_count,
                scopedInstalledCount,
                installedTargetCount
            ),
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
    }

    Spacer(Modifier.height(18.dp))

    FlSectionGroup(title = stringResource(R.string.settings_actions)) {
        SettingsClickableRow(
            iconRes = R.drawable.ic_lsposed,
            title = stringResource(R.string.scope_request_action),
            enabled = moduleOk && !scopeActionBusy,
            showChevron = false,
            onClick = { UiBridge.host?.onRequestModuleScope() }
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_root_hash,
            title = stringResource(R.string.scope_restart_action),
            enabled = hasRoot && moduleOk && !scopeActionBusy,
            showChevron = false,
            onClick = { UiBridge.host?.onRestartScopedApps() }
        )
        FlSectionDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.row_fast),
            subtitle = stringResource(R.string.settings_fast_path_hint),
            checked = fastPath && hasRoot,
            enabled = hasRoot,
            onCheckedChange = onFastPathChange
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_tools,
            title = stringResource(R.string.hot_reload),
            subtitle = stringResource(R.string.hot_reload_hint),
            showChevron = false,
            onClick = { UiBridge.host?.onHotReload() }
        )
    }

    Spacer(Modifier.height(18.dp))

    FlSectionGroup(title = stringResource(R.string.settings_supported_scope)) {
        targets.forEachIndexed { index, target ->
            if (index > 0) {
                FlSectionDivider()
            }
            SettingsTargetScopeRow(target = target, moduleReady = moduleOk)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTargetScopeRow(target: ExtractTargetInfo, moduleReady: Boolean) {
    val colors = FlTheme.colors
    val badges = SettingsScopeStatus.badges(target)
    val hapticFeedback = UiBridge.hapticFeedback.value
    val haptics = LocalHapticFeedback.current
    val scopeActionBusy = UiBridge.scopeActionBusy.value
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = target.label,
                style = TextStyle(
                    color = if (target.installed) colors.onSurface else colors.onSurfaceTertiary,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = target.packageName,
                style = TextStyle(
                    color = colors.onSurfaceTertiary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                badges.forEach { badge ->
                    SettingsScopePill(badge = badge)
                }
            }
        }
        if (target.installed && moduleReady) {
            val inScope = target.xposedAvailable
            Spacer(Modifier.width(12.dp))
            SettingsScopeActionPill(
                label = stringResource(
                    if (inScope) R.string.scope_remove_one else R.string.scope_request_one
                ),
                enabled = !scopeActionBusy,
                danger = inScope,
                onClick = {
                    if (hapticFeedback) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (inScope) {
                        UiBridge.host?.onRemoveSingleScope(target.packageName)
                    } else {
                        UiBridge.host?.onRequestSingleScope(target.packageName)
                    }
                }
            )
        }
    }
}

@Composable
private fun SettingsScopeActionPill(
    label: String,
    enabled: Boolean,
    danger: Boolean,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val bg = if (danger) colors.danger.copy(alpha = 0.12f) else colors.primaryContainer
    val fg = if (danger) colors.danger else colors.primary
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(bg)
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = fg,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun SettingsScopePill(badge: SettingsScopeBadge) {
    val colors = FlTheme.colors
    val label: String
    val bg: Color
    val fg: Color
    when (badge) {
        SettingsScopeBadge.SCOPED -> {
            label = stringResource(R.string.settings_badge_scoped)
            bg = colors.successContainer
            fg = colors.success
        }
        SettingsScopeBadge.NOT_SCOPED -> {
            label = stringResource(R.string.settings_badge_not_scoped)
            bg = colors.warningContainer
            fg = colors.warning
        }
        SettingsScopeBadge.SUPPORTS_ROOT -> {
            label = stringResource(R.string.settings_badge_supports_root)
            bg = colors.primaryContainer
            fg = colors.primary
        }
        SettingsScopeBadge.NOT_INSTALLED -> {
            label = stringResource(R.string.app_not_installed)
            bg = colors.block
            fg = colors.onSurfaceTertiary
        }
    }
    BasicText(
        text = label,
        style = TextStyle(
            color = fg,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        maxLines = 1
    )
}

@Composable
private fun DataBackupL2(
    onOpenFolderManager: () -> Unit,
    onOpenAutoBackupSettings: () -> Unit,
    onOpenRestorePoints: () -> Unit,
    onRequestDeduplicate: () -> Unit,
    onRequestClearVault: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenVaultHealth: () -> Unit
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val lastBackupAt = UiBridge.lastEncryptedBackupAt.value
    val autoBackupRevision = UiBridge.autoBackupRevision.intValue
    val lastBackupLabel = if (lastBackupAt <= 0L) {
        stringResource(R.string.backup_last_never)
    } else {
        formatBackupTimestamp(context, lastBackupAt)
    }
    val intervalDays = remember(autoBackupRevision) { AutoBackupPrefs.intervalDays(context) }
    val treeUri = remember(autoBackupRevision) { AutoBackupPrefs.treeUri(context) }
    val folderSet = treeUri != null
    val passphraseSet = remember(autoBackupRevision) { AutoBackupPrefs.hasWrappedPassword(context) }
    val lastStatus = remember(autoBackupRevision) { AutoBackupPrefs.lastStatus(context) }
    val lastErrorCode = remember(autoBackupRevision) { AutoBackupPrefs.lastErrorCode(context) }
    val lastAttemptAt = remember(autoBackupRevision) { AutoBackupPrefs.lastAttemptAt(context) }
    val customFolderLabel = remember(autoBackupRevision, treeUri) {
        if (treeUri == null) "" else safFolderLabel(context, treeUri)
    }
    val lastAttemptLabel = if (lastAttemptAt <= 0L) {
        stringResource(R.string.backup_last_never)
    } else {
        formatBackupTimestamp(context, lastAttemptAt)
    }
    val lastStatusLabel = autoBackupStatusLabel(lastStatus, lastErrorCode, lastAttemptLabel)
    val folderShortLabel = if (folderSet) {
        customFolderLabel.ifBlank { stringResource(R.string.auto_backup_folder_set) }
    } else {
        stringResource(R.string.auto_backup_folder_default)
    }
    val settingsSummary = if (intervalDays == AutoBackupPolicy.INTERVAL_OFF) {
        stringResource(R.string.auto_backup_off)
    } else {
        val parts = mutableListOf(
            autoBackupScheduleLabel(intervalDays),
            folderShortLabel
        )
        when {
            !passphraseSet -> parts.add(stringResource(R.string.auto_backup_passphrase_none))
            lastStatus == AutoBackupPrefs.STATUS_OK ->
                parts.add(stringResource(R.string.auto_backup_status_ok_short))
            lastStatus == AutoBackupPrefs.STATUS_FAILED ->
                parts.add(stringResource(R.string.auto_backup_status_failed))
            lastStatus == AutoBackupPrefs.STATUS_SKIPPED ->
                parts.add(stringResource(R.string.auto_backup_status_skipped))
        }
        parts.joinToString(" · ")
    }
    val runNowSubtitle = when {
        lastStatus == AutoBackupPrefs.STATUS_FAILED -> {
            if (lastAttemptAt > 0L) {
                "${autoBackupErrorLabel(lastErrorCode)} · $lastAttemptLabel"
            } else {
                autoBackupErrorLabel(lastErrorCode)
            }
        }
        lastAttemptAt > 0L -> lastStatusLabel
        !passphraseSet -> stringResource(R.string.auto_backup_need_setup)
        else -> null
    }
    var restoreCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(autoBackupRevision, treeUri) {
        restoreCount = withContext(Dispatchers.IO) {
            AutoBackupManager.listBackups(context).size
        }
    }
    val restoreCountLabel = when (val count = restoreCount) {
        null -> null
        0 -> stringResource(R.string.auto_backup_restore_points_none)
        1 -> stringResource(R.string.auto_backup_restore_points_count_one)
        else -> stringResource(R.string.auto_backup_restore_points_count, count)
    }
    val trashRevision = UiBridge.trashRevision.intValue
    val dataVersion = UiBridge.dataVersion.intValue
    val trashCount = remember(trashRevision, dataVersion) {
        UiBridge.host?.trashCount() ?: 0
    }
    val trashCountLabel = when (trashCount) {
        0 -> stringResource(R.string.trash_count_empty)
        1 -> stringResource(R.string.trash_count_one)
        else -> stringResource(R.string.trash_count, trashCount)
    }

    FlSectionGroup {
        SettingsClickableRow(
            iconRes = R.drawable.ic_export,
            title = stringResource(R.string.row_export),
            onClick = { UiBridge.host?.onExportAll() }
        )
        FlSectionDivider()
        SettingsValueRow(
            title = stringResource(R.string.backup_last_label),
            value = lastBackupLabel,
            valueColor = colors.onSurfaceSecondary
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_tools,
            title = stringResource(R.string.tool_deduplicate),
            showChevron = false,
            onClick = onRequestDeduplicate
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_folder,
            title = stringResource(R.string.tool_manage_folders),
            onClick = onOpenFolderManager
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_delete,
            title = stringResource(R.string.settings_trash),
            value = trashCountLabel,
            onClick = onOpenTrash
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_check,
            title = stringResource(R.string.settings_vault_health),
            onClick = onOpenVaultHealth
        )
    }
    Spacer(Modifier.height(18.dp))
    FlSectionGroup(title = stringResource(R.string.auto_backup_title)) {
        SettingsClickableRow(
            iconRes = R.drawable.ic_settings,
            title = stringResource(R.string.auto_backup_settings),
            subtitle = settingsSummary,
            onClick = onOpenAutoBackupSettings
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_download,
            title = stringResource(R.string.auto_backup_run_now),
            subtitle = runNowSubtitle,
            value = if (lastStatus == AutoBackupPrefs.STATUS_FAILED) {
                stringResource(R.string.auto_backup_status_failed)
            } else {
                null
            },
            valueColor = if (lastStatus == AutoBackupPrefs.STATUS_FAILED) {
                colors.danger
            } else {
                colors.onSurfaceSecondary
            },
            showChevron = false,
            onClick = { UiBridge.host?.onRunAutoBackupNow() }
        )
        FlSectionDivider()
        SettingsClickableRow(
            iconRes = R.drawable.ic_folder,
            title = stringResource(R.string.auto_backup_restore_points),
            value = restoreCountLabel,
            onClick = onOpenRestorePoints
        )
    }
    Spacer(Modifier.height(18.dp))
    FlSectionGroup(title = stringResource(R.string.settings_danger)) {
        SettingsClickableRow(
            iconRes = R.drawable.ic_delete,
            title = stringResource(R.string.row_clear_vault),
            titleColor = colors.danger,
            iconTint = colors.danger,
            showChevron = false,
            onClick = onRequestClearVault
        )
    }
}

private fun formatBackupTimestamp(context: Context, timestampMs: Long): String {
    val date = java.util.Date(timestampMs)
    return android.text.format.DateFormat.getMediumDateFormat(context).format(date) +
        " " +
        android.text.format.DateFormat.getTimeFormat(context).format(date)
}

@Composable
private fun formatBackupSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> stringResource(R.string.auto_backup_restore_size_bytes, safe)
        safe < 1024L * 1024L -> stringResource(
            R.string.auto_backup_restore_size_kb,
            safe / 1024.0
        )
        else -> stringResource(
            R.string.auto_backup_restore_size_mb,
            safe / (1024.0 * 1024.0)
        )
    }
}

@Composable
private fun AutoBackupSettingsSheetContent(
    onRequestClearPassphrase: () -> Unit
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val autoBackupRevision = UiBridge.autoBackupRevision.intValue
    val intervalDays = remember(autoBackupRevision) { AutoBackupPrefs.intervalDays(context) }
    val retentionCount = remember(autoBackupRevision) { AutoBackupPrefs.retentionCount(context) }
    val passphraseSet = remember(autoBackupRevision) { AutoBackupPrefs.hasWrappedPassword(context) }
    val treeUri = remember(autoBackupRevision) { AutoBackupPrefs.treeUri(context) }
    val folderSet = treeUri != null
    val defaultFolderPath = remember { AutoBackupManager.defaultBackupDir(context).absolutePath }
    val customFolderLabel = remember(autoBackupRevision, treeUri) {
        if (treeUri == null) "" else safFolderLabel(context, treeUri)
    }

    val scheduleOptions = listOf(
        AutoBackupPolicy.INTERVAL_OFF to R.string.auto_backup_off,
        AutoBackupPolicy.INTERVAL_DAILY to R.string.auto_backup_daily,
        AutoBackupPolicy.INTERVAL_EVERY_3_DAYS to R.string.auto_backup_every_3_days_short,
        AutoBackupPolicy.INTERVAL_WEEKLY to R.string.auto_backup_weekly
    )
    val retentionOptions = listOf(
        AutoBackupPolicy.RETENTION_3 to "3",
        AutoBackupPolicy.RETENTION_5 to "5",
        AutoBackupPolicy.RETENTION_10 to "10"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 8.dp)
    ) {
        BasicText(
            text = stringResource(R.string.auto_backup_settings),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = stringResource(R.string.auto_backup_hint),
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FlCorners.Section))
                .background(colors.block)
        ) {
            // Schedule pill selector
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.auto_backup_schedule),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    )
                )
                Spacer(Modifier.height(10.dp))
                AutoBackupSegmentBar(
                    options = scheduleOptions.map { (days, labelRes) ->
                        days to stringResource(labelRes)
                    },
                    selectedKey = intervalDays,
                    onSelect = { days ->
                        if (days != intervalDays) {
                            if (UiBridge.hapticFeedback.value) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            UiBridge.host?.onAutoBackupIntervalChanged(days)
                        }
                    }
                )
            }

            FlSectionDivider()

            // Passphrase row (Set / Change + Clear when set)
            SettingsClickableRow(
                iconRes = R.drawable.ic_lock,
                title = stringResource(R.string.auto_backup_passphrase),
                subtitle = stringResource(
                    if (passphraseSet) {
                        R.string.auto_backup_passphrase_set
                    } else {
                        R.string.auto_backup_passphrase_none
                    }
                ),
                value = if (passphraseSet) {
                    stringResource(R.string.auto_backup_passphrase_change)
                } else {
                    null
                },
                onClick = { UiBridge.host?.onSetAutoBackupPassphrase() }
            )
            if (passphraseSet) {
                FlSectionDivider()
                SettingsClickableRow(
                    title = stringResource(R.string.auto_backup_clear_passphrase),
                    titleColor = colors.danger,
                    showChevron = false,
                    onClick = onRequestClearPassphrase
                )
            }

            FlSectionDivider()

            // Retention pill selector (3 / 5 / 10)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.auto_backup_retention),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    )
                )
                Spacer(Modifier.height(10.dp))
                AutoBackupSegmentBar(
                    options = retentionOptions,
                    selectedKey = retentionCount,
                    onSelect = { count ->
                        if (count != retentionCount) {
                            if (UiBridge.hapticFeedback.value) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            UiBridge.host?.onAutoBackupRetentionChanged(count)
                        }
                    }
                )
            }

            FlSectionDivider()

            // Storage folder status & actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.auto_backup_folder),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    )
                )
                Spacer(Modifier.height(3.dp))
                BasicText(
                    text = if (folderSet) {
                        customFolderLabel.ifBlank { stringResource(R.string.auto_backup_folder_set) }
                    } else {
                        stringResource(R.string.auto_backup_folder_default)
                    },
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!folderSet) {
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = defaultFolderPath,
                        style = TextStyle(
                            color = colors.onSurfaceTertiary,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            letterSpacing = 0.sp
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            FlSectionDivider()
            SettingsClickableRow(
                iconRes = R.drawable.ic_folder,
                title = stringResource(R.string.auto_backup_choose_folder),
                onClick = { UiBridge.host?.onPickAutoBackupFolder() }
            )
            if (folderSet) {
                FlSectionDivider()
                SettingsClickableRow(
                    title = stringResource(R.string.auto_backup_reset_folder),
                    showChevron = false,
                    onClick = { UiBridge.host?.onResetAutoBackupFolder() }
                )
            }
        }
    }
}

@Composable
private fun <T> AutoBackupSegmentBar(
    options: List<Pair<T, String>>,
    selectedKey: T,
    onSelect: (T) -> Unit
) {
    val colors = FlTheme.colors
    val selectedIndex = options.indexOfFirst { it.first == selectedKey }.coerceAtLeast(0)
    val count = options.size.coerceAtLeast(1)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.card)
            .padding(4.dp)
    ) {
        val slotWidth = maxWidth / count.toFloat()
        val indicatorOffset by animateDpAsState(
            targetValue = slotWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = 0.68f,
                stiffness = 380f
            ),
            label = "autoBackupSegmentIndicator"
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(slotWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.primary)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (key, label) ->
                val selected = key == selectedKey
                val textColor by animateColorAsState(
                    targetValue = if (selected) colors.onPrimary else colors.onSurfaceSecondary,
                    animationSpec = tween(durationMillis = 180),
                    label = "autoBackupSegmentText"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .flElasticPress()
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(key) }
                        )
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = label,
                        style = TextStyle(
                            color = textColor,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            letterSpacing = 0.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoBackupRestorePointsSheetContent(
    onApplySnapshot: (AutoBackupManager.BackupSnapshot) -> Unit,
    onRequestDeleteSnapshot: (AutoBackupManager.BackupSnapshot) -> Unit
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val autoBackupRevision = UiBridge.autoBackupRevision.intValue
    val treeUri = remember(autoBackupRevision) { AutoBackupPrefs.treeUri(context) }

    var loading by remember { mutableStateOf(true) }
    var snapshots by remember { mutableStateOf<List<AutoBackupManager.BackupSnapshot>>(emptyList()) }

    LaunchedEffect(autoBackupRevision, treeUri) {
        loading = snapshots.isEmpty()
        val loaded = withContext(Dispatchers.IO) {
            AutoBackupManager.listBackups(context)
        }
        snapshots = loaded
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 8.dp)
    ) {
        BasicText(
            text = stringResource(R.string.auto_backup_restore_points),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = stringResource(R.string.auto_backup_restore_points_hint),
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(14.dp))

        when {
            loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FlCorners.Section))
                        .background(colors.block)
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = stringResource(R.string.auto_backup_restore_loading),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 14.sp,
                            letterSpacing = 0.sp
                        )
                    )
                }
            }
            snapshots.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FlCorners.Section))
                        .background(colors.block)
                        .padding(horizontal = 20.dp, vertical = 26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = stringResource(R.string.auto_backup_restore_points_empty),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            letterSpacing = 0.sp
                        )
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .clip(RoundedCornerShape(FlCorners.Section))
                        .background(colors.block)
                        .verticalScroll(rememberScrollState())
                ) {
                    snapshots.forEachIndexed { index, snapshot ->
                        if (index > 0) {
                            FlSectionDivider()
                        }
                        AutoBackupSnapshotRow(
                            snapshot = snapshot,
                            onApply = {
                                if (UiBridge.hapticFeedback.value) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onApplySnapshot(snapshot)
                            },
                            onDelete = {
                                if (UiBridge.hapticFeedback.value) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onRequestDeleteSnapshot(snapshot)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoBackupSnapshotRow(
    snapshot: AutoBackupManager.BackupSnapshot,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "snapshotRowBg"
    )
    val timeLabel = remember(snapshot.timestampMs) {
        if (snapshot.timestampMs > 0L) {
            formatBackupTimestamp(context, snapshot.timestampMs)
        } else {
            snapshot.displayName
        }
    }
    val sizeLabel = formatBackupSize(snapshot.sizeBytes)
    val deleteDesc = stringResource(R.string.auto_backup_restore_delete_desc, snapshot.displayName)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onApply
            )
            .padding(start = 16.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = timeLabel,
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 14.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = "${snapshot.displayName} · $sizeLabel",
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(38.dp)
                .flElasticPress()
                .clip(CircleShape)
                .flPressSurface(shape = CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDelete
                )
                .semantics { contentDescription = deleteDesc },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_delete),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun autoBackupScheduleLabel(intervalDays: Int): String {
    return stringResource(
        when (intervalDays) {
            AutoBackupPolicy.INTERVAL_DAILY -> R.string.auto_backup_daily
            AutoBackupPolicy.INTERVAL_EVERY_3_DAYS -> R.string.auto_backup_every_3_days
            AutoBackupPolicy.INTERVAL_WEEKLY -> R.string.auto_backup_weekly
            else -> R.string.auto_backup_off
        }
    )
}

@Composable
private fun autoBackupStatusLabel(
    lastStatus: String,
    lastErrorCode: String,
    lastAttemptLabel: String
): String {
    val statusText = when (lastStatus) {
        AutoBackupPrefs.STATUS_OK -> stringResource(R.string.auto_backup_status_ok)
        AutoBackupPrefs.STATUS_FAILED -> autoBackupErrorLabel(lastErrorCode)
        AutoBackupPrefs.STATUS_SKIPPED -> stringResource(R.string.auto_backup_status_skipped)
        else -> stringResource(R.string.backup_last_never)
    }
    return if (lastStatus.isEmpty()) {
        statusText
    } else {
        "$statusText · $lastAttemptLabel"
    }
}

@Composable
private fun autoBackupErrorLabel(errorCode: String): String {
    return stringResource(
        when (errorCode) {
            AutoBackupManager.ErrorCode.KEYSTORE_INVALIDATED.name ->
                R.string.auto_backup_error_keystore
            AutoBackupManager.ErrorCode.SAF_PERMISSION_REVOKED.name ->
                R.string.auto_backup_error_saf
            AutoBackupManager.ErrorCode.EMPTY_VAULT.name ->
                R.string.auto_backup_error_empty
            AutoBackupManager.ErrorCode.NO_PASSWORD.name ->
                R.string.auto_backup_error_no_password
            AutoBackupManager.ErrorCode.VAULT_READ_FAILED.name ->
                R.string.auto_backup_error_vault_read
            AutoBackupManager.ErrorCode.IO_ERROR.name ->
                R.string.auto_backup_error_io
            else -> R.string.auto_backup_status_failed
        }
    )
}

private fun safFolderLabel(context: Context, treeUri: Uri): String {
    return try {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        context.contentResolver.query(
            docUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)
            } else {
                null
            }
        } ?: treeUri.lastPathSegment ?: treeUri.toString()
    } catch (_: Exception) {
        treeUri.lastPathSegment ?: treeUri.toString()
    }
}

@Composable
private fun StatusModeCard(
    hasRoot: Boolean,
    rootState: Int,
    rootDecided: Boolean,
    moduleOk: Boolean,
    setupDone: Boolean,
    onSetupStart: () -> Unit
) {
    val colors = FlTheme.colors
    val titleRes: Int
    val containerColor: Color
    val accentColor: Color

    when {
        hasRoot && moduleOk -> {
            titleRes = R.string.info_level_full
            containerColor = colors.successContainer
            accentColor = colors.success
        }
        hasRoot -> {
            titleRes = R.string.info_level_partial
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
        moduleOk -> {
            titleRes = R.string.info_level_module
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
        rootState == Capabilities.ROOT_TIMEOUT -> {
            titleRes = R.string.info_level_busy
            containerColor = colors.dangerContainer
            accentColor = colors.danger
        }
        rootDecided -> {
            titleRes = R.string.info_level_standard
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
        else -> {
            titleRes = R.string.info_level_undetected
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FlCorners.Section))
            .background(containerColor)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        BasicText(
            text = stringResource(R.string.info_badge),
            style = TextStyle(
                color = accentColor.copy(alpha = 0.85f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = stringResource(titleRes),
            style = TextStyle(
                color = accentColor,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            )
        )
        if (!setupDone) {
            Spacer(Modifier.height(14.dp))
            val startInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .flElasticPress()
                    .clip(CircleShape)
                    .background(colors.primary)
                    .clickable(
                        interactionSource = startInteraction,
                        indication = null,
                        onClick = onSetupStart
                    )
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = stringResource(R.string.cap_start),
                    style = TextStyle(
                        color = colors.onPrimary,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun ThemeModeRow(
    selectedMode: String,
    onSelectMode: (String) -> Unit
) {
    val colors = FlTheme.colors
    val selectedIndex = when (selectedMode) {
        AppPrefs.THEME_LIGHT -> 1
        AppPrefs.THEME_DARK -> 2
        else -> 0
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        BasicText(
            text = stringResource(R.string.settings_theme),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.block)
                .padding(4.dp)
        ) {
            val slotWidth = maxWidth / 3f
            val indicatorOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 360f
                ),
                label = "themeSegmentIndicator"
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.primary)
            )
            Row(modifier = Modifier.fillMaxSize()) {
                ThemeSegment(
                    label = stringResource(R.string.settings_theme_system),
                    selected = selectedMode == AppPrefs.THEME_SYSTEM,
                    onClick = { onSelectMode(AppPrefs.THEME_SYSTEM) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ThemeSegment(
                    label = stringResource(R.string.settings_theme_light),
                    selected = selectedMode == AppPrefs.THEME_LIGHT,
                    onClick = { onSelectMode(AppPrefs.THEME_LIGHT) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ThemeSegment(
                    label = stringResource(R.string.settings_theme_dark),
                    selected = selectedMode == AppPrefs.THEME_DARK,
                    onClick = { onSelectMode(AppPrefs.THEME_DARK) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun ThemeSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onSurfaceSecondary,
        animationSpec = tween(durationMillis = 200),
        label = "themeSegmentText"
    )
    Box(
        modifier = modifier
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = textColor,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed && enabled) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "settingsSwitchRowBg"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "settingsSwitchRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .background(rowBg)
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = if (enabled) colors.onSurface else colors.onSurfaceTertiary,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(3.dp))
                BasicText(
                    text = subtitle,
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        FlSwitch(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            enabled = enabled
        )
    }
}

@Composable
private fun SettingsValueRow(
    title: String,
    value: String,
    valueColor: Color,
    @DrawableRes iconRes: Int? = null,
    iconTint: Color? = null,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val clickModifier = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .background(if (pressed) pressedOverlay else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = onClickLabel,
                onClick = onClick
            )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickModifier)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconTint ?: colors.onSurfaceSecondary),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
            text = value,
            style = TextStyle(
                color = valueColor,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsClickableRow(
    title: String,
    onClick: () -> Unit,
    value: String? = null,
    valueColor: Color? = null,
    subtitle: String? = null,
    @DrawableRes iconRes: Int? = null,
    titleColor: Color? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
    showChevron: Boolean = true
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed && enabled) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "settingsClickRowBg"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "settingsClickRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .background(rowBg)
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(
                    (iconTint ?: colors.onSurfaceSecondary).copy(alpha = if (enabled) 1f else 0.45f)
                ),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = titleColor ?: colors.onSurface,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(3.dp))
                BasicText(
                    text = subtitle,
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
        if (!value.isNullOrEmpty()) {
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = value,
                style = TextStyle(
                    color = valueColor ?: colors.onSurfaceSecondary,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showChevron) {
            Spacer(Modifier.width(6.dp))
            Image(
                painter = painterResource(id = R.drawable.ic_chevron_right),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private const val PROJECT_REPOSITORY_URL = "https://github.com/blockman3063/TOTPull"

private fun openProjectRepository(context: Context) {
    val uri = Uri.parse(PROJECT_REPOSITORY_URL)
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: Exception) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("TOTPull", PROJECT_REPOSITORY_URL))
        Toast.makeText(
            context,
            context.getString(R.string.project_repository_copied),
            Toast.LENGTH_SHORT
        ).show()
    }
}
