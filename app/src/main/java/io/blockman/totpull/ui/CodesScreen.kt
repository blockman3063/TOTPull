package io.blockman.totpull.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.blockman.totpull.LocaleHelper
import io.blockman.totpull.R
import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// One row in the codes list: either a section header or one entry card.
// ---------------------------------------------------------------------------

private sealed class CodesRow

private class HeaderRow(
    val key: String,
    val collapseKey: String,
    val title: String,
    val count: Int,
    val collapsed: Boolean,
    val folder: Boolean
) : CodesRow()

private class EntryRow(val entry: TotpEntry) : CodesRow()

private class BuiltList(
    val rows: List<CodesRow>,
    val matchedCount: Int,
    val headerCollapseKeys: List<String>
)

private sealed class CodesSheet {
    data object SORT : CodesSheet()
    data object GROUP : CodesSheet()
    data object FILTER : CodesSheet()
    data class IMPORT(
        val initialTransfer: TransferSheetRequest? = null,
        val initialParent: ImportSubPage = ImportSubPage.ROOT,
        val initialRouteTarget: ExtractTargetInfo? = null
    ) : CodesSheet()
    data object VAULT_TOOLS : CodesSheet()
    data object FOLDERS : CodesSheet()
    data class EXPORT(val candidates: List<TotpEntry>? = null) : CodesSheet()
    data class MOVE_FOLDER(val targets: List<TotpEntry>) : CodesSheet()
    data class ENTRY_ACTION(val entry: TotpEntry) : CodesSheet()
    data object LANGUAGE : CodesSheet()
    data class TRANSFER(val request: TransferSheetRequest) : CodesSheet()
    data class APP_LOCK_SETUP(val mode: AppLockSetupMode) : CodesSheet()
}

private sealed class CodesConfirmDialog {
    data class BatchDelete(val targets: List<TotpEntry>) : CodesConfirmDialog()
    data class SingleDelete(val entry: TotpEntry) : CodesConfirmDialog()
    data class DissolveFolder(val folderName: String, val count: Int) : CodesConfirmDialog()
    data class Deduplicate(val duplicateCount: Int) : CodesConfirmDialog()
    data object ClearVault : CodesConfirmDialog()
}

private fun rowKey(row: CodesRow): String = when (row) {
    is HeaderRow -> "h:" + row.collapseKey
    is EntryRow -> "e:" + row.entry.id
}

/**
 * Compose LazyColumn crashes if two items share a key. Vault repair should already
 * uniquify entry ids; this is the last line of defence if a duplicate still appears.
 */
internal fun uniqueLazyKeys(baseKeys: List<String>): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>(baseKeys.size)
    val dupCounts = HashMap<String, Int>()
    for (base in baseKeys) {
        if (seen.add(base)) {
            out.add(base)
            continue
        }
        var dupIndex = (dupCounts[base] ?: 0) + 1
        var candidate = "$base#$dupIndex"
        while (!seen.add(candidate)) {
            dupIndex++
            candidate = "$base#$dupIndex"
        }
        dupCounts[base] = dupIndex
        out.add(candidate)
    }
    return out
}

// ---------------------------------------------------------------------------
// Theme
// ---------------------------------------------------------------------------

@Composable
fun TOTPullTheme(content: @Composable () -> Unit) {
    FlTheme(
        themeMode = UiBridge.themeMode.value,
        dynamicColor = UiBridge.dynamicColor.value,
        amoledDark = UiBridge.amoledDark.value,
        content = content
    )
}

// ---------------------------------------------------------------------------
// Root: edge-to-edge 2-tab shell with floating FlFloatingDock & bottom sheets.
// ---------------------------------------------------------------------------

@Composable
fun MainScreen() {
    val colors = FlTheme.colors
    val scope = rememberCoroutineScope()
    val tab = UiBridge.tab.intValue
    var activeSheet by remember { mutableStateOf<CodesSheet?>(null) }
    val activeSheetState = rememberUpdatedState(activeSheet)
    var sheetNestedBack by remember { mutableStateOf(false) }
    if (activeSheet !is CodesSheet.IMPORT && activeSheet !is CodesSheet.EXPORT) {
        sheetNestedBack = false
    }
    val restoredSettingsL2 = UiBridge.settingsSubPage.value != null && tab == 1
    var settingsSubPageOpen by remember { mutableStateOf(restoredSettingsL2) }
    val settingsSubPageOpenState = rememberUpdatedState(settingsSubPageOpen)
    var settingsSubPageProgress by remember {
        mutableFloatStateOf(if (restoredSettingsL2) 1f else 0f)
    }
    // Read only inside drawBehind / graphicsLayer / snapshotFlow so sheet animation never recomposes MainScreen.
    val sheetCoverProgress = remember { mutableFloatStateOf(0f) }

    var activeConfirm by remember { mutableStateOf<CodesConfirmDialog?>(null) }
    val activeConfirmState = rememberUpdatedState(activeConfirm)
    var displayedConfirm by remember { mutableStateOf<CodesConfirmDialog?>(null) }
    if (activeConfirm != null) {
        displayedConfirm = activeConfirm
    }

    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectedIdsState = rememberUpdatedState(selectedIds)
    var menuExpanded by remember { mutableStateOf(false) }
    val menuExpandedState = rememberUpdatedState(menuExpanded)
    var menuAnimating by remember { mutableStateOf(false) }
    var menuAnchorRect by remember { mutableStateOf<Rect?>(null) }
    val menuAnchorCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val menuOverlayCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }

    fun publishMenuAnchor() {
        val overlay = menuOverlayCoords[0]
        val anchor = menuAnchorCoords[0]
        if (overlay == null || anchor == null || !overlay.isAttached || !anchor.isAttached) {
            return
        }
        // Layout-local coordinates ignore ancestor graphicsLayer transforms (sheet cover scale),
        // so the droplet stays locked to the real `⋮` button while a sheet animates.
        val local = overlay.localPositionOf(anchor, Offset.Zero)
        val width = anchor.size.width.toFloat()
        val height = anchor.size.height.toFloat()
        if (width > 0f && height > 0f) {
            menuAnchorRect = Rect(local.x, local.y, local.x + width, local.y + height)
        }
    }

    // Hoisted scroll states so switching tabs never loses scroll offset.
    val codesListState = rememberLazyListState()
    val settingsScrollState = rememberScrollState()

    val sheetBackProgress = remember { Animatable(0f) }
    val multiBackProgress = remember { Animatable(0f) }

    // Unified FlClash tab transition + in-content drag_back.dart swipe-right on Settings (Tab 1).
    val tabFraction = remember { Animatable(if (tab == 1) 1f else 0f) }
    var isDraggingSettingsBack by remember { mutableStateOf(false) }
    val settingsDragX = remember { Animatable(0f) }
    var dragSettleJob by remember { mutableStateOf<Job?>(null) }
    var dockPreviewTab by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(tab) {
        UiBridge.host?.onTabChanged(tab)
        dockPreviewTab = null
        if (tab != 0) {
            selectedIds = emptySet()
            menuExpanded = false
            val keepSheet = activeSheet == CodesSheet.FOLDERS ||
                activeSheet is CodesSheet.EXPORT ||
                activeSheet == CodesSheet.LANGUAGE ||
                activeSheet is CodesSheet.TRANSFER ||
                activeSheet is CodesSheet.APP_LOCK_SETUP
            if (!keepSheet) {
                activeSheet = null
            }
        }
        if (tab != 1) {
            settingsSubPageOpen = false
            settingsSubPageProgress = 0f
        }
        val target = if (tab == 1) 1f else 0f
        if (!isDraggingSettingsBack) {
            if (abs(tabFraction.value - target) > 0.001f) {
                tabFraction.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 380f)
                )
            } else {
                tabFraction.snapTo(target)
            }
        }
    }
    LaunchedEffect(selectedIds.isNotEmpty()) {
        if (selectedIds.isNotEmpty()) {
            menuExpanded = false
            multiBackProgress.snapTo(0f)
        } else {
            delay(180)
            if (selectedIdsState.value.isEmpty()) {
                multiBackProgress.snapTo(0f)
            }
        }
    }
    LaunchedEffect(activeConfirm != null) {
        if (activeConfirm != null) {
            menuExpanded = false
        }
    }
    val exportSheetRequest = UiBridge.exportSheetRequest.value
    LaunchedEffect(exportSheetRequest) {
        val request = exportSheetRequest ?: return@LaunchedEffect
        val resolved = request.candidates ?: (UiBridge.host?.entries() ?: emptyList())
        UiBridge.exportSheetRequest.value = null
        if (resolved.isEmpty()) {
            return@LaunchedEffect
        }
        activeSheet = CodesSheet.EXPORT(request.candidates)
    }
    val appLockSheetRequest = UiBridge.appLockSheetRequest.value
    LaunchedEffect(appLockSheetRequest) {
        val mode = appLockSheetRequest ?: return@LaunchedEffect
        UiBridge.appLockSheetRequest.value = null
        activeSheet = CodesSheet.APP_LOCK_SETUP(mode)
    }
    val languageSheetRequest = UiBridge.languageSheetRequest.value
    LaunchedEffect(languageSheetRequest) {
        if (!languageSheetRequest) {
            return@LaunchedEffect
        }
        UiBridge.languageSheetRequest.value = false
        activeSheet = CodesSheet.LANGUAGE
    }
    val transferSheetRequest = UiBridge.transferSheetRequest.value
    LaunchedEffect(transferSheetRequest, activeSheet) {
        val request = transferSheetRequest ?: return@LaunchedEffect
        if (shouldNestImportTransfer(activeSheet is CodesSheet.IMPORT, request)) {
            return@LaunchedEffect
        }
        val consumed = UiBridge.consumeTransferSheetRequest() ?: return@LaunchedEffect
        if (shouldRestoreNestedImportFromOrigin(
                activeSheet is CodesSheet.IMPORT,
                consumed,
                UiBridge.pendingImportOrigin
            )
        ) {
            val origin = UiBridge.consumePendingImportOrigin()
            if (origin != null) {
                activeSheet = CodesSheet.IMPORT(
                    initialTransfer = consumed,
                    initialParent = origin.parentPage,
                    initialRouteTarget = origin.routeTarget
                )
                return@LaunchedEffect
            }
        }
        activeSheet = CodesSheet.TRANSFER(consumed)
    }
    LaunchedEffect(activeSheet) {
        if (activeSheet != null) {
            menuExpanded = false
            sheetBackProgress.snapTo(0f)
        } else {
            snapshotFlow { sheetCoverProgress.floatValue <= 0.005f }.first { it }
            if (activeSheetState.value == null && sheetBackProgress.value != 0f) {
                sheetBackProgress.snapTo(0f)
            }
        }
    }
    val copiedId = UiBridge.copiedId.value
    LaunchedEffect(copiedId) {
        if (copiedId != null) {
            delay(1300)
            UiBridge.clearCopied(copiedId)
        }
    }

    // Drop any deleted IDs from multi-select when vault data changes.
    val dataVersion = UiBridge.dataVersion.intValue
    LaunchedEffect(dataVersion) {
        if (selectedIds.isNotEmpty()) {
            val valid = (UiBridge.host?.entries() ?: emptyList()).mapTo(HashSet()) { it.id }
            val next = selectedIds.filterTo(HashSet()) { it in valid }
            if (next.size != selectedIds.size) {
                selectedIds = next
            }
        }
    }

    // Predictive back for open bottom sheets (do not snap sheetBackProgress to 0f until closed).
    // Nested import pages own back while they are showing so this handler only dismisses the sheet.
    PredictiveBackHandler(
        enabled = activeSheet != null && activeConfirm == null && !sheetNestedBack && !menuExpanded
    ) { progressFlow ->
        try {
            progressFlow.collect { event ->
                sheetBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            activeSheet = null
        } catch (_: CancellationException) {
            sheetBackProgress.animateTo(
                0f,
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    // Note: FlClashPopoverMenu owns its internal PredictiveBackHandler for submenus & droplet close.
    // Note: Root tabs (Tab 0 Codes & Tab 1 Settings) intentionally register NO back callback when
    // idle (matching FlClash HomeBackScopeContainer), keeping WindowOnBackDispatcher at Priority=-1
    // so Android/ColorOS plays its full live TYPE_RETURN_TO_HOME shrink-to-wallpaper animation.

    // Predictive back for exiting multi-select mode.
    PredictiveBackHandler(
        enabled = selectedIds.isNotEmpty() && activeSheet == null && !menuExpanded && activeConfirm == null
    ) { progressFlow ->
        try {
            progressFlow.collect { event ->
                multiBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            selectedIds = emptySet()
        } catch (_: CancellationException) {
            multiBackProgress.animateTo(
                0f,
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    val requestDeduplicate: () -> Unit = {
        val dups = CodesOrder.findDuplicateIds(UiBridge.host?.entries() ?: emptyList())
        if (dups.isEmpty()) {
            UiBridge.host?.onDeduplicateVault()
        } else {
            activeConfirm = CodesConfirmDialog.Deduplicate(dups.size)
        }
    }

    val popoverItems = rememberCodesPopoverMenuItems(
        onOpenSheet = { activeSheet = it },
        onRequestDeduplicate = requestDeduplicate
    )

    // Root-level long-press drag gesture so dragging past the LazyColumn bounds never drops.
    val density = LocalDensity.current
    val tabGlidePx = with(density) { 20.dp.toPx() }
    val showCodesSlot by remember(tab) {
        derivedStateOf { isDraggingSettingsBack || tabFraction.value < 0.999f || tab == 0 }
    }
    val showSettingsSlot by remember(tab) {
        derivedStateOf { isDraggingSettingsBack || tabFraction.value > 0.001f || tab == 1 }
    }
    val codesOnTop = !isDraggingSettingsBack && tab == 0

    fun finishSettingsDrag(shouldCommit: Boolean, widthPx: Float, vx: Float) {
        dragSettleJob?.cancel()
        if (shouldCommit) {
            dockPreviewTab = 0
            dragSettleJob = scope.launch {
                settingsDragX.animateTo(
                    targetValue = widthPx,
                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 360f),
                    initialVelocity = vx.coerceAtLeast(0f)
                )
                tabFraction.snapTo(0f)
                UiBridge.showTab(0)
                isDraggingSettingsBack = false
                dockPreviewTab = null
                settingsDragX.snapTo(0f)
            }
        } else {
            dockPreviewTab = null
            dragSettleJob = scope.launch {
                settingsDragX.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
                    initialVelocity = vx
                )
                isDraggingSettingsBack = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val p = sheetCoverProgress.floatValue.coerceIn(0f, 1f)
                drawRect(lerpColor(colors.page, Color.Black, (p * 4f).coerceIn(0f, 1f)))
            }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        if (UiBridge.tab.intValue == 0 &&
                            activeSheetState.value == null &&
                            activeConfirmState.value == null &&
                            !menuExpandedState.value &&
                            selectedIdsState.value.isEmpty()
                        ) {
                            UiBridge.drag.probe(offset.x, offset.y)
                        }
                    },
                    onDrag = { change, dragAmount ->
                        if (UiBridge.drag.activeKey != null) {
                            change.consume()
                            UiBridge.drag.moved(dragAmount.y, change.position.y)
                        }
                    },
                    onDragEnd = { UiBridge.drag.finish() },
                    onDragCancel = { UiBridge.drag.finish() }
                )
            }
    ) {
        // Background page + dock container stepped back via permanent FlClash SheetCover layer.
        Box(
            Modifier
                .fillMaxSize()
                .flSheetCover { sheetCoverProgress.floatValue }
                .background(colors.page)
                .onGloballyPositioned { coords ->
                    menuOverlayCoords[0] = coords
                    publishMenuAnchor()
                }
        ) {
            Box(Modifier.fillMaxSize()) {
                if (showCodesSlot) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (codesOnTop) 1f else 0f)
                            .graphicsLayer {
                                if (isDraggingSettingsBack) {
                                    val w = size.width.coerceAtLeast(1f)
                                    val p = (settingsDragX.value / w).coerceIn(0f, 1f)
                                    val s = 0.95f + 0.05f * p
                                    scaleX = s
                                    scaleY = s
                                    translationX = 0f
                                    alpha = 1f
                                } else {
                                    val curT = tabFraction.value.coerceIn(0f, 1f)
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationX = -tabGlidePx * curT
                                    alpha = (1f - curT).coerceIn(0f, 1f)
                                }
                            }
                            .background(colors.page)
                    ) {
                        CodesPage(
                            listState = codesListState,
                            selectedIds = selectedIds,
                            multiBackProgress = multiBackProgress.value,
                            hideMenuAnchor = menuExpanded || menuAnimating,
                            onMenuAnchorBoundsChanged = { coords ->
                                menuAnchorCoords[0] = coords
                                publishMenuAnchor()
                            },
                            onOpenMenu = {
                                if (!menuExpanded) {
                                    menuExpanded = true
                                }
                            },
                            onToggleSelect = { id ->
                                selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                            },
                            onEnterMultiSelect = { id -> selectedIds = setOf(id) },
                            onClearSelection = { selectedIds = emptySet() },
                            onSelectAll = { allIds ->
                                selectedIds = if (selectedIds.size == allIds.size) emptySet() else allIds
                            },
                            onRequestBatchDelete = { targets ->
                                activeConfirm = CodesConfirmDialog.BatchDelete(targets)
                            },
                            onRequestClearVault = {
                                activeConfirm = CodesConfirmDialog.ClearVault
                            },
                            onOpenSheet = { activeSheet = it }
                        )
                        if (isDraggingSettingsBack) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .drawBehind {
                                        val w = size.width.coerceAtLeast(1f)
                                        val p = (settingsDragX.value / w).coerceIn(0f, 1f)
                                        val scrimAlpha = (0.22f * (1f - p)).coerceIn(0f, 1f)
                                        if (scrimAlpha > 0.002f) {
                                            drawRect(Color.Black.copy(alpha = scrimAlpha))
                                        }
                                    }
                            )
                        }
                    }
                }

                if (showSettingsSlot) {
                    // Stationary gesture host for FlClash drag_back.dart in-content swipe-right
                    // (x > 40.dp excludes OS edge zone; stationary bounds prevent coordinate jitter).
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (codesOnTop) 0f else 1f)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    if (UiBridge.tab.intValue != 1 ||
                                        activeSheetState.value != null ||
                                        activeConfirmState.value != null ||
                                        menuExpandedState.value ||
                                        settingsSubPageOpenState.value
                                    ) {
                                        return@awaitEachGesture
                                    }
                                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                    val edgeExclusionPx = 40.dp.toPx()
                                    if (down.position.x <= edgeExclusionPx ||
                                        down.position.x >= widthPx - edgeExclusionPx
                                    ) {
                                        return@awaitEachGesture
                                    }

                                    val touchSlop = viewConfiguration.touchSlop
                                    var dragStarted = false
                                    var startX = down.position.x
                                    val startY = down.position.y
                                    val pointerId = down.id
                                    val velocityTracker = VelocityTracker()
                                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == pointerId }
                                        if (change == null || !change.pressed) {
                                            if (dragStarted) {
                                                change?.consume()
                                                val vx = velocityTracker.calculateVelocity().x
                                                val curDx = settingsDragX.value
                                                val cancelled = change == null
                                                val shouldCommit = !cancelled &&
                                                    (curDx + 0.35f * vx >= 0.38f * widthPx)
                                                finishSettingsDrag(shouldCommit, widthPx, vx)
                                            }
                                            break
                                        }
                                        if (!dragStarted) {
                                            if (change.isConsumed) {
                                                break
                                            }
                                            val dx = change.position.x - startX
                                            val dy = change.position.y - startY
                                            if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) {
                                                break
                                            }
                                            if (dx < -touchSlop && abs(dx) > abs(dy)) {
                                                break
                                            }
                                            if (dx > touchSlop && dx > abs(dy) * 1.25f) {
                                                dragStarted = true
                                                dragSettleJob?.cancel()
                                                dragSettleJob = null
                                                isDraggingSettingsBack = true
                                                startX = change.position.x - settingsDragX.value
                                                change.consume()
                                                velocityTracker.addPosition(
                                                    change.uptimeMillis,
                                                    change.position
                                                )
                                            }
                                        } else {
                                            change.consume()
                                            velocityTracker.addPosition(
                                                change.uptimeMillis,
                                                change.position
                                            )
                                            val rawDx = change.position.x - startX
                                            val targetDx = if (rawDx >= 0f) {
                                                rawDx.coerceAtMost(widthPx)
                                            } else {
                                                -rubberBand(-rawDx, widthPx * 0.14f)
                                            }
                                            dragSettleJob?.cancel()
                                            dragSettleJob = scope.launch {
                                                settingsDragX.animateTo(
                                                    targetValue = targetDx,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.90f,
                                                        stiffness = 1400f
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (isDraggingSettingsBack) {
                                        val w = size.width.coerceAtLeast(1f)
                                        val dx = settingsDragX.value
                                        val p = (dx / w).coerceIn(0f, 1f)
                                        val edgeBlend = min(1f, p * 3f)
                                        scaleX = 1f
                                        scaleY = 1f
                                        translationX = dx
                                        alpha = 1f
                                        shape = RoundedCornerShape((26f * edgeBlend).dp.toPx())
                                        clip = dx > 0.5f
                                        shadowElevation = 20f * edgeBlend * (1f - p)
                                    } else {
                                        val curT = tabFraction.value.coerceIn(0f, 1f)
                                        scaleX = 1f
                                        scaleY = 1f
                                        translationX = tabGlidePx * (1f - curT)
                                        alpha = curT
                                        clip = false
                                        shadowElevation = 0f
                                    }
                                }
                                .background(colors.page)
                        ) {
                            SettingsScreen(
                                onOpenFolderManager = { activeSheet = CodesSheet.FOLDERS },
                                scrollState = settingsScrollState,
                                onRequestClearVault = {
                                    activeConfirm = CodesConfirmDialog.ClearVault
                                },
                                onRequestDeduplicate = requestDeduplicate,
                                tabActive = tab == 1,
                                overlayBlockingBack = activeSheet != null || activeConfirm != null,
                                onSubPageChanged = { open -> settingsSubPageOpen = open },
                                onSubPageProgressChanged = { progress ->
                                    settingsSubPageProgress = if (tab == 1) progress else 0f
                                }
                            )
                        }
                    }
                }
            }

            // FlClash floating 62dp pill NavigationDock with '+' floating above its right end
            val effectiveDockTab = dockPreviewTab ?: tab
            val liveL2Progress = if (tab == 1) settingsSubPageProgress.coerceIn(0f, 1f) else 0f
            val dockRevealFromL2 = settingsL2DockReveal(liveL2Progress)
            val dockTapsBlockedForL2 = tab == 1 && settingsL2DockTapsBlocked(liveL2Progress)
            val dragHidesDock = UiBridge.drag.fabGone
            val dragDockAlpha by animateFloatAsState(
                targetValue = if (dragHidesDock) 0f else 1f,
                animationSpec = spring(dampingRatio = 0.90f, stiffness = 420f),
                label = "dragDockAlpha"
            )
            val dragDockSink by animateDpAsState(
                targetValue = if (dragHidesDock) 110.dp else 0.dp,
                animationSpec = spring(dampingRatio = 0.90f, stiffness = 420f),
                label = "dragDockSink"
            )
            val dockBarAlpha = dockRevealFromL2 * dragDockAlpha
            val addVisible = effectiveDockTab == 0 && selectedIds.isEmpty() && !UiBridge.drag.fabGone
            FlFloatingDock(
                selectedTab = effectiveDockTab,
                codesLabel = stringResource(R.string.nav_codes),
                settingsLabel = stringResource(R.string.nav_settings),
                showAdd = addVisible,
                onSelectTab = { nextTab ->
                    if (dockTapsBlockedForL2 || dragHidesDock) return@FlFloatingDock
                    dragSettleJob?.cancel()
                    dragSettleJob = null
                    if (isDraggingSettingsBack) {
                        isDraggingSettingsBack = false
                        scope.launch { settingsDragX.snapTo(0f) }
                    }
                    dockPreviewTab = null
                    UiBridge.showTab(nextTab)
                },
                onAdd = {
                    UiBridge.clearPendingImportOrigin()
                    activeSheet = CodesSheet.IMPORT()
                },
                dockBarAlpha = dockBarAlpha,
                dockBarTranslationY = with(density) {
                    (1f - dockRevealFromL2) * 28.dp.toPx() + dragDockSink.toPx()
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            UndoBannerOverlay(
                visible = tab == 0 && selectedIds.isEmpty() && !UiBridge.drag.fabGone,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            // Floating drag-reorder overlay above the dock
            DragOverlay()

            // Top-right anchored FlClash liquid-droplet morph popover menu
            FlClashPopoverMenu(
                expanded = menuExpanded,
                anchorRect = menuAnchorRect,
                onDismiss = { menuExpanded = false },
                onVisibilityChanged = { visible -> menuAnimating = visible },
                items = popoverItems
            )
        }

        // FlClash bottom sheets
        CodesSheetOverlay(
            sheet = activeSheet,
            backProgress = sheetBackProgress.value,
            coverProgressProvider = { sheetCoverProgress.floatValue },
            onCoverProgress = { sheetCoverProgress.floatValue = it },
            onOpenSheet = { activeSheet = it },
            onDismiss = {
                sheetNestedBack = false
                if (activeSheet is CodesSheet.TRANSFER) {
                    UiBridge.transferSheetRequest.value = null
                }
                activeSheet = null
            },
            onClearSelection = { selectedIds = emptySet() },
            onNestedBackChanged = { sheetNestedBack = it },
            onRequestDissolveFolder = { name, count ->
                activeConfirm = CodesConfirmDialog.DissolveFolder(name, count)
            },
            onRequestDeleteEntry = { entry ->
                activeConfirm = CodesConfirmDialog.SingleDelete(entry)
            },
            onRequestDeduplicate = requestDeduplicate
        )

        // FlClash 1.20x -> 1.00x spring Alert Dialog with Predictive Back for confirmations
        val confirmTitle: String
        val confirmMessage: String?
        val confirmButtonText: String
        val confirmDestructive: Boolean
        when (val d = displayedConfirm) {
            is CodesConfirmDialog.BatchDelete -> {
                confirmTitle = stringResource(R.string.action_delete_selected)
                confirmMessage = stringResource(R.string.delete_selected_message, d.targets.size)
                confirmButtonText = stringResource(R.string.delete)
                confirmDestructive = true
            }
            is CodesConfirmDialog.SingleDelete -> {
                confirmTitle = stringResource(R.string.delete_title)
                confirmMessage = stringResource(R.string.delete_message, d.entry.displayName())
                confirmButtonText = stringResource(R.string.delete)
                confirmDestructive = true
            }
            is CodesConfirmDialog.DissolveFolder -> {
                confirmTitle = stringResource(R.string.folder_dissolve)
                confirmMessage = d.folderName + " · " + stringResource(R.string.entry_count, d.count)
                confirmButtonText = stringResource(R.string.folder_dissolve)
                confirmDestructive = true
            }
            is CodesConfirmDialog.Deduplicate -> {
                confirmTitle = stringResource(R.string.dedup_confirm_title)
                confirmMessage = stringResource(R.string.dedup_confirm_message, d.duplicateCount)
                confirmButtonText = stringResource(R.string.delete)
                confirmDestructive = true
            }
            CodesConfirmDialog.ClearVault -> {
                confirmTitle = stringResource(R.string.clear_vault_title)
                confirmMessage = stringResource(
                    if (UiBridge.vaultReadFailed.value) {
                        R.string.clear_vault_message_corrupted
                    } else {
                        R.string.clear_vault_message
                    }
                )
                confirmButtonText = stringResource(R.string.clear_vault_confirm)
                confirmDestructive = true
            }
            null -> {
                confirmTitle = ""
                confirmMessage = null
                confirmButtonText = stringResource(R.string.delete)
                confirmDestructive = true
            }
        }
        FlAlertDialog(
            visible = activeConfirm != null,
            title = confirmTitle,
            message = confirmMessage,
            confirmText = confirmButtonText,
            cancelText = stringResource(R.string.cancel),
            destructive = confirmDestructive,
            onConfirm = {
                val target = activeConfirm ?: displayedConfirm
                activeConfirm = null
                when (target) {
                    is CodesConfirmDialog.BatchDelete -> {
                        UiBridge.host?.onBatchDelete(target.targets)
                        selectedIds = emptySet()
                    }
                    is CodesConfirmDialog.SingleDelete -> {
                        UiBridge.host?.onEntryDelete(target.entry)
                    }
                    is CodesConfirmDialog.DissolveFolder -> {
                        UiBridge.host?.onDissolveFolder(target.folderName)
                    }
                    is CodesConfirmDialog.Deduplicate -> {
                        UiBridge.host?.onDeduplicateVault()
                    }
                    CodesConfirmDialog.ClearVault -> {
                        UiBridge.host?.onClearVault()
                    }
                    null -> Unit
                }
            },
            onDismiss = { activeConfirm = null }
        )

        val crossfadeBitmap = UiBridge.recreateCrossfadeBitmap.value
        if (crossfadeBitmap != null && !crossfadeBitmap.isRecycled) {
            val crossfadeAlpha = remember(crossfadeBitmap) { Animatable(1f) }
            LaunchedEffect(crossfadeBitmap) {
                crossfadeAlpha.animateTo(0f, tween(durationMillis = 240))
                UiBridge.recreateCrossfadeBitmap.value = null
                if (!crossfadeBitmap.isRecycled) {
                    crossfadeBitmap.recycle()
                }
            }
            Image(
                bitmap = crossfadeBitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = crossfadeAlpha.value }
            )
        }

        if (UiBridge.vaultLocked.value) {
            AppLockScreen(onUnlocked = { UiBridge.setVaultLocked(false) })
        }
    }
}

@Composable
private fun rememberCodesPopoverMenuItems(
    onOpenSheet: (CodesSheet) -> Unit,
    onRequestDeduplicate: () -> Unit
): List<FlMenuItem> {
    val context = LocalContext.current
    val sortMode = UiBridge.sortMode.value
    val sortDesc = UiBridge.sortDescending.value
    val groupMode = UiBridge.groupMode.value
    val hideCodes = UiBridge.hideCodes.value
    val filterActive = UiBridge.activeFilterCount() > 0

    fun selectSort(mode: String) {
        val defDesc = CodesOrder.defaultDescending(mode)
        UiBridge.setSortMode(mode)
        UiBridge.setSortDescending(defDesc)
        ListPrefs.setSortMode(context, mode)
        ListPrefs.setSortDescending(context, defDesc)
    }

    fun selectGroup(mode: String) {
        UiBridge.setGroupMode(mode)
        ListPrefs.setGroupMode(context, mode)
    }

    val sortSubmenu = buildList<FlMenuItem> {
        val modes = listOf(
            UiBridge.SORT_CUSTOM to R.string.sort_short_custom,
            UiBridge.SORT_NAME to R.string.sort_short_name,
            UiBridge.SORT_ACCOUNT to R.string.sort_short_account,
            UiBridge.SORT_RECENT to R.string.sort_short_recent,
            UiBridge.SORT_USAGE to R.string.sort_short_usage,
            UiBridge.SORT_GROUP to R.string.sort_short_group
        )
        for ((mode, labelRes) in modes) {
            add(
                FlMenuEntry(
                    id = "sort_$mode",
                    label = stringResource(labelRes),
                    iconRes = R.drawable.ic_sort,
                    selected = sortMode == mode,
                    onClick = { selectSort(mode) }
                )
            )
        }
        if (sortMode != UiBridge.SORT_CUSTOM) {
            add(FlMenuDivider)
            add(
                FlMenuEntry(
                    id = "sort_dir",
                    label = if (sortDesc) {
                        "↓ " + stringResource(R.string.sort_desc)
                    } else {
                        "↑ " + stringResource(R.string.sort_asc)
                    },
                    iconRes = R.drawable.ic_sort,
                    onClick = {
                        val flipped = !sortDesc
                        UiBridge.setSortDescending(flipped)
                        ListPrefs.setSortDescending(context, flipped)
                    }
                )
            )
            add(
                FlMenuEntry(
                    id = "sort_apply_custom",
                    label = stringResource(R.string.apply_order),
                    iconRes = R.drawable.ic_check,
                    onClick = { UiBridge.host?.applyDisplayedOrder() }
                )
            )
        }
    }

    val groupSubmenu = listOf<FlMenuItem>(
        FlMenuEntry(
            id = "group_source",
            label = stringResource(R.string.group_by_source),
            iconRes = R.drawable.ic_group,
            selected = groupMode == UiBridge.GROUP_SOURCE,
            onClick = { selectGroup(UiBridge.GROUP_SOURCE) }
        ),
        FlMenuEntry(
            id = "group_folder",
            label = stringResource(R.string.group_by_folder),
            iconRes = R.drawable.ic_folder,
            selected = groupMode == UiBridge.GROUP_FOLDER,
            onClick = { selectGroup(UiBridge.GROUP_FOLDER) }
        ),
        FlMenuEntry(
            id = "group_none",
            label = stringResource(R.string.group_by_none),
            iconRes = R.drawable.ic_group,
            selected = groupMode == UiBridge.GROUP_NONE,
            onClick = { selectGroup(UiBridge.GROUP_NONE) }
        )
    )

    val toolsSubmenu = listOf<FlMenuItem>(
        FlMenuEntry(
            id = "tool_export",
            label = stringResource(R.string.row_export),
            iconRes = R.drawable.ic_export,
            onClick = { UiBridge.host?.onExportAll() }
        ),
        FlMenuEntry(
            id = "tool_dedup",
            label = stringResource(R.string.tool_deduplicate),
            iconRes = R.drawable.ic_tools,
            onClick = onRequestDeduplicate
        ),
        FlMenuEntry(
            id = "tool_folders",
            label = stringResource(R.string.tool_manage_folders),
            iconRes = R.drawable.ic_folder,
            onClick = { onOpenSheet(CodesSheet.FOLDERS) }
        )
    )

    return listOf(
        FlMenuEntry(
            id = "menu_sort",
            label = stringResource(R.string.sort_sheet_title),
            iconRes = R.drawable.ic_sort,
            hasSubmenu = true,
            submenu = sortSubmenu
        ),
        FlMenuEntry(
            id = "menu_group",
            label = stringResource(R.string.group_by),
            iconRes = R.drawable.ic_group,
            hasSubmenu = true,
            submenu = groupSubmenu
        ),
        FlMenuEntry(
            id = "menu_filter",
            label = stringResource(R.string.filter_chip_idle),
            iconRes = R.drawable.ic_filter,
            selected = filterActive,
            onClick = { onOpenSheet(CodesSheet.FILTER) }
        ),
        FlMenuEntry(
            id = "menu_tools",
            label = stringResource(R.string.vault_tools_title),
            iconRes = R.drawable.ic_tools,
            hasSubmenu = true,
            submenu = toolsSubmenu
        ),
        FlMenuDivider,
        FlMenuEntry(
            id = "menu_hide_codes",
            label = stringResource(R.string.settings_hide_codes),
            iconRes = R.drawable.ic_eye_off,
            selected = hideCodes,
            onClick = { UiBridge.host?.onHideCodesChanged(!hideCodes) }
        )
    )
}

@Composable
private fun DragOverlay() {
    val drag = UiBridge.drag
    val entry = drag.overlayEntry ?: return

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            now = System.currentTimeMillis()
        }
    }

    val flyBack = remember { Animatable(0f) }
    val liftScale = remember { Animatable(1f) }
    val liftShadow = remember { Animatable(0f) }
    LaunchedEffect(entry.id) {
        liftScale.snapTo(1f)
        liftShadow.snapTo(0f)
        launch {
            liftScale.animateTo(
                1.045f,
                spring(dampingRatio = 0.76f, stiffness = 460f)
            )
        }
        liftShadow.animateTo(
            22f,
            spring(dampingRatio = 0.76f, stiffness = 460f)
        )
    }
    LaunchedEffect(drag.settling) {
        if (drag.settling) {
            // Wait one layout frame so any swap triggered right before release has already
            // updated LazyListState.layoutInfo before we compute the fly-back target.
            withFrameNanos { }
            val startY = drag.baseOffset + drag.dy
            val delta = drag.slotOffset() - startY
            flyBack.snapTo(0f)
            drag.settleProgress = 0f
            coroutineScope {
                launch {
                    flyBack.animateTo(
                        delta,
                        spring(dampingRatio = 0.88f, stiffness = 420f)
                    )
                }
                launch {
                    liftScale.animateTo(
                        0.955f,
                        tween(durationMillis = 120, easing = FastOutSlowInEasing)
                    )
                    liftScale.animateTo(
                        1.00f,
                        spring(dampingRatio = 0.62f, stiffness = 480f)
                    )
                }
                launch {
                    liftShadow.animateTo(
                        0f,
                        tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                }
            }
            liftScale.snapTo(1f)
            liftShadow.snapTo(0f)
            drag.settled()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .offset {
                IntOffset(
                    0,
                    (drag.containerTopInRoot + drag.baseOffset + drag.dy + flyBack.value)
                        .roundToInt()
                )
            }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = drag.overlayTopPad)
                .graphicsLayer {
                    val cardShape = RoundedCornerShape(FlCorners.Card)
                    shape = cardShape
                    shadowElevation = liftShadow.value
                    scaleX = liftScale.value
                    scaleY = liftScale.value
                }
        ) {
            EntryCard(
                entry = entry,
                now = now,
                dragVisual = drag,
                isFloating = true,
                inMultiSelect = false,
                isSelected = false,
                isRevealed = true,
                onBodyClick = {},
                onBodyLongClick = {},
                onHandleTap = {}
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Codes page
// ---------------------------------------------------------------------------

@Composable
private fun CodesPage(
    listState: LazyListState,
    selectedIds: Set<String>,
    multiBackProgress: Float,
    hideMenuAnchor: Boolean,
    onMenuAnchorBoundsChanged: (LayoutCoordinates) -> Unit,
    onOpenMenu: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onEnterMultiSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: (Set<String>) -> Unit,
    onRequestBatchDelete: (List<TotpEntry>) -> Unit,
    onRequestClearVault: () -> Unit,
    onOpenSheet: (CodesSheet) -> Unit
) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current

    UiBridge.dataVersion.intValue
    val query = UiBridge.query.value.trim().lowercase(Locale.ROOT)
    val sources = UiBridge.filterSources.value
    val folders = UiBridge.filterFolders.value
    val types = UiBridge.filterTypes.value
    val sortMode = UiBridge.sortMode.value
    val sortDesc = UiBridge.sortDescending.value
    val groupMode = UiBridge.groupMode.value
    val collapsed = UiBridge.collapsed.toSet()
    val pendingProbe = UiBridge.pendingProbeLabel.value
    val pendingProbeDetail = UiBridge.pendingProbeDetail.value
    val hideCodes = UiBridge.hideCodes.value

    val entries = (UiBridge.host?.entries() ?: emptyList()).filter { it.isSupported() }
    val built = buildRows(
        context, entries, query, sources, folders, types, sortMode, sortDesc, groupMode, collapsed
    )
    val computed = built.rows
    val uniqueKeys = remember(computed) { uniqueLazyKeys(computed.map { rowKey(it) }) }
    val uniqueKeysState = rememberUpdatedState(uniqueKeys)
    val rowsState = rememberUpdatedState(computed)
    val rowsByKeyState = rememberUpdatedState(
        computed.indices.associate { uniqueKeys[it] to computed[it] }
    )

    // Live countdown & auto-re-hide clock: repaints twice a second.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            now = System.currentTimeMillis()
        }
    }

    // Per-session map of entryId -> reveal expiry timestamp (ms) when hideCodes is on.
    var revealedUntil by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }

    val dragVisual = UiBridge.drag
    val density = LocalDensity.current
    val handleZone = with(density) { 54.dp.toPx() }
    val inMultiSelect = selectedIds.isNotEmpty()

    // Dismiss search keyboard when scrolling the list.
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    val allCollapsed = built.headerCollapseKeys.isNotEmpty() &&
        built.headerCollapseKeys.all { it in collapsed }

    val matchedEntries = remember(computed) {
        computed.mapNotNull { (it as? EntryRow)?.entry }
    }
    val selectedEntries = remember(entries, selectedIds) {
        entries.filter { it.id in selectedIds }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Header row: normal pageTitle + FlTonalIconButton pair, or contextual multi-select bar.
        AnimatedContent(
            targetState = inMultiSelect,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "codesHeader"
        ) { multi ->
            if (multi) {
                MultiSelectHeaderBar(
                    selectedCount = selectedIds.size,
                    allSelected = matchedEntries.isNotEmpty() &&
                        matchedEntries.all { it.id in selectedIds },
                    backProgress = multiBackProgress,
                    onClose = onClearSelection,
                    onSelectAll = { onSelectAll(matchedEntries.mapTo(HashSet()) { it.id }) },
                    onMoveFolder = {
                        if (selectedEntries.isNotEmpty()) {
                            onOpenSheet(CodesSheet.MOVE_FOLDER(selectedEntries))
                        }
                    },
                    onExport = {
                        if (selectedEntries.isNotEmpty()) {
                            UiBridge.host?.onBatchExport(selectedEntries)
                            onClearSelection()
                        }
                    },
                    onDelete = {
                        if (selectedEntries.isNotEmpty()) {
                            onRequestBatchDelete(selectedEntries)
                        }
                    }
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            text = stringResource(R.string.nav_codes),
                            style = TextStyle(
                                color = colors.onSurface,
                                fontSize = 27.sp,
                                lineHeight = 34.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = subtitle(context, entries, built.matchedCount, groupMode),
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                letterSpacing = 0.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (groupMode != UiBridge.GROUP_NONE && built.headerCollapseKeys.size > 1) {
                            FlTonalIconButton(
                                iconRes = if (allCollapsed) R.drawable.ic_unfold_more else R.drawable.ic_unfold_less,
                                contentDescription = stringResource(
                                    if (allCollapsed) R.string.expand_all else R.string.collapse_all
                                ),
                                onClick = {
                                    if (allCollapsed) {
                                        UiBridge.collapsed.removeAll(built.headerCollapseKeys)
                                    } else {
                                        for (key in built.headerCollapseKeys) {
                                            if (!UiBridge.collapsed.contains(key)) {
                                                UiBridge.collapsed.add(key)
                                            }
                                        }
                                    }
                                    ListPrefs.setCollapsedSections(context, UiBridge.collapsed.toSet())
                                }
                            )
                        }
                        val onOpenMenuState = rememberUpdatedState(onOpenMenu)
                        val hideMenuAnchorState = rememberUpdatedState(hideMenuAnchor)
                        FlTonalIconButton(
                            iconRes = R.drawable.ic_more_vert,
                            contentDescription = stringResource(R.string.vault_tools_title),
                            onClick = {
                                if (!hideMenuAnchorState.value) {
                                    onOpenMenuState.value()
                                }
                            },
                            size = 40.dp,
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    onMenuAnchorBoundsChanged(coords)
                                }
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        if (!hideMenuAnchorState.value) {
                                            down.consume()
                                            if (UiBridge.hapticFeedback.value) {
                                                haptics.performHapticFeedback(
                                                    HapticFeedbackType.TextHandleMove
                                                )
                                            }
                                            onOpenMenuState.value()
                                        }
                                    }
                                }
                                .graphicsLayer { alpha = if (hideMenuAnchor) 0f else 1f }
                        )
                    }
                }
            }
        }

        // Tonal search capsule + horizontal sort/group/filter strip.
        SearchCapsule()
        QuickControlStrip(
            entries = entries,
            onOpenSort = { onOpenSheet(CodesSheet.SORT) },
            onOpenGroup = { onOpenSheet(CodesSheet.GROUP) },
            onOpenFilter = { onOpenSheet(CodesSheet.FILTER) }
        )

        // Pending probe banner
        if (!pendingProbe.isNullOrEmpty()) {
            PendingProbeBanner(
                appLabel = pendingProbe,
                detail = pendingProbeDetail,
                onResume = { UiBridge.host?.onResumePendingProbe() },
                onCancel = { UiBridge.host?.onCancelPendingProbe() }
            )
        }

        if (UiBridge.backupReminderVisible.value) {
            BackupReminderCard(
                lastBackupAt = UiBridge.lastEncryptedBackupAt.value,
                onBackupNow = { UiBridge.host?.onBackupNow() },
                onDismiss = { UiBridge.host?.onSnoozeBackupReminder() }
            )
        }

        if (UiBridge.vaultReadFailed.value) {
            VaultUnreadableView(onClear = onRequestClearVault)
        } else if (computed.isEmpty()) {
            EmptyView(
                filtering = UiBridge.isFiltering(),
                onResetFilters = { UiBridge.clearFilters() }
            )
        } else {
            if (sortMode != UiBridge.SORT_CUSTOM) {
                SortStatusBanner(
                    onSaveOrder = { UiBridge.host?.applyDisplayedOrder() },
                    onSwitchCustom = {
                        UiBridge.setSortMode(UiBridge.SORT_CUSTOM)
                        ListPrefs.setSortMode(context, UiBridge.SORT_CUSTOM)
                    }
                )
            }

            val checkSwap: (Float) -> Unit = checkSwap@{ rawY ->
                if (sortMode != UiBridge.SORT_CUSTOM || inMultiSelect) {
                    return@checkSwap
                }
                val layout = listState.layoutInfo
                val y = rawY.coerceIn(
                    layout.viewportStartOffset.toFloat(),
                    layout.viewportEndOffset.toFloat() - 1f
                )
                val draggedInfo = layout.visibleItemsInfo
                    .firstOrNull { it.key == dragVisual.activeKey }
                    ?: return@checkSwap
                val targetInfo = layout.visibleItemsInfo.firstOrNull {
                    y >= it.offset && y < it.offset + it.size
                } ?: return@checkSwap
                if (targetInfo.key == draggedInfo.key) {
                    return@checkSwap
                }
                val target =
                    (rowsByKeyState.value[targetInfo.key] as? EntryRow)
                        ?.entry ?: return@checkSwap
                val draggedEntry =
                    (rowsByKeyState.value[draggedInfo.key] as? EntryRow)
                        ?.entry ?: return@checkSwap
                val draggedCenter = draggedInfo.offset + draggedInfo.size / 2f
                val targetCenter = targetInfo.offset + targetInfo.size / 2f
                val crossed = if (targetCenter > draggedCenter) {
                    y >= targetCenter
                } else {
                    y <= targetCenter
                }
                if (crossed &&
                    CodesOrder.sectionKey(target, groupMode) ==
                    CodesOrder.sectionKey(draggedEntry, groupMode)
                ) {
                    UiBridge.host?.moveEntry(draggedEntry, target)
                }
            }

            LaunchedEffect(dragVisual.activeKey) {
                val edge = with(density) { 56.dp.toPx() }
                val maxSpeed = with(density) { 16.dp.toPx() }
                while (dragVisual.activeKey != null && isActive) {
                    val y = dragVisual.lastFingerY
                    if (y != -1f) {
                        val layout = listState.layoutInfo
                        val top = layout.viewportStartOffset.toFloat()
                        val bottom = layout.viewportEndOffset.toFloat()
                        val delta = when {
                            y < top + edge -> {
                                val depth = ((top + edge - y) / edge).coerceIn(0f, 1f)
                                -maxSpeed * depth
                            }
                            y > bottom - edge -> {
                                val depth = ((y - (bottom - edge)) / edge).coerceIn(0f, 1f)
                                maxSpeed * depth
                            }
                            else -> 0f
                        }
                        if (delta != 0f) {
                            listState.scrollBy(delta)
                            checkSwap(dragVisual.lastFingerY)
                        }
                    }
                    withFrameNanos { }
                }
            }

            dragVisual.probe = probe@{ x, y ->
                if (dragVisual.settling || inMultiSelect) {
                    return@probe false
                }
                if (UiBridge.tab.intValue != 0) {
                    return@probe false
                }
                val layout = listState.layoutInfo
                val listY = y - dragVisual.containerTopInRoot
                val info = layout.visibleItemsInfo.firstOrNull {
                    listY >= it.offset && listY < it.offset + it.size
                }
                val row = info?.let { rowsByKeyState.value[it.key] as? EntryRow }
                val ok = row != null && x >= layout.viewportSize.width - handleZone
                if (ok && sortMode != UiBridge.SORT_CUSTOM) {
                    UiBridge.host?.onReorderBlocked()
                    return@probe false
                }
                if (ok) {
                    if (UiBridge.hapticFeedback.value) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    dragVisual.activeKey = "e:" + row.entry.id
                    dragVisual.dy = 0f
                    dragVisual.baseOffset = info.offset.toFloat()
                    dragVisual.lastFingerY = listY
                    dragVisual.overlayEntry = row.entry
                    dragVisual.fabGone = true
                    dragVisual.overlayTopPad = 0.dp
                }
                ok
            }
            dragVisual.moved = { d, y ->
                if (dragVisual.activeKey != null) {
                    dragVisual.dy += d
                    dragVisual.lastFingerY = y - dragVisual.containerTopInRoot
                    checkSwap(dragVisual.lastFingerY)
                }
            }
            dragVisual.finish = {
                if (dragVisual.activeKey != null) {
                    dragVisual.releaseOffset = 0f
                    dragVisual.settling = true
                    dragVisual.lastFingerY = -1f
                    UiBridge.host?.persistOrder()
                }
            }
            dragVisual.slotOffset = {
                val layout = listState.layoutInfo
                val info = layout.visibleItemsInfo
                    .firstOrNull { it.key == dragVisual.activeKey }
                if (info != null) {
                    info.offset.toFloat()
                } else {
                    val idx = uniqueKeysState.value.indexOfFirst { it == dragVisual.activeKey }
                    val listIdx = if (idx >= 0) idx + 1 else -1
                    when {
                        listIdx < 0 -> dragVisual.baseOffset
                        listIdx <= listState.firstVisibleItemIndex ->
                            layout.viewportStartOffset.toFloat()
                        else -> layout.viewportEndOffset.toFloat()
                    }
                }
            }

            LazyColumn(
                state = listState,
                userScrollEnabled = dragVisual.activeKey == null && !dragVisual.settling,
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        dragVisual.containerTopInRoot = coords.positionInRoot().y
                    }
            ) {
                // Static non-moving anchor at index 0: keeps LazyColumn from auto-scrolling
                // when the first real card swaps positions in flat mode.
                item(key = "__top_anchor__") {
                    Spacer(Modifier.height(4.dp))
                }
                itemsIndexed(computed, key = { index, _ -> uniqueKeys[index] }) { index, row ->
                    val itemKey = uniqueKeys[index]
                    val dragging = dragVisual.activeKey == itemKey
                    val topPad = if (row is HeaderRow && index > 0) 12.dp else 0.dp
                    Box(
                        Modifier
                            .animateItem(
                                placementSpec = if (dragging) {
                                    null
                                } else {
                                    spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                }
                            )
                            .zIndex(if (dragging) 1f else 0f)
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = topPad,
                                bottom = if (index == computed.lastIndex) 200.dp else 0.dp
                            )
                    ) {
                        when (row) {
                            is HeaderRow -> GroupHeader(row)
                            is EntryRow -> {
                                val entry = row.entry
                                val expiry = revealedUntil[entry.id] ?: 0L
                                val isRevealed = !hideCodes || expiry > now
                                EntryCard(
                                    entry = entry,
                                    now = now,
                                    dragVisual = dragVisual,
                                    isFloating = false,
                                    inMultiSelect = inMultiSelect,
                                    isSelected = entry.id in selectedIds,
                                    multiBackProgress = multiBackProgress,
                                    isRevealed = isRevealed,
                                    onBodyClick = {
                                        if (inMultiSelect) {
                                            onToggleSelect(entry.id)
                                        } else {
                                            if (hideCodes) {
                                                val currentlyRevealed = (revealedUntil[entry.id] ?: 0L) > System.currentTimeMillis()
                                                if (currentlyRevealed) {
                                                    revealedUntil = revealedUntil - entry.id
                                                    return@EntryCard
                                                } else {
                                                    revealedUntil = revealedUntil + (entry.id to (System.currentTimeMillis() + 5000L))
                                                }
                                            }
                                            if (UiBridge.hapticFeedback.value) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            UiBridge.host?.onEntryTap(entry)
                                        }
                                    },
                                    onBodyLongClick = {
                                        if (UiBridge.hapticFeedback.value) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        if (inMultiSelect) {
                                            onToggleSelect(entry.id)
                                        } else {
                                            onEnterMultiSelect(entry.id)
                                        }
                                    },
                                    onHandleTap = {
                                        if (inMultiSelect) {
                                            onToggleSelect(entry.id)
                                        } else {
                                            onOpenSheet(CodesSheet.ENTRY_ACTION(entry))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiSelectHeaderBar(
    selectedCount: Int,
    allSelected: Boolean,
    backProgress: Float,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onMoveFolder: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = FlTheme.colors
    val p = backProgress.coerceIn(0f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .graphicsLayer {
                alpha = 1f - 0.55f * p
                val s = 1f - 0.05f * p
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(FlCorners.Section))
            .background(colors.card)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FlTonalIconButton(
            iconRes = R.drawable.ic_close,
            contentDescription = stringResource(R.string.close),
            onClick = onClose,
            size = 38.dp
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = stringResource(R.string.multiselect_count, selectedCount),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        FlPillChip(
            text = stringResource(R.string.transfer_select_all),
            active = allSelected,
            onClick = onSelectAll
        )
        Spacer(Modifier.width(6.dp))
        FlTonalIconButton(
            iconRes = R.drawable.ic_folder,
            contentDescription = stringResource(R.string.action_move_folder),
            onClick = onMoveFolder,
            size = 38.dp
        )
        Spacer(Modifier.width(4.dp))
        FlTonalIconButton(
            iconRes = R.drawable.ic_export,
            contentDescription = stringResource(R.string.row_export),
            onClick = onExport,
            size = 38.dp
        )
        Spacer(Modifier.width(4.dp))
        val deleteInteraction = remember { MutableInteractionSource() }
        val deleteDesc = stringResource(R.string.action_delete_selected)
        Box(
            modifier = Modifier
                .size(38.dp)
                .flElasticPress()
                .clip(CircleShape)
                .background(colors.dangerContainer)
                .clickable(
                    interactionSource = deleteInteraction,
                    indication = null,
                    onClick = onDelete
                )
                .semantics { contentDescription = deleteDesc },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.danger),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun BackupReminderCard(
    lastBackupAt: Long,
    onBackupNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.warningContainer)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        BasicText(
            text = stringResource(R.string.backup_reminder_title),
            style = TextStyle(
                color = colors.warning,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = stringResource(
                if (lastBackupAt <= 0L) {
                    R.string.backup_reminder_never
                } else {
                    R.string.backup_reminder_stale
                }
            ),
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.primary)
                    .clickable(onClick = onBackupNow)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.backup_reminder_action),
                    style = TextStyle(
                        color = colors.onPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    )
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.card)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.backup_reminder_dismiss),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun UndoBannerOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val banner = UiBridge.undoBanner.value
    val colors = FlTheme.colors
    LaunchedEffect(banner?.token) {
        val token = banner?.token ?: return@LaunchedEffect
        delay(UndoActions.AUTO_DISMISS_MS)
        if (UiBridge.undoBanner.value?.token == token) {
            UiBridge.host?.onDismissUndoBanner()
        }
    }
    if (!visible || banner == null) {
        return
    }
    val message = when (banner.kind) {
        UndoKind.HOTP -> stringResource(R.string.undo_hotp)
        UndoKind.DELETE -> if (banner.count <= 1) {
            stringResource(R.string.undo_deleted_one)
        } else {
            stringResource(R.string.undo_deleted_many, banner.count)
        }
    }
    Row(
        modifier = modifier
            .padding(bottom = 92.dp)
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.onSurface)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = message,
            style = TextStyle(
                color = colors.page,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = stringResource(R.string.undo_action),
            style = TextStyle(
                color = colors.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(FlCorners.Pill))
                .clickable { UiBridge.host?.onUndoBanner() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun PendingProbeBanner(
    appLabel: String,
    detail: String?,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.warningContainer)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onResume
            )
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = stringResource(R.string.probe_waiting_banner, appLabel),
                style = TextStyle(
                    color = colors.warning,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = detail,
                    style = TextStyle(
                        color = colors.warning,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = stringResource(R.string.probe_cancel),
            style = TextStyle(
                color = colors.warning,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .flElasticPress()
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.warning.copy(alpha = 0.16f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCancel
                )
                .padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

/** Grouped, filtered rows. Sectioning and ordering live in [CodesOrder]. */
private fun buildRows(
    context: Context,
    entries: List<TotpEntry>,
    query: String,
    sources: Set<String>,
    folders: Set<String>,
    types: Set<String>,
    sortMode: String,
    sortDescending: Boolean,
    groupMode: String,
    collapsed: Set<String>
): BuiltList {
    val matched = ArrayList<TotpEntry>()
    for (entry in entries) {
        if (matches(entry, query, sources, folders, types)) {
            matched.add(entry)
        }
    }

    if (groupMode == UiBridge.GROUP_NONE) {
        CodesOrder.sortBucket(matched, sortMode, sortDescending)
        val rows = ArrayList<CodesRow>(matched.size)
        for (entry in matched) {
            rows.add(EntryRow(entry))
        }
        return BuiltList(rows, matched.size, emptyList())
    }

    val groups = LinkedHashMap<String, MutableList<TotpEntry>>()
    for (entry in matched) {
        val key = CodesOrder.sectionKey(entry, groupMode)
        groups.getOrPut(key) { mutableListOf() }.add(entry)
    }

    val keys = groups.keys.toMutableList()
    if (groupMode == UiBridge.GROUP_SOURCE) {
        keys.sortWith(CodesOrder.sectionComparatorByLabel { key ->
            CodesOrder.sourceLabelOf(groups.getValue(key), key)
        })
    } else {
        keys.sortWith(CodesOrder.sectionComparator())
    }

    val folder = groupMode == UiBridge.GROUP_FOLDER
    val rows = ArrayList<CodesRow>()
    val collapseKeys = ArrayList<String>(keys.size)
    for (key in keys) {
        val bucket = groups.getValue(key)
        CodesOrder.sortBucket(bucket, sortMode, sortDescending)
        val title = sectionTitle(context, key, folder, bucket)
        val collapseKey = CodesOrder.collapseKey(groupMode, key)
        collapseKeys.add(collapseKey)
        val isCollapsed = collapseKey in collapsed
        rows.add(HeaderRow(key, collapseKey, title, bucket.size, isCollapsed, folder))
        if (!isCollapsed) {
            for (entry in bucket) {
                rows.add(EntryRow(entry))
            }
        }
    }
    return BuiltList(rows, matched.size, collapseKeys)
}

private fun sectionTitle(
    context: Context,
    key: String,
    folder: Boolean,
    bucket: List<TotpEntry>
): String {
    if (folder) {
        return if (key.isEmpty()) context.getString(R.string.ungrouped) else key
    }
    if (key.isEmpty()) {
        return context.getString(R.string.local_source)
    }
    return CodesOrder.sourceLabelOf(bucket, key)
}

private fun matches(
    entry: TotpEntry,
    query: String,
    sources: Set<String>,
    folders: Set<String>,
    types: Set<String>
): Boolean {
    if (sources.isNotEmpty() && (entry.sourcePackage ?: "") !in sources) {
        return false
    }
    if (folders.isNotEmpty() && (entry.group?.trim().orEmpty()) !in folders) {
        return false
    }
    if (types.isNotEmpty() && types.none { typeMatches(entry, it) }) {
        return false
    }
    if (query.isEmpty()) {
        return true
    }
    return query.split(Regex("\\s+")).all { token ->
        token.isNotEmpty() && (contains(entry.issuer, token) || contains(entry.name, token) ||
            contains(entry.group, token) || contains(entry.note, token) ||
            contains(entry.sourceLabel, token) || contains(entry.displaySource(), token) ||
            contains(entry.sourcePackage, token) || contains(entry.type, token))
    }
}

private fun contains(value: String?, query: String): Boolean {
    return value != null && value.lowercase(Locale.ROOT).contains(query)
}

private fun typeMatches(entry: TotpEntry, type: String): Boolean = when (type) {
    TotpEntry.TYPE_TOTP -> !entry.isHotp() && !entry.isSteam() && entry.isSupported()
    TotpEntry.TYPE_HOTP -> entry.isHotp()
    TotpEntry.TYPE_STEAM -> entry.isSteam()
    else -> !entry.isSupported()
}

private fun subtitle(
    context: Context,
    entries: List<TotpEntry>,
    matchedCount: Int,
    groupMode: String
): String {
    if (entries.isEmpty()) {
        return context.getString(R.string.codes_subtitle_empty)
    }
    if (UiBridge.isFiltering()) {
        return context.getString(R.string.codes_subtitle_filtered, matchedCount, entries.size)
    }
    if (groupMode == UiBridge.GROUP_NONE) {
        return context.getString(R.string.codes_subtitle_flat, entries.size)
    }
    if (groupMode == UiBridge.GROUP_FOLDER) {
        val folders = HashSet<String>()
        for (entry in entries) {
            folders.add(CodesOrder.sectionKey(entry, groupMode))
        }
        return context.getString(R.string.codes_subtitle_folders, entries.size, folders.size)
    }
    val sources = HashSet<String>()
    for (entry in entries) {
        sources.add(entry.sourcePackage ?: "")
    }
    return context.getString(R.string.codes_subtitle, entries.size, sources.size)
}

// ---------------------------------------------------------------------------
// Search capsule & quick control strip (FlClash tonal surfaces)
// ---------------------------------------------------------------------------

@Composable
private fun SearchCapsule() {
    val colors = FlTheme.colors
    val focusManager = LocalFocusManager.current
    val query = UiBridge.query.value
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(FlCorners.Card)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(44.dp)
            .clip(shape)
            .background(colors.inset)
            .then(
                if (focused) {
                    Modifier.border(1.4.dp, colors.primary.copy(alpha = 0.65f), shape)
                } else {
                    Modifier
                }
            )
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            colorFilter = ColorFilter.tint(
                if (focused) colors.primary else colors.onSurfaceSecondary
            ),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                BasicText(
                    text = stringResource(R.string.search_hint),
                    style = TextStyle(
                        fontSize = 14.sp,
                        color = colors.onSurfaceTertiary,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = { UiBridge.query.value = it },
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (query.isNotEmpty()) {
            val clearDesc = stringResource(R.string.search_clear)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .flElasticPress()
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { UiBridge.query.value = "" }
                    .semantics { contentDescription = clearDesc },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.onSurfaceSecondary),
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Spacer(Modifier.width(6.dp))
        }
    }
}

@Composable
private fun QuickControlStrip(
    entries: List<TotpEntry>,
    onOpenSort: () -> Unit,
    onOpenGroup: () -> Unit,
    onOpenFilter: () -> Unit
) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val sortMode = UiBridge.sortMode.value
    val sortDesc = UiBridge.sortDescending.value
    val groupMode = UiBridge.groupMode.value
    val activeSources = UiBridge.filterSources.value
    val activeFolders = UiBridge.filterFolders.value
    val activeTypes = UiBridge.filterTypes.value
    val structuredCount = activeSources.size + activeFolders.size + activeTypes.size

    val sortBase = sortShortLabel(sortMode)
    val sortText = if (sortMode == UiBridge.SORT_CUSTOM) {
        sortBase
    } else {
        sortBase + if (sortDesc) " ↓" else " ↑"
    }
    val groupText = groupShortLabel(groupMode)

    val sourceLabels = remember(entries) {
        val map = HashMap<String, String>()
        for (e in entries) {
            val pkg = e.sourcePackage ?: ""
            if (pkg.isNotEmpty() && !map.containsKey(pkg)) {
                val label = TotpEntry.localizedSourceLabel(e.sourcePackage, e.sourceLabel)
                if (label.isNotEmpty()) {
                    map[pkg] = label
                }
            }
        }
        map
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FlPillChip(
            text = sortText,
            iconRes = R.drawable.ic_sort,
            active = sortMode != UiBridge.SORT_CUSTOM,
            onClick = onOpenSort
        )
        FlPillChip(
            text = groupText,
            iconRes = R.drawable.ic_group,
            active = groupMode != UiBridge.GROUP_SOURCE,
            onClick = onOpenGroup
        )
        FlPillChip(
            text = if (structuredCount > 0) {
                stringResource(R.string.filter_chip_active, structuredCount)
            } else {
                stringResource(R.string.filter_chip_idle)
            },
            iconRes = R.drawable.ic_filter,
            active = structuredCount > 0,
            onClick = onOpenFilter
        )

        if (structuredCount > 0) {
            for (pkg in activeSources) {
                val label = if (pkg.isEmpty()) {
                    context.getString(R.string.local_source)
                } else {
                    sourceLabels[pkg] ?: pkg
                }
                ActiveFilterPill(label = label) {
                    UiBridge.setFilterSources(activeSources - pkg)
                }
            }
            for (folder in activeFolders) {
                val label = if (folder.isEmpty()) {
                    context.getString(R.string.ungrouped)
                } else {
                    folder
                }
                ActiveFilterPill(label = label) {
                    UiBridge.setFilterFolders(activeFolders - folder)
                }
            }
            for (type in activeTypes) {
                ActiveFilterPill(label = typeFilterLabel(context, type)) {
                    UiBridge.setFilterTypes(activeTypes - type)
                }
            }
            BasicText(
                text = stringResource(R.string.filter_reset),
                style = TextStyle(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .clickable { UiBridge.clearFilters() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ActiveFilterPill(label: String, onRemove: () -> Unit) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.primaryContainer)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onRemove
            )
            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onPrimaryContainer,
                letterSpacing = 0.sp
            ),
            maxLines = 1
        )
        Spacer(Modifier.width(4.dp))
        Image(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun SortStatusBanner(
    onSaveOrder: () -> Unit,
    onSwitchCustom: () -> Unit
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.primaryContainer)
            .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = stringResource(R.string.sort_banner_text),
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onPrimaryContainer,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = stringResource(R.string.sort_banner_save),
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onPrimary,
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .flElasticPress()
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.primary)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSaveOrder
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
        Spacer(Modifier.width(6.dp))
        BasicText(
            text = stringResource(R.string.sort_banner_custom),
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .flElasticPress()
                .clip(RoundedCornerShape(FlCorners.Pill))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSwitchCustom
                )
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun sortShortLabel(mode: String): String = when (mode) {
    UiBridge.SORT_NAME -> stringResource(R.string.sort_short_name)
    UiBridge.SORT_ACCOUNT -> stringResource(R.string.sort_short_account)
    UiBridge.SORT_RECENT -> stringResource(R.string.sort_short_recent)
    UiBridge.SORT_USAGE -> stringResource(R.string.sort_short_usage)
    UiBridge.SORT_GROUP -> stringResource(R.string.sort_short_group)
    else -> stringResource(R.string.sort_short_custom)
}

@Composable
private fun groupShortLabel(mode: String): String = when (mode) {
    UiBridge.GROUP_FOLDER -> stringResource(R.string.group_short_folder)
    UiBridge.GROUP_NONE -> stringResource(R.string.group_short_none)
    else -> stringResource(R.string.group_short_source)
}

private fun typeFilterLabel(context: Context, type: String): String = when (type) {
    TotpEntry.TYPE_TOTP -> context.getString(R.string.filter_type_totp)
    TotpEntry.TYPE_HOTP -> context.getString(R.string.filter_type_hotp)
    TotpEntry.TYPE_STEAM -> context.getString(R.string.filter_type_steam)
    else -> context.getString(R.string.filter_type_other)
}

// ---------------------------------------------------------------------------
// FlClash bottom sheets: Sort, Group, Filter, Import, Vault Tools, Folders,
// Move Folder, Unified Entry Action
// ---------------------------------------------------------------------------

@Composable
private fun CodesSheetOverlay(
    sheet: CodesSheet?,
    backProgress: Float,
    coverProgressProvider: () -> Float,
    onCoverProgress: (Float) -> Unit,
    onOpenSheet: (CodesSheet) -> Unit,
    onDismiss: () -> Unit,
    onClearSelection: () -> Unit,
    onNestedBackChanged: (Boolean) -> Unit,
    onRequestDissolveFolder: (String, Int) -> Unit,
    onRequestDeleteEntry: (TotpEntry) -> Unit,
    onRequestDeduplicate: () -> Unit
) {
    var displayedSheet by remember { mutableStateOf<CodesSheet?>(null) }
    if (sheet != null) {
        displayedSheet = sheet
    }
    LaunchedEffect(sheet) {
        if (sheet !is CodesSheet.IMPORT && sheet !is CodesSheet.EXPORT) {
            onNestedBackChanged(false)
        }
        if (sheet == null) {
            snapshotFlow { coverProgressProvider() <= 0.005f }.first { it }
            displayedSheet = null
        }
    }
    FlSheetContainer(
        visible = sheet != null,
        backProgress = backProgress,
        onDismiss = onDismiss,
        onCoverProgress = onCoverProgress
    ) {
        AnimatedContent(
            targetState = displayedSheet,
            transitionSpec = {
                val from = initialState
                val to = targetState
                if (from == null || to == null) {
                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                } else if (from::class != to::class) {
                    (
                        slideInHorizontally(
                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 380f)
                        ) { width -> width / 5 } + fadeIn(animationSpec = tween(180))
                    ) togetherWith (
                        slideOutHorizontally(
                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 380f)
                        ) { width -> -width / 5 } + fadeOut(animationSpec = tween(160))
                    ) using null
                } else {
                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                }
            },
            label = "codesSheetSwap"
        ) { s ->
            when (s) {
                CodesSheet.SORT -> SortSheetContent(onDismiss)
                CodesSheet.GROUP -> GroupSheetContent(onDismiss)
                CodesSheet.FILTER -> FilterSheetContent(onDismiss)
                is CodesSheet.IMPORT -> key(
                    s.initialTransfer,
                    s.initialParent,
                    s.initialRouteTarget?.packageName
                ) {
                    ImportSheetContent(
                        onDismiss = onDismiss,
                        onNestedBackChanged = onNestedBackChanged,
                        isSheetOpen = sheet is CodesSheet.IMPORT,
                        initialTransfer = s.initialTransfer,
                        initialParent = s.initialParent,
                        initialRouteTarget = s.initialRouteTarget
                    )
                }
                CodesSheet.VAULT_TOOLS -> VaultToolsSheetContent(
                    onOpenFolders = { onOpenSheet(CodesSheet.FOLDERS) },
                    onRequestDeduplicate = onRequestDeduplicate,
                    onDismiss = onDismiss
                )
                CodesSheet.FOLDERS -> FoldersSheetContent(
                    onRequestDissolveFolder = onRequestDissolveFolder,
                    onDismiss = onDismiss
                )
                is CodesSheet.EXPORT -> ExportSheetContent(
                    candidates = s.candidates,
                    onDismiss = onDismiss,
                    onNestedBackChanged = onNestedBackChanged,
                    isSheetOpen = sheet is CodesSheet.EXPORT
                )
                is CodesSheet.MOVE_FOLDER -> MoveFolderSheetContent(
                    targets = s.targets,
                    onDone = {
                        onClearSelection()
                        onDismiss()
                    }
                )
                is CodesSheet.ENTRY_ACTION -> EntryActionSheetContent(
                    entry = s.entry,
                    onMoveFolder = { onOpenSheet(CodesSheet.MOVE_FOLDER(listOf(s.entry))) },
                    onRequestDeleteEntry = onRequestDeleteEntry,
                    onDismiss = onDismiss
                )
                CodesSheet.LANGUAGE -> LanguageSheetContent(onDismiss)
                is CodesSheet.TRANSFER -> TransferSheetContent(
                    request = s.request,
                    onDismiss = onDismiss
                )
                is CodesSheet.APP_LOCK_SETUP -> AppLockSetupSheet(
                    mode = s.mode,
                    onDismiss = onDismiss,
                    onFinished = onDismiss
                )
                null -> Unit
            }
        }
    }
}

private enum class ExportSubPage { FORMATS, TRANSFER }

private val TRANSFER_SHEET_MAX_HEIGHT = 640.dp

@Composable
private fun ExportSheetContent(
    candidates: List<TotpEntry>?,
    onDismiss: () -> Unit,
    onNestedBackChanged: (Boolean) -> Unit,
    isSheetOpen: Boolean
) {
    val context = LocalContext.current
    val resolved = candidates ?: (UiBridge.host?.entries() ?: emptyList())
    var topPage by remember { mutableStateOf(ExportSubPage.FORMATS) }
    var underPage by remember { mutableStateOf<ExportSubPage?>(null) }
    var selectedMode by remember { mutableIntStateOf(ExportFormats.TOTPULL_ENCRYPTED) }
    var transferRequest by remember { mutableStateOf<TransferSheetRequest?>(null) }
    var formatsHeightPx by remember { mutableFloatStateOf(0f) }
    var transferHeightPx by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(1f) }
    var navJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val nestedBack = isSheetOpen && (topPage != ExportSubPage.FORMATS || underPage != null)
    val nestedBackState = rememberUpdatedState(onNestedBackChanged)
    SideEffect {
        nestedBackState.value(nestedBack)
    }
    DisposableEffect(Unit) {
        onDispose { nestedBackState.value(false) }
    }
    var backCommitInFlight by remember { mutableStateOf(false) }

    suspend fun animateProgress(to: Float, initialVelocity: Float) {
        val from = progress
        if (abs(from - to) < 0.0005f) {
            progress = to
            return
        }
        val motion = AnalyticalSpring(
            stiffness = IMPORT_PUSH_STIFFNESS,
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

    fun settleAfterPop() {
        Snapshot.withMutableSnapshot {
            topPage = ExportSubPage.FORMATS
            underPage = null
            progress = 1f
            transferRequest = null
        }
    }

    fun pushTransfer(mode: Int) {
        val supported = ExportFormats.supportedCount(resolved, mode)
        if (supported == 0) {
            Toast.makeText(context, context.getString(R.string.export_empty), Toast.LENGTH_SHORT).show()
            return
        }
        val unsupported = resolved.filter { !ExportFormats.isExportable(it, mode) }.toSet()
        val request = TransferSheetRequest(
            title = context.getString(R.string.transfer_export_title),
            summary = context.getString(
                R.string.transfer_summary_export_full,
                resolved.size,
                supported
            ),
            entries = resolved,
            isExport = true,
            unsupported = unsupported,
            existingKeys = null,
            warnings = null,
            callback = { selected ->
                UiBridge.host?.onDispatchExport(mode, selected)
            }
        )
        focusManager.clearFocus()
        navJob?.cancel()
        Snapshot.withMutableSnapshot {
            selectedMode = mode
            transferRequest = request
            underPage = topPage
            topPage = ExportSubPage.TRANSFER
            progress = 0f
        }
        navJob = scope.launch {
            animateProgress(1f, IMPORT_PUSH_SPEED)
            underPage = null
        }
    }

    fun popPage() {
        if (topPage == ExportSubPage.FORMATS) return
        focusManager.clearFocus()
        navJob?.cancel()
        underPage = ExportSubPage.FORMATS
        navJob = scope.launch {
            val from = progress
            animateProgress(0f, -IMPORT_PUSH_SPEED * from)
            settleAfterPop()
        }
    }

    PredictiveBackHandler(
        enabled = isSheetOpen && topPage != ExportSubPage.FORMATS && !backCommitInFlight
    ) { progressFlow ->
        navJob?.cancel()
        var committed = false
        try {
            underPage = ExportSubPage.FORMATS
            progressFlow.collect { event ->
                progress = (1f - event.progress).coerceIn(0f, 1f)
            }
            committed = true
            backCommitInFlight = true
            val from = progress
            navJob = scope.launch {
                try {
                    animateProgress(0f, -IMPORT_PUSH_SPEED * from)
                    settleAfterPop()
                } finally {
                    backCommitInFlight = false
                }
            }
        } catch (_: CancellationException) {
            if (!committed) {
                withContext(NonCancellable) {
                    animateProgress(1f, 0f)
                    underPage = null
                }
            }
        }
    }

    fun heightOf(page: ExportSubPage): Float = when (page) {
        ExportSubPage.FORMATS -> formatsHeightPx
        ExportSubPage.TRANSFER -> transferHeightPx
    }
    val rawTopHeight = heightOf(topPage)
    val rawUnderHeight = underPage?.let { heightOf(it) } ?: rawTopHeight
    val topHeight = if (rawTopHeight > 1f) rawTopHeight else rawUnderHeight
    val underHeight = if (rawUnderHeight > 1f) rawUnderHeight else topHeight
    val displayHeightPx = if (underPage != null && topHeight > 1f && underHeight > 1f) {
        flLerp(underHeight, topHeight, progress)
    } else {
        topHeight
    }

    val showing = buildList {
        underPage?.let { add(it) }
        add(topPage)
    }.distinct()

    val measuringTransfer = (topPage == ExportSubPage.TRANSFER || underPage == ExportSubPage.TRANSFER) &&
        transferHeightPx <= 1f
    val wrapTransfer = topPage == ExportSubPage.TRANSFER && underPage == null
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                when {
                    measuringTransfer || wrapTransfer ->
                        Modifier.heightIn(max = TRANSFER_SHEET_MAX_HEIGHT).wrapContentHeight()
                    displayHeightPx > 1f -> Modifier.height(with(density) { displayHeightPx.toDp() })
                    else -> Modifier.heightIn(max = TRANSFER_SHEET_MAX_HEIGHT)
                }
            )
            .clipToBounds()
    ) {
        for (page in showing) {
            val isTop = page == topPage
            val isUnder = page == underPage
            key(page) {
                ImportCardLayer(
                    isTop = isTop,
                    isUnder = isUnder,
                    progress = progress,
                    fillHeight = false,
                    onMeasuredHeight = { measured ->
                        if (measured > 1f) {
                            when (page) {
                                ExportSubPage.FORMATS -> formatsHeightPx = measured
                                ExportSubPage.TRANSFER -> transferHeightPx = measured
                            }
                        }
                    }
                ) {
                    when (page) {
                        ExportSubPage.FORMATS -> ExportFormatsPage(
                            resolved = resolved,
                            onPick = { mode -> pushTransfer(mode) }
                        )
                        ExportSubPage.TRANSFER -> {
                            val request = transferRequest
                            if (request != null) {
                                TransferSheetContent(
                                    request = request,
                                    onDismiss = onDismiss,
                                    nested = true,
                                    onBack = { popPage() },
                                    padded = false,
                                    onConfirm = { selected ->
                                        onDismiss()
                                        UiBridge.host?.onDispatchExport(selectedMode, selected)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportFormatsPage(
    resolved: List<TotpEntry>,
    onPick: (Int) -> Unit
) {
    val colors = FlTheme.colors
    val count = resolved.size
    val countLabel = if (count == 1) {
        stringResource(R.string.export_count_one)
    } else {
        stringResource(R.string.export_count, count)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
    ) {
        BasicText(
            text = stringResource(R.string.export_title),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = countLabel,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceSecondary,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            ExportFeaturedCard(onClick = { onPick(ExportFormats.TOTPULL_ENCRYPTED) })
            Spacer(Modifier.height(16.dp))
            BasicText(
                text = stringResource(R.string.export_group_backup),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.block)
            ) {
                ExportFormatRow(
                    title = stringResource(R.string.export_plain_title),
                    badge = stringResource(R.string.export_plain_badge),
                    description = stringResource(R.string.export_plain_desc),
                    onClick = { onPick(ExportFormats.TOTPULL_PLAIN) }
                )
                FlSectionDivider()
                ExportFormatRow(
                    title = stringResource(R.string.export_aegis_encrypted_title),
                    badge = stringResource(R.string.export_aegis_badge),
                    description = stringResource(R.string.export_aegis_encrypted_desc),
                    onClick = { onPick(ExportFormats.AEGIS_ENCRYPTED) }
                )
                FlSectionDivider()
                ExportFormatRow(
                    title = stringResource(R.string.export_aegis_plain_title),
                    badge = stringResource(R.string.export_aegis_badge),
                    description = stringResource(R.string.export_aegis_plain_desc),
                    onClick = { onPick(ExportFormats.AEGIS_PLAIN) }
                )
                FlSectionDivider()
                ExportFormatRow(
                    title = stringResource(R.string.export_otpauth_title),
                    badge = stringResource(R.string.export_otpauth_badge),
                    description = stringResource(R.string.export_otpauth_desc),
                    onClick = { onPick(ExportFormats.OTPAUTH) }
                )
            }
            Spacer(Modifier.height(16.dp))
            BasicText(
                text = stringResource(R.string.export_group_migration),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.block)
            ) {
                ExportFormatRow(
                    title = stringResource(R.string.export_migration_link_title),
                    badge = stringResource(R.string.export_migration_link_badge),
                    description = stringResource(R.string.export_migration_link_desc),
                    onClick = { onPick(ExportFormats.MIGRATION_LINK) }
                )
                FlSectionDivider()
                ExportFormatRow(
                    title = stringResource(R.string.export_migration_qr_title),
                    badge = stringResource(R.string.export_migration_qr_badge),
                    description = stringResource(R.string.export_migration_qr_desc),
                    onClick = { onPick(ExportFormats.MIGRATION_QR) }
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LanguageSheetContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val current = LocaleHelper.current(context)
    val selectedTag = when {
        current.startsWith("zh") -> "zh-CN"
        current.startsWith("en") -> "en"
        else -> ""
    }
    val options = listOf(
        LanguageSearchOption(
            tag = "",
            label = stringResource(R.string.language_system),
            nativeName = "System default",
            keywords = LANGUAGE_SEARCH_KEYWORDS_SYSTEM
        ),
        LanguageSearchOption(
            tag = "zh-CN",
            label = stringResource(R.string.language_zh),
            nativeName = "简体中文",
            keywords = LANGUAGE_SEARCH_KEYWORDS_ZH
        ),
        LanguageSearchOption(
            tag = "en",
            label = stringResource(R.string.language_en),
            nativeName = "English",
            keywords = LANGUAGE_SEARCH_KEYWORDS_EN
        )
    )
    var query by remember { mutableStateOf("") }
    val filtered = remember(options, query) { filterLanguageOptions(options, query) }
    val imeLift = rememberImportSearchImeLift()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .padding(horizontal = 20.dp)
    ) {
        BasicText(
            text = stringResource(R.string.language),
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
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Bottom
        ) {
            if (filtered.isEmpty()) {
                ImportEmptySearchState(stringResource(R.string.language_no_match))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.block)
                ) {
                    filtered.forEachIndexed { index, option ->
                        LanguageOptionRow(
                            label = option.label,
                            selected = option.tag == selectedTag,
                            onClick = {
                                onDismiss()
                                UiBridge.host?.onSelectLanguage(option.tag)
                            }
                        )
                        if (index != filtered.lastIndex) {
                            FlSectionDivider()
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ImportSearchBar(
            query = query,
            onQueryChange = { query = it },
            hint = stringResource(R.string.language_search_hint)
        )
        Spacer(Modifier.height(imeLift))
    }
}

@Composable
private fun LanguageOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val rowBg by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "languageOptionBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .flElasticPress()
            .background(rowBg)
            .flPressSurface()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 14.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Image(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.primary),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun TransferSheetContent(
    request: TransferSheetRequest,
    onDismiss: () -> Unit,
    nested: Boolean = false,
    onBack: (() -> Unit)? = null,
    padded: Boolean = true,
    onConfirm: ((List<TotpEntry>) -> Unit)? = null
) {
    val colors = FlTheme.colors
    val density = LocalDensity.current
    val state = remember(request) {
        TransferSheetState(
            entries = request.entries,
            unsupported = request.unsupported,
            existingKeys = request.existingKeys,
            isExport = request.isExport
        )
    }
    var query by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var unfilteredHeightPx by remember { mutableFloatStateOf(0f) }
    val visible = remember(query, revision) { state.visible(query) }
    val selectedCount = remember(revision) { state.selectedCount() }
    val allSelected = remember(revision) { state.allSelectableSelected() }
    val warnings = request.warnings.orEmpty()
    val imeLift = rememberImportSearchImeLift()
    val lockSearchHeight = query.isNotEmpty() && unfilteredHeightPx > 1f
    val fillSheet = lockSearchHeight || state.shown.size >= 8

    fun bump() {
        revision++
    }

    val confirmEnabled = selectedCount > 0
    val confirmLabel = stringResource(
        if (request.isExport) {
            R.string.transfer_export_confirm
        } else {
            R.string.transfer_import_confirm
        },
        selectedCount
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = TRANSFER_SHEET_MAX_HEIGHT)
            .then(
                when {
                    lockSearchHeight ->
                        Modifier.height(with(density) { unfilteredHeightPx.toDp() })
                    fillSheet -> Modifier.height(TRANSFER_SHEET_MAX_HEIGHT)
                    else -> Modifier
                }
            )
            .onSizeChanged { size ->
                if (query.isEmpty() && size.height > 0) {
                    unfilteredHeightPx = size.height.toFloat()
                }
            }
            .then(if (padded) Modifier.padding(horizontal = 20.dp) else Modifier)
    ) {
        if (nested && onBack != null) {
            ImportSubPageHeader(
                title = request.title.ifBlank {
                    stringResource(
                        if (request.isExport) {
                            R.string.transfer_export_title
                        } else {
                            R.string.transfer_import_title
                        }
                    )
                },
                onBack = onBack
            )
        } else {
            BasicText(
                text = request.title,
                style = TextStyle(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                )
            )
            Spacer(Modifier.height(4.dp))
        }
        BasicText(
            text = request.summary,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceSecondary,
                letterSpacing = 0.sp
            )
        )
        if (warnings.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = stringResource(R.string.transfer_warnings, warnings.size),
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.warning,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.warningContainer)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
            val unsupportedSkip = stringResource(R.string.warn_skip_unsupported_type)
            val skippedUnsupported = warnings.count { it == unsupportedSkip }
            if (skippedUnsupported > 0) {
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = stringResource(R.string.import_skipped_unsupported, skippedUnsupported),
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.warning,
                        letterSpacing = 0.sp
                    )
                )
            } else {
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = warnings.first(),
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurfaceSecondary,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .then(if (fillSheet) Modifier.weight(1f) else Modifier)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Bottom
        ) {
            if (visible.isEmpty()) {
                ImportEmptySearchState(stringResource(R.string.transfer_no_match))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.block)
                ) {
                    visible.forEachIndexed { index, entry ->
                        TransferEntryRow(
                            entry = entry,
                            checked = state.isChecked(entry),
                            blocked = state.isBlocked(entry),
                            alreadyInVault = state.alreadyInVault(entry),
                            onToggle = {
                                state.toggle(entry)
                                bump()
                            }
                        )
                        if (index != visible.lastIndex) {
                            FlSectionDivider()
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlPillChip(
                text = stringResource(R.string.transfer_select_all),
                active = allSelected,
                onClick = {
                    state.selectAll(!allSelected)
                    bump()
                }
            )
            FlPillChip(
                text = stringResource(R.string.transfer_invert),
                onClick = {
                    state.invert()
                    bump()
                }
            )
            if (state.hasExisting) {
                FlPillChip(
                    text = stringResource(R.string.transfer_new_only),
                    onClick = {
                        state.newOnly()
                        bump()
                    }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .flElasticPress()
                    .clip(CircleShape)
                    .background(colors.block)
                    .flPressSurface(shape = CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = stringResource(R.string.cancel),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    )
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .alpha(if (confirmEnabled) 1f else 0.45f)
                    .flElasticPress(enabled = confirmEnabled)
                    .clip(CircleShape)
                    .background(colors.primary)
                    .flPressSurface(enabled = confirmEnabled, shape = CircleShape)
                    .clickable(
                        enabled = confirmEnabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        val selected = state.confirmed()
                        UiBridge.transferSheetRequest.value = null
                        if (onConfirm != null) {
                            onConfirm(selected)
                        } else {
                            val callback = request.callback
                            onDismiss()
                            callback.onConfirmed(selected)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = confirmLabel,
                    style = TextStyle(
                        color = colors.onPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        ImportSearchBar(
            query = query,
            onQueryChange = { query = it },
            hint = stringResource(R.string.search_hint)
        )
        Spacer(Modifier.height(imeLift))
    }
}

@Composable
private fun TransferEntryRow(
    entry: TotpEntry,
    checked: Boolean,
    blocked: Boolean,
    alreadyInVault: Boolean,
    onToggle: () -> Unit
) {
    val colors = FlTheme.colors
    val typeLabel = when {
        entry.isSteam() -> stringResource(R.string.transfer_type_steam)
        entry.isHotp() -> stringResource(R.string.transfer_type_hotp)
        else -> stringResource(R.string.transfer_type_totp)
    }
    val source = entry.displaySource()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (blocked) 0.45f else 1f)
            .then(if (blocked) Modifier else Modifier.flPressSurface())
            .clickable(
                enabled = !blocked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked) colors.primary else colors.inset),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Image(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.onPrimary),
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = entry.displayName(),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(6.dp))
                TransferStatusPill(typeLabel, compact = true)
                if (alreadyInVault) {
                    Spacer(Modifier.width(6.dp))
                    TransferStatusPill(
                        stringResource(R.string.transfer_already_in_vault),
                        compact = true
                    )
                }
                if (blocked) {
                    Spacer(Modifier.width(6.dp))
                    TransferStatusPill(
                        stringResource(R.string.transfer_mode_unsupported).trim().trimStart('·').trim(),
                        compact = true
                    )
                }
            }
            val account = entry.displayAccount()
            val metadata = listOf(account, source)
                .filter { it.isNotEmpty() && it != entry.displayName() }
                .distinct()
                .joinToString(" · ")
            if (metadata.isNotEmpty()) {
                BasicText(
                    text = metadata,
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 12.sp,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TransferStatusPill(text: String, compact: Boolean = false) {
    val colors = FlTheme.colors
    BasicText(
        text = text,
        style = TextStyle(
            color = colors.onSurfaceSecondary,
            fontSize = if (compact) 10.5.sp else 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.inset)
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 1.5.dp else 3.dp
            ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun ExportFeaturedCard(onClick: () -> Unit) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cardBg by animateColorAsState(
        targetValue = if (pressed) colors.inset else colors.block,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "exportFeaturedBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .flElasticPress(maxGrowth = 0.03f)
            .clip(RoundedCornerShape(FlCorners.Card))
            .background(cardBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_export),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.primary),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = stringResource(R.string.export_featured_title),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = stringResource(R.string.export_featured_badge),
                    style = TextStyle(
                        color = colors.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primaryContainer)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(3.dp))
            BasicText(
                text = stringResource(R.string.export_featured_desc),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 12.sp,
                    letterSpacing = 0.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExportFormatRow(
    title: String,
    badge: String,
    description: String,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "exportFormatRowBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = title,
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = badge,
                    style = TextStyle(
                        color = colors.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primaryContainer)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = description,
                style = TextStyle(
                    color = colors.onSurfaceTertiary,
                    fontSize = 12.sp,
                    letterSpacing = 0.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SortSheetContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val currentMode = UiBridge.sortMode.value
    val descending = UiBridge.sortDescending.value

    fun pickSort(mode: String) {
        if (mode == currentMode && mode != UiBridge.SORT_CUSTOM) {
            val flipped = !descending
            UiBridge.setSortDescending(flipped)
            ListPrefs.setSortDescending(context, flipped)
        } else {
            val defDesc = CodesOrder.defaultDescending(mode)
            UiBridge.setSortMode(mode)
            UiBridge.setSortDescending(defDesc)
            ListPrefs.setSortMode(context, mode)
            ListPrefs.setSortDescending(context, defDesc)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = stringResource(R.string.sort_sheet_title),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f)
        )
        if (currentMode != UiBridge.SORT_CUSTOM) {
            val dirText = if (descending) {
                "↓ " + stringResource(R.string.sort_desc)
            } else {
                "↑ " + stringResource(R.string.sort_asc)
            }
            FlPillChip(
                text = dirText,
                active = true,
                onClick = {
                    val flipped = !descending
                    UiBridge.setSortDescending(flipped)
                    ListPrefs.setSortDescending(context, flipped)
                }
            )
        }
    }

    Spacer(Modifier.height(10.dp))

    val options = listOf(
        UiBridge.SORT_CUSTOM to stringResource(R.string.sort_custom),
        UiBridge.SORT_NAME to stringResource(R.string.sort_name),
        UiBridge.SORT_ACCOUNT to stringResource(R.string.sort_account),
        UiBridge.SORT_RECENT to stringResource(R.string.sort_recent),
        UiBridge.SORT_USAGE to stringResource(R.string.sort_usage),
        UiBridge.SORT_GROUP to stringResource(R.string.sort_group)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for ((mode, label) in options) {
            val selected = mode == currentMode
            val trailing = if (selected && mode != UiBridge.SORT_CUSTOM) {
                if (descending) "↓" else "↑"
            } else {
                null
            }
            SheetOptionRow(
                label = label,
                selected = selected,
                trailingText = trailing,
                onClick = { pickSort(mode) }
            )
        }

        if (currentMode != UiBridge.SORT_CUSTOM) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .flElasticPress(maxGrowth = 0.035f)
                    .clip(RoundedCornerShape(FlCorners.Card))
                    .background(colors.primaryContainer)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        UiBridge.host?.applyDisplayedOrder()
                        onDismiss()
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.apply_order),
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer,
                        letterSpacing = 0.sp
                    )
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = stringResource(R.string.apply_order_hint),
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                        letterSpacing = 0.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun GroupSheetContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val currentGroup = UiBridge.groupMode.value

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        BasicText(
            text = stringResource(R.string.group_by),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(3.dp))
        BasicText(
            text = stringResource(R.string.group_by_hint),
            style = TextStyle(
                fontSize = 12.5.sp,
                color = colors.onSurfaceSecondary,
                letterSpacing = 0.sp
            )
        )
    }

    Spacer(Modifier.height(10.dp))

    val options = listOf(
        UiBridge.GROUP_SOURCE to stringResource(R.string.group_by_source),
        UiBridge.GROUP_FOLDER to stringResource(R.string.group_by_folder),
        UiBridge.GROUP_NONE to stringResource(R.string.group_by_none)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for ((mode, label) in options) {
            SheetOptionRow(
                label = label,
                selected = mode == currentGroup,
                onClick = {
                    UiBridge.setGroupMode(mode)
                    ListPrefs.setGroupMode(context, mode)
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheetContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    UiBridge.dataVersion.intValue
    val entries = (UiBridge.host?.entries() ?: emptyList()).filter { it.isSupported() }
    val selectedSources = UiBridge.filterSources.value
    val selectedFolders = UiBridge.filterFolders.value
    val selectedTypes = UiBridge.filterTypes.value
    val hasAnyFilter = selectedSources.isNotEmpty() || selectedFolders.isNotEmpty() ||
        selectedTypes.isNotEmpty()

    val sourceCounts = LinkedHashMap<String, Int>()
    val sourceLabels = HashMap<String, String>()
    for (entry in entries) {
        val pkg = entry.sourcePackage ?: ""
        sourceCounts[pkg] = (sourceCounts[pkg] ?: 0) + 1
        if (pkg.isNotEmpty() && !sourceLabels.containsKey(pkg)) {
            val label = TotpEntry.localizedSourceLabel(entry.sourcePackage, entry.sourceLabel)
            if (label.isNotEmpty()) {
                sourceLabels[pkg] = label
            }
        }
    }
    for (pkg in selectedSources) {
        if (!sourceCounts.containsKey(pkg)) sourceCounts[pkg] = 0
    }
    val sourceItems = sourceCounts.entries.map { (pkg, count) ->
        val label = if (pkg.isEmpty()) context.getString(R.string.local_source) else sourceLabels[pkg] ?: pkg
        Triple(pkg, label, count)
    }.sortedWith { a, b ->
        val aLocal = a.first.isEmpty()
        val bLocal = b.first.isEmpty()
        if (aLocal != bLocal) if (aLocal) 1 else -1 else a.second.compareTo(b.second, ignoreCase = true)
    }

    val folderCounts = LinkedHashMap<String, Int>()
    var hasNamedFolder = false
    for (entry in entries) {
        val folder = entry.group?.trim().orEmpty()
        if (folder.isNotEmpty()) hasNamedFolder = true
        folderCounts[folder] = (folderCounts[folder] ?: 0) + 1
    }
    for (folder in selectedFolders) {
        if (!folderCounts.containsKey(folder)) folderCounts[folder] = 0
    }
    val showFolders = hasNamedFolder || selectedFolders.isNotEmpty()
    val folderItems = if (showFolders) {
        folderCounts.entries.map { (folder, count) ->
            val label = if (folder.isEmpty()) context.getString(R.string.ungrouped) else folder
            Triple(folder, label, count)
        }.sortedWith { a, b ->
            val aEmpty = a.first.isEmpty()
            val bEmpty = b.first.isEmpty()
            if (aEmpty != bEmpty) if (aEmpty) 1 else -1 else a.second.compareTo(b.second, ignoreCase = true)
        }
    } else emptyList()

    val typeCandidates = listOf(
        TotpEntry.TYPE_TOTP to stringResource(R.string.filter_type_totp),
        TotpEntry.TYPE_HOTP to stringResource(R.string.filter_type_hotp),
        TotpEntry.TYPE_STEAM to stringResource(R.string.filter_type_steam)
    )
    val typeItems = typeCandidates.mapNotNull { (type, label) ->
        val count = entries.count { typeMatches(it, type) }
        if (count > 0 || type in selectedTypes) Triple(type, label, count) else null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = stringResource(R.string.filter_title),
                style = TextStyle(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                )
            )
            BasicText(
                text = stringResource(R.string.filter_multi_hint),
                style = TextStyle(
                    fontSize = 12.sp,
                    color = colors.onSurfaceSecondary,
                    letterSpacing = 0.sp
                )
            )
        }
        if (hasAnyFilter) {
            BasicText(
                text = stringResource(R.string.filter_reset),
                style = TextStyle(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .clickable {
                        UiBridge.setFilterSources(emptySet())
                        UiBridge.setFilterFolders(emptySet())
                        UiBridge.setFilterTypes(emptySet())
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        FlPillChip(
            text = stringResource(R.string.filter_done),
            active = true,
            onClick = onDismiss
        )
    }

    Spacer(Modifier.height(14.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (sourceItems.isNotEmpty()) {
            FilterSection(title = stringResource(R.string.filter_source)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for ((pkg, label, count) in sourceItems) {
                        val selected = pkg in selectedSources
                        FlPillChip(
                            text = "$label · $count",
                            active = selected,
                            onClick = {
                                UiBridge.setFilterSources(
                                    if (selected) selectedSources - pkg else selectedSources + pkg
                                )
                            }
                        )
                    }
                }
            }
        }
        if (folderItems.isNotEmpty()) {
            FilterSection(title = stringResource(R.string.filter_folder)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for ((folder, label, count) in folderItems) {
                        val selected = folder in selectedFolders
                        FlPillChip(
                            text = "$label · $count",
                            active = selected,
                            onClick = {
                                UiBridge.setFilterFolders(
                                    if (selected) selectedFolders - folder else selectedFolders + folder
                                )
                            }
                        )
                    }
                }
            }
        }
        if (typeItems.isNotEmpty()) {
            FilterSection(title = stringResource(R.string.filter_type)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for ((type, label, count) in typeItems) {
                        val selected = type in selectedTypes
                        FlPillChip(
                            text = "$label · $count",
                            active = selected,
                            onClick = {
                                UiBridge.setFilterTypes(
                                    if (selected) selectedTypes - type else selectedTypes + type
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

/** `prism_ui/lib/page_transition.dart` `_pushSpring`: 300ms critically damped. */
private const val IMPORT_PUSH_STIFFNESS = 438.65f
private const val IMPORT_PUSH_SPEED = 9f
private const val IMPORT_COVERED_SLIDE = 0.3f
private val IMPORT_COVERED_DIM = Color(0x1A000000)
private val IMPORT_LEVEL2_HEIGHT = 560.dp
private const val IMPORT_PKG_AEGIS = "com.beemdevelopment.aegis"
private const val IMPORT_PKG_AZURE = "com.azure.authenticator"

private data class ImportFileFormat(
    val titleRes: Int,
    val descRes: Int,
    val extensions: String,
    val keywords: String
)

private val IMPORT_FILE_FORMATS = listOf(
    ImportFileFormat(
        R.string.import_format_totpull_enc,
        R.string.import_format_totpull_enc_desc,
        ".totpull",
        "totpull encrypted backup vault groups sort layout preferences"
    ),
    ImportFileFormat(
        R.string.import_format_totpull_plain,
        R.string.import_format_totpull_plain_desc,
        ".totpull.json",
        "totpull plaintext backup json vault layout preferences"
    ),
    ImportFileFormat(
        R.string.import_format_aegis,
        R.string.import_format_aegis_desc,
        ".json",
        "aegis authenticator password encrypted plaintext vault"
    ),
    ImportFileFormat(
        R.string.import_format_twofas,
        R.string.import_format_twofas_desc,
        ".2fas",
        "2fas auth password encrypted plaintext backup groups"
    ),
    ImportFileFormat(
        R.string.import_format_stratum,
        R.string.import_format_stratum_desc,
        ".json",
        "stratum authenticator pro totp hotp steam categories"
    ),
    ImportFileFormat(
        R.string.import_format_freeotp,
        R.string.import_format_freeotp_desc,
        ".json",
        "freeotp freeotp+ token backup signed-byte secrets"
    ),
    ImportFileFormat(
        R.string.import_format_proton,
        R.string.import_format_proton_desc,
        ".json",
        "proton authenticator json export"
    ),
    ImportFileFormat(
        R.string.import_format_bitwarden,
        R.string.import_format_bitwarden_desc,
        ".json / .csv",
        "bitwarden vault json csv export"
    ),
    ImportFileFormat(
        R.string.import_format_andotp,
        R.string.import_format_andotp_desc,
        ".json",
        "andotp plaintext json backup tags"
    ),
    ImportFileFormat(
        R.string.import_format_steam,
        R.string.import_format_steam_desc,
        ".maFile",
        "steam desktop authenticator guard shared secret mafile"
    ),
    ImportFileFormat(
        R.string.import_format_google,
        R.string.import_format_google_desc,
        ".txt",
        "google authenticator otpauth migration uri txt"
    ),
    ImportFileFormat(
        R.string.import_format_csv,
        R.string.import_format_csv_desc,
        ".csv / .tsv",
        "generic csv tsv keepassxc 1password spreadsheet"
    )
)

@Composable
private fun ImportSheetContent(
    onDismiss: () -> Unit,
    onNestedBackChanged: (Boolean) -> Unit,
    isSheetOpen: Boolean,
    initialTransfer: TransferSheetRequest? = null,
    initialParent: ImportSubPage = ImportSubPage.ROOT,
    initialRouteTarget: ExtractTargetInfo? = null
) {
    val targets = remember(UiBridge.moduleReady.value, UiBridge.infoVersion.intValue) {
        ExtractTargetInfo.sortForPicker(UiBridge.host?.extractTargets() ?: emptyList())
    }
    val resolvedInitialRoute = remember(targets, initialRouteTarget?.packageName) {
        val packageName = initialRouteTarget?.packageName
        if (packageName.isNullOrEmpty()) {
            initialRouteTarget
        } else {
            targets.firstOrNull { it.packageName == packageName } ?: initialRouteTarget
        }
    }
    var topPage by remember {
        mutableStateOf(
            if (initialTransfer != null) ImportSubPage.TRANSFER else ImportSubPage.ROOT
        )
    }
    var underPage by remember { mutableStateOf<ImportSubPage?>(null) }
    var routeTarget by remember { mutableStateOf(resolvedInitialRoute) }
    var transferParentPage by remember {
        mutableStateOf(if (initialTransfer != null) initialParent else ImportSubPage.ROOT)
    }
    var transferRequest by remember { mutableStateOf(initialTransfer) }
    var fileQuery by remember { mutableStateOf("") }
    var appQuery by remember { mutableStateOf("") }
    var rootHeightPx by remember { mutableFloatStateOf(0f) }
    var routeHeightPx by remember { mutableFloatStateOf(0f) }
    var transferHeightPx by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(1f) }
    var navJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val nestedBack = isSheetOpen && (topPage != ImportSubPage.ROOT || underPage != null)
    val nestedBackState = rememberUpdatedState(onNestedBackChanged)
    // Keep parent sheet-back gating in the same frame as this page, and always
    // clear it if ImportSheetContent leaves composition while nested.
    SideEffect {
        nestedBackState.value(nestedBack)
    }
    DisposableEffect(Unit) {
        onDispose { nestedBackState.value(false) }
    }
    var backCommitInFlight by remember { mutableStateOf(false) }

    suspend fun animateProgress(to: Float, initialVelocity: Float) {
        val from = progress
        if (abs(from - to) < 0.0005f) {
            progress = to
            return
        }
        val motion = AnalyticalSpring(
            stiffness = IMPORT_PUSH_STIFFNESS,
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

    fun previousPage(): ImportSubPage? = importPreviousPage(topPage, transferParentPage)

    fun settleAfterPop() {
        val previous = previousPage() ?: return
        Snapshot.withMutableSnapshot {
            if (previous == ImportSubPage.ROOT) {
                fileQuery = ""
                appQuery = ""
            }
            topPage = previous
            underPage = null
            progress = 1f
            if (previous != ImportSubPage.FROM_APP && previous != ImportSubPage.FROM_APP_ROUTE) {
                routeTarget = null
            }
            if (previous != ImportSubPage.TRANSFER) {
                transferRequest = null
            }
        }
    }

    fun pushPage(next: ImportSubPage) {
        if (next == topPage) return
        focusManager.clearFocus()
        navJob?.cancel()
        Snapshot.withMutableSnapshot {
            underPage = topPage
            topPage = next
            progress = 0f
        }
        navJob = scope.launch {
            animateProgress(1f, IMPORT_PUSH_SPEED)
            underPage = null
        }
    }

    fun pushTransfer(request: TransferSheetRequest) {
        if (request.isExport) return
        focusManager.clearFocus()
        navJob?.cancel()
        val alreadyOnTransfer = topPage == ImportSubPage.TRANSFER
        Snapshot.withMutableSnapshot {
            transferRequest = request
            if (!alreadyOnTransfer) {
                transferParentPage = topPage
                underPage = topPage
                topPage = ImportSubPage.TRANSFER
                progress = 0f
            }
        }
        if (!alreadyOnTransfer) {
            navJob = scope.launch {
                animateProgress(1f, IMPORT_PUSH_SPEED)
                underPage = null
            }
        }
    }

    fun popPage() {
        val previous = previousPage() ?: return
        focusManager.clearFocus()
        navJob?.cancel()
        underPage = previous
        navJob = scope.launch {
            val from = progress
            animateProgress(0f, -IMPORT_PUSH_SPEED * from)
            settleAfterPop()
        }
    }

    val pendingTransfer = UiBridge.transferSheetRequest.value
    LaunchedEffect(pendingTransfer, isSheetOpen) {
        if (!isSheetOpen) return@LaunchedEffect
        val request = pendingTransfer ?: return@LaunchedEffect
        if (!shouldNestImportTransfer(true, request)) return@LaunchedEffect
        val consumed = UiBridge.consumeTransferSheetRequest() ?: return@LaunchedEffect
        pushTransfer(consumed)
    }

    PredictiveBackHandler(
        enabled = isSheetOpen && topPage != ImportSubPage.ROOT && !backCommitInFlight
    ) { progressFlow ->
        val previous = previousPage() ?: return@PredictiveBackHandler
        navJob?.cancel()
        var committed = false
        try {
            underPage = previous
            progressFlow.collect { event ->
                progress = (1f - event.progress).coerceIn(0f, 1f)
            }
            committed = true
            backCommitInFlight = true
            val from = progress
            // Settle on [scope] so a second back gesture cannot cancel this
            // coroutine and snap the nested page back to progress = 1f.
            navJob = scope.launch {
                try {
                    animateProgress(0f, -IMPORT_PUSH_SPEED * from)
                    settleAfterPop()
                } finally {
                    backCommitInFlight = false
                }
            }
        } catch (_: CancellationException) {
            if (!committed) {
                withContext(NonCancellable) {
                    animateProgress(1f, 0f)
                    underPage = null
                }
            }
        }
    }

    val level2Px = with(density) { IMPORT_LEVEL2_HEIGHT.toPx() }
    fun heightOf(page: ImportSubPage): Float = when (page) {
        ImportSubPage.ROOT -> rootHeightPx
        ImportSubPage.FILE_FORMATS, ImportSubPage.FROM_APP -> level2Px
        ImportSubPage.FROM_APP_ROUTE -> routeHeightPx
        ImportSubPage.TRANSFER -> transferHeightPx
    }
    val rawTopHeight = heightOf(topPage)
    val rawUnderHeight = underPage?.let { heightOf(it) } ?: rawTopHeight
    val topHeight = if (rawTopHeight > 1f) rawTopHeight else rawUnderHeight
    val underHeight = if (rawUnderHeight > 1f) rawUnderHeight else topHeight
    val displayHeightPx = if (underPage != null && topHeight > 1f && underHeight > 1f) {
        flLerp(underHeight, topHeight, progress)
    } else {
        topHeight
    }

    val showing = buildList {
        underPage?.let { add(it) }
        add(topPage)
    }.distinct()

    val measuringTransfer = (topPage == ImportSubPage.TRANSFER || underPage == ImportSubPage.TRANSFER) &&
        transferHeightPx <= 1f
    val wrapTransfer = topPage == ImportSubPage.TRANSFER && underPage == null
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                when {
                    measuringTransfer || wrapTransfer ->
                        Modifier.heightIn(max = TRANSFER_SHEET_MAX_HEIGHT).wrapContentHeight()
                    displayHeightPx > 1f -> Modifier.height(with(density) { displayHeightPx.toDp() })
                    else -> Modifier.heightIn(max = TRANSFER_SHEET_MAX_HEIGHT)
                }
            )
            .clipToBounds()
    ) {
        for (page in showing) {
            val isTop = page == topPage
            val isUnder = page == underPage
            key(page) {
                ImportCardLayer(
                    isTop = isTop,
                    isUnder = isUnder,
                    progress = progress,
                    fillHeight = page == ImportSubPage.FILE_FORMATS ||
                        page == ImportSubPage.FROM_APP,
                    onMeasuredHeight = { measured ->
                        when (page) {
                            ImportSubPage.ROOT -> if (measured > 1f) rootHeightPx = measured
                            ImportSubPage.FROM_APP_ROUTE -> if (measured > 1f) routeHeightPx = measured
                            ImportSubPage.TRANSFER -> if (measured > 1f) transferHeightPx = measured
                            else -> Unit
                        }
                    }
                ) {
                    when (page) {
                        ImportSubPage.ROOT -> ImportRootPage(
                            targets = targets,
                            onDismiss = onDismiss,
                            onOpenFileFormats = { pushPage(ImportSubPage.FILE_FORMATS) },
                            onOpenFromApp = { pushPage(ImportSubPage.FROM_APP) }
                        )
                        ImportSubPage.FILE_FORMATS -> ImportFileFormatsPage(
                            query = fileQuery,
                            onQueryChange = { fileQuery = it },
                            onBack = { popPage() }
                        )
                        ImportSubPage.FROM_APP -> ImportFromAppPage(
                            targets = targets,
                            query = appQuery,
                            onQueryChange = { appQuery = it },
                            onBack = { popPage() },
                            onDismiss = onDismiss,
                            onOpenRoute = { target ->
                                routeTarget = target
                                pushPage(ImportSubPage.FROM_APP_ROUTE)
                            }
                        )
                        ImportSubPage.FROM_APP_ROUTE -> {
                            val target = routeTarget
                            if (target != null) {
                                ImportAppRoutePage(
                                    target = target,
                                    onBack = { popPage() },
                                    onDismiss = onDismiss
                                )
                            }
                        }
                        ImportSubPage.TRANSFER -> {
                            val request = transferRequest
                            if (request != null) {
                                TransferSheetContent(
                                    request = request,
                                    onDismiss = { popPage() },
                                    nested = true,
                                    onBack = { popPage() },
                                    padded = false,
                                    onConfirm = { selected ->
                                        onDismiss()
                                        request.callback.onConfirmed(selected)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportCardLayer(
    isTop: Boolean,
    isUnder: Boolean,
    progress: Float,
    fillHeight: Boolean,
    onMeasuredHeight: (Float) -> Unit,
    content: @Composable () -> Unit
) {
    val colors = FlTheme.colors
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dir = if (ltr) 1f else -1f
    val covered = (1f - progress).coerceIn(0f, 1f)
    val underCover = progress.coerceIn(0f, 1f)
    val moving = progress < 0.999f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.wrapContentHeight())
            .zIndex(if (isTop) 1f else 0f)
            .graphicsLayer {
                translationX = when {
                    isTop -> dir * size.width * covered
                    isUnder -> -dir * IMPORT_COVERED_SLIDE * size.width * underCover
                    else -> 0f
                }
            }
            .then(
                if (isTop && moving) {
                    Modifier.drawBehind {
                        val sigma = 12.dp.toPx()
                        val shadowW = 3f * sigma
                        val shares = floatArrayOf(0.5f, 0.3085f, 0.1587f, 0.0668f, 0.0228f, 0f)
                        val stops = floatArrayOf(0f, 1f / 6f, 1f / 3f, 0.5f, 2f / 3f, 1f)
                        val shadowColors = shares.map { Color.Black.copy(alpha = 0.04f * it) }
                        if (ltr) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colorStops = stops.zip(shadowColors).map { it.first to it.second }
                                        .toTypedArray(),
                                    startX = 0f,
                                    endX = -shadowW
                                ),
                                topLeft = Offset(-shadowW, 0f),
                                size = Size(shadowW, size.height)
                            )
                        } else {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colorStops = stops.zip(shadowColors)
                                        .map { it.first to it.second }
                                        .toTypedArray(),
                                    startX = size.width,
                                    endX = size.width + shadowW
                                ),
                                topLeft = Offset(size.width, 0f),
                                size = Size(shadowW, size.height)
                            )
                        }
                    }
                } else {
                    Modifier
                }
            )
            .onSizeChanged { size ->
                if (!fillHeight) onMeasuredHeight(size.height.toFloat())
            }
            .background(colors.sheet)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.wrapContentHeight())
                .padding(horizontal = 20.dp)
        ) {
            content()
        }
        if (isUnder && moving) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(IMPORT_COVERED_DIM.copy(alpha = 0.10f * underCover))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            )
        }
    }
}

@Composable
private fun ImportRootPage(
    targets: List<ExtractTargetInfo>,
    onDismiss: () -> Unit,
    onOpenFileFormats: () -> Unit,
    onOpenFromApp: () -> Unit
) {
    val colors = FlTheme.colors
    val availableCount = targets.count { it.canExtract }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        BasicText(
            text = stringResource(R.string.action_add),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ImportActionTile(
                title = stringResource(R.string.action_scan),
                iconRes = R.drawable.ic_search,
                onClick = {
                    UiBridge.host?.onImportScan()
                },
                modifier = Modifier.weight(1f)
            )
            ImportActionTile(
                title = stringResource(R.string.action_file),
                iconRes = R.drawable.ic_folder,
                onClick = onOpenFileFormats,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ImportActionTile(
                title = stringResource(R.string.action_paste),
                iconRes = R.drawable.ic_copy,
                onClick = {
                    UiBridge.host?.onImportClipboard()
                },
                modifier = Modifier.weight(1f)
            )
            ImportActionTile(
                title = stringResource(R.string.edit_title_new),
                iconRes = R.drawable.ic_add,
                onClick = {
                    onDismiss()
                    UiBridge.host?.onImportManual()
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))
        ImportFromAppEntryCard(
            availableCount = availableCount,
            totalCount = targets.size,
            onClick = onOpenFromApp
        )
    }
}

@Composable
private fun ImportFromAppEntryCard(
    availableCount: Int,
    totalCount: Int,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cardBg by animateColorAsState(
        targetValue = if (pressed) colors.inset else colors.block,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "importFromAppCardBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .flElasticPress(maxGrowth = 0.03f)
            .clip(RoundedCornerShape(FlCorners.Card))
            .background(cardBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_lsposed),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.primary),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
            text = stringResource(R.string.action_from_app),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        BasicText(
            text = stringResource(R.string.import_from_app_available, availableCount, totalCount),
            style = TextStyle(
                color = colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1
        )
        Spacer(Modifier.width(6.dp))
        Image(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ImportSubPageHeader(
    title: String,
    onBack: () -> Unit
) {
    val colors = FlTheme.colors
    val backDesc = stringResource(R.string.import_back)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .flElasticPress()
                .clip(CircleShape)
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
        Spacer(Modifier.width(4.dp))
        BasicText(
            text = title,
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Extra bottom lift for Import Level-2 search chrome.
 * [FlSheetContainer] already applies navigation-bar padding, so subtract that
 * inset from the live IME height and keep an 8.dp gap above the keyboard.
 */
@Composable
private fun rememberImportSearchImeLift(): Dp {
    val density = LocalDensity.current
    val view = LocalView.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val rootInsets = ViewCompat.getRootWindowInsets(view)
    val navBottomPx = rootInsets
        ?.getInsets(WindowInsetsCompat.Type.navigationBars())
        ?.bottom
        ?: 0
    val liftPx = (imeBottomPx - navBottomPx).coerceAtLeast(0)
    val lift = with(density) { liftPx.toDp() }
    return if (imeBottomPx > 0) lift + 8.dp else 0.dp
}

@Composable
private fun ImportSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String
) {
    val colors = FlTheme.colors
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(FlCorners.Card)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(colors.inset)
            .then(
                if (focused) {
                    Modifier.border(1.4.dp, colors.primary.copy(alpha = 0.65f), shape)
                } else {
                    Modifier
                }
            )
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            colorFilter = ColorFilter.tint(
                if (focused) colors.primary else colors.onSurfaceSecondary
            ),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                BasicText(
                    text = hint,
                    style = TextStyle(
                        fontSize = 14.sp,
                        color = colors.onSurfaceTertiary,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (query.isNotEmpty()) {
            val clearDesc = stringResource(R.string.search_clear)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .flElasticPress()
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onQueryChange("") }
                    .semantics { contentDescription = clearDesc },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.onSurfaceSecondary),
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Spacer(Modifier.width(6.dp))
        }
    }
}

@Composable
private fun ImportEmptySearchState(text: String) {
    val colors = FlTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                fontSize = 14.sp,
                color = colors.onSurfaceTertiary,
                letterSpacing = 0.sp
            )
        )
    }
}

@Composable
private fun ImportFileFormatsPage(
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val needle = query.trim().lowercase(Locale.ROOT)
    val formats = remember(needle, context) {
        if (needle.isEmpty()) {
            IMPORT_FILE_FORMATS
        } else {
            IMPORT_FILE_FORMATS.filter { format ->
                val haystack = buildString {
                    append(context.getString(format.titleRes))
                    append(' ')
                    append(context.getString(format.descRes))
                    append(' ')
                    append(format.extensions)
                    append(' ')
                    append(format.keywords)
                }.lowercase(Locale.ROOT)
                haystack.contains(needle)
            }
        }
    }
    val pickFile: () -> Unit = {
        UiBridge.host?.let { it.onImportFile() }
    }

    val imeLift = rememberImportSearchImeLift()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        ImportSubPageHeader(
            title = stringResource(R.string.action_file),
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Bottom
        ) {
            ImportAutoDetectRow(onClick = pickFile)
            Spacer(Modifier.height(10.dp))
            if (formats.isEmpty()) {
                ImportEmptySearchState(stringResource(R.string.import_no_matching_formats))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.block)
                ) {
                    formats.forEachIndexed { idx, format ->
                        if (idx > 0) FlSectionDivider()
                        ImportFileFormatRow(format = format, onClick = pickFile)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        ImportSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            hint = stringResource(R.string.import_file_search_hint)
        )
        Spacer(Modifier.height(imeLift))
    }
}

@Composable
private fun ImportAutoDetectRow(onClick: () -> Unit) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val rowBg by animateColorAsState(
        targetValue = if (pressed) colors.primaryContainer else colors.block,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "importAutoDetectBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .flElasticPress(maxGrowth = 0.03f)
            .clip(RoundedCornerShape(FlCorners.Card))
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_folder),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.primary),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = stringResource(R.string.import_file_autodetect),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            BasicText(
                text = stringResource(R.string.import_file_autodetect_hint),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 12.sp,
                    letterSpacing = 0.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ImportFileFormatRow(
    format: ImportFileFormat,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "importFormatRowBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = stringResource(format.titleRes),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = format.extensions,
                    style = TextStyle(
                        color = colors.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primaryContainer)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = stringResource(format.descRes),
                style = TextStyle(
                    color = colors.onSurfaceTertiary,
                    fontSize = 12.sp,
                    letterSpacing = 0.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ImportFromAppPage(
    targets: List<ExtractTargetInfo>,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onOpenRoute: (ExtractTargetInfo) -> Unit
) {
    val colors = FlTheme.colors
    val needle = query.trim().lowercase(Locale.ROOT)
    val filtered = remember(targets, needle) {
        if (needle.isEmpty()) {
            targets
        } else {
            targets.filter { target ->
                target.label.lowercase(Locale.ROOT).contains(needle) ||
                    target.packageName.lowercase(Locale.ROOT).contains(needle)
            }
        }
    }

    val imeLift = rememberImportSearchImeLift()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        ImportSubPageHeader(
            title = stringResource(R.string.action_from_app),
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Bottom
        ) {
            if (filtered.isEmpty()) {
                ImportEmptySearchState(stringResource(R.string.import_no_matching_apps))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.block)
                ) {
                    filtered.forEachIndexed { idx, target ->
                        if (idx > 0) FlSectionDivider()
                        ImportAppTargetRow(
                            target = target,
                            onClick = {
                                if (!target.canExtract) return@ImportAppTargetRow
                                if (target.supportsRoot) {
                                    onOpenRoute(target)
                                } else {
                                    UiBridge.pendingImportOrigin =
                                        ImportReturnOrigin(ImportSubPage.FROM_APP)
                                    onDismiss()
                                    UiBridge.host?.onImportFromApp(target.packageName)
                                }
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        ImportSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            hint = stringResource(R.string.import_app_search_hint)
        )
        Spacer(Modifier.height(imeLift))
    }
}

@Composable
private fun ImportAppTargetRow(
    target: ExtractTargetInfo,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val canExtract = target.canExtract
    val statusHint = target.block?.let { stringResource(it.hintRes) }
    val targetInteraction = remember { MutableInteractionSource() }
    val targetPressed by targetInteraction.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val targetBg by animateColorAsState(
        targetValue = if (targetPressed && canExtract) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (targetPressed) 80 else 200),
        label = "importTargetBg"
    )
    val targetScale by animateFloatAsState(
        targetValue = if (targetPressed && canExtract) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "importTargetScale"
    )
    val xposedTint = if (target.xposedAvailable) {
        colors.primary
    } else {
        colors.onSurfaceTertiary.copy(alpha = 0.35f)
    }
    val rootTint = if (target.rootAvailable) {
        colors.primary
    } else {
        colors.onSurfaceTertiary.copy(alpha = 0.35f)
    }
    val rowDescription = if (statusHint != null) {
        "${target.label}, $statusHint"
    } else {
        target.label
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = targetScale
                scaleY = targetScale
            }
            .background(targetBg)
            .alpha(if (canExtract) 1f else 0.52f)
            .semantics(mergeDescendants = true) {
                contentDescription = rowDescription
                if (!canExtract) {
                    disabled()
                }
            }
            .clickable(
                enabled = canExtract,
                interactionSource = targetInteraction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = target.label,
                style = TextStyle(
                    color = if (canExtract) colors.onSurface else colors.onSurfaceTertiary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (statusHint != null) {
                BasicText(
                    text = statusHint,
                    style = TextStyle(
                        color = if (target.installed) {
                            colors.warning.copy(alpha = 0.85f)
                        } else {
                            colors.onSurfaceTertiary
                        },
                        fontSize = 12.sp,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
        Image(
            painter = painterResource(R.drawable.ic_lsposed),
            contentDescription = null,
            colorFilter = ColorFilter.tint(xposedTint),
            modifier = Modifier.size(16.dp)
        )
        if (target.supportsRoot) {
            Spacer(Modifier.width(6.dp))
            Image(
                painter = painterResource(R.drawable.ic_root_hash),
                contentDescription = null,
                colorFilter = ColorFilter.tint(rootTint),
                modifier = Modifier.size(16.dp)
            )
        }
        if (canExtract && target.supportsRoot) {
            Spacer(Modifier.width(8.dp))
            Image(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ImportAppRoutePage(
    target: ExtractTargetInfo,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlTheme.colors
    val title = when (target.packageName) {
        IMPORT_PKG_AEGIS -> stringResource(R.string.route_aegis_title)
        IMPORT_PKG_AZURE -> stringResource(R.string.route_azure_title)
        else -> stringResource(R.string.route_app_title, target.label)
    }
    val rootLabel = if (target.packageName == IMPORT_PKG_AZURE) {
        R.string.route_root_db
    } else {
        R.string.route_root_file
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight()
    ) {
        ImportSubPageHeader(
            title = title,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.block)
        ) {
            ImportAppRouteRow(
                title = stringResource(R.string.route_module_read),
                iconRes = R.drawable.ic_lsposed,
                enabled = target.xposedAvailable,
                onClick = {
                    UiBridge.pendingImportOrigin = ImportReturnOrigin(
                        ImportSubPage.FROM_APP_ROUTE,
                        target
                    )
                    onDismiss()
                    UiBridge.host?.onImportFromAppRoute(target.packageName, false)
                }
            )
            FlSectionDivider()
            ImportAppRouteRow(
                title = stringResource(rootLabel),
                iconRes = R.drawable.ic_root_hash,
                enabled = target.rootAvailable,
                onClick = {
                    UiBridge.host?.onImportFromAppRoute(target.packageName, true)
                }
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ImportAppRouteRow(
    title: String,
    @DrawableRes iconRes: Int,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed && enabled) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "importRouteBg"
    )
    val iconTint = if (enabled) colors.primary else colors.onSurfaceTertiary.copy(alpha = 0.35f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.flElasticPress(maxGrowth = 0.03f) else Modifier)
            .then(if (enabled) Modifier.flPressSurface(shape = RoundedCornerShape(0.dp)) else Modifier)
            .background(rowBg)
            .alpha(if (enabled) 1f else 0.52f)
            .semantics(mergeDescendants = true) {
                contentDescription = title
                if (!enabled) disabled()
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(iconTint),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
            text = title,
            style = TextStyle(
                color = if (enabled) colors.onSurface else colors.onSurfaceTertiary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ImportActionTile(
    title: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val tileBg by animateColorAsState(
        targetValue = if (pressed) colors.inset else colors.block,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "importTileBg"
    )
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .flElasticPress(maxGrowth = 0.05f)
            .clip(RoundedCornerShape(FlCorners.Card))
            .background(tileBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.primary),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VaultToolsSheetContent(
    onOpenFolders: () -> Unit,
    onRequestDeduplicate: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        BasicText(
            text = stringResource(R.string.vault_tools_title),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Spacer(Modifier.height(10.dp))
        SheetActionRow(
            iconRes = R.drawable.ic_export,
            label = stringResource(R.string.row_export),
            onClick = {
                onDismiss()
                UiBridge.host?.onExportAll()
            }
        )
        SheetActionRow(
            iconRes = R.drawable.ic_tools,
            label = stringResource(R.string.tool_deduplicate),
            onClick = {
                onDismiss()
                onRequestDeduplicate()
            }
        )
        SheetActionRow(
            iconRes = R.drawable.ic_folder,
            label = stringResource(R.string.tool_manage_folders),
            onClick = onOpenFolders
        )
    }
}

@Composable
private fun FoldersSheetContent(
    onRequestDissolveFolder: (String, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlTheme.colors
    UiBridge.dataVersion.intValue
    val entries = (UiBridge.host?.entries() ?: emptyList()).filter { it.isSupported() }
    val folderCounts = LinkedHashMap<String, Int>()
    for (entry in entries) {
        val f = entry.group?.trim().orEmpty()
        if (f.isNotEmpty()) {
            folderCounts[f] = (folderCounts[f] ?: 0) + 1
        }
    }
    val folders = folderCounts.entries.sortedBy { it.key.lowercase(Locale.ROOT) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        BasicText(
            text = stringResource(R.string.tool_manage_folders),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(12.dp))
        if (folders.isEmpty()) {
            BasicText(
                text = stringResource(R.string.folders_empty),
                style = TextStyle(
                    fontSize = 14.sp,
                    color = colors.onSurfaceSecondary,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(vertical = 20.dp)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for ((name, count) in folders) {
                    val folderInteraction = remember { MutableInteractionSource() }
                    val folderPressed by folderInteraction.collectIsPressedAsState()
                    val folderBg by animateColorAsState(
                        targetValue = if (folderPressed) colors.inset else colors.block,
                        animationSpec = tween(durationMillis = if (folderPressed) 80 else 200),
                        label = "folderRowBg"
                    )
                    val folderScale by animateFloatAsState(
                        targetValue = if (folderPressed) 1.014f else 1f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
                        label = "folderRowScale"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = folderScale
                                scaleY = folderScale
                            }
                            .clip(RoundedCornerShape(FlCorners.Card))
                            .background(folderBg)
                            .clickable(
                                interactionSource = folderInteraction,
                                indication = null
                            ) {
                                onDismiss()
                                UiBridge.host?.onFolderEdit(name)
                            }
                            .padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_folder),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colors.primary),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                text = name,
                                style = TextStyle(
                                    color = colors.onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            BasicText(
                                text = stringResource(R.string.entry_count, count),
                                style = TextStyle(
                                    color = colors.onSurfaceSecondary,
                                    fontSize = 12.sp,
                                    letterSpacing = 0.sp
                                )
                            )
                        }
                        BasicText(
                            text = stringResource(R.string.folder_dissolve),
                            style = TextStyle(
                                color = colors.danger,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.sp
                            ),
                            modifier = Modifier
                                .flElasticPress()
                                .clip(RoundedCornerShape(FlCorners.Pill))
                                .background(colors.dangerContainer)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onRequestDissolveFolder(name, count) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoveFolderSheetContent(
    targets: List<TotpEntry>,
    onDone: () -> Unit
) {
    val colors = FlTheme.colors
    UiBridge.dataVersion.intValue
    val allEntries = UiBridge.host?.entries() ?: emptyList()
    val existingFolders = remember(allEntries) {
        allEntries.mapNotNull { it.group?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    var newFolder by remember { mutableStateOf("") }

    fun applyFolder(folder: String) {
        if (targets.size == 1) {
            UiBridge.host?.onEntryMoveToFolder(targets[0], folder)
        } else if (targets.isNotEmpty()) {
            UiBridge.host?.onBatchMoveToFolder(targets, folder)
        }
        onDone()
    }

    val imeLift = rememberImportSearchImeLift()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = imeLift)
    ) {
        BasicText(
            text = stringResource(R.string.action_move_folder),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(12.dp))

        // New folder text field + save pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(FlCorners.Card))
                    .background(colors.inset)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (newFolder.isEmpty()) {
                    BasicText(
                        text = stringResource(R.string.folder_new),
                        style = TextStyle(
                            color = colors.onSurfaceTertiary,
                            fontSize = 14.sp,
                            letterSpacing = 0.sp
                        )
                    )
                }
                BasicTextField(
                    value = newFolder,
                    onValueChange = { newFolder = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        letterSpacing = 0.sp
                    ),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (newFolder.trim().isNotEmpty()) {
                FlPillChip(
                    text = stringResource(R.string.save),
                    active = true,
                    onClick = { applyFolder(newFolder.trim()) }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlPillChip(
                text = stringResource(R.string.ungrouped),
                active = false,
                onClick = { applyFolder("") }
            )
            for (folder in existingFolders) {
                FlPillChip(
                    text = folder,
                    iconRes = R.drawable.ic_folder,
                    active = targets.size == 1 && targets[0].group?.trim() == folder,
                    onClick = { applyFolder(folder) }
                )
            }
        }
    }
}

@Composable
private fun EntryActionSheetContent(
    entry: TotpEntry,
    onMoveFolder: () -> Unit,
    onRequestDeleteEntry: (TotpEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp)
    ) {
        // Entry summary header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IssuerBadge(entry = entry, dark = colors.isDark)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = entry.displayName(),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val acc = entry.displayAccount()
                if (acc.isNotEmpty() && acc != entry.displayName()) {
                    BasicText(
                        text = acc,
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 13.sp,
                            letterSpacing = 0.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        SheetActionRow(
            iconRes = R.drawable.ic_copy,
            label = stringResource(R.string.action_copy_code),
            onClick = {
                onDismiss()
                UiBridge.host?.onEntryTap(entry)
            }
        )
        SheetActionRow(
            iconRes = R.drawable.ic_settings,
            label = stringResource(R.string.action_edit),
            onClick = {
                onDismiss()
                UiBridge.host?.onEntryEdit(entry)
            }
        )
        SheetActionRow(
            iconRes = R.drawable.ic_pin,
            label = stringResource(if (entry.pinned) R.string.action_unpin else R.string.action_pin),
            onClick = {
                onDismiss()
                UiBridge.host?.onTogglePin(entry)
            }
        )
        SheetActionRow(
            iconRes = R.drawable.ic_folder,
            label = stringResource(R.string.action_move_folder),
            onClick = onMoveFolder
        )
        Spacer(Modifier.height(4.dp))
        FlSectionDivider(horizontalInset = 12.dp)
        Spacer(Modifier.height(4.dp))
        SheetActionRow(
            iconRes = R.drawable.ic_export,
            label = stringResource(R.string.entry_menu_share_qr),
            onClick = {
                onDismiss()
                UiBridge.host?.onEntryShareQr(entry)
            }
        )
        SheetActionRow(
            iconRes = R.drawable.ic_export,
            label = stringResource(R.string.entry_menu_share_uri),
            onClick = {
                onDismiss()
                UiBridge.host?.onEntryShareUri(entry)
            }
        )
        SheetActionRow(
            iconRes = R.drawable.ic_export,
            label = stringResource(R.string.entry_menu_deeplink),
            onClick = {
                onDismiss()
                UiBridge.host?.onEntryDeeplink(entry)
            }
        )
        if (entry.isSteam()) {
            SheetActionRow(
                iconRes = R.drawable.ic_copy,
                label = stringResource(R.string.entry_menu_bw_secret),
                onClick = {
                    onDismiss()
                    UiBridge.host?.onEntryCopySteamSecret(entry)
                }
            )
        }
        Spacer(Modifier.height(4.dp))
        FlSectionDivider(horizontalInset = 12.dp)
        Spacer(Modifier.height(4.dp))
        SheetActionRow(
            iconRes = R.drawable.ic_delete,
            label = stringResource(R.string.delete),
            danger = true,
            onClick = {
                onDismiss()
                onRequestDeleteEntry(entry)
            }
        )
    }
}

@Composable
private fun SheetActionRow(
    @DrawableRes iconRes: Int,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val tint = if (danger) colors.danger else colors.onSurface
    val iconTint = if (danger) colors.danger else colors.onSurfaceSecondary
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (danger) {
        colors.danger.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
    } else if (colors.isDark) {
        Color(0x26FFFFFF)
    } else {
        Color(0x14000000)
    }
    val rowBg by animateColorAsState(
        targetValue = if (pressed) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "sheetActionRowBg"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (pressed) 1.015f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "sheetActionRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FilterSection(title: String, content: @Composable () -> Unit) {
    val colors = FlTheme.colors
    Column(Modifier.fillMaxWidth()) {
        BasicText(
            text = title,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceSecondary,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SheetOptionRow(
    label: String,
    selected: Boolean,
    trailingText: String? = null,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x26FFFFFF) else Color(0x14000000)
    val baseBg = if (selected) colors.primaryContainer else Color.Transparent
    val rowBg by animateColorAsState(
        targetValue = if (pressed && !selected) pressedOverlay else baseBg,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "sheetOptionRowBg"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (pressed) 1.015f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "sheetOptionRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .clip(shape)
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f)
        )
        if (trailingText != null) {
            BasicText(
                text = trailingText,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onPrimaryContainer,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(end = 6.dp)
            )
        }
        if (selected) {
            Image(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Group header & Entry card (FlClash tonal layering, 0dp rest elevation)
// ---------------------------------------------------------------------------

@Composable
private fun GroupHeader(row: HeaderRow) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val countText = stringResource(R.string.entry_count, row.count)
    val rotation by animateFloatAsState(
        targetValue = if (row.collapsed) 0f else 90f,
        animationSpec = tween(180),
        label = "chevron"
    )
    val detail = if (row.folder || row.key.isEmpty()) "" else row.key
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = UiBridge.drag.activeKey == null && !UiBridge.drag.settling,
                onClick = { toggleCollapse(context, row.collapseKey) },
                onLongClick = {
                    if (row.folder) {
                        UiBridge.host?.onFolderEdit(row.key)
                    } else {
                        UiBridge.host?.onGroupEdit(row.key)
                    }
                }
            )
            .semantics { contentDescription = row.title + ", " + countText }
            .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
            modifier = Modifier
                .size(17.dp)
                .graphicsLayer { rotationZ = rotation }
        )
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = row.title,
                style = TextStyle(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (detail.isNotEmpty()) {
                BasicText(
                    text = detail,
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = colors.onSurfaceTertiary,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = row.count.toString(),
            style = TextStyle(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceSecondary,
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.block)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun toggleCollapse(context: Context, key: String) {
    if (UiBridge.collapsed.contains(key)) {
        UiBridge.collapsed.remove(key)
    } else {
        UiBridge.collapsed.add(key)
    }
    ListPrefs.setCollapsedSections(context, UiBridge.collapsed.toSet())
}

private data class CodeTransitionState(
    val display: String,
    val hidden: Boolean
)

@Composable
private fun EntryCard(
    entry: TotpEntry,
    now: Long,
    dragVisual: DragVisualState,
    isFloating: Boolean = false,
    inMultiSelect: Boolean,
    isSelected: Boolean,
    multiBackProgress: Float = 0f,
    isRevealed: Boolean,
    onBodyClick: () -> Unit,
    onBodyLongClick: () -> Unit,
    onHandleTap: () -> Unit
) {
    val colors = FlTheme.colors
    val itemKey = "e:" + entry.id
    val dragging = dragVisual.activeKey == itemKey
    val multiExitP = if (inMultiSelect) multiBackProgress.coerceIn(0f, 1f) else 0f

    val settle = remember { Animatable(Float.NaN) }
    val pressInteraction = remember { MutableInteractionSource() }
    val isPressed by pressInteraction.collectIsPressedAsState()
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(pressInteraction) {
        pressInteraction.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press ->
                    pressScale.animateTo(
                        1.018f,
                        spring(dampingRatio = 0.60f, stiffness = 360f)
                    )
                is PressInteraction.Release -> {
                    if (pressScale.value < 1.015f) {
                        pressScale.animateTo(
                            1.018f,
                            spring(dampingRatio = 1f, stiffness = 560f)
                        )
                    }
                    pressScale.animateTo(
                        1f,
                        spring(dampingRatio = 0.60f, stiffness = 320f)
                    )
                }
                is PressInteraction.Cancel ->
                    pressScale.animateTo(
                        1f,
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
            }
        }
    }
    var wasDragging by remember { mutableStateOf(false) }
    LaunchedEffect(dragging) {
        if (wasDragging && !dragging) {
            settle.snapTo(dragVisual.releaseOffset)
            settle.animateTo(
                0f,
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        wasDragging = dragging
    }
    val copied = UiBridge.copiedId.value == entry.id
    val copiedAlpha by animateFloatAsState(
        targetValue = if (copied) 1f else 0f,
        animationSpec = tween(200),
        label = "copiedAlpha"
    )
    val selectedMix = if (isSelected) (1f - 0.65f * multiExitP).coerceIn(0f, 1f) else 0f
    val selectedTint = lerpColor(
        colors.card,
        colors.primaryContainer,
        if (colors.isDark) 0.55f else 0.72f
    )
    val cardBg by animateColorAsState(
        targetValue = if (isSelected) {
            lerpColor(colors.card, selectedTint, selectedMix)
        } else if (isPressed) {
            colors.block
        } else {
            colors.card
        },
        animationSpec = tween(if (isPressed) 80 else 200),
        label = "cardBg"
    )
    val highlightBorder by animateColorAsState(
        targetValue = when {
            isSelected -> colors.primary.copy(alpha = selectedMix)
            copied -> colors.primary.copy(alpha = 0.65f)
            else -> Color.Transparent
        },
        animationSpec = tween(220),
        label = "cardBorder"
    )
    val codeColor by animateColorAsState(
        targetValue = if (copied) colors.primary else colors.onSurface,
        animationSpec = tween(220),
        label = "codeColor"
    )
    val cardShape = RoundedCornerShape(FlCorners.Card)
    val effectivePeriod = if (entry.isSteam()) 30 else Math.max(1, entry.period)
    val isTimed = entry.isSupported() && !entry.isHotp()
    val seconds = if (isTimed) TotpGenerator.secondsLeft(effectivePeriod, now) else 0L
    val urgent = isTimed && seconds <= 5 && effectivePeriod > 5

    val hidden = !isRevealed
    val raw = if (entry.isSupported() && !hidden) TotpGenerator.generateAt(entry, now) else ""
    val display = when {
        hidden -> if (entry.isSteam()) "•••••" else if (entry.digits == 8) "•••• ••••" else "••• •••"
        raw.isEmpty() -> "----"
        else -> TotpGenerator.format(raw, entry.isSteam())
    }
    val showNextCode = UiBridge.nextCodePreview.value && isTimed && !hidden
    val nextHighlight = isTimed && seconds <= 10 && effectivePeriod > 10
    val nextRaw = if (showNextCode) TotpGenerator.generateNext(entry, now) else ""
    val nextFormatted = if (nextRaw.isNotEmpty()) {
        TotpGenerator.format(nextRaw, entry.isSteam())
    } else {
        ""
    }
    val nextCodeColor by animateColorAsState(
        targetValue = if (nextHighlight) colors.primary else colors.onSurfaceTertiary,
        animationSpec = tween(250),
        label = "nextCodeColor"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.5.dp)
            .alpha(if (dragging && !isFloating) 0f else 1f)
            .graphicsLayer {
                shape = cardShape
                if (isFloating) {
                    shadowElevation = 0f
                    scaleX = 1f
                    scaleY = 1f
                } else {
                    shadowElevation = 0f
                    translationY = if (settle.value.isNaN()) 0f else settle.value
                    scaleX = pressScale.value
                    scaleY = pressScale.value
                }
            }
            .clip(cardShape)
            .background(cardBg)
            .then(
                if (isSelected || copied) {
                    Modifier.border(
                        width = if (isSelected) 1.5.dp else 1.2.dp,
                        color = highlightBorder,
                        shape = cardShape
                    )
                } else {
                    Modifier
                }
            )
    ) {
        // Icon + text on the left, OTP in the center-right, countdown in its own slot.
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .combinedClickable(
                        interactionSource = pressInteraction,
                        indication = null,
                        enabled = !dragging,
                        onClick = onBodyClick,
                        onLongClick = onBodyLongClick
                    )
                    .padding(start = 12.dp, end = 4.dp, top = 11.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.align(Alignment.CenterVertically)
                ) {
                    if (inMultiSelect) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .graphicsLayer {
                                    alpha = (1f - 0.85f * multiExitP).coerceIn(0f, 1f)
                                    val s = 1f - 0.14f * multiExitP
                                    scaleX = s
                                    scaleY = s
                                }
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (isSelected) colors.primary else colors.block),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Image(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    colorFilter = ColorFilter.tint(colors.onPrimary),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else {
                        IssuerBadge(entry = entry, dark = colors.isDark)
                    }
                }
                Spacer(Modifier.width(11.dp))
                Column(
                    Modifier
                        .weight(1f)
                        .padding(end = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.pinned) {
                            Image(
                                painter = painterResource(R.drawable.ic_pin),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(colors.primary),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        BasicText(
                            text = entry.displayName(),
                            style = TextStyle(
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                letterSpacing = 0.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val account = entry.displayAccount()
                    val subtitleText = when {
                        account.isNotEmpty() && account != entry.displayName() -> account
                        !entry.note.isNullOrBlank() -> entry.note.trim()
                        else -> ""
                    }
                    if (subtitleText.isNotEmpty()) {
                        Spacer(Modifier.height(1.dp))
                        BasicText(
                            text = subtitleText,
                            style = TextStyle(
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                color = colors.onSurfaceSecondary,
                                letterSpacing = 0.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = metaLine(entry, UiBridge.groupMode.value),
                        style = TextStyle(
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = colors.onSurfaceTertiary,
                            letterSpacing = 0.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    modifier = Modifier
                        .widthIn(min = 108.dp)
                        .padding(end = 6.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.Center
                ) {
                    key(entry.id) {
                        AnimatedContent(
                            targetState = CodeTransitionState(display, hidden),
                            contentAlignment = Alignment.CenterEnd,
                            transitionSpec = {
                                if (initialState.hidden != targetState.hidden) {
                                    (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f)) togetherWith
                                        (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.94f))
                                } else {
                                    (slideInVertically(
                                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                                        initialOffsetY = { it * 65 / 100 }
                                    ) + scaleIn(
                                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                                        initialScale = 0.78f
                                    ) + fadeIn(tween(240))) togetherWith
                                        (slideOutVertically(
                                            animationSpec = tween(240),
                                            targetOffsetY = { -it * 55 / 100 }
                                        ) + fadeOut(tween(220)) + scaleOut(
                                            animationSpec = tween(240),
                                            targetScale = 0.92f
                                        ))
                                } using SizeTransform(clip = false)
                            },
                            label = "mainCodeTransition"
                        ) { state ->
                            BasicText(
                                text = state.display,
                                style = TextStyle(
                                    fontSize = codeFontSize(state.display.length),
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    fontFeatureSettings = "tnum",
                                    letterSpacing = if (state.display.length <= 7) 0.6.sp else 0.2.sp,
                                    color = if (state.hidden) colors.onSurfaceTertiary else codeColor,
                                    textAlign = TextAlign.End
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Spacer(Modifier.height(3.dp))

                    Box(
                        modifier = Modifier.height(18.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = 1f - copiedAlpha
                                translationY = -4.dp.toPx() * copiedAlpha
                            },
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            if (hidden) {
                                BasicText(
                                    text = stringResource(R.string.tap_to_reveal),
                                    style = TextStyle(
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurfaceTertiary,
                                        letterSpacing = 0.sp
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            } else if (showNextCode && nextFormatted.isNotEmpty()) {
                                key(entry.id) {
                                    AnimatedContent(
                                        targetState = nextFormatted,
                                        contentAlignment = Alignment.CenterEnd,
                                        transitionSpec = {
                                            (slideInVertically(
                                                animationSpec = spring(
                                                    dampingRatio = 0.86f,
                                                    stiffness = 360f
                                                ),
                                                initialOffsetY = { it * 75 / 100 }
                                            ) + fadeIn(tween(260, delayMillis = 50))) togetherWith
                                                (slideOutVertically(
                                                    animationSpec = tween(240),
                                                    targetOffsetY = { -it * 90 / 100 }
                                                ) + scaleOut(
                                                    animationSpec = tween(240),
                                                    targetScale = 1.18f
                                                ) + fadeOut(tween(200))) using SizeTransform(clip = false)
                                        },
                                        label = "nextCodeTransition"
                                    ) { animatedNext ->
                                        BasicText(
                                            text = animatedNext,
                                            style = TextStyle(
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = if (nextHighlight) FontWeight.SemiBold else FontWeight.Medium,
                                                fontFeatureSettings = "tnum",
                                                color = nextCodeColor,
                                                letterSpacing = 0.2.sp
                                            ),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            } else if (entry.isHotp()) {
                                BasicText(
                                    text = "#${entry.counter}",
                                    style = TextStyle(
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum",
                                        color = colors.onSurfaceTertiary,
                                        letterSpacing = 0.sp
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (copiedAlpha > 0.01f) {
                            BasicText(
                                text = stringResource(R.string.copied_badge),
                                style = TextStyle(
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onPrimaryContainer,
                                    letterSpacing = 0.sp
                                ),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .graphicsLayer {
                                        alpha = copiedAlpha
                                        val s = 0.90f + 0.10f * copiedAlpha
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = TransformOrigin(1f, 0.5f)
                                    }
                                    .clip(RoundedCornerShape(FlCorners.Pill))
                                    .background(colors.primaryContainer)
                                    .padding(horizontal = 7.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                if (isTimed) {
                    Box(
                        modifier = Modifier
                            .padding(start = 2.dp, end = 2.dp)
                            .widthIn(min = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "${seconds}s",
                            style = TextStyle(
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                fontWeight = if (urgent) FontWeight.Bold else FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                                color = if (urgent) colors.danger else colors.onSurfaceSecondary,
                                letterSpacing = 0.sp,
                                textAlign = TextAlign.Center
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            DragHandle(
                entry = entry,
                reorderEnabled = UiBridge.sortMode.value == UiBridge.SORT_CUSTOM && !inMultiSelect,
                onTap = onHandleTap,
                modifier = Modifier.width(42.dp).fillMaxHeight()
            )
        }
        if (isTimed) {
            SmoothCountdownBar(entry = entry, effectivePeriod = effectivePeriod, now = now)
        }
    }
}

@Composable
private fun SmoothCountdownBar(entry: TotpEntry, effectivePeriod: Int, now: Long) {
    val colors = FlTheme.colors
    val seconds = TotpGenerator.secondsLeft(effectivePeriod, now)
    val urgent = seconds <= 5 && effectivePeriod > 5
    val targetProgress = (TotpGenerator.progressLeft(effectivePeriod, now) / 1000f).coerceIn(0f, 1f)
    val animated = remember(entry.id) { Animatable(targetProgress) }
    LaunchedEffect(targetProgress) {
        if (targetProgress > animated.value + 0.05f) {
            animated.animateTo(
                targetValue = targetProgress,
                animationSpec = tween(durationMillis = 260)
            )
        } else {
            animated.animateTo(
                targetValue = targetProgress,
                animationSpec = tween(durationMillis = 480, easing = LinearEasing)
            )
        }
    }
    val fillColor = if (urgent) colors.danger else colors.primary
    val trackColor = colors.inset
    Canvas(
        Modifier
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(3.dp)
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(trackColor, cornerRadius = radius)
        drawRoundRect(
            fillColor,
            size = Size(size.width * animated.value.coerceIn(0f, 1f), size.height),
            cornerRadius = radius
        )
    }
}

private fun codeFontSize(length: Int): androidx.compose.ui.unit.TextUnit = when {
    length <= 6 -> 24.sp
    length == 7 -> 21.sp
    length == 8 -> 19.sp
    else -> 17.sp
}

private fun metaLine(entry: TotpEntry, groupMode: String): String {
    val sb = StringBuilder(entry.type ?: "")
    if (!entry.isSteam() && !entry.isHotp()) {
        sb.append(" · ").append(entry.getAlgorithmForMac())
        sb.append(" · ").append(entry.period).append("s")
    }
    if (entry.isHotp()) {
        sb.append(" · #").append(entry.counter)
    }
    val folder = entry.group?.trim().orEmpty()
    val source = entry.displaySource()
    when (groupMode) {
        UiBridge.GROUP_FOLDER -> {
            if (source.isNotEmpty()) sb.append(" · ").append(source)
        }
        UiBridge.GROUP_NONE -> {
            if (folder.isNotEmpty()) sb.append(" · ").append(folder)
            else if (source.isNotEmpty()) sb.append(" · ").append(source)
        }
        else -> {
            if (folder.isNotEmpty()) sb.append(" · ").append(folder)
        }
    }
    return sb.toString()
}

@Composable
private fun IssuerBadge(entry: TotpEntry, dark: Boolean, modifier: Modifier = Modifier) {
    val label = entry.displayName()
    val seed = entry.issuer?.ifEmpty { entry.name } ?: label
    val hue = badgeHue(seed)
    val bgColor = if (dark) Color.hsl(hue, 0.40f, 0.24f) else Color.hsl(hue, 0.62f, 0.91f)
    val fgColor = if (dark) Color.hsl(hue, 0.78f, 0.76f) else Color.hsl(hue, 0.62f, 0.34f)
    Box(
        modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = badgeLetter(label),
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                letterSpacing = 0.sp
            ),
            maxLines = 1
        )
    }
}

private fun badgeLetter(label: String): String {
    val trimmed = label.trim()
    if (trimmed.isEmpty()) return "?"
    val count = Character.charCount(trimmed.codePointAt(0))
    return trimmed.substring(0, count).uppercase(Locale.ROOT)
}

private fun badgeHue(seed: String?): Float {
    val key = seed?.lowercase(Locale.ROOT).orEmpty().ifEmpty { "?" }
    return ((key.hashCode().toLong() and 0x7fffffffL) % 360L).toFloat()
}

// ---------------------------------------------------------------------------
// Handle: tap = unified entry action sheet; long-press drag lives on root.
// ---------------------------------------------------------------------------

@Composable
private fun DragHandle(
    entry: TotpEntry,
    reorderEnabled: Boolean,
    onTap: () -> Unit,
    modifier: Modifier
) {
    val colors = FlTheme.colors
    val onTapState = rememberUpdatedState(onTap)
    val description = stringResource(
        if (reorderEnabled) R.string.entry_menu_desc else R.string.entry_menu_share
    )
    Box(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(entry.id) {
                val slop = viewConfiguration.touchSlop
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (UiBridge.drag.activeKey != null || UiBridge.drag.settling) {
                            continue
                        }
                        val downPos = down.position
                        val tapped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var validTap = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (UiBridge.drag.activeKey != null || UiBridge.drag.settling) {
                                    break
                                }
                                if (change == null) {
                                    break
                                }
                                val pos = change.position
                                val outOfBounds = pos.x < 0f || pos.x > size.width.toFloat() ||
                                    pos.y < 0f || pos.y > size.height.toFloat()
                                val movedTooFar = (pos - downPos).getDistance() > slop
                                if (change.isConsumed || outOfBounds || movedTooFar) {
                                    break
                                }
                                if (!change.pressed) {
                                    validTap = true
                                    break
                                }
                            }
                            validTap
                        }
                        if (tapped == true &&
                            UiBridge.drag.activeKey == null &&
                            !UiBridge.drag.settling
                        ) {
                            onTapState.value()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(
                if (reorderEnabled) R.drawable.ic_menu else R.drawable.ic_more_vert
            ),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
            modifier = Modifier.size(19.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// Empty / unreadable states
// ---------------------------------------------------------------------------

@Composable
private fun VaultUnreadableView(onClear: () -> Unit) {
    val colors = FlTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_nav_info),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.danger),
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(12.dp))
        BasicText(
            text = stringResource(R.string.vault_unreadable_title),
            style = TextStyle(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = stringResource(R.string.probe_vault_unreadable),
            style = TextStyle(
                fontSize = 14.sp,
                color = colors.onSurfaceSecondary,
                textAlign = TextAlign.Center,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(20.dp))
        val clearInteraction = remember { MutableInteractionSource() }
        BasicText(
            text = stringResource(R.string.vault_unreadable_action),
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .flElasticPress()
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.danger)
                .clickable(
                    interactionSource = clearInteraction,
                    indication = null,
                    onClick = onClear
                )
                .padding(horizontal = 22.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun EmptyView(filtering: Boolean, onResetFilters: () -> Unit) {
    val colors = FlTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(
                if (filtering) R.drawable.ic_search else R.drawable.ic_nav_codes
            ),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(12.dp))
        BasicText(
            text = stringResource(
                if (filtering) R.string.empty_filtered_title else R.string.empty_title
            ),
            style = TextStyle(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = stringResource(
                if (filtering) R.string.empty_filtered_hint else R.string.empty_hint
            ),
            style = TextStyle(
                fontSize = 14.sp,
                color = colors.onSurfaceSecondary,
                textAlign = TextAlign.Center,
                letterSpacing = 0.sp
            )
        )
        if (filtering) {
            Spacer(Modifier.height(18.dp))
            FlPillChip(
                text = stringResource(R.string.filter_reset_all),
                active = true,
                onClick = onResetFilters
            )
        }
    }
}
