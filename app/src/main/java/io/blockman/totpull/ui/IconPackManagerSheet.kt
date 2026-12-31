package io.blockman.totpull.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.blockman.totpull.R
import io.blockman.totpull.icons.DownloadProgress
import io.blockman.totpull.icons.DownloadStage
import io.blockman.totpull.icons.IconPackManager
import io.blockman.totpull.icons.IconPackSource
import io.blockman.totpull.icons.UpdateCheckResult
import io.blockman.totpull.icons.UpdateCheckState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Shared state between the Icon packs L3 subpage and root-level overlays in [SettingsScreen]. */
@Stable
internal class IconPackManagerState(
    private val context: Context,
    private val scope: CoroutineScope
) {
    var listEpoch by mutableIntStateOf(0)
    var installed by mutableStateOf<List<IconPackManager.PackMeta>>(emptyList())
    var displayOrder by mutableStateOf<List<String>>(emptyList())
    var isDragging by mutableStateOf(false)

    val packCheckResults = mutableStateMapOf<String, UpdateCheckResult>()
    var bulkChecking by mutableStateOf(false)
    var activeSourceId by mutableStateOf<String?>(null)
    var downloadProgress by mutableStateOf(DownloadProgress())

    var showAddSheet by mutableStateOf(false)
    var displayedAddSheet by mutableStateOf(false)
    var addSheetBackProgress by mutableFloatStateOf(0f)
    var addSheetCover by mutableFloatStateOf(0f)

    var menuPackId by mutableStateOf<String?>(null)
    var menuMetaSnapshot by mutableStateOf<IconPackManager.PackMeta?>(null)
    var menuExpanded by mutableStateOf(false)
    var menuAnimating by mutableStateOf(false)
    var menuAnchorRect by mutableStateOf<Rect?>(null)
    private var menuAnchorCoords: LayoutCoordinates? = null

    val downloading: Boolean
        get() = downloadProgress.stage != DownloadStage.IDLE

    val onlineInstalled: Boolean
        get() = installed.any { it.sourceId.isNotBlank() }

    val orderedPacks: List<IconPackManager.PackMeta>
        get() = displayOrder.mapNotNull { id -> installed.find { it.id == id } }

    val blockingBack: Boolean
        get() = showAddSheet || displayedAddSheet || menuExpanded

    fun syncInstalled(packVersion: Int) {
        @Suppress("UNUSED_VARIABLE")
        val v = packVersion
        val fresh = IconPackManager.installedPacks(context)
        installed = fresh
        if (!isDragging) {
            val freshIds = fresh.map { it.id }
            if (freshIds != displayOrder ||
                displayOrder.count { id -> fresh.any { it.id == id } } != fresh.size
            ) {
                displayOrder = freshIds
            }
        }
    }

    fun bumpList() {
        listEpoch++
    }

    fun updateOrder(newIds: List<String>) {
        displayOrder = newIds
    }

    fun commitOrder(newIds: List<String>) {
        displayOrder = newIds
        IconPackManager.reorderPacks(context, newIds)
        bumpList()
    }

    fun openAddSheet() {
        addSheetBackProgress = 0f
        displayedAddSheet = true
        showAddSheet = true
    }

    fun dismissAddSheet() {
        showAddSheet = false
    }

    fun openMenu(
        meta: IconPackManager.PackMeta,
        anchorCoords: LayoutCoordinates?,
        overlayCoords: LayoutCoordinates?
    ) {
        menuAnchorCoords = anchorCoords
        refreshMenuAnchor(overlayCoords)
        menuPackId = meta.id
        menuMetaSnapshot = meta
        menuExpanded = true
    }

    fun refreshMenuAnchor(overlayCoords: LayoutCoordinates?) {
        val anchor = menuAnchorCoords
        if (overlayCoords == null || anchor == null || !overlayCoords.isAttached || !anchor.isAttached) {
            return
        }
        val local = overlayCoords.localPositionOf(anchor, Offset.Zero)
        val width = anchor.size.width.toFloat()
        val height = anchor.size.height.toFloat()
        if (width > 0f && height > 0f) {
            menuAnchorRect = Rect(
                left = local.x,
                top = local.y,
                right = local.x + width,
                bottom = local.y + height
            )
        }
    }

    fun dismissMenu() {
        menuExpanded = false
    }

    fun onMenuVisibilityChanged(visible: Boolean) {
        menuAnimating = visible
        if (!visible && !menuExpanded) {
            menuPackId = null
            menuMetaSnapshot = null
            menuAnchorCoords = null
        }
    }

    fun checkPack(sourceId: String) {
        if (sourceId.isBlank()) return
        packCheckResults[sourceId] = UpdateCheckResult(
            state = UpdateCheckState.CHECKING,
            downloadUrl = ""
        )
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.checkPresetPackUpdate(context, sourceId)
            }
            packCheckResults[sourceId] = result
        }
    }

    fun checkAllOnline() {
        val online = installed.filter { it.sourceId.isNotBlank() }.map { it.sourceId }.distinct()
        if (online.isEmpty() || bulkChecking) return
        bulkChecking = true
        scope.launch {
            try {
                for (sourceId in online) {
                    packCheckResults[sourceId] = UpdateCheckResult(
                        state = UpdateCheckState.CHECKING,
                        downloadUrl = ""
                    )
                    val result = withContext(Dispatchers.IO) {
                        IconPackManager.checkPresetPackUpdate(context, sourceId)
                    }
                    packCheckResults[sourceId] = result
                }
            } finally {
                bulkChecking = false
            }
        }
    }

    fun startDownload(
        sourceId: String,
        onError: ((String) -> Unit)? = null
    ) {
        if (downloading || sourceId.isBlank()) return
        val mainExecutor = context.mainExecutor
        activeSourceId = sourceId
        downloadProgress = DownloadProgress(DownloadStage.DOWNLOADING, 0L, -1L)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.downloadPresetPack(context, sourceId) { progress ->
                    mainExecutor.execute { downloadProgress = progress }
                }
            }
            activeSourceId = null
            downloadProgress = DownloadProgress()
            bumpList()
            when {
                result.ok && result.alreadyUpToDate ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.icon_pack_skip_download),
                        Toast.LENGTH_SHORT
                    ).show()
                result.ok && result.updatedFromVersion.isNotBlank() ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.icon_pack_updated),
                        Toast.LENGTH_SHORT
                    ).show()
                result.ok ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.icon_pack_installed),
                        Toast.LENGTH_SHORT
                    ).show()
                else -> {
                    val msg = context.getString(R.string.icon_pack_download_failed)
                    onError?.invoke(msg)
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun removePack(meta: IconPackManager.PackMeta) {
        IconPackManager.removePack(context, meta.id)
        packCheckResults.remove(meta.id)
        if (meta.sourceId.isNotBlank()) {
            packCheckResults.remove(meta.sourceId)
        }
        bumpList()
        Toast.makeText(
            context,
            context.getString(R.string.icon_pack_removed),
            Toast.LENGTH_SHORT
        ).show()
    }

    fun resetOverlays() {
        showAddSheet = false
        displayedAddSheet = false
        addSheetBackProgress = 0f
        addSheetCover = 0f
        menuExpanded = false
        menuPackId = null
        menuMetaSnapshot = null
        menuAnchorCoords = null
    }
}

@Composable
internal fun rememberIconPackManagerState(): IconPackManagerState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(context) { IconPackManagerState(context, scope) }
    val packVersion = UiBridge.iconPackVersion.intValue
    LaunchedEffect(packVersion, state.listEpoch, state.isDragging) {
        state.syncInstalled(packVersion)
    }
    LaunchedEffect(state.showAddSheet) {
        if (!state.showAddSheet) {
            state.addSheetBackProgress = 0f
            snapshotFlow { state.addSheetCover <= 0.005f }.first { it }
            state.displayedAddSheet = false
        }
    }
    return state
}

/** Full-screen icon pack manager body (Settings Appearance → Icon packs L3 subpage). */
@Composable
internal fun IconPackManagerPage(
    state: IconPackManagerState,
    overlayCoordsProvider: () -> LayoutCoordinates?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        IconPackManagerToolbar(
            showCheckAll = state.onlineInstalled,
            checkAllEnabled = !state.bulkChecking && !state.downloading,
            onCheckAll = { state.checkAllOnline() },
            onAdd = { state.openAddSheet() }
        )
        IconPackInstalledReorderList(
            packs = state.orderedPacks,
            packCheckResults = state.packCheckResults,
            activeSourceId = state.activeSourceId,
            downloadProgress = state.downloadProgress,
            onDragActiveChanged = { active -> state.isDragging = active },
            onReorder = { newOrder -> state.updateOrder(newOrder) },
            onReorderCommit = { ids -> state.commitOrder(ids) },
            onOpenMenu = { meta, anchorCoords ->
                state.openMenu(meta, anchorCoords, overlayCoordsProvider())
            },
            onAddWhenEmpty = { state.openAddSheet() },
            modifier = Modifier.weight(1f)
        )
    }
}

/** Root-level overlays for [IconPackManagerPage] so menu/sheet cover the entire screen. */
@Composable
internal fun IconPackManagerOverlays(
    state: IconPackManagerState,
    enabled: Boolean
) {
    val menuMeta = state.menuMetaSnapshot
        ?: state.menuPackId?.let { id -> state.installed.find { it.id == id } }
    if (menuMeta != null || state.menuAnimating) {
        val currentMeta = menuMeta
        Box(Modifier.fillMaxSize().zIndex(3f)) {
            FlClashPopoverMenu(
                expanded = state.menuExpanded && currentMeta != null,
                anchorRect = state.menuAnchorRect,
                onDismiss = { state.dismissMenu() },
                onVisibilityChanged = { visible -> state.onMenuVisibilityChanged(visible) },
                items = if (currentMeta != null) {
                    iconPackRowMenuItems(
                        meta = currentMeta,
                        downloading = state.downloading,
                        onCheckUpdate = {
                            state.dismissMenu()
                            state.checkPack(currentMeta.sourceId)
                        },
                        onUpdateNow = {
                            state.dismissMenu()
                            state.startDownload(currentMeta.sourceId)
                        },
                        onRemove = {
                            state.dismissMenu()
                            state.removePack(currentMeta)
                        }
                    )
                } else {
                    emptyList()
                }
            )
        }
    }

    if (state.displayedAddSheet) {
        Box(Modifier.fillMaxSize().zIndex(3f)) {
            FlSheetContainer(
                visible = state.showAddSheet,
                backProgress = state.addSheetBackProgress,
                onDismiss = { state.dismissAddSheet() },
                onCoverProgress = { state.addSheetCover = it }
            ) {
                AddIconPackSheetContent(
                    installed = state.installed,
                    externalActiveSourceId = state.activeSourceId,
                    externalDownloadProgress = state.downloadProgress,
                    externalStartDownload = { sourceId, onError ->
                        state.startDownload(sourceId, onError)
                    },
                    onInstalledChanged = { state.bumpList() },
                    onDismiss = { state.dismissAddSheet() }
                )
            }
        }
    }

    PredictiveBackHandler(enabled = enabled && state.showAddSheet) { progressFlow ->
        var committed = false
        try {
            progressFlow.collect { event ->
                state.addSheetBackProgress = event.progress.coerceIn(0f, 1f)
            }
            committed = true
            state.dismissAddSheet()
        } catch (_: CancellationException) {
            if (!committed) {
                state.addSheetBackProgress = 0f
            }
        }
    }
}

@Composable
private fun IconPackManagerToolbar(
    showCheckAll: Boolean,
    checkAllEnabled: Boolean,
    onCheckAll: () -> Unit,
    onAdd: () -> Unit
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 0.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End
    ) {
        if (showCheckAll) {
            val checkLabel = stringResource(R.string.icon_pack_check_all_updates)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .alpha(if (checkAllEnabled) 1f else 0.5f)
                    .background(colors.card)
                    .clickable(enabled = checkAllEnabled, onClick = onCheckAll)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                BasicText(
                    text = checkLabel,
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        FlTonalIconButton(
            iconRes = R.drawable.ic_add,
            contentDescription = stringResource(R.string.icon_pack_add),
            onClick = onAdd,
            size = 42.dp
        )
    }
}

@Composable
private fun IconPackInstalledReorderList(
    packs: List<IconPackManager.PackMeta>,
    packCheckResults: Map<String, UpdateCheckResult>,
    activeSourceId: String?,
    downloadProgress: DownloadProgress,
    onDragActiveChanged: (Boolean) -> Unit,
    onReorder: (List<String>) -> Unit,
    onReorderCommit: (List<String>) -> Unit,
    onOpenMenu: (IconPackManager.PackMeta, LayoutCoordinates?) -> Unit,
    onAddWhenEmpty: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val colors = FlTheme.colors
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    var dragId by remember { mutableStateOf<String?>(null) }
    var dragInitialCenter by remember { mutableFloatStateOf(0f) }
    var dragFingerDeltaY by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf(false) }

    val itemSlotTops = remember { mutableStateMapOf<String, Float>() }
    val itemHeights = remember { mutableStateMapOf<String, Float>() }
    val listContentCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val currentOrder = remember { mutableListOf<String>() }

    LaunchedEffect(packs) {
        if (dragId == null && !settling) {
            currentOrder.clear()
            currentOrder.addAll(packs.map { it.id })
        }
    }

    val liftScale = remember { Animatable(1f) }
    val liftShadow = remember { Animatable(0f) }
    val flyBack = remember { Animatable(0f) }

    LaunchedEffect(dragId) {
        if (dragId != null) {
            liftScale.snapTo(1f)
            liftShadow.snapTo(0f)
            launch {
                liftScale.animateTo(1.04f, spring(dampingRatio = 0.76f, stiffness = 460f))
            }
            launch {
                liftShadow.animateTo(22f, spring(dampingRatio = 0.76f, stiffness = 460f))
            }
        }
    }

    fun slotCenter(id: String): Float {
        return (itemSlotTops[id] ?: 0f) + (itemHeights[id] ?: 0f) / 2f
    }

    fun swapIfNeeded() {
        val dragged = dragId ?: return
        if (currentOrder.size < 2) return
        val fromIdx = currentOrder.indexOf(dragged)
        if (fromIdx < 0) return
        val desiredCenter = dragInitialCenter + dragFingerDeltaY

        var targetIdx = -1
        for (idx in currentOrder.indices) {
            if (idx == fromIdx) continue
            val candidateId = currentOrder[idx]
            if (candidateId !in itemSlotTops || candidateId !in itemHeights) continue
            val center = slotCenter(candidateId)
            val crossed = (idx > fromIdx && desiredCenter > center) ||
                (idx < fromIdx && desiredCenter < center)
            if (crossed) {
                targetIdx = idx
                break
            }
        }
        if (targetIdx < 0) return

        val moved = currentOrder.removeAt(fromIdx)
        currentOrder.add(targetIdx, moved)
        if (UiBridge.hapticFeedback.value) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onReorder(currentOrder.toList())
    }

    fun endDrag(id: String) {
        if (dragId != id || settling) return
        settling = true
        scope.launch {
            withFrameNanos { }
            val startTranslation = (dragInitialCenter + dragFingerDeltaY) - slotCenter(id)
            flyBack.snapTo(startTranslation)
            coroutineScope {
                launch {
                    flyBack.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 420f))
                }
                launch {
                    liftShadow.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
                }
                launch {
                    liftScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 480f))
                }
            }
            val finalIds = currentOrder.toList()
            dragId = null
            dragFingerDeltaY = 0f
            settling = false
            flyBack.snapTo(0f)
            onDragActiveChanged(false)
            onReorderCommit(finalIds)
        }
    }

    if (packs.isEmpty()) {
        Column(
            modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BasicText(
                text = stringResource(R.string.icon_pack_installed_empty),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.sp
                )
            )
            Spacer(Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.primaryContainer)
                    .clickable(onClick = onAddWhenEmpty)
                    .padding(horizontal = 22.dp, vertical = 12.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.icon_pack_add),
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
        return
    }

    val cardShape = RoundedCornerShape(FlCorners.Card)
    val downloading = downloadProgress.stage != DownloadStage.IDLE

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(scrollState, enabled = dragId == null)
            .onGloballyPositioned { coords -> listContentCoords[0] = coords }
            .padding(bottom = 28.dp)
            .navigationBarsPadding()
    ) {
        BasicText(
            text = stringResource(R.string.icon_pack_priority_hint),
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            ),
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .padding(bottom = 10.dp)
        )
        packs.forEachIndexed { index, meta ->
            key(meta.id) {
                val dragging = dragId == meta.id
                val rank = index + 1
                val checkKey = meta.sourceId.ifBlank { meta.id }
                val rowDownloading = downloading &&
                    meta.sourceId.isNotBlank() &&
                    activeSourceId == meta.sourceId
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .zIndex(if (dragging) 2f else 0f)
                        .onGloballyPositioned { coords ->
                            val parent = listContentCoords[0]
                            if (parent != null && parent.isAttached && coords.isAttached) {
                                val top = parent.localPositionOf(coords, Offset.Zero).y
                                itemSlotTops[meta.id] = top
                                itemHeights[meta.id] = coords.size.height.toFloat()
                            }
                        }
                        .graphicsLayer {
                            if (dragging && !settling) {
                                translationY = (dragInitialCenter + dragFingerDeltaY) -
                                    slotCenter(meta.id)
                            } else if (dragging && settling) {
                                translationY = flyBack.value
                            }
                            if (dragging) {
                                scaleX = liftScale.value
                                scaleY = liftScale.value
                                shadowElevation = liftShadow.value
                                shape = cardShape
                                clip = false
                            }
                        }
                ) {
                    InstalledPackCard(
                        rank = rank,
                        meta = meta,
                        checkResult = packCheckResults[checkKey],
                        downloading = rowDownloading,
                        downloadProgress = if (rowDownloading) downloadProgress else DownloadProgress(),
                        dragGhost = dragging,
                        onMenuClick = { anchorCoords -> onOpenMenu(meta, anchorCoords) },
                        dragHandleModifier = Modifier.pointerInput(meta.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    if (dragId != null || settling) return@detectDragGesturesAfterLongPress
                                    if (UiBridge.hapticFeedback.value) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    currentOrder.clear()
                                    currentOrder.addAll(packs.map { it.id })
                                    dragId = meta.id
                                    dragInitialCenter = slotCenter(meta.id)
                                    dragFingerDeltaY = 0f
                                    onDragActiveChanged(true)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    if (dragId == meta.id && !settling) {
                                        dragFingerDeltaY += amount.y
                                        swapIfNeeded()
                                    }
                                },
                                onDragEnd = { endDrag(meta.id) },
                                onDragCancel = { endDrag(meta.id) }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun InstalledPackCard(
    rank: Int,
    meta: IconPackManager.PackMeta,
    checkResult: UpdateCheckResult?,
    downloading: Boolean,
    downloadProgress: DownloadProgress,
    dragGhost: Boolean,
    onMenuClick: (LayoutCoordinates?) -> Unit,
    dragHandleModifier: Modifier
) {
    val colors = FlTheme.colors
    val version = meta.releaseTag.ifBlank { meta.version }
    val hashShort = shortPackSha8(meta.sha256)
    val metaLine = if (hashShort.isNotBlank()) {
        stringResource(R.string.icon_pack_row_meta_hash, version, meta.iconCount, hashShort)
    } else {
        stringResource(R.string.icon_pack_row_meta, version, meta.iconCount)
    }
    val cardAlpha = if (dragGhost) 0.96f else 1f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(cardAlpha)
            .clip(RoundedCornerShape(FlCorners.Card))
            .background(colors.card)
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colors.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            BasicText(
                text = stringResource(R.string.icon_pack_priority_badge, rank),
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onPrimaryContainer,
                    letterSpacing = 0.sp
                )
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = meta.name,
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            BasicText(
                text = metaLine,
                style = TextStyle(
                    fontSize = 12.sp,
                    color = colors.onSurfaceSecondary,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (downloading) {
                Spacer(Modifier.height(8.dp))
                IconPackProgressCard(progress = downloadProgress)
            } else if (meta.sourceId.isNotBlank() &&
                checkResult != null &&
                checkResult.state != UpdateCheckState.IDLE
            ) {
                Spacer(Modifier.height(4.dp))
                val statusText = iconPackUpdateStatusText(checkResult)
                if (statusText != null) {
                    BasicText(
                        text = statusText,
                        style = TextStyle(
                            color = if (checkResult.state == UpdateCheckState.ERROR) {
                                colors.danger
                            } else {
                                colors.onSurfaceSecondary
                            },
                            fontSize = 12.sp,
                            letterSpacing = 0.sp
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Box(
            modifier = dragHandleModifier
                .width(42.dp)
                .height(44.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_menu),
                contentDescription = stringResource(R.string.icon_pack_drag_handle_desc),
                colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
                modifier = Modifier.size(19.dp)
            )
        }
        var menuAnchorCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        Box(
            modifier = Modifier
                .size(44.dp)
                .onGloballyPositioned { coords -> menuAnchorCoords = coords }
                .clickable { onMenuClick(menuAnchorCoords) },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.entry_menu_desc),
                colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun iconPackUpdateStatusText(checkResult: UpdateCheckResult): String? {
    val checkingLabel = stringResource(R.string.icon_pack_checking)
    val upToDateLabel = stringResource(R.string.icon_pack_up_to_date)
    val checkFailedLabel = stringResource(R.string.icon_pack_check_failed)
    return when (checkResult.state) {
        UpdateCheckState.CHECKING -> checkingLabel
        UpdateCheckState.UP_TO_DATE -> iconPackUpToDateText(
            version = checkResult.localVersion.ifBlank { checkResult.remoteVersion },
            sha256 = checkResult.localSha256.ifBlank { checkResult.remoteSha256 },
            fallback = upToDateLabel
        )
        UpdateCheckState.UPDATE_AVAILABLE -> stringResource(
            R.string.icon_pack_update_available,
            checkResult.remoteVersion.ifBlank { shortPackSha8(checkResult.remoteSha256) }
        )
        UpdateCheckState.ERROR -> if (checkResult.error.isBlank()) {
            checkFailedLabel
        } else {
            stringResource(R.string.icon_pack_check_failed_detail, checkResult.error)
        }
        else -> null
    }
}

@Composable
private fun iconPackRowMenuItems(
    meta: IconPackManager.PackMeta,
    downloading: Boolean,
    onCheckUpdate: () -> Unit,
    onUpdateNow: () -> Unit,
    onRemove: () -> Unit
): List<FlMenuItem> {
    val online = meta.sourceId.isNotBlank()
    return buildList {
        if (online) {
            add(
                FlMenuEntry(
                    id = "check",
                    label = stringResource(R.string.icon_pack_check_update),
                    iconRes = R.drawable.ic_check,
                    onClick = onCheckUpdate
                )
            )
            add(
                FlMenuEntry(
                    id = "update",
                    label = stringResource(R.string.icon_pack_action_update),
                    iconRes = R.drawable.ic_download,
                    onClick = if (downloading) null else onUpdateNow
                )
            )
        }
        if (isNotEmpty()) {
            add(FlMenuDivider)
        }
        add(
            FlMenuEntry(
                id = "remove",
                label = stringResource(R.string.icon_pack_remove),
                iconRes = R.drawable.ic_delete,
                destructive = true,
                onClick = onRemove
            )
        )
    }
}

/** Add icon pack bottom sheet: 4 Aegis presets + Import local ZIP. */
@Composable
internal fun AddIconPackSheetContent(
    installed: List<IconPackManager.PackMeta>,
    onInstalledChanged: () -> Unit,
    onDismiss: () -> Unit,
    externalActiveSourceId: String? = null,
    externalDownloadProgress: DownloadProgress? = null,
    externalStartDownload: ((sourceId: String, onError: (String) -> Unit) -> Unit)? = null
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var listEpoch by remember { mutableIntStateOf(0) }
    val installedLive = remember(listEpoch, installed) {
        IconPackManager.installedPacks(context)
    }
    var importBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var localActiveSourceId by remember { mutableStateOf<String?>(null) }
    var localDownloadProgress by remember { mutableStateOf(DownloadProgress()) }

    val activeSourceId = externalActiveSourceId ?: localActiveSourceId
    val downloadProgress = externalDownloadProgress ?: localDownloadProgress
    val downloading = downloadProgress.stage != DownloadStage.IDLE
    val actionsEnabled = !importBusy && !downloading

    val importFailed = stringResource(R.string.icon_pack_import_failed)
    val installedToast = stringResource(R.string.icon_pack_installed)
    val updatedToast = stringResource(R.string.icon_pack_updated)
    val skipToast = stringResource(R.string.icon_pack_skip_download)
    val downloadFailed = stringResource(R.string.icon_pack_download_failed)
    val mainExecutor = context.mainExecutor

    fun bump() {
        listEpoch++
        onInstalledChanged()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importBusy = true
        errorMessage = null
        statusMessage = context.getString(R.string.icon_pack_importing)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.importFromUri(context, uri)
            }
            importBusy = false
            statusMessage = null
            if (result.ok) {
                errorMessage = null
                bump()
                Toast.makeText(context, installedToast, Toast.LENGTH_SHORT).show()
            } else {
                errorMessage = importFailed
            }
        }
    }

    fun startDownload(sourceId: String) {
        if (!actionsEnabled) return
        errorMessage = null
        statusMessage = null
        if (externalStartDownload != null) {
            externalStartDownload(sourceId) { msg -> errorMessage = msg }
            return
        }
        localActiveSourceId = sourceId
        localDownloadProgress = DownloadProgress(DownloadStage.DOWNLOADING, 0L, -1L)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.downloadPresetPack(context, sourceId) { progress ->
                    mainExecutor.execute { localDownloadProgress = progress }
                }
            }
            localActiveSourceId = null
            localDownloadProgress = DownloadProgress()
            bump()
            when {
                result.ok && result.alreadyUpToDate ->
                    Toast.makeText(context, skipToast, Toast.LENGTH_SHORT).show()
                result.ok && result.updatedFromVersion.isNotBlank() ->
                    Toast.makeText(context, updatedToast, Toast.LENGTH_SHORT).show()
                result.ok -> Toast.makeText(context, installedToast, Toast.LENGTH_SHORT).show()
                else -> {
                    errorMessage = downloadFailed
                    Toast.makeText(context, downloadFailed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 8.dp)
    ) {
        BasicText(
            text = stringResource(R.string.icon_pack_add_sheet_title),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(14.dp))
        FlSectionGroup(title = stringResource(R.string.icon_pack_section_presets)) {
            IconPackManager.PRESET_SOURCES.forEachIndexed { index, source ->
                if (index > 0) {
                    FlSectionDivider()
                }
                val installedMeta = installedLive.firstOrNull {
                    it.id == source.id || it.sourceId == source.id
                }
                val active = activeSourceId == source.id
                val rowDownloading = active && downloadProgress.stage != DownloadStage.IDLE
                PresetSourceRow(
                    source = source,
                    installedMeta = installedMeta,
                    downloading = rowDownloading,
                    downloadProgress = if (active) downloadProgress else DownloadProgress(),
                    actionsEnabled = actionsEnabled && !rowDownloading,
                    onDownload = { startDownload(source.id) }
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        FlSectionGroup(title = stringResource(R.string.icon_pack_section_import)) {
            if (statusMessage != null) {
                BasicText(
                    text = statusMessage!!,
                    style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 13.sp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            if (errorMessage != null) {
                BasicText(
                    text = errorMessage!!,
                    style = TextStyle(color = colors.danger, fontSize = 13.sp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            IconPackActionRow(
                iconRes = R.drawable.ic_folder,
                label = stringResource(R.string.icon_pack_import),
                enabled = actionsEnabled,
                onClick = {
                    picker.launch(
                        arrayOf("application/zip", "application/x-zip-compressed", "*/*")
                    )
                }
            )
        }
    }
}

/** Legacy Codes-tab bottom sheet entry (settings uses [IconPackManagerPage]). */
@Composable
internal fun IconPackSheetContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val packVersion = UiBridge.iconPackVersion.intValue
    var epoch by remember { mutableIntStateOf(0) }
    val installed = remember(packVersion, epoch) { IconPackManager.installedPacks(context) }
    AddIconPackSheetContent(
        installed = installed,
        onInstalledChanged = { epoch++ },
        onDismiss = onDismiss
    )
}

@Composable
private fun PresetSourceRow(
    source: IconPackSource,
    installedMeta: IconPackManager.PackMeta?,
    downloading: Boolean,
    downloadProgress: DownloadProgress,
    actionsEnabled: Boolean,
    onDownload: () -> Unit
) {
    val colors = FlTheme.colors
    val description = presetDescription(source.id)
    val version = installedMeta?.releaseTag?.ifBlank { installedMeta.version }.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = source.name,
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            BasicText(
                text = description,
                style = TextStyle(
                    fontSize = 12.5.sp,
                    color = colors.onSurfaceSecondary,
                    lineHeight = 17.sp,
                    letterSpacing = 0.sp
                )
            )
            if (installedMeta != null) {
                Spacer(Modifier.height(4.dp))
                val badge = if (version.isNotBlank()) {
                    stringResource(R.string.icon_pack_installed_badge, version)
                } else {
                    stringResource(R.string.icon_pack_installed_short)
                }
                BasicText(
                    text = badge,
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = colors.primary,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.sp
                    )
                )
            }
            if (downloading) {
                Spacer(Modifier.height(8.dp))
                IconPackProgressCard(progress = downloadProgress)
            }
        }
        Spacer(Modifier.width(10.dp))
        val label = if (installedMeta != null) {
            stringResource(R.string.icon_pack_action_update)
        } else {
            stringResource(R.string.icon_pack_download_preset)
        }
        IconPackDownloadPill(
            label = label,
            enabled = actionsEnabled,
            onClick = onDownload
        )
    }
}

@Composable
private fun IconPackDownloadPill(label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = FlTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(FlCorners.Pill))
            .alpha(if (enabled) 1f else 0.48f)
            .background(colors.primaryContainer)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onPrimaryContainer,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun IconPackActionRow(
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
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
internal fun IconPackProgressCard(progress: DownloadProgress) {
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
            .clip(RoundedCornerShape(12.dp))
            .background(colors.block)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(8.dp))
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

@Composable
private fun presetDescription(sourceId: String): String = when (sourceId) {
    "aegis-icons" -> stringResource(R.string.icon_pack_preset_aegis_icons)
    "delta-aegis-icons" -> stringResource(R.string.icon_pack_preset_delta)
    "aegis-simple-icons" -> stringResource(R.string.icon_pack_preset_simple)
    "aegis-simple-icons-outlined" -> stringResource(R.string.icon_pack_preset_simple_outlined)
    else -> ""
}

internal fun shortPackSha8(sha256: String): String {
    val trimmed = sha256.trim()
    return if (trimmed.length <= 8) trimmed else trimmed.substring(0, 8)
}

internal fun formatIconPackBytes(bytes: Long): String {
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
internal fun iconPackUpToDateText(version: String, sha256: String, fallback: String): String {
    val hash = shortPackSha8(sha256)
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
