package io.blockman.totpull.ui

import android.app.Activity
import android.content.Context
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import io.blockman.totpull.R
import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// One row in the codes list: either a section header or one entry card.
// ---------------------------------------------------------------------------

private sealed class CodesRow

/**
 * One section header. [key] is the source package or the folder name. [collapseKey] is
 * mode-prefixed so folding a source does not also fold a folder of the same text.
 * Long-press opens the source editor or the folder rename dialog.
 */
private class HeaderRow(
    val key: String,
    val collapseKey: String,
    val title: String,
    val count: Int,
    val collapsed: Boolean,
    val folder: Boolean
) : CodesRow()

/** One code card. */
private class EntryRow(val entry: TotpEntry) : CodesRow()

/** Result of computing the visible rows plus the total matched entry count. */
private class BuiltList(
    val rows: List<CodesRow>,
    val matchedCount: Int,
    val headerCollapseKeys: List<String>
)

private enum class CodesSheet { SORT, GROUP, FILTER }

/**
 * One uniform card tone for every card: a neutral, slightly cool surface that exists
 * only to lift the cards off the page background - light theme reads as clean white
 * cards on grey, dark theme as charcoal-blue cards on near-black.
 */
private fun cardTint(dark: Boolean): Color {
    return Color.hsl(215f, if (dark) 0.14f else 0.30f, if (dark) 0.16f else 0.98f)
}

private fun sheetSurface(dark: Boolean): Color {
    return if (dark) Color(0xFF1A1D22) else Color(0xFFFCFDFF)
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
    val dark = isSystemInDarkTheme()
    MiuixTheme(
        colors = if (dark) darkColorScheme() else lightColorScheme(),
        content = content
    )
}

// ---------------------------------------------------------------------------
// Root: one page at a time over a two-tab bottom bar + modal sheets overlay.
// ---------------------------------------------------------------------------

@Composable
fun MainScreen() {
    val tab = UiBridge.tab.intValue
    var activeSheet by remember { mutableStateOf<CodesSheet?>(null) }
    val activeSheetState = rememberUpdatedState(activeSheet)

    LaunchedEffect(tab) {
        UiBridge.host?.onTabChanged(tab)
        if (tab != 0) {
            activeSheet = null
        }
    }
    val copiedId = UiBridge.copiedId.value
    LaunchedEffect(copiedId) {
        if (copiedId != null) {
            delay(1300)
            UiBridge.clearCopied(copiedId)
        }
    }

    BackHandler(enabled = activeSheet != null) {
        activeSheet = null
    }

    // The long-press drag gesture lives on the ROOT, not on the LazyColumn: hit-testing
    // ends at the list's bounds, so a finger that wanders onto the bottom bar or past
    // the viewport used to starve the gesture and drop the card mid-drag.
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        if (UiBridge.tab.intValue == 0 && activeSheetState.value == null) {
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
        Column(
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.background)
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (tab == 0) {
                    CodesPage(onOpenSheet = { activeSheet = it })
                } else {
                    InfoPageHost()
                }
            }
            BottomNav(selected = tab) { UiBridge.showTab(it) }
        }

        // The dragged card floats here - above the bottom bar and outside the list's
        // clip, so it stays visible wherever the finger goes.
        DragOverlay()

        // Above the overlay on purpose: the floating card passes UNDER the + button.
        if (tab == 0) {
            AddFab(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 85.dp)
            )
        }

        // Native Compose bottom sheets for Sort, Group, and Filter.
        CodesSheetOverlay(
            sheet = activeSheet,
            onDismiss = { activeSheet = null }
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
                .padding(start = 14.dp, end = 14.dp, top = drag.overlayTopPad)
        ) {
            EntryCard(entry, now, drag, isFloating = true)
        }
    }
}

// ---------------------------------------------------------------------------
// Codes page
// ---------------------------------------------------------------------------

@Composable
private fun CodesPage(onOpenSheet: (CodesSheet) -> Unit) {
    val context = LocalContext.current

    UiBridge.dataVersion.intValue
    val query = UiBridge.query.value.trim().lowercase(Locale.ROOT)
    val sources = UiBridge.filterSources.value
    val folders = UiBridge.filterFolders.value
    val types = UiBridge.filterTypes.value
    val sortMode = UiBridge.sortMode.value
    val sortDesc = UiBridge.sortDescending.value
    val groupMode = UiBridge.groupMode.value
    val collapsed = UiBridge.collapsed.toSet()

    val entries = (UiBridge.host?.entries() ?: emptyList()).filter { it.isSupported() }
    val built = buildRows(
        context, entries, query, sources, folders, types, sortMode, sortDesc, groupMode, collapsed
    )
    val computed = built.rows
    val rowsState = rememberUpdatedState(computed)
    val rowsByKeyState = rememberUpdatedState(computed.associateBy { rowKey(it) })

    // Live countdown: codes and progress bars repaint twice a second.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            now = System.currentTimeMillis()
        }
    }

    val listState = rememberLazyListState()
    val dragVisual = UiBridge.drag
    val density = LocalDensity.current
    val handleZone = with(density) { 54.dp.toPx() }

    val allCollapsed = built.headerCollapseKeys.isNotEmpty() &&
        built.headerCollapseKeys.all { it in collapsed }

    Column(Modifier.fillMaxSize()) {
        // Header row: title + subtitle grouped cleanly on the left; collapse-all toggle on the right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.nav_codes),
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle(context, entries, built.matchedCount, groupMode),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (groupMode != UiBridge.GROUP_NONE && built.headerCollapseKeys.size > 1) {
                CollapseAllButton(
                    allCollapsed = allCollapsed,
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
        }

        // Integrated search capsule + single-row horizontal sort/group/filter strip.
        SearchCapsule()
        QuickControlStrip(
            entries = entries,
            onOpenSort = { onOpenSheet(CodesSheet.SORT) },
            onOpenGroup = { onOpenSheet(CodesSheet.GROUP) },
            onOpenFilter = { onOpenSheet(CodesSheet.FILTER) }
        )

        if (computed.isEmpty()) {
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

            val haptics = LocalHapticFeedback.current

            val checkSwap: (Float) -> Unit = checkSwap@{ rawY ->
                if (sortMode != UiBridge.SORT_CUSTOM) {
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
                if (dragVisual.settling) {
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
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    dragVisual.activeKey = "e:" + row.entry.id
                    dragVisual.dy = 0f
                    dragVisual.baseOffset = info!!.offset.toFloat()
                    dragVisual.lastFingerY = listY
                    dragVisual.overlayEntry = row.entry
                    dragVisual.fabGone = true
                    // Every EntryRow has 0dp top wrapper padding (the static top anchor provides
                    // the list's 4dp top inset), so the overlay never mismatches on index-0 swaps.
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
                // when the first real card swaps positions in flat mode, and provides uniform
                // top spacing so every EntryRow has 0dp top padding.
                item(key = "__top_anchor__") {
                    Spacer(Modifier.height(4.dp))
                }
                itemsIndexed(computed, key = { _, row -> rowKey(row) }) { index, row ->
                    val itemKey = rowKey(row)
                    val dragging = dragVisual.activeKey == itemKey
                    val topPad = if (row is HeaderRow && index > 0) 10.dp else 0.dp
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
                                start = 14.dp,
                                end = 14.dp,
                                top = topPad,
                                bottom = if (index == computed.lastIndex) 112.dp else 0.dp
                            )
                    ) {
                        when (row) {
                            is HeaderRow -> GroupHeader(row)
                            is EntryRow -> EntryCard(row.entry, now, dragVisual)
                        }
                    }
                }
            }
        }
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
// Header controls: Collapse-all button, integrated search capsule, quick strip
// ---------------------------------------------------------------------------

@Composable
private fun CollapseAllButton(allCollapsed: Boolean, onClick: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val desc = stringResource(if (allCollapsed) R.string.expand_all else R.string.collapse_all)
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(cardTint(dark))
            .border(
                width = 0.5.dp,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.12f else 0.08f),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(
                if (allCollapsed) R.drawable.ic_unfold_more else R.drawable.ic_unfold_less
            ),
            contentDescription = null,
            colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.65f)),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SearchCapsule() {
    val query = UiBridge.query.value
    val dark = isSystemInDarkTheme()
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (focused) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.11f else 0.08f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(44.dp)
            .clip(shape)
            .background(cardTint(dark))
            .border(if (focused) 1.2.dp else 0.8.dp, borderColor, shape)
            .padding(start = 13.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            colorFilter = ColorFilter.tint(
                if (focused) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                }
            ),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(9.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_hint),
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.42f),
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
                    color = MiuixTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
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
                    colorFilter = ColorFilter.tint(
                        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    ),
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

    // Pre-build source label lookup for removable active filter chips.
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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ControlChip(
            text = sortText,
            iconRes = R.drawable.ic_sort,
            active = sortMode != UiBridge.SORT_CUSTOM,
            description = stringResource(R.string.sort_sheet_title),
            onClick = onOpenSort
        )
        ControlChip(
            text = groupText,
            iconRes = R.drawable.ic_group,
            active = groupMode != UiBridge.GROUP_SOURCE,
            description = stringResource(R.string.group_by),
            onClick = onOpenGroup
        )
        ControlChip(
            text = if (structuredCount > 0) {
                stringResource(R.string.filter_chip_active, structuredCount)
            } else {
                stringResource(R.string.filter_chip_idle)
            },
            iconRes = R.drawable.ic_filter,
            active = structuredCount > 0,
            description = stringResource(R.string.filter_title),
            onClick = onOpenFilter
        )

        // Inline dismissible pills for every active filter so users can clear one in a tap.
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
            Text(
                text = stringResource(R.string.filter_reset),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { UiBridge.clearFilters() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ControlChip(
    text: String,
    iconRes: Int,
    active: Boolean,
    onClick: () -> Unit,
    description: String? = null
) {
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(16.dp)
    val bgColor = if (active) {
        MiuixTheme.colorScheme.primary.copy(alpha = if (dark) 0.22f else 0.12f)
    } else {
        cardTint(dark)
    }
    val borderColor = if (active) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.12f else 0.09f)
    }
    val fgColor = if (active) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    }
    Row(
        Modifier
            .clip(shape)
            .background(bgColor)
            .border(0.8.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .semantics { if (description != null) contentDescription = description }
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(fgColor),
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1
        )
    }
}

@Composable
private fun ActiveFilterPill(label: String, onRemove: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(16.dp)
    val primary = MiuixTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(shape)
            .background(primary.copy(alpha = if (dark) 0.20f else 0.10f))
            .clickable(onClick = onRemove)
            .padding(start = 10.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = primary,
            maxLines = 1
        )
        Spacer(Modifier.width(4.dp))
        Image(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = null,
            colorFilter = ColorFilter.tint(primary.copy(alpha = 0.8f)),
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun SortStatusBanner(
    onSaveOrder: () -> Unit,
    onSwitchCustom: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val primary = MiuixTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(primary.copy(alpha = if (dark) 0.16f else 0.08f))
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.sort_banner_text),
            fontSize = 12.sp,
            color = primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.sort_banner_save),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = primary,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(primary.copy(alpha = if (dark) 0.22f else 0.12f))
                .clickable(onClick = onSaveOrder)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.sort_banner_custom),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onSwitchCustom)
                .padding(horizontal = 6.dp, vertical = 4.dp)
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
// Native Compose bottom sheets: Sort, Group, Filter
// ---------------------------------------------------------------------------

@Composable
private fun CodesSheetOverlay(
    sheet: CodesSheet?,
    onDismiss: () -> Unit
) {
    val visible = sheet != null
    // Remember last non-null sheet so exit slide animation keeps its content while sliding out.
    var lastSheet by remember { mutableStateOf(sheet) }
    if (sheet != null) {
        lastSheet = sheet
    }
    val dark = isSystemInDarkTheme()

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (dark) 0.58f else 0.36f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(160)
            ),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(sheetSurface(dark))
                    .border(
                        width = 0.5.dp,
                        color = MiuixTheme.colorScheme.onSurface.copy(
                            alpha = if (dark) 0.14f else 0.08f
                        ),
                        shape = shape
                    )
                    // Consume background taps so touching inside the sheet never dismisses it.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(top = 10.dp, bottom = 22.dp)
            ) {
                // Drag indicator pill
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.18f))
                )
                Spacer(Modifier.height(12.dp))
                when (lastSheet) {
                    CodesSheet.SORT -> SortSheetContent(onDismiss)
                    CodesSheet.GROUP -> GroupSheetContent(onDismiss)
                    CodesSheet.FILTER -> FilterSheetContent(onDismiss)
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun SortSheetContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val currentMode = UiBridge.sortMode.value
    val descending = UiBridge.sortDescending.value
    val primary = MiuixTheme.colorScheme.primary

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
        Text(
            text = stringResource(R.string.sort_sheet_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (currentMode != UiBridge.SORT_CUSTOM) {
            val dirText = if (descending) {
                "↓ " + stringResource(R.string.sort_desc)
            } else {
                "↑ " + stringResource(R.string.sort_asc)
            }
            Text(
                text = dirText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(primary.copy(alpha = if (dark) 0.22f else 0.12f))
                    .clickable {
                        val flipped = !descending
                        UiBridge.setSortDescending(flipped)
                        ListPrefs.setSortDescending(context, flipped)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(primary.copy(alpha = if (dark) 0.18f else 0.09f))
                    .clickable {
                        UiBridge.host?.applyDisplayedOrder()
                        onDismiss()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    text = stringResource(R.string.apply_order),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.apply_order_hint),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                )
            }
        }
    }
}

@Composable
private fun GroupSheetContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val currentGroup = UiBridge.groupMode.value

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Text(
            text = stringResource(R.string.group_by),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = stringResource(R.string.group_by_hint),
            fontSize = 12.5.sp,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.55f)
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
    UiBridge.dataVersion.intValue
    val entries = (UiBridge.host?.entries() ?: emptyList()).filter { it.isSupported() }
    val selectedSources = UiBridge.filterSources.value
    val selectedFolders = UiBridge.filterFolders.value
    val selectedTypes = UiBridge.filterTypes.value
    val hasAnyFilter = selectedSources.isNotEmpty() || selectedFolders.isNotEmpty() ||
        selectedTypes.isNotEmpty()

    // Count sources with display labels, sorted alphabetically (Local last).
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
        if (!sourceCounts.containsKey(pkg)) {
            sourceCounts[pkg] = 0
        }
    }
    val sourceItems = sourceCounts.entries.map { (pkg, count) ->
        val label = if (pkg.isEmpty()) {
            context.getString(R.string.local_source)
        } else {
            sourceLabels[pkg] ?: pkg
        }
        Triple(pkg, label, count)
    }.sortedWith { a, b ->
        val aLocal = a.first.isEmpty()
        val bLocal = b.first.isEmpty()
        if (aLocal != bLocal) {
            if (aLocal) 1 else -1
        } else {
            a.second.compareTo(b.second, ignoreCase = true)
        }
    }

    // Count folders (only show the Folder filter section when at least one folder exists or is selected).
    val folderCounts = LinkedHashMap<String, Int>()
    var hasNamedFolder = false
    for (entry in entries) {
        val folder = entry.group?.trim().orEmpty()
        if (folder.isNotEmpty()) {
            hasNamedFolder = true
        }
        folderCounts[folder] = (folderCounts[folder] ?: 0) + 1
    }
    for (folder in selectedFolders) {
        if (!folderCounts.containsKey(folder)) {
            folderCounts[folder] = 0
        }
    }
    val showFolders = hasNamedFolder || selectedFolders.isNotEmpty()
    val folderItems = if (showFolders) {
        folderCounts.entries.map { (folder, count) ->
            val label = if (folder.isEmpty()) context.getString(R.string.ungrouped) else folder
            Triple(folder, label, count)
        }.sortedWith { a, b ->
            val aEmpty = a.first.isEmpty()
            val bEmpty = b.first.isEmpty()
            if (aEmpty != bEmpty) {
                if (aEmpty) 1 else -1
            } else {
                a.second.compareTo(b.second, ignoreCase = true)
            }
        }
    } else {
        emptyList()
    }

    // Count supported OTP types only (dead "other" type removed).
    val typeCandidates = listOf(
        TotpEntry.TYPE_TOTP to stringResource(R.string.filter_type_totp),
        TotpEntry.TYPE_HOTP to stringResource(R.string.filter_type_hotp),
        TotpEntry.TYPE_STEAM to stringResource(R.string.filter_type_steam)
    )
    val typeItems = typeCandidates.mapNotNull { (type, label) ->
        val count = entries.count { typeMatches(it, type) }
        if (count > 0 || type in selectedTypes) Triple(type, label, count) else null
    }

    // Header row
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.filter_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.filter_multi_hint),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.52f)
            )
        }
        if (hasAnyFilter) {
            Text(
                text = stringResource(R.string.filter_reset),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        UiBridge.setFilterSources(emptySet())
                        UiBridge.setFilterFolders(emptySet())
                        UiBridge.setFilterTypes(emptySet())
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = stringResource(R.string.filter_done),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(MiuixTheme.colorScheme.primary)
                .clickable(onClick = onDismiss)
                .padding(horizontal = 14.dp, vertical = 6.dp)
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
                        SelectableFilterChip(
                            label = label,
                            count = count,
                            selected = selected,
                            onClick = {
                                val next = if (selected) {
                                    selectedSources - pkg
                                } else {
                                    selectedSources + pkg
                                }
                                UiBridge.setFilterSources(next)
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
                        SelectableFilterChip(
                            label = label,
                            count = count,
                            selected = selected,
                            onClick = {
                                val next = if (selected) {
                                    selectedFolders - folder
                                } else {
                                    selectedFolders + folder
                                }
                                UiBridge.setFilterFolders(next)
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
                        SelectableFilterChip(
                            label = label,
                            count = count,
                            selected = selected,
                            onClick = {
                                val next = if (selected) {
                                    selectedTypes - type
                                } else {
                                    selectedTypes + type
                                }
                                UiBridge.setFilterTypes(next)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SelectableFilterChip(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val primary = MiuixTheme.colorScheme.primary
    val shape = RoundedCornerShape(12.dp)
    val bg = if (selected) {
        primary.copy(alpha = if (dark) 0.24f else 0.13f)
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.08f else 0.05f)
    }
    val border = if (selected) {
        primary.copy(alpha = 0.55f)
    } else {
        Color.Transparent
    }
    val fg = if (selected) primary else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.82f)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = 1
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = count.toString(),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = fg.copy(alpha = 0.65f)
        )
    }
}

@Composable
private fun SheetOptionRow(
    label: String,
    selected: Boolean,
    trailingText: String? = null,
    onClick: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val primary = MiuixTheme.colorScheme.primary
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) {
                    primary.copy(alpha = if (dark) 0.18f else 0.10f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) primary else MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = primary,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
        if (selected) {
            Image(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                colorFilter = ColorFilter.tint(primary),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Group header & Entry card
// ---------------------------------------------------------------------------

@Composable
private fun GroupHeader(row: HeaderRow) {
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
            colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.48f)),
            modifier = Modifier
                .size(17.dp)
                .graphicsLayer { rotationZ = rotation }
        )
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = row.count.toString(),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.62f),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.07f))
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

/**
 * The card body: issuer badge + flexible issuer/account/meta column on the left, compact
 * wrap-content code/countdown column on the right so long accounts are not prematurely cut off,
 * and the action/drag handle as a sibling so body taps never bleed into the handle.
 */
@Composable
private fun EntryCard(
    entry: TotpEntry,
    now: Long,
    dragVisual: DragVisualState,
    isFloating: Boolean = false
) {
    val itemKey = "e:" + entry.id
    val dragging = dragVisual.activeKey == itemKey

    val settle = remember { Animatable(Float.NaN) }
    val pressInteraction = remember { MutableInteractionSource() }
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(pressInteraction) {
        pressInteraction.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press ->
                    pressScale.animateTo(0.965f, tween(95))
                is PressInteraction.Release -> {
                    pressScale.animateTo(1.025f, tween(120))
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
    val dark = isSystemInDarkTheme()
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
    val cardBorderColor by animateColorAsState(
        targetValue = if (copied) {
            MiuixTheme.colorScheme.primary.copy(alpha = 0.50f)
        } else {
            MiuixTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.10f else 0.07f)
        },
        animationSpec = tween(240),
        label = "cardBorder"
    )
    val codeColor by animateColorAsState(
        targetValue = if (copied) {
            MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurface
        },
        animationSpec = tween(240),
        label = "codeColor"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.5.dp)
            .alpha(if (dragging && !isFloating) 0f else 1f)
            .graphicsLayer {
                shape = RoundedCornerShape(16.dp)
                if (dragging && isFloating) {
                    val rest = dragVisual.settleProgress
                    shadowElevation = 22f - 18f * rest
                    val base = 1.03f - 0.03f * rest
                    scaleX = base * pressScale.value
                    scaleY = base * pressScale.value
                } else {
                    shadowElevation = if (dragging) 22f else if (dark) 0f else 3f
                    translationY = if (settle.value.isNaN()) 0f else settle.value
                    scaleX = pressScale.value
                    scaleY = pressScale.value
                }
            }
            .border(
                width = if (copied) 1.dp else 0.6.dp,
                color = cardBorderColor,
                shape = RoundedCornerShape(16.dp)
            ),
        cornerRadius = 16.dp,
        colors = CardDefaults.defaultColors(color = cardTint(dark))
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
                        enabled = !dragging,
                        onClick = { UiBridge.host?.onEntryTap(entry) },
                        onLongClick = { UiBridge.host?.onEntryEdit(entry) }
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IssuerBadge(
                    entry = entry,
                    dark = dark,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .align(Alignment.CenterVertically)
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 11.dp, end = 8.dp, top = 11.dp, bottom = 10.dp)
                ) {
                    Text(
                        text = entry.displayName(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val account = entry.displayAccount()
                    if (account.isNotEmpty() && account != entry.displayName()) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = account,
                            fontSize = 12.5.sp,
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = metaLine(entry, UiBridge.groupMode.value),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.44f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(
                    modifier = Modifier
                        .widthIn(min = 92.dp)
                        .padding(end = 2.dp, top = 10.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.Center
                ) {
                    val raw = if (entry.isSupported()) TotpGenerator.generate(entry) else ""
                    val display = if (raw.isEmpty()) {
                        "----"
                    } else {
                        TotpGenerator.format(raw, entry.isSteam())
                    }
                    BasicText(
                        text = display,
                        style = TextStyle(
                            fontSize = codeFontSize(display.length),
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = if (display.length <= 7) 0.6.sp else 0.2.sp,
                            color = codeColor,
                            textAlign = TextAlign.End
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(Modifier.height(3.dp))
                    Crossfade(
                        targetState = copied,
                        animationSpec = tween(220),
                        label = "copiedBadge"
                    ) { isCopied ->
                        if (isCopied) {
                            Text(
                                text = stringResource(R.string.copied_badge),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        MiuixTheme.colorScheme.primary.copy(
                                            alpha = if (dark) 0.22f else 0.12f
                                        )
                                    )
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        } else if (entry.isSupported() && !entry.isHotp()) {
                            val seconds = TotpGenerator.secondsLeft(entry.period, now)
                            val urgent = seconds <= 5 && entry.period > 5
                            val danger = Color(
                                ContextCompat.getColor(LocalContext.current, R.color.danger)
                            )
                            Text(
                                text = "${seconds}s",
                                fontSize = 11.5.sp,
                                fontWeight = if (urgent) FontWeight.Bold else FontWeight.Medium,
                                color = if (urgent) {
                                    danger
                                } else {
                                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                }
                            )
                        }
                    }
                }
            }
            DragHandle(
                entry = entry,
                reorderEnabled = UiBridge.sortMode.value == UiBridge.SORT_CUSTOM,
                modifier = Modifier.width(40.dp).fillMaxHeight()
            )
        }
        if (entry.isSupported() && !entry.isHotp()) {
            SmoothCountdownBar(entry = entry, now = now)
        }
    }
}

@Composable
private fun SmoothCountdownBar(entry: TotpEntry, now: Long) {
    val seconds = TotpGenerator.secondsLeft(entry.period, now)
    val urgent = seconds <= 5 && entry.period > 5
    val targetProgress = (TotpGenerator.progressLeft(entry.period, now) / 1000f).coerceIn(0f, 1f)
    val animated = remember(entry.id) { Animatable(targetProgress) }
    LaunchedEffect(targetProgress) {
        if (targetProgress > animated.value + 0.05f) {
            // Period rolled over: snap immediately to full without rewinding across the bar.
            animated.snapTo(targetProgress)
        } else {
            animated.animateTo(
                targetValue = targetProgress,
                animationSpec = tween(durationMillis = 480, easing = LinearEasing)
            )
        }
    }
    val danger = Color(ContextCompat.getColor(LocalContext.current, R.color.danger))
    val fillColor = if (urgent) danger else MiuixTheme.colorScheme.primary
    val trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Canvas(
        Modifier
            .padding(start = 12.dp, end = 12.dp, bottom = 9.dp)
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

/** Balanced monospace code sizes that stay crisp without crowding the account column. */
private fun codeFontSize(length: Int): androidx.compose.ui.unit.TextUnit = when {
    length <= 6 -> 24.sp
    length == 7 -> 21.sp
    length == 8 -> 19.sp
    else -> 17.sp
}

/**
 * Secondary metadata line: keeps technical parameters concise and appends whichever
 * grouping dimension is not already shown in the section header.
 */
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
            if (source.isNotEmpty()) {
                sb.append(" · ").append(source)
            }
        }
        UiBridge.GROUP_NONE -> {
            if (folder.isNotEmpty()) {
                sb.append(" · ").append(folder)
            } else if (source.isNotEmpty()) {
                sb.append(" · ").append(source)
            }
        }
        else -> {
            if (folder.isNotEmpty()) {
                sb.append(" · ").append(folder)
            }
        }
    }
    return sb.toString()
}

@Composable
private fun IssuerBadge(entry: TotpEntry, dark: Boolean, modifier: Modifier = Modifier) {
    val label = entry.displayName()
    val seed = entry.issuer?.ifEmpty { entry.name } ?: label
    val hue = badgeHue(seed)
    val bgColor = if (dark) {
        Color.hsl(hue, 0.40f, 0.24f)
    } else {
        Color.hsl(hue, 0.62f, 0.91f)
    }
    val fgColor = if (dark) {
        Color.hsl(hue, 0.78f, 0.76f)
    } else {
        Color.hsl(hue, 0.62f, 0.34f)
    }
    Box(
        modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = badgeLetter(label),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1
        )
    }
}

private fun badgeLetter(label: String): String {
    val trimmed = label.trim()
    if (trimmed.isEmpty()) {
        return "?"
    }
    val count = Character.charCount(trimmed.codePointAt(0))
    return trimmed.substring(0, count).uppercase(Locale.ROOT)
}

/** Same issuer keeps the same hue, so a long list can be scanned by color. */
private fun badgeHue(seed: String?): Float {
    val key = seed?.lowercase(Locale.ROOT).orEmpty().ifEmpty { "?" }
    return ((key.hashCode().toLong() and 0x7fffffffL) % 360L).toFloat()
}

// ---------------------------------------------------------------------------
// Handle: tap = share menu; long-press drag lives on the root gesture.
// Shows drag bars in custom order and a crisp 3-dot icon while auto-sorted.
// ---------------------------------------------------------------------------

@Composable
private fun DragHandle(entry: TotpEntry, reorderEnabled: Boolean, modifier: Modifier) {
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
                            UiBridge.host?.onEntryShareMenu(entry)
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
            colorFilter = ColorFilter.tint(
                MiuixTheme.colorScheme.onSurface.copy(alpha = 0.42f)
            ),
            modifier = Modifier.size(19.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// Empty state, FAB, bottom navigation
// ---------------------------------------------------------------------------

@Composable
private fun EmptyView(filtering: Boolean, onResetFilters: () -> Unit) {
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
            colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.30f)),
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(
                if (filtering) R.string.empty_filtered_title else R.string.empty_title
            ),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (filtering) R.string.empty_filtered_hint else R.string.empty_hint
            ),
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.50f),
            textAlign = TextAlign.Center
        )
        if (filtering) {
            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.filter_reset_all),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(MiuixTheme.colorScheme.primary)
                    .clickable(onClick = onResetFilters)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun AddFab(modifier: Modifier) {
    val drag = UiBridge.drag
    val gone = drag.fabGone
    val locked = drag.activeKey != null || drag.settling
    val scale = remember { Animatable(1f) }
    val fabInteraction = remember { MutableInteractionSource() }
    val pressScale = remember { Animatable(1f) }
    LaunchedEffect(fabInteraction) {
        fabInteraction.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press ->
                    pressScale.animateTo(0.9f, tween(100))
                is PressInteraction.Release -> {
                    pressScale.animateTo(1.06f, tween(130))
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
    LaunchedEffect(gone) {
        when {
            gone && scale.value > 0f ->
                scale.animateTo(0f, tween(150))
            !gone && scale.value < 1f ->
                scale.animateTo(
                    1f,
                    spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
        }
    }
    Box(
        modifier = modifier
            .size(56.dp)
            .graphicsLayer {
                val s = scale.value * pressScale.value
                scaleX = s
                scaleY = s
                alpha = if (s < 0.05f) 0f else 1f
                shape = CircleShape
                shadowElevation = 14f * s
            }
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.primary)
            .clickable(
                interactionSource = fabInteraction,
                indication = LocalIndication.current,
                enabled = !locked
            ) { UiBridge.host?.onAdd() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "+",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun BottomNav(selected: Int, onSelect: (Int) -> Unit) {
    val dark = isSystemInDarkTheme()
    val navBg = Color(ContextCompat.getColor(LocalContext.current, R.color.nav_bg))
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(
                    MiuixTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.10f else 0.08f)
                )
        )
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(navBg)
                .padding(horizontal = 20.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavTab(
                stringResource(R.string.nav_codes),
                R.drawable.ic_nav_codes,
                selected == 0,
                Modifier.weight(1f)
            ) { onSelect(0) }
            NavTab(
                stringResource(R.string.nav_info),
                R.drawable.ic_nav_info,
                selected == 1,
                Modifier.weight(1f)
            ) { onSelect(1) }
        }
    }
}

@Composable
private fun NavTab(
    label: String,
    iconRes: Int,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val dark = isSystemInDarkTheme()
    val primary = MiuixTheme.colorScheme.primary
    val tint by animateColorAsState(
        targetValue = if (active) {
            primary
        } else {
            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.50f)
        },
        animationSpec = tween(200),
        label = "navTint"
    )
    val pillBg by animateColorAsState(
        targetValue = if (active) {
            primary.copy(alpha = if (dark) 0.18f else 0.11f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(200),
        label = "navPill"
    )
    val pillBorder by animateColorAsState(
        targetValue = if (active) {
            primary.copy(alpha = if (dark) 0.32f else 0.20f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(200),
        label = "navBorder"
    )
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(shape)
            .background(pillBg)
            .border(0.6.dp, pillBorder, shape)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = tint
        )
    }
}

// ---------------------------------------------------------------------------
// Info page: the legacy Java view hosted as-is inside Compose.
// ---------------------------------------------------------------------------

@Composable
private fun InfoPageHost() {
    var infoPage by remember { mutableStateOf<InfoPage?>(null) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val view = LayoutInflater.from(ctx).inflate(R.layout.page_info, null, false)
            infoPage = InfoPage(
                ctx as Activity,
                view,
                object : InfoPage.Listener {
                    override fun onRedetect() {
                        UiBridge.host?.onRedetect()
                    }

                    override fun onOpenRootManager() {
                        UiBridge.host?.onOpenRootManager()
                    }

                    override fun onFastPathChanged(enabled: Boolean) {
                        UiBridge.host?.onFastPathChanged(enabled)
                    }

                    override fun onStart() {
                        UiBridge.host?.onSetupStart()
                    }

                    override fun onExportAll() {
                        UiBridge.host?.onExportAll()
                    }

                    override fun onPickLanguage() {
                        UiBridge.host?.onPickLanguage()
                    }
                }
            )
            view
        },
        update = { _ ->
            UiBridge.infoVersion.intValue
            infoPage?.bind(UiBridge.moduleReady.value, UiBridge.setupDone.value)
        }
    )
}
