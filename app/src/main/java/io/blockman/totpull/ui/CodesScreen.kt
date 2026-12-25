package io.blockman.totpull.ui

import android.content.Context
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.blockman.totpull.R
import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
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
    data object IMPORT : CodesSheet()
    data object VAULT_TOOLS : CodesSheet()
    data object FOLDERS : CodesSheet()
    data class MOVE_FOLDER(val targets: List<TotpEntry>) : CodesSheet()
    data class ENTRY_ACTION(val entry: TotpEntry) : CodesSheet()
}

private fun rowKey(row: CodesRow): String = when (row) {
    is HeaderRow -> "h:" + row.collapseKey
    is EntryRow -> "e:" + row.entry.id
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
    val tab = UiBridge.tab.intValue
    var activeSheet by remember { mutableStateOf<CodesSheet?>(null) }
    val activeSheetState = rememberUpdatedState(activeSheet)
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectedIdsState = rememberUpdatedState(selectedIds)

    val sheetBackProgress = remember { Animatable(0f) }
    val infoBackProgress = remember { Animatable(0f) }
    val infoBackExit = remember { Animatable(0f) }
    var infoBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var skipNextTabCrossfade by remember { mutableStateOf(false) }

    LaunchedEffect(tab) {
        UiBridge.host?.onTabChanged(tab)
        if (tab != 0) {
            selectedIds = emptySet()
            if (activeSheet != CodesSheet.FOLDERS) {
                activeSheet = null
            }
            skipNextTabCrossfade = false
            infoBackProgress.snapTo(0f)
            infoBackExit.snapTo(0f)
        } else {
            if (skipNextTabCrossfade) {
                withFrameNanos { }
                skipNextTabCrossfade = false
            }
            infoBackProgress.snapTo(0f)
            infoBackExit.snapTo(0f)
        }
    }
    LaunchedEffect(activeSheet) {
        if (activeSheet != null) {
            sheetBackProgress.snapTo(0f)
        } else {
            delay(240)
            if (activeSheetState.value == null) {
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

    // Predictive back for open bottom sheets.
    PredictiveBackHandler(enabled = activeSheet != null) { progressFlow ->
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

    // Predictive back for exiting multi-select mode.
    PredictiveBackHandler(enabled = selectedIds.isNotEmpty() && activeSheet == null) { progressFlow ->
        try {
            progressFlow.collect { }
            selectedIds = emptySet()
        } catch (_: CancellationException) {
        }
    }

    // Predictive back from Settings (Tab 1) back to Codes (Tab 0).
    PredictiveBackHandler(enabled = tab == 1 && activeSheet == null) { progressFlow ->
        try {
            progressFlow.collect { event ->
                infoBackEdge = event.swipeEdge
                infoBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            coroutineScope {
                launch {
                    infoBackProgress.animateTo(1f, tween(durationMillis = 140))
                }
                launch {
                    infoBackExit.animateTo(1f, tween(durationMillis = 140))
                }
            }
            skipNextTabCrossfade = true
            UiBridge.showTab(0)
        } catch (_: CancellationException) {
            infoBackExit.snapTo(0f)
            infoBackProgress.animateTo(
                0f,
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    // Root-level long-press drag gesture so dragging past the LazyColumn bounds never drops.
    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.page)
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        if (UiBridge.tab.intValue == 0 &&
                            activeSheetState.value == null &&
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
        // Main page content (edge-to-edge behind the floating dock)
        Crossfade(
            targetState = tab,
            animationSpec = tween(durationMillis = if (skipNextTabCrossfade) 0 else 200),
            label = "mainTab",
            modifier = Modifier.fillMaxSize()
        ) { currentTab ->
            val infoProgress = infoBackProgress.value
            val exitProgress = infoBackExit.value
            if (currentTab == 0) {
                CodesPage(
                    selectedIds = selectedIds,
                    onToggleSelect = { id ->
                        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                    },
                    onEnterMultiSelect = { id -> selectedIds = setOf(id) },
                    onClearSelection = { selectedIds = emptySet() },
                    onSelectAll = { allIds ->
                        selectedIds = if (selectedIds.size == allIds.size) emptySet() else allIds
                    },
                    onOpenSheet = { activeSheet = it }
                )
            } else {
                Box(Modifier.fillMaxSize()) {
                    if (infoProgress > 0f || exitProgress > 0f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val s = 0.96f + 0.04f * infoProgress
                                    scaleX = s
                                    scaleY = s
                                }
                        ) {
                            CodesPage(
                                selectedIds = emptySet(),
                                onToggleSelect = {},
                                onEnterMultiSelect = {},
                                onClearSelection = {},
                                onSelectAll = {},
                                onOpenSheet = {}
                            )
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.22f * (1f - infoProgress)))
                            )
                        }
                    }
                    val cornerRadius = (24f * infoProgress).dp
                    val dir = if (infoBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    val shiftPx = with(density) { (28.dp.toPx() * infoProgress + 24.dp.toPx() * exitProgress) } * dir
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val s = 1f - 0.08f * infoProgress
                                scaleX = s
                                scaleY = s
                                translationX = shiftPx
                                alpha = (1f - exitProgress).coerceIn(0f, 1f)
                                shape = RoundedCornerShape(cornerRadius)
                                clip = infoProgress > 0f || exitProgress > 0f
                                shadowElevation = 18f * infoProgress * (1f - exitProgress)
                            }
                            .background(colors.page)
                    ) {
                        SettingsScreen(
                            onOpenFolderManager = { activeSheet = CodesSheet.FOLDERS }
                        )
                    }
                }
            }
        }

        // FlClash floating 62dp pill NavigationDock + circular primary '+' button
        FlFloatingDock(
            selectedTab = tab,
            codesLabel = stringResource(R.string.nav_codes),
            settingsLabel = stringResource(R.string.nav_settings),
            showAdd = tab == 0 && selectedIds.isEmpty() && !UiBridge.drag.fabGone,
            onSelectTab = { UiBridge.showTab(it) },
            onAdd = { activeSheet = CodesSheet.IMPORT },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Floating drag-reorder overlay above the dock
        DragOverlay()

        // FlClash bottom sheets
        CodesSheetOverlay(
            sheet = activeSheet,
            backProgress = sheetBackProgress.value,
            onOpenSheet = { activeSheet = it },
            onDismiss = { activeSheet = null },
            onClearSelection = { selectedIds = emptySet() }
        )
    }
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
    LaunchedEffect(drag.settling) {
        if (drag.settling) {
            // Wait one layout frame so any swap triggered right before release has already
            // updated LazyListState.layoutInfo before we compute the fly-back target.
            withFrameNanos { }
            val startY = drag.baseOffset + drag.dy
            val delta = drag.slotOffset() - startY
            flyBack.snapTo(0f)
            drag.settleProgress = 0f
            flyBack.animateTo(
                delta,
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) {
                drag.settleProgress = if (delta == 0f) {
                    1f
                } else {
                    (flyBack.value / delta).coerceIn(0f, 1f)
                }
            }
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
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onEnterMultiSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: (Set<String>) -> Unit,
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
    val hideCodes = UiBridge.hideCodes.value

    val entries = (UiBridge.host?.entries() ?: emptyList()).filter { it.isSupported() }
    val built = buildRows(
        context, entries, query, sources, folders, types, sortMode, sortDesc, groupMode, collapsed
    )
    val computed = built.rows
    val rowsState = rememberUpdatedState(computed)
    val rowsByKeyState = rememberUpdatedState(computed.associateBy { rowKey(it) })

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

    val listState = rememberLazyListState()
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
                            UiBridge.host?.onBatchDelete(selectedEntries)
                            onClearSelection()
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
                                }
                            )
                        }
                        FlTonalIconButton(
                            iconRes = R.drawable.ic_tools,
                            contentDescription = stringResource(R.string.vault_tools_title),
                            onClick = { onOpenSheet(CodesSheet.VAULT_TOOLS) }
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
                onCancel = { UiBridge.host?.onCancelPendingProbe() }
            )
        }

        if (UiBridge.vaultReadFailed.value) {
            VaultUnreadableView(onClear = { UiBridge.host?.onClearVault() })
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
                    dragVisual.fabGone = false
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
                    val idx = rowsState.value.indexOfFirst { rowKey(it) == dragVisual.activeKey }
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
                itemsIndexed(computed, key = { _, row -> rowKey(row) }) { index, row ->
                    val itemKey = rowKey(row)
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
                                bottom = if (index == computed.lastIndex) 124.dp else 0.dp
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
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onMoveFolder: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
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
        Box(
            modifier = Modifier
                .size(38.dp)
                .flJellyPress(interactionSource = deleteInteraction, pressedScale = 0.90f)
                .clip(CircleShape)
                .background(colors.dangerContainer)
                .clickable(
                    interactionSource = deleteInteraction,
                    indication = null,
                    onClick = onDelete
                )
                .semantics { contentDescription = "" },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = stringResource(R.string.action_delete_selected),
                colorFilter = ColorFilter.tint(colors.danger),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PendingProbeBanner(
    appLabel: String,
    onCancel: () -> Unit
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.warningContainer)
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = stringResource(R.string.probe_waiting_banner, appLabel),
            style = TextStyle(
                color = colors.warning,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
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
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.warning.copy(alpha = 0.16f))
                .clickable(onClick = onCancel)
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
            contains(entry.sourceLabel, token) || contains(entry.sourcePackage, token) ||
            contains(entry.type, token))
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
                    .clip(CircleShape)
                    .clickable { UiBridge.query.value = "" }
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
                val label = e.sourceLabel?.trim().orEmpty()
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
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.primaryContainer)
            .clickable(onClick = onRemove)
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
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.primary)
                .clickable(onClick = onSaveOrder)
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
                .clip(RoundedCornerShape(FlCorners.Pill))
                .clickable(onClick = onSwitchCustom)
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
    onOpenSheet: (CodesSheet) -> Unit,
    onDismiss: () -> Unit,
    onClearSelection: () -> Unit
) {
    var lastSheet by remember { mutableStateOf(sheet) }
    if (sheet != null) {
        lastSheet = sheet
    }
    FlSheetContainer(
        visible = sheet != null,
        backProgress = backProgress,
        onDismiss = onDismiss
    ) {
        when (val s = lastSheet) {
            CodesSheet.SORT -> SortSheetContent(onDismiss)
            CodesSheet.GROUP -> GroupSheetContent(onDismiss)
            CodesSheet.FILTER -> FilterSheetContent(onDismiss)
            CodesSheet.IMPORT -> ImportSheetContent(onDismiss)
            CodesSheet.VAULT_TOOLS -> VaultToolsSheetContent(
                onOpenFolders = { onOpenSheet(CodesSheet.FOLDERS) },
                onDismiss = onDismiss
            )
            CodesSheet.FOLDERS -> FoldersSheetContent(onDismiss)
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
                onDismiss = onDismiss
            )
            null -> Unit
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
                    .clip(RoundedCornerShape(FlCorners.Card))
                    .background(colors.primaryContainer)
                    .clickable {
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
            val label = entry.sourceLabel?.trim().orEmpty()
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

@Composable
private fun ImportSheetContent(onDismiss: () -> Unit) {
    val colors = FlTheme.colors
    val targets = remember { UiBridge.host?.extractTargets() ?: emptyList() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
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

        // Quick import tiles (2x2 tonal grid)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ImportActionTile(
                title = stringResource(R.string.action_scan),
                iconRes = R.drawable.ic_search,
                onClick = {
                    onDismiss()
                    UiBridge.host?.onImportScan()
                },
                modifier = Modifier.weight(1f)
            )
            ImportActionTile(
                title = stringResource(R.string.action_file),
                iconRes = R.drawable.ic_folder,
                onClick = {
                    onDismiss()
                    UiBridge.host?.onImportFile()
                },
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
                    onDismiss()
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

        if (targets.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            BasicText(
                text = stringResource(R.string.action_from_app),
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceSecondary,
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
                targets.forEachIndexed { idx, target ->
                    if (idx > 0) FlSectionDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (target.installed) 1f else 0.50f)
                            .clickable(enabled = target.installed) {
                                onDismiss()
                                UiBridge.host?.onImportFromApp(target.packageName)
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                text = target.label,
                                style = TextStyle(
                                    color = colors.onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!target.installed) {
                                BasicText(
                                    text = stringResource(R.string.app_not_installed),
                                    style = TextStyle(
                                        color = colors.onSurfaceTertiary,
                                        fontSize = 12.sp,
                                        letterSpacing = 0.sp
                                    )
                                )
                            }
                        }
                        Image(
                            painter = painterResource(R.drawable.ic_lsposed),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colors.onSurfaceSecondary),
                            modifier = Modifier.size(16.dp)
                        )
                        if (target.supportsRoot) {
                            Spacer(Modifier.width(6.dp))
                            Image(
                                painter = painterResource(R.drawable.ic_root_hash),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(colors.onSurfaceSecondary),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (target.installed) {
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
            }
        }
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
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(FlCorners.Card))
            .background(colors.block)
            .clickable(onClick = onClick)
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
                UiBridge.host?.onDeduplicateVault()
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
private fun FoldersSheetContent(onDismiss: () -> Unit) {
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FlCorners.Card))
                            .background(colors.block)
                            .clickable {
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
                                .clip(RoundedCornerShape(FlCorners.Pill))
                                .background(colors.dangerContainer)
                                .clickable { UiBridge.host?.onDissolveFolder(name) }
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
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
                UiBridge.host?.onEntryDelete(entry)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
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
                onClick = { toggleCollapse(row.collapseKey) },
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

private fun toggleCollapse(key: String) {
    if (UiBridge.collapsed.contains(key)) {
        UiBridge.collapsed.remove(key)
    } else {
        UiBridge.collapsed.add(key)
    }
}

@Composable
private fun EntryCard(
    entry: TotpEntry,
    now: Long,
    dragVisual: DragVisualState,
    isFloating: Boolean = false,
    inMultiSelect: Boolean,
    isSelected: Boolean,
    isRevealed: Boolean,
    onBodyClick: () -> Unit,
    onBodyLongClick: () -> Unit,
    onHandleTap: () -> Unit
) {
    val colors = FlTheme.colors
    val itemKey = "e:" + entry.id
    val dragging = dragVisual.activeKey == itemKey

    val settle = remember { Animatable(Float.NaN) }
    val pressInteraction = remember { MutableInteractionSource() }
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(pressInteraction) {
        pressInteraction.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press ->
                    pressScale.animateTo(0.97f, tween(95))
                is PressInteraction.Release -> {
                    pressScale.animateTo(1.02f, tween(120))
                    pressScale.animateTo(
                        1f,
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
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
    val cardBg by animateColorAsState(
        targetValue = if (isSelected) {
            colors.primaryContainer.copy(alpha = if (colors.isDark) 0.55f else 0.72f)
        } else {
            colors.card
        },
        animationSpec = tween(200),
        label = "cardBg"
    )
    val highlightBorder by animateColorAsState(
        targetValue = when {
            isSelected -> colors.primary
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.5.dp)
            .alpha(if (dragging && !isFloating) 0f else 1f)
            .graphicsLayer {
                shape = cardShape
                if (dragging && isFloating) {
                    val rest = dragVisual.settleProgress
                    shadowElevation = 20f - 20f * rest
                    val base = 1.03f - 0.03f * rest
                    scaleX = base * pressScale.value
                    scaleY = base * pressScale.value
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
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .align(Alignment.CenterVertically)
                ) {
                    if (inMultiSelect) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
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
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 11.dp, end = 8.dp, top = 12.dp, bottom = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.pinned) {
                            Image(
                                painter = painterResource(R.drawable.ic_pin),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(colors.primary),
                                modifier = Modifier
                                    .size(13.dp)
                                    .padding(end = 3.dp)
                            )
                        }
                        BasicText(
                            text = entry.displayName(),
                            style = TextStyle(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                letterSpacing = 0.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val account = entry.displayAccount()
                    if (account.isNotEmpty() && account != entry.displayName()) {
                        Spacer(Modifier.height(1.dp))
                        BasicText(
                            text = account,
                            style = TextStyle(
                                fontSize = 12.5.sp,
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
                            color = colors.onSurfaceTertiary,
                            letterSpacing = 0.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(
                    modifier = Modifier
                        .widthIn(min = 96.dp)
                        .padding(end = 2.dp, top = 10.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.Center
                ) {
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
                    BasicText(
                        text = display,
                        style = TextStyle(
                            fontSize = codeFontSize(display.length),
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = if (display.length <= 7) 0.6.sp else 0.2.sp,
                            color = if (hidden) colors.onSurfaceTertiary else codeColor,
                            textAlign = TextAlign.End
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier.height(18.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Crossfade(
                            targetState = copied,
                            animationSpec = tween(220),
                            label = "copiedBadge"
                        ) { isCopied ->
                            Box(
                                modifier = Modifier.height(18.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (isCopied) {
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
                                            .clip(RoundedCornerShape(FlCorners.Pill))
                                            .background(colors.primaryContainer)
                                            .padding(horizontal = 7.dp, vertical = 1.dp)
                                    )
                                } else if (hidden) {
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
                                } else if (isTimed) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        BasicText(
                                            text = "${seconds}s",
                                            style = TextStyle(
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.sp,
                                                fontWeight = if (urgent) FontWeight.Bold else FontWeight.Medium,
                                                color = if (urgent) colors.danger else colors.onSurfaceSecondary,
                                                letterSpacing = 0.sp
                                            ),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        if (showNextCode && nextFormatted.isNotEmpty()) {
                                            BasicText(
                                                text = " · ",
                                                style = TextStyle(
                                                    fontSize = 11.5.sp,
                                                    lineHeight = 15.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = colors.onSurfaceTertiary,
                                                    letterSpacing = 0.sp
                                                ),
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            BasicText(
                                                text = nextFormatted,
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
                                }
                            }
                        }
                    }
                }
            }
            DragHandle(
                entry = entry,
                reorderEnabled = UiBridge.sortMode.value == UiBridge.SORT_CUSTOM && !inMultiSelect,
                onTap = onHandleTap,
                modifier = Modifier.width(40.dp).fillMaxHeight()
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
            animated.snapTo(targetProgress)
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
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (UiBridge.drag.activeKey != null) {
                            continue
                        }
                        val tapped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var up = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                when {
                                    change == null || !change.pressed -> {
                                        up = true
                                        break
                                    }
                                    change.isConsumed -> break
                                }
                            }
                            up
                        }
                        if (tapped == true) {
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
                .flJellyPress(interactionSource = clearInteraction, pressedScale = 0.92f)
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
