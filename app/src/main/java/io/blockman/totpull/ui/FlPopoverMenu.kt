package io.blockman.totpull.ui

import android.graphics.Paint as AndroidPaint
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Menu item model for [FlClashPopoverMenu].
 */
sealed interface FlMenuItem

@Immutable
data class FlMenuEntry(
    val id: String,
    val label: String,
    @DrawableRes val iconRes: Int,
    val selected: Boolean = false,
    val hasSubmenu: Boolean = false,
    val destructive: Boolean = false,
    val onClick: (() -> Unit)? = null,
    val submenu: List<FlMenuItem>? = null
) : FlMenuItem

data object FlMenuDivider : FlMenuItem

private data class FlMenuLevel(
    val id: String,
    val title: String,
    @DrawableRes val iconRes: Int,
    val items: List<FlMenuItem>
)

private data class RowGeometry(
    val top: Float,
    val height: Float
)

private class ActiveSubmenu(
    val level: FlMenuLevel,
    val originEntryId: String,
    val originScreenTop: Float,
    val originItemHeight: Float,
    val parentCardWidthPx: Float,
    val unfold: Animatable<Float, AnimationVector1D> = Animatable(0f)
) {
    var popping by mutableStateOf(false)
    var lastScreenRect: Rect? = null
}

private enum class MorphPhase {
    HIDDEN,
    OPENING,
    SETTLED,
    CLOSING
}

private data class OpeningSnapshot(
    val platter: Rect,
    val radius: Float,
    val droplet: Rect,
    val progress: Float
)

private data class ReturnStartState(
    val platter: Rect,
    val radius: Float,
    val droplet: Rect,
    val reveal: Float,
    val contentSourceRect: Rect
)

private data class RowHitTarget(
    val id: String,
    val bounds: Rect,
    val togglesSubmenu: Boolean,
    val onActivate: () -> Unit
)

private class LocalRoundedRectShape(
    private val left: Float,
    private val top: Float,
    private val right: Float,
    private val bottom: Float,
    private val cornerRadius: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val w = max(0f, right - left)
        val h = max(0f, bottom - top)
        val r = cornerRadius.coerceIn(0f, min(w, h) * 0.5f)
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                cornerRadius = CornerRadius(r, r)
            )
        )
    }
}

private fun rectFromCenter(center: Offset, width: Float, height: Float): Rect =
    Rect(
        left = center.x - width * 0.5f,
        top = center.y - height * 0.5f,
        right = center.x + width * 0.5f,
        bottom = center.y + height * 0.5f
    )

// Exact `prism_ui/lib/popup.dart` springs & constants
private const val POPUP_OPEN_SECONDS = 0.45f
private const val POPUP_DISMISS_SECONDS = 0.50f
private const val POPUP_CORNERS_DELAY = 0.07f
private const val POPUP_CORNERS_REACH_PER_WIDTH = 0.48f
private const val POPUP_PLATTER_IN_CONTROL = 0.41f
private const val POPUP_DROPLET_SHARE = 0.25f
private const val POPUP_DROPLET_CONTENT_OUT = 0.10f
private const val POPUP_DROPLET_GLYPH_IN = 0.47f
private const val POPUP_OPEN_CONTENT_BLUR = 4.0f
private const val POPUP_OPEN_BLUR_BUMP = 1.9f
private const val POPUP_MAX_CONTENT_BLUR = 8.0f
private const val POPUP_LEVEL_WIDTH_SCALE = 1.12f
private const val POPUP_LEVEL_SCALE_STEP = 0.05f
private const val POPUP_LEVEL_DIM_STEP = 0.14f
private const val POPUP_ROW_DWELL_MS = 400L

private val PopupOpenSpring = AnalyticalSpring(
    mass = 1f,
    stiffness = 400f,
    dampingRatio = 0.754f,
    from = 0f,
    to = 1f
)

private val PopupCornerSpring = AnalyticalSpring(
    mass = 1f,
    stiffness = 324f,
    dampingRatio = 0.75f,
    from = 1f,
    to = 0f
)

private val PopupReturnSpring = AnalyticalSpring(
    mass = 1f,
    stiffness = 165f,
    dampingRatio = 0.8f,
    from = 0f,
    to = 1f
)

private fun computeOpeningFrame(
    time: Float,
    cardRect: Rect,
    anchor: Rect,
    cardRadiusPx: Float,
    dropletBlendPx: Float,
    rimDepthPx: Float,
    dipRefDistPx: Float,
    dipBasePx: Float
): OpeningSnapshot {
    val cardW = max(1f, cardRect.width)
    val cardH = max(1f, cardRect.height)
    val progress = PopupOpenSpring.x(time)
    val settled = progress.coerceIn(0f, 1f)

    val inControl = POPUP_PLATTER_IN_CONTROL * anchor.minDimension / cardW
    val scale = flLerp(inControl, 1f, progress)
    val h = flLerp(cardW, cardH, progress)

    val toCardY = cardRect.center.y - anchor.center.y
    val dist = (cardRect.center - anchor.center).getDistance()
    val dipSign = if (toCardY >= 0f) 1f else -1f
    val dip = dipSign *
        (min(1f, dist / max(1f, dipRefDistPx)) * dipBasePx + 0.124f * dist) *
        riseAndFall(time, 0.098f, 3.3f)

    val beyondW = max(0f, anchor.width - anchor.height) * (1f - settled)
    val beyondH = max(0f, anchor.height - anchor.width) * (1f - settled)

    val platterCenter = Offset(
        x = flLerp(anchor.center.x, cardRect.center.x, progress),
        y = flLerp(anchor.center.y, cardRect.center.y, progress) + dip
    )
    val platter = rectFromCenter(
        center = platterCenter,
        width = max(1f, cardW * scale + beyondW),
        height = max(1f, h * scale + beyondH)
    )

    val corners = cardRadiusPx +
        cardW * POPUP_CORNERS_REACH_PER_WIDTH * PopupCornerSpring.x(max(0f, time - POPUP_CORNERS_DELAY))
    val radius = max(0f, min(h * 0.5f, corners) * scale)

    // Shrinking anchor droplet that bridges via gooPairOutline during detachment
    val dropFactor = flLerp(1f, POPUP_DROPLET_SHARE, progress).coerceAtLeast(0.05f)
    val dropW = anchor.width * dropFactor
    val dropH = anchor.height * dropFactor
    val deflate = anchor.maxDimension * POPUP_DROPLET_SHARE * 0.5f + dropletBlendPx + rimDepthPx
    val innerLeft = cardRect.left + deflate
    val innerRight = cardRect.right - deflate
    val innerTop = cardRect.top + deflate
    val innerBottom = cardRect.bottom - deflate
    val sunk = Offset(
        x = flLerp(anchor.center.x, cardRect.center.x, POPUP_DROPLET_SHARE),
        y = flLerp(anchor.center.y, cardRect.center.y, POPUP_DROPLET_SHARE)
    )
    val target = if (innerLeft >= innerRight || innerTop >= innerBottom) {
        cardRect.center
    } else {
        Offset(
            x = sunk.x.coerceIn(innerLeft, innerRight),
            y = sunk.y.coerceIn(innerTop, innerBottom)
        )
    }
    val dropletCenter = Offset(
        x = flLerp(anchor.center.x, target.x, progress),
        y = flLerp(anchor.center.y, target.y, progress)
    )
    val droplet = rectFromCenter(dropletCenter, dropW, dropH)

    return OpeningSnapshot(
        platter = platter,
        radius = radius,
        droplet = droplet,
        progress = progress
    )
}

/**
 * Exact 1:1 Kotlin/Compose port of FlClash `prism_ui/lib/popup.dart` (`_RenderPopupMorph`,
 * `_PopupMenuState`, `_RenderPopupMenuCard`) with liquid metaball droplet detachment & return,
 * uniform `_contentTransform` scaling, item-origin submenu morph, press-and-slide row tracking,
 * and interactive `PredictiveBackHandler` for both submenu folding and root return-to-droplet.
 */
@Composable
fun FlClashPopoverMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<FlMenuItem>,
    modifier: Modifier = Modifier,
    anchorRect: Rect? = null,
    onVisibilityChanged: (Boolean) -> Unit = {},
    @DrawableRes anchorIconRes: Int = R.drawable.ic_more_vert
) {
    val colors = LocalFlColors.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val onVisibilityChangedState = rememberUpdatedState(onVisibilityChanged)
    val onDismissState = rememberUpdatedState(onDismiss)

    var phase by remember { mutableStateOf(MorphPhase.HIDDEN) }
    var openElapsedSec by remember { mutableFloatStateOf(0f) }
    var returnElapsedSec by remember { mutableFloatStateOf(0f) }
    var returnStart by remember { mutableStateOf<ReturnStartState?>(null) }

    val backPreviewProgress = remember { Animatable(0f) }
    val activeSubmenus = remember { mutableStateListOf<ActiveSubmenu>() }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }

    // Latest measured rects in overlay-local coordinates for seamless mid-motion return capture
    val latestRootTargetRect = remember { arrayOf<Rect?>(null) }
    val latestLocalAnchor = remember { arrayOf<Rect?>(null) }

    val cachedGooPath = remember { Path() }
    val platterPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }

    val cardRadiusPx = with(density) { 24.dp.toPx() }
    val cardInsetPx = with(density) { 8.dp.toPx() }
    val dropletBlendPx = with(density) { 28.dp.toPx() }
    val rimDepthPx = with(density) { 8.dp.toPx() }
    val dipRefDistPx = with(density) { 30.dp.toPx() }
    val dipBasePx = with(density) { 23.dp.toPx() }
    val returnDipCapPx = with(density) { 22.dp.toPx() }
    val returnLiftCapPx = with(density) { 19.dp.toPx() }
    val shadowBlurPx = with(density) { 22.dp.toPx() }
    val shadowOffsetYPx = with(density) { 8.dp.toPx() }

    DisposableEffect(Unit) {
        onDispose {
            onVisibilityChangedState.value(false)
        }
    }

    LaunchedEffect(expanded) {
        if (expanded) {
            activeSubmenus.clear()
            backPreviewProgress.snapTo(0f)
            returnStart = null
            openElapsedSec = 0f
            phase = MorphPhase.OPENING
            onVisibilityChangedState.value(true)

            var startNanos = -1L
            while (true) {
                var elapsed = 0f
                withFrameNanos { frameNanos ->
                    if (startNanos < 0L) startNanos = frameNanos
                    elapsed = ((frameNanos - startNanos) / 1_000_000_000.0).toFloat().coerceAtLeast(0f)
                }
                openElapsedSec = elapsed
                if (phase != MorphPhase.OPENING) break
                if (elapsed >= POPUP_OPEN_SECONDS &&
                    PopupOpenSpring.isDone(elapsed) &&
                    PopupCornerSpring.isDone(max(0f, elapsed - POPUP_CORNERS_DELAY))
                ) {
                    break
                }
                if (elapsed >= 0.72f) break
            }
            phase = MorphPhase.SETTLED
        } else if (phase != MorphPhase.HIDDEN) {
            val anchor = latestLocalAnchor[0]
            val rootRect = latestRootTargetRect[0]
            val topSubRect = activeSubmenus.lastOrNull { !it.popping }?.lastScreenRect

            val startState = if (anchor != null && rootRect != null) {
                when (phase) {
                    MorphPhase.OPENING -> {
                        val snap = computeOpeningFrame(
                            time = openElapsedSec,
                            cardRect = rootRect,
                            anchor = anchor,
                            cardRadiusPx = cardRadiusPx,
                            dropletBlendPx = dropletBlendPx,
                            rimDepthPx = rimDepthPx,
                            dipRefDistPx = dipRefDistPx,
                            dipBasePx = dipBasePx
                        )
                        ReturnStartState(
                            platter = snap.platter,
                            radius = snap.radius,
                            droplet = snap.droplet,
                            reveal = snap.progress.coerceIn(0f, 1f),
                            contentSourceRect = rootRect
                        )
                    }
                    else -> {
                        val activeCard = topSubRect ?: rootRect
                        val p = if (topSubRect == null) backPreviewProgress.value.coerceIn(0f, 1f) else 0f
                        val previewScale = flLerp(1f, 0.72f, p)
                        val previewCenter = Offset(
                            x = flLerp(activeCard.center.x, anchor.center.x, p * 0.38f),
                            y = flLerp(activeCard.center.y, anchor.center.y, p * 0.38f)
                        )
                        val fromPlatter = rectFromCenter(
                            center = previewCenter,
                            width = activeCard.width * previewScale,
                            height = activeCard.height * previewScale
                        )
                        val fromRadius = cardRadiusPx * previewScale
                        val fromDroplet = rectFromCenter(
                            center = Offset(
                                x = flLerp(anchor.center.x, fromPlatter.center.x, POPUP_DROPLET_SHARE),
                                y = flLerp(anchor.center.y, fromPlatter.center.y, POPUP_DROPLET_SHARE)
                            ),
                            width = anchor.width * POPUP_DROPLET_SHARE,
                            height = anchor.height * POPUP_DROPLET_SHARE
                        )
                        ReturnStartState(
                            platter = fromPlatter,
                            radius = fromRadius,
                            droplet = fromDroplet,
                            reveal = 1f,
                            contentSourceRect = activeCard
                        )
                    }
                }
            } else {
                null
            }

            backPreviewProgress.snapTo(0f)
            returnStart = startState
            returnElapsedSec = 0f
            phase = MorphPhase.CLOSING

            if (startState != null) {
                var startNanos = -1L
                while (true) {
                    var elapsed = 0f
                    withFrameNanos { frameNanos ->
                        if (startNanos < 0L) startNanos = frameNanos
                        elapsed = ((frameNanos - startNanos) / 1_000_000_000.0).toFloat().coerceAtLeast(0f)
                    }
                    returnElapsedSec = elapsed
                    if (elapsed >= POPUP_DISMISS_SECONDS) break
                }
            }

            activeSubmenus.clear()
            returnStart = null
            phase = MorphPhase.HIDDEN
            onVisibilityChangedState.value(false)
        }
    }

    val pendingOpen = expanded && (phase == MorphPhase.HIDDEN || phase == MorphPhase.CLOSING)
    val effectivePhase = if (pendingOpen) MorphPhase.OPENING else phase
    val effectiveOpenElapsed = if (pendingOpen) 0f else openElapsedSec

    if (effectivePhase == MorphPhase.HIDDEN) return

    val closing = effectivePhase == MorphPhase.CLOSING

    val pushSubmenu: (FlMenuEntry, Float, Float, Float) -> Unit = { entry, originScreenTop, itemHeight, parentCardWidth ->
        val subItems = entry.submenu
        if (subItems != null && !closing) {
            if (phase == MorphPhase.OPENING) {
                phase = MorphPhase.SETTLED
            }
            val sub = ActiveSubmenu(
                level = FlMenuLevel(
                    id = entry.id,
                    title = entry.label,
                    iconRes = entry.iconRes,
                    items = subItems
                ),
                originEntryId = entry.id,
                originScreenTop = originScreenTop,
                originItemHeight = itemHeight,
                parentCardWidthPx = parentCardWidth
            )
            activeSubmenus.add(sub)
            scope.launch {
                sub.unfold.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f)
                )
            }
        }
    }

    val popSubmenu: (ActiveSubmenu) -> Unit = { sub ->
        if (!sub.popping) {
            sub.popping = true
            scope.launch {
                sub.unfold.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 1.0f, stiffness = 400f)
                )
                activeSubmenus.remove(sub)
            }
        }
    }

    val topActiveSubmenu = activeSubmenus.lastOrNull { !it.popping }

    // 1. PredictiveBackHandler for folding the active submenu interactively (1f -> 0.15f)
    PredictiveBackHandler(enabled = expanded && !closing && topActiveSubmenu != null) { progressFlow ->
        val sub = topActiveSubmenu ?: return@PredictiveBackHandler
        try {
            progressFlow.collect { event ->
                val p = event.progress.coerceIn(0f, 1f)
                sub.unfold.snapTo(flLerp(1f, 0.15f, p))
            }
            popSubmenu(sub)
        } catch (_: CancellationException) {
            if (!sub.popping && sub in activeSubmenus) {
                sub.unfold.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f)
                )
            }
        }
    }

    // 2. PredictiveBackHandler for morphing the root menu partway toward anchor & returning as droplet
    PredictiveBackHandler(enabled = expanded && !closing && topActiveSubmenu == null) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backPreviewProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            onDismissState.value()
        } catch (_: CancellationException) {
            backPreviewProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
            )
        }
    }

    val shadowColor = Color.Black.copy(alpha = if (colors.isDark) 0.48f else 0.17f)
    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val marginPx = with(density) { 16.dp.toPx() }
    val overlapPx = with(density) { 8.dp.toPx() }
    val defaultAnchorSizePx = with(density) { 40.dp.toPx() }
    val minTopPx = max(marginPx, statusTopPx + with(density) { 4.dp.toPx() })

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                overlayOrigin = coords.positionInRoot()
            }
    ) {
        val overlayW = constraints.maxWidth.toFloat()
        val overlayH = constraints.maxHeight.toFloat()

        val localAnchor = remember(anchorRect, overlayOrigin, overlayW, statusTopPx) {
            if (anchorRect != null && anchorRect.width > 0f && anchorRect.height > 0f) {
                Rect(
                    left = anchorRect.left - overlayOrigin.x,
                    top = anchorRect.top - overlayOrigin.y,
                    right = anchorRect.right - overlayOrigin.x,
                    bottom = anchorRect.bottom - overlayOrigin.y
                )
            } else {
                val right = (overlayW - marginPx).coerceAtLeast(defaultAnchorSizePx)
                val top = statusTopPx + with(density) { 12.dp.toPx() }
                Rect(
                    left = right - defaultAnchorSizePx,
                    top = top,
                    right = right,
                    bottom = top + defaultAnchorSizePx
                )
            }
        }
        latestLocalAnchor[0] = localAnchor

        // Transparent tap-to-dismiss scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    enabled = !closing,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onDismissState.value() }
                )
        )

        val showPlatter = (effectivePhase == MorphPhase.OPENING && activeSubmenus.isEmpty()) ||
            (effectivePhase == MorphPhase.CLOSING && returnStart != null)

        val previewP = if (effectivePhase == MorphPhase.SETTLED && activeSubmenus.isEmpty()) {
            backPreviewProgress.value.coerceIn(0f, 1f)
        } else {
            0f
        }

        // Compute live return frame when closing
        var closingPlatter: Rect? = null
        var closingRadius = cardRadiusPx
        var closingDroplet: Rect? = null
        var closingBlend = 0f
        var closingProgress = 0f
        var closingReveal = 0f
        var closingGlyphAlpha = 0f
        var closingContentSource: Rect? = null

        if (effectivePhase == MorphPhase.CLOSING && returnStart != null) {
            val rs = returnStart!!
            val t = returnElapsedSec
            val ringing = 1f - easeInQuad(((t - 0.40f) / 0.10f).coerceIn(0f, 1f))
            val progress = 1f + (PopupReturnSpring.x(t) - 1f) * ringing
            val clampedP = progress.coerceIn(0f, 1f)
            val from = rs.platter
            val toCardY = from.center.y - localAnchor.center.y
            val away = if (toCardY >= 0f) 1f else -1f
            val dip = min(0.21f * abs(toCardY), returnDipCapPx) * riseAndFall(t, 0.072f, 2.4f)
            val lift = min(0.25f * abs(toCardY), returnLiftCapPx) * riseAndFall(t, 0.176f, 4.9f)
            val endScale = POPUP_PLATTER_IN_CONTROL * localAnchor.minDimension /
                max(1f, max(from.width, from.height))
            val scale = flLerp(1f, endScale, progress)
            val beyondW = max(0f, localAnchor.width - localAnchor.height) * clampedP
            val beyondH = max(0f, localAnchor.height - localAnchor.width) * clampedP

            val platter = rectFromCenter(
                center = Offset(
                    x = flLerp(from.center.x, localAnchor.center.x, progress),
                    y = flLerp(from.center.y, localAnchor.center.y, progress) + away * dip * ringing
                ),
                width = max(1f, from.width * scale + beyondW),
                height = max(1f, flLerp(from.height, from.width, progress) * scale + beyondH)
            )
            val pRadius = max(0f, flLerp(rs.radius, from.width * 0.5f, progress) * scale)
            val droplet = rectFromCenter(
                center = Offset(
                    x = flLerp(rs.droplet.center.x, localAnchor.center.x, progress),
                    y = flLerp(rs.droplet.center.y, localAnchor.center.y, progress) - away * lift * ringing
                ),
                width = max(1f, flLerp(rs.droplet.width, localAnchor.width, progress)),
                height = max(1f, flLerp(rs.droplet.height, localAnchor.height, progress))
            )
            val absorbedT = (((t / POPUP_DISMISS_SECONDS) - 0.6f) / 0.3f).coerceIn(0f, 1f)
            val absorbed = easeInOutQuad(absorbedT)
            val blend = dropletBlendPx * min(1f, t / 0.05f) * (1f - absorbed)

            closingPlatter = platter
            closingRadius = pRadius
            closingDroplet = droplet
            closingBlend = blend
            closingProgress = clampedP
            closingReveal = rs.reveal * (1f - easeOutCubic((t / POPUP_DROPLET_CONTENT_OUT).coerceIn(0f, 1f)))
            closingGlyphAlpha = flLerp(
                0.2f,
                1f,
                evalCubicBezier((t / POPUP_DROPLET_GLYPH_IN).coerceIn(0f, 1f), 0.25f, 0.1f, 0.25f, 1f)
            )
            closingContentSource = rs.contentSourceRect
        }

        val anchorIconPainter = painterResource(id = anchorIconRes)

        // Child 0: Liquid goo platter & fading/regrowing anchor glyph Canvas
        // Child 1: Root menu card
        // Child 2..(1+activeSubmenus.size): Stacked submenu cards
        Layout(
            content = {
                // Child 0: Liquid metaball platter + anchor droplet glyph layer
                Box(modifier = Modifier.fillMaxSize()) {
                    if (showPlatter) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val drawPlatter: Rect?
                            val drawRadius: Float
                            val drawDroplet: Rect?
                            val drawBlend: Float
                            val fillColor: Color
                            val shadowStrength: Float

                            if (effectivePhase == MorphPhase.OPENING) {
                                val rootRect = latestRootTargetRect[0]
                                if (rootRect != null) {
                                    val snap = computeOpeningFrame(
                                        time = effectiveOpenElapsed,
                                        cardRect = rootRect,
                                        anchor = localAnchor,
                                        cardRadiusPx = cardRadiusPx,
                                        dropletBlendPx = dropletBlendPx,
                                        rimDepthPx = rimDepthPx,
                                        dipRefDistPx = dipRefDistPx,
                                        dipBasePx = dipBasePx
                                    )
                                    val s = snap.progress.coerceIn(0f, 1f)
                                    drawPlatter = snap.platter
                                    drawRadius = snap.radius
                                    drawDroplet = if (effectiveOpenElapsed < 0.22f || gooPairDepth(snap.platter, snap.radius, snap.droplet, dropletBlendPx) < 0f) {
                                        snap.droplet
                                    } else {
                                        Rect.Zero
                                    }
                                    drawBlend = dropletBlendPx
                                    fillColor = lerpColor(colors.card, colors.sheet, s)
                                    shadowStrength = s
                                } else {
                                    // Frame-0 fallback: keep circular anchor button solid so `⋮` never blinks
                                    drawPlatter = localAnchor
                                    drawRadius = localAnchor.minDimension * 0.5f
                                    drawDroplet = Rect.Zero
                                    drawBlend = 0f
                                    fillColor = colors.card
                                    shadowStrength = 0f
                                }
                            } else {
                                drawPlatter = closingPlatter
                                drawRadius = closingRadius
                                drawDroplet = closingDroplet
                                drawBlend = closingBlend
                                fillColor = lerpColor(colors.sheet, colors.card, closingProgress)
                                shadowStrength = (1f - closingProgress).coerceIn(0f, 1f)
                            }

                            if (drawPlatter != null) {
                                val outline = gooPairOutline(
                                    platter = drawPlatter,
                                    platterRadius = drawRadius,
                                    droplet = drawDroplet ?: Rect.Zero,
                                    dropletRadius = (drawDroplet?.minDimension ?: 0f) * 0.5f,
                                    blend = drawBlend,
                                    outPath = cachedGooPath
                                )
                                val nativeCanvas = drawContext.canvas.nativeCanvas
                                val androidPath = outline.asAndroidPath()
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                    platterPaint.color = fillColor.toArgb()
                                    if (shadowStrength > 0.01f) {
                                        platterPaint.setShadowLayer(
                                            max(1f, shadowBlurPx * shadowStrength),
                                            0f,
                                            shadowOffsetYPx * shadowStrength,
                                            shadowColor.copy(alpha = shadowColor.alpha * shadowStrength).toArgb()
                                        )
                                    } else {
                                        platterPaint.clearShadowLayer()
                                    }
                                    nativeCanvas.drawPath(androidPath, platterPaint)
                                    platterPaint.clearShadowLayer()
                                } else {
                                    if (shadowStrength > 0.01f) {
                                        drawPath(
                                            path = outline,
                                            color = shadowColor.copy(alpha = shadowColor.alpha * 0.45f * shadowStrength)
                                        )
                                    }
                                    drawPath(path = outline, color = fillColor)
                                }
                            }
                        }

                        // Fading/regrowing anchor `⋮` icon centered in the liquid droplet
                        val glyphDroplet: Rect?
                        val glyphAlpha: Float
                        if (effectivePhase == MorphPhase.OPENING) {
                            val rootRect = latestRootTargetRect[0]
                            val snap = if (rootRect != null) {
                                computeOpeningFrame(
                                    time = effectiveOpenElapsed,
                                    cardRect = rootRect,
                                    anchor = localAnchor,
                                    cardRadiusPx = cardRadiusPx,
                                    dropletBlendPx = dropletBlendPx,
                                    rimDepthPx = rimDepthPx,
                                    dipRefDistPx = dipRefDistPx,
                                    dipBasePx = dipBasePx
                                )
                            } else {
                                null
                            }
                            glyphDroplet = snap?.droplet ?: localAnchor
                            glyphAlpha = (1f - (effectiveOpenElapsed / 0.10f).coerceIn(0f, 1f))
                        } else {
                            glyphDroplet = closingDroplet
                            glyphAlpha = closingGlyphAlpha
                        }

                        if (glyphDroplet != null && glyphAlpha > 0.01f) {
                            val glyphScale = (glyphDroplet.minDimension / max(1f, localAnchor.minDimension))
                                .coerceIn(0.25f, 1.15f)
                            val iconSizePx = with(density) { 19.dp.toPx() }
                            Box(
                                modifier = Modifier
                                    .graphicsLayer {
                                        translationX = glyphDroplet.center.x - iconSizePx * 0.5f
                                        translationY = glyphDroplet.center.y - iconSizePx * 0.5f
                                        scaleX = glyphScale
                                        scaleY = glyphScale
                                        alpha = glyphAlpha
                                    }
                                    .size(19.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = anchorIconPainter,
                                    contentDescription = null,
                                    colorFilter = ColorFilter.tint(colors.onSurface),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                // Child 1: Root menu card
                val rootDepthAbove = activeSubmenus.fold(0f) { acc, s ->
                    acc + s.unfold.value.coerceIn(0f, 1f)
                }
                val rootCoveredEntryId = activeSubmenus.firstOrNull()?.originEntryId
                val rootPivotScreenTop = activeSubmenus.firstOrNull()?.originScreenTop
                val rootCardTopPx = latestRootTargetRect[0]?.top ?: 0f
                val rootPivotLocalY = if (rootPivotScreenTop != null) {
                    (rootPivotScreenTop - rootCardTopPx).coerceAtLeast(0f)
                } else {
                    0f
                }
                val rootHasSubmenu = activeSubmenus.isNotEmpty()
                val hideRootDuringSubmenuReturn = effectivePhase == MorphPhase.CLOSING && rootHasSubmenu

                FlPopoverCard(
                    levelKey = "root",
                    depthAbove = rootDepthAbove,
                    pivotLocalY = rootPivotLocalY,
                    unfold = 1f,
                    originTopProvider = null,
                    originItemHeight = null,
                    minWidth = 188.dp,
                    maxWidth = 272.dp,
                    shadowColor = shadowColor,
                    header = null,
                    items = items,
                    coveredEntryId = rootCoveredEntryId,
                    interactive = !closing && (activeSubmenus.isEmpty() || activeSubmenus.all { it.popping }),
                    receding = rootHasSubmenu && !activeSubmenus.all { it.popping },
                    renderSurface = !showPlatter,
                    elasticEnabled = effectivePhase == MorphPhase.SETTLED && previewP <= 0.001f && !rootHasSubmenu,
                    hidden = hideRootDuringSubmenuReturn,
                    onTapReceding = { activeSubmenus.lastOrNull { !it.popping }?.let(popSubmenu) },
                    onHeaderClick = null,
                    onEntryClick = { entry, itemTopInCard, itemHeight, cardWidthPx ->
                        if (entry.submenu != null) {
                            val cardScreenTop = latestRootTargetRect[0]?.top ?: minTopPx
                            pushSubmenu(entry, cardScreenTop + itemTopInCard, itemHeight, cardWidthPx)
                        } else {
                            onDismissState.value()
                            entry.onClick?.invoke()
                        }
                    }
                )

                // Children 2..N: Stacked submenu cards
                activeSubmenus.forEachIndexed { index, sub ->
                    val depthAbove = activeSubmenus
                        .drop(index + 1)
                        .fold(0f) { acc, s -> acc + s.unfold.value.coerceIn(0f, 1f) }
                    val nextSub = activeSubmenus.getOrNull(index + 1)
                    val u = sub.unfold.value
                    val widthProgress = (u.coerceIn(0f, 1f) / 0.30f).coerceIn(0f, 1f)
                    val fromW = with(density) { sub.parentCardWidthPx.toDp() }.coerceAtLeast(188.dp)
                    val targetMinW = (fromW * POPUP_LEVEL_WIDTH_SCALE).coerceAtMost(276.dp)
                    val currentMinW = lerp(fromW, targetMinW, widthProgress)
                    val isTopInteractive = !closing && !sub.popping &&
                        activeSubmenus.drop(index + 1).all { it.popping }
                    val isReceding = activeSubmenus.drop(index + 1).any { !it.popping }
                    val hideSubDuringReturn = effectivePhase == MorphPhase.CLOSING && index < activeSubmenus.lastIndex
                    val subScreenTop = sub.lastScreenRect?.top ?: (sub.originScreenTop - cardInsetPx)
                    val subPivotLocalY = if (nextSub != null) {
                        (nextSub.originScreenTop - subScreenTop).coerceAtLeast(0f)
                    } else {
                        0f
                    }

                    FlPopoverCard(
                        levelKey = "sub_${sub.level.id}_$index",
                        depthAbove = depthAbove,
                        pivotLocalY = subPivotLocalY,
                        unfold = u,
                        originTopProvider = {
                            val top = sub.lastScreenRect?.top ?: (sub.originScreenTop - cardInsetPx)
                            (sub.originScreenTop - top).coerceAtLeast(0f)
                        },
                        originItemHeight = sub.originItemHeight,
                        minWidth = currentMinW,
                        maxWidth = 276.dp,
                        shadowColor = shadowColor,
                        header = sub.level,
                        items = sub.level.items,
                        coveredEntryId = nextSub?.originEntryId,
                        interactive = isTopInteractive,
                        receding = isReceding,
                        renderSurface = !showPlatter,
                        elasticEnabled = effectivePhase == MorphPhase.SETTLED && !isReceding && !sub.popping,
                        hidden = hideSubDuringReturn,
                        onTapReceding = { activeSubmenus.lastOrNull { !it.popping }?.let(popSubmenu) },
                        onHeaderClick = {
                            if (sub.popping) {
                                sub.popping = false
                                scope.launch {
                                    sub.unfold.animateTo(
                                        targetValue = 1f,
                                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f)
                                    )
                                }
                            } else {
                                popSubmenu(sub)
                            }
                        },
                        onEntryClick = { entry, itemTopInCard, itemHeight, cardWidthPx ->
                            if (entry.submenu != null) {
                                val parentTop = sub.lastScreenRect?.top ?: subScreenTop
                                pushSubmenu(entry, parentTop + itemTopInCard, itemHeight, cardWidthPx)
                            } else {
                                onDismissState.value()
                                entry.onClick?.invoke()
                            }
                        }
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        ) { measurables, constraints ->
            val loose = Constraints(
                minWidth = 0,
                maxWidth = constraints.maxWidth,
                minHeight = 0,
                maxHeight = constraints.maxHeight
            )
            val platterPlaceable = measurables[0].measure(constraints)
            val rootPlaceable = measurables[1].measure(loose)
            val rootW = rootPlaceable.width.toFloat()
            val rootH = rootPlaceable.height.toFloat()

            val rootLeft = (localAnchor.right - rootW)
                .coerceIn(marginPx, (overlayW - marginPx - rootW).coerceAtLeast(marginPx))
            val rootTop = (localAnchor.top - overlapPx)
                .coerceIn(minTopPx, (overlayH - marginPx - rootH).coerceAtLeast(minTopPx))
            val rootRight = rootLeft + rootW
            val rootTargetRect = Rect(rootLeft, rootTop, rootRight, rootTop + rootH)
            latestRootTargetRect[0] = rootTargetRect

            val subPlaceables = measurables.drop(2).map { it.measure(loose) }

            // Compute submenu placements anchored at rootRight and itemTop
            val subRects = subPlaceables.mapIndexed { idx, placeable ->
                val sub = activeSubmenus[idx]
                val sw = placeable.width.toFloat()
                val sh = placeable.height.toFloat()
                val sLeft = (rootRight - sw)
                    .coerceIn(marginPx, (overlayW - marginPx - sw).coerceAtLeast(marginPx))
                val rawTop = sub.originScreenTop - cardInsetPx
                val maxTop = (overlayH - marginPx - sh).coerceAtLeast(minTopPx)
                val sTop = rawTop.coerceIn(minTopPx, maxTop)
                Rect(sLeft, sTop, sLeft + sw, sTop + sh).also { sub.lastScreenRect = it }
            }

            layout(constraints.maxWidth, constraints.maxHeight) {
                platterPlaceable.placeRelative(0, 0)

                when {
                    effectivePhase == MorphPhase.OPENING && activeSubmenus.isEmpty() -> {
                        val snap = computeOpeningFrame(
                            time = effectiveOpenElapsed,
                            cardRect = rootTargetRect,
                            anchor = localAnchor,
                            cardRadiusPx = cardRadiusPx,
                            dropletBlendPx = dropletBlendPx,
                            rimDepthPx = rimDepthPx,
                            dipRefDistPx = dipRefDistPx,
                            dipBasePx = dipBasePx
                        )
                        val settled = snap.progress.coerceIn(0f, 1f)
                        val platter = snap.platter
                        val contentScale = (platter.width / max(1f, rootW)).coerceAtLeast(0.01f)
                        val tx = platter.center.x - (rootW * 0.5f) * contentScale
                        val ty = platter.center.y - (rootH * 0.5f) * contentScale
                        val localL = (platter.left - tx) / contentScale
                        val localT = (platter.top - ty) / contentScale
                        val localR = (platter.right - tx) / contentScale
                        val localB = (platter.bottom - ty) / contentScale
                        val localRadius = snap.radius / contentScale

                        val openBlurDp = sqrt(
                            (POPUP_OPEN_CONTENT_BLUR * (1f - settled)).let { it * it } +
                                (POPUP_OPEN_BLUR_BUMP * riseAndFall(effectiveOpenElapsed, 0.069f, 2.1f)).let { it * it }
                        )
                        val openBlurPx = openBlurDp * density.density

                        rootPlaceable.placeWithLayer(0, 0) {
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = tx
                            translationY = ty
                            scaleX = contentScale
                            scaleY = contentScale
                            alpha = settled
                            shape = LocalRoundedRectShape(localL, localT, localR, localB, localRadius)
                            clip = true
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                renderEffect = if (openBlurPx > 0.5f) {
                                    BlurEffect(openBlurPx, openBlurPx, TileMode.Decal)
                                } else {
                                    null
                                }
                            }
                        }
                    }

                    effectivePhase == MorphPhase.CLOSING && closingPlatter != null && closingContentSource != null -> {
                        val platter = closingPlatter!!
                        val source = closingContentSource!!
                        val reveal = closingReveal.coerceIn(0f, 1f)
                        val closingTopIndex = activeSubmenus.lastIndex
                        val closeBlurPx = POPUP_MAX_CONTENT_BLUR * (1f - reveal) * density.density

                        if (closingTopIndex < 0) {
                            val contentScale = min(
                                platter.width / max(1f, rootW),
                                platter.height / max(1f, rootH)
                            ).coerceAtLeast(0.01f)
                            val tx = platter.center.x - (rootW * 0.5f) * contentScale
                            val ty = platter.center.y - (rootH * 0.5f) * contentScale
                            val localL = (platter.left - tx) / contentScale
                            val localT = (platter.top - ty) / contentScale
                            val localR = (platter.right - tx) / contentScale
                            val localB = (platter.bottom - ty) / contentScale
                            val localRadius = closingRadius / contentScale

                            rootPlaceable.placeWithLayer(0, 0) {
                                transformOrigin = TransformOrigin(0f, 0f)
                                translationX = tx
                                translationY = ty
                                scaleX = contentScale
                                scaleY = contentScale
                                alpha = reveal
                                shape = LocalRoundedRectShape(localL, localT, localR, localB, localRadius)
                                clip = true
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    renderEffect = if (closeBlurPx > 0.5f) {
                                        BlurEffect(closeBlurPx, closeBlurPx, TileMode.Decal)
                                    } else {
                                        null
                                    }
                                }
                            }
                        } else {
                            // Top submenu card fades into the returning platter
                            val topPlaceable = subPlaceables[closingTopIndex]
                            val sw = max(1f, topPlaceable.width.toFloat())
                            val sh = max(1f, topPlaceable.height.toFloat())
                            val contentScale = min(
                                platter.width / max(1f, source.width),
                                platter.height / max(1f, source.height)
                            ).coerceAtLeast(0.01f)
                            val tx = platter.center.x - (sw * 0.5f) * contentScale
                            val ty = platter.center.y - (sh * 0.5f) * contentScale
                            val localL = (platter.left - tx) / contentScale
                            val localT = (platter.top - ty) / contentScale
                            val localR = (platter.right - tx) / contentScale
                            val localB = (platter.bottom - ty) / contentScale
                            val localRadius = closingRadius / contentScale

                            topPlaceable.placeWithLayer(0, 0) {
                                transformOrigin = TransformOrigin(0f, 0f)
                                translationX = tx
                                translationY = ty
                                scaleX = contentScale
                                scaleY = contentScale
                                alpha = reveal
                                shape = LocalRoundedRectShape(localL, localT, localR, localB, localRadius)
                                clip = true
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    renderEffect = if (closeBlurPx > 0.5f) {
                                        BlurEffect(closeBlurPx, closeBlurPx, TileMode.Decal)
                                    } else {
                                        null
                                    }
                                }
                            }
                        }
                    }

                    previewP > 0.001f && activeSubmenus.isEmpty() -> {
                        val previewScale = flLerp(1f, 0.72f, previewP)
                        val previewCenter = Offset(
                            x = flLerp(rootTargetRect.center.x, localAnchor.center.x, previewP * 0.38f),
                            y = flLerp(rootTargetRect.center.y, localAnchor.center.y, previewP * 0.38f)
                        )
                        val tx = previewCenter.x - (rootW * 0.5f) * previewScale
                        val ty = previewCenter.y - (rootH * 0.5f) * previewScale

                        rootPlaceable.placeWithLayer(0, 0) {
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = tx
                            translationY = ty
                            scaleX = previewScale
                            scaleY = previewScale
                        }
                    }

                    else -> {
                        rootPlaceable.placeRelative(rootLeft.roundToInt(), rootTop.roundToInt())
                        subPlaceables.forEachIndexed { idx, placeable ->
                            val r = subRects[idx]
                            placeable.placeRelative(r.left.roundToInt(), r.top.roundToInt())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlPopoverCard(
    levelKey: String,
    depthAbove: Float,
    pivotLocalY: Float,
    unfold: Float,
    originTopProvider: (() -> Float)?,
    originItemHeight: Float?,
    minWidth: Dp,
    maxWidth: Dp,
    shadowColor: Color,
    header: FlMenuLevel?,
    items: List<FlMenuItem>,
    coveredEntryId: String?,
    interactive: Boolean,
    receding: Boolean,
    renderSurface: Boolean,
    elasticEnabled: Boolean,
    hidden: Boolean,
    onTapReceding: () -> Unit,
    onHeaderClick: (() -> Unit)?,
    onEntryClick: (entry: FlMenuEntry, itemTopInCard: Float, itemHeight: Float, cardWidthPx: Float) -> Unit
) {
    val colors = LocalFlColors.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val cardInsetPx = with(density) { 8.dp.toPx() }
    val cardRadiusPx = with(density) { 24.dp.toPx() }
    val itemRadiusPx = with(density) { 14.dp.toPx() }
    val shadowBlurPx = with(density) { 22.dp.toPx() }
    val shadowOffsetYPx = with(density) { 8.dp.toPx() }

    val clampedUnfold = unfold.coerceIn(0f, 1f)
    val recedeScale = (1f - POPUP_LEVEL_SCALE_STEP * depthAbove).coerceAtLeast(0.84f)
    val dimAlpha = (POPUP_LEVEL_DIM_STEP * depthAbove).coerceIn(0f, 0.40f)
    val shadowStrength = if (receding) {
        (1f - depthAbove * (1f / 3f)).coerceAtLeast(1f / 6f)
    } else if (header != null) {
        clampedUnfold
    } else {
        1f
    }

    var cardCoords by remember(levelKey) { mutableStateOf<LayoutCoordinates?>(null) }
    var cardSizePx by remember(levelKey) { mutableStateOf(Size.Zero) }
    val rowGeometries = remember(levelKey) { mutableStateMapOf<String, RowGeometry>() }
    val rowTargets = remember(levelKey) { LinkedHashMap<String, RowHitTarget>() }
    var pressedRowId by remember(levelKey) { mutableStateOf<String?>(null) }

    val validRowIds = remember(items) {
        buildSet {
            add("__header__")
            items.forEach { if (it is FlMenuEntry) add(it.id) }
        }
    }
    LaunchedEffect(validRowIds) {
        rowTargets.keys.retainAll(validRowIds)
        rowGeometries.keys.retainAll(validRowIds)
    }

    val scrollState = rememberScrollState()
    val surfacePaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    val morphPath = remember { Path() }

    val interactiveState = rememberUpdatedState(interactive)
    val recedingState = rememberUpdatedState(receding)
    val onTapRecedingState = rememberUpdatedState(onTapReceding)

    if (hidden) {
        Box(modifier = Modifier.size(0.dp))
        return
    }

    fun computeMorphRect(size: Size): Rect {
        val full = Rect(0f, 0f, size.width, size.height)
        val originTop = originTopProvider?.invoke()
        if (originTop == null || originItemHeight == null || size.width <= 1f || size.height <= 1f) {
            return full
        }
        val itemRect = Rect(
            left = cardInsetPx.coerceAtMost(size.width * 0.45f),
            top = originTop.coerceIn(0f, max(0f, size.height - originItemHeight)),
            right = (size.width - cardInsetPx).coerceAtLeast(size.width * 0.55f),
            bottom = (originTop + originItemHeight).coerceIn(originItemHeight.coerceAtMost(size.height), size.height)
        )
        return Rect(
            left = flLerp(itemRect.left, full.left, unfold),
            top = flLerp(itemRect.top, full.top, unfold),
            right = flLerp(itemRect.right, full.right, unfold),
            bottom = flLerp(itemRect.bottom, full.bottom, unfold)
        )
    }

    fun currentMorphRadius(): Float {
        if (originTopProvider == null) return cardRadiusPx
        return max(0f, flLerp(itemRadiusPx, cardRadiusPx, unfold))
    }

    fun hitRowAt(pos: Offset): RowHitTarget? {
        for (target in rowTargets.values) {
            if (target.bounds.contains(pos)) return target
        }
        return null
    }

    Box(
        modifier = Modifier
            .widthIn(min = minWidth, max = maxWidth)
            .onGloballyPositioned { coords ->
                cardCoords = coords
                cardSizePx = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
            }
            .then(if (elasticEnabled) Modifier.flElasticPress() else Modifier)
            .graphicsLayer {
                val pivotYFraction = if (size.height > 1f) {
                    (pivotLocalY / size.height).coerceIn(0f, 1f)
                } else {
                    0f
                }
                transformOrigin = TransformOrigin(1f, pivotYFraction)
                scaleX = recedeScale
                scaleY = recedeScale
                alpha = if (header != null) {
                    (unfold / 0.15f).coerceIn(0f, 1f)
                } else {
                    1f
                }
            }
            .drawBehind {
                if (!renderSurface || size.width <= 1f || size.height <= 1f) return@drawBehind
                val rect = computeMorphRect(size)
                if (rect.width <= 0.5f || rect.height <= 0.5f) return@drawBehind
                val r = currentMorphRadius().coerceIn(0f, min(rect.width, rect.height) * 0.5f)
                morphPath.reset()
                morphPath.addRoundRect(
                    RoundRect(
                        left = rect.left,
                        top = rect.top,
                        right = rect.right,
                        bottom = rect.bottom,
                        cornerRadius = CornerRadius(r, r)
                    )
                )
                val nativeCanvas = drawContext.canvas.nativeCanvas
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    surfacePaint.color = colors.sheet.toArgb()
                    if (shadowStrength > 0.01f) {
                        surfacePaint.setShadowLayer(
                            max(1f, shadowBlurPx * shadowStrength),
                            0f,
                            shadowOffsetYPx * shadowStrength,
                            shadowColor.copy(alpha = shadowColor.alpha * shadowStrength).toArgb()
                        )
                    } else {
                        surfacePaint.clearShadowLayer()
                    }
                    nativeCanvas.drawPath(morphPath.asAndroidPath(), surfacePaint)
                    surfacePaint.clearShadowLayer()
                } else {
                    drawRoundRect(
                        color = colors.sheet,
                        topLeft = Offset(rect.left, rect.top),
                        size = Size(rect.width, rect.height),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
            }
            // Clip card content & dim overlay strictly to the item-origin morphing rect
            .graphicsLayer {
                val rect = computeMorphRect(size)
                val r = currentMorphRadius()
                shape = LocalRoundedRectShape(rect.left, rect.top, rect.right, rect.bottom, r)
                clip = true
            }
            // Press-and-slide pointer tracking across menu rows (matches _RowPressRecognizer)
            .pointerInput(levelKey) {
                var dwellJob: Job? = null
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (recedingState.value) {
                        // Wait for tap up on receding parent card to fold the submenu above it
                        var movedFar = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                movedFar = true
                            }
                            if (!change.pressed) {
                                if (!movedFar && !change.isConsumed) {
                                    change.consume()
                                    onTapRecedingState.value()
                                }
                                break
                            }
                        }
                        return@awaitEachGesture
                    }
                    if (!interactiveState.value) return@awaitEachGesture

                    val canScroll = scrollState.canScrollForward || scrollState.canScrollBackward
                    var landedViaDwell = false
                    var cancelledForScroll = false
                    val initialTarget = hitRowAt(down.position)
                    pressedRowId = initialTarget?.id

                    fun scheduleDwell(target: RowHitTarget?) {
                        dwellJob?.cancel()
                        dwellJob = null
                        if (target != null && target.togglesSubmenu) {
                            dwellJob = scope.launch {
                                delay(POPUP_ROW_DWELL_MS)
                                if (pressedRowId == target.id && interactiveState.value) {
                                    landedViaDwell = true
                                    if (UiBridge.hapticFeedback.value) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    pressedRowId = null
                                    target.onActivate()
                                }
                            }
                        }
                    }

                    scheduleDwell(initialTarget)
                    var lastPos = down.position

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            dwellJob?.cancel()
                            dwellJob = null
                            val releasePos = change?.position ?: lastPos
                            val finalTarget = if (!cancelledForScroll && !landedViaDwell && interactiveState.value) {
                                hitRowAt(releasePos)
                            } else {
                                null
                            }
                            pressedRowId = null
                            if (change != null && finalTarget != null) {
                                change.consume()
                                finalTarget.onActivate()
                            }
                            break
                        }

                        lastPos = change.position
                        if (canScroll && scrollState.isScrollInProgress) {
                            cancelledForScroll = true
                            dwellJob?.cancel()
                            pressedRowId = null
                            continue
                        }
                        if (!canScroll && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            change.consume()
                        }

                        val hovered = hitRowAt(change.position)
                        val hoveredId = hovered?.id
                        if (hoveredId != pressedRowId) {
                            landedViaDwell = false
                            pressedRowId = hoveredId
                            if (hoveredId != null && UiBridge.hapticFeedback.value) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            scheduleDwell(hovered)
                        }
                    }
                }
            }
    ) {
        Column(
            modifier = Modifier
                .padding(8.dp)
                .heightIn(max = 380.dp)
                .verticalScroll(scrollState)
        ) {
            if (header != null && onHeaderClick != null) {
                val headerId = "__header__"
                FlPopoverHeaderRow(
                    title = header.title,
                    iconRes = header.iconRes,
                    chevronRotation = 90f * clampedUnfold,
                    pressed = pressedRowId == headerId,
                    enabled = interactive,
                    onClick = onHeaderClick,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val root = cardCoords ?: return@onGloballyPositioned
                        val topLeft = root.localPositionOf(coords, Offset.Zero)
                        rowTargets[headerId] = RowHitTarget(
                            id = headerId,
                            bounds = Rect(
                                topLeft.x,
                                topLeft.y,
                                topLeft.x + coords.size.width,
                                topLeft.y + coords.size.height
                            ),
                            togglesSubmenu = false,
                            onActivate = onHeaderClick
                        )
                    }
                )
                FlPopoverDividerRow()
            }

            val itemsAlpha = if (header != null) {
                ((unfold - 0.05f) / 0.35f).coerceIn(0f, 1f)
            } else {
                1f
            }

            Column(modifier = Modifier.alpha(itemsAlpha)) {
                items.forEach { item ->
                    when (item) {
                        is FlMenuDivider -> FlPopoverDividerRow()
                        is FlMenuEntry -> {
                            val isCovered = coveredEntryId != null && item.id == coveredEntryId
                            val activateEntry = {
                                val geom = rowGeometries[item.id]
                                val itemTop = geom?.top ?: cardInsetPx
                                val itemH = geom?.height ?: with(density) { 44.dp.toPx() }
                                onEntryClick(item, itemTop, itemH, cardSizePx.width)
                            }
                            FlPopoverEntryRow(
                                entry = item,
                                pressed = pressedRowId == item.id && interactive,
                                covered = isCovered,
                                enabled = interactive,
                                onClick = activateEntry,
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    val root = cardCoords ?: return@onGloballyPositioned
                                    val topLeft = root.localPositionOf(coords, Offset.Zero)
                                    val h = coords.size.height.toFloat()
                                    rowGeometries[item.id] = RowGeometry(topLeft.y, h)
                                    rowTargets[item.id] = RowHitTarget(
                                        id = item.id,
                                        bounds = Rect(
                                            topLeft.x,
                                            topLeft.y,
                                            topLeft.x + coords.size.width,
                                            topLeft.y + h
                                        ),
                                        togglesSubmenu = item.submenu != null,
                                        onActivate = activateEntry
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // Receding parent dim veil (matches `popup.dart:2662` & `3117`)
        if (dimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(colors.page.copy(alpha = dimAlpha))
            )
        }
    }
}

@Composable
private fun FlPopoverHeaderRow(
    title: String,
    @DrawableRes iconRes: Int,
    chevronRotation: Float,
    pressed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalFlColors.current
    val pressedOverlay = if (colors.isDark) Color(0x40CCCCCC) else Color(0x66BCBCBC)
    val rowBg by animateColorAsState(
        targetValue = if (pressed) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 60 else 140),
        label = "flPopoverHeaderBg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) {
                    onClick {
                        onClick()
                        true
                    }
                }
            }
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.primary),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.primary,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Image(
            painter = painterResource(id = R.drawable.ic_chevron_right),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.primary),
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = chevronRotation }
        )
    }
}

@Composable
private fun FlPopoverEntryRow(
    entry: FlMenuEntry,
    pressed: Boolean,
    covered: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalFlColors.current
    val pressedOverlay = if (colors.isDark) Color(0x40CCCCCC) else Color(0x66BCBCBC)
    val rowBg by animateColorAsState(
        targetValue = if (pressed) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 60 else 140),
        label = "flPopoverRowBg"
    )

    val showsSubmenu = entry.submenu != null || entry.hasSubmenu
    val showsCheck = entry.selected && !showsSubmenu
    val hasTrailing = showsSubmenu || showsCheck

    val fgColor = when {
        entry.destructive -> colors.danger
        entry.selected -> colors.primary
        else -> colors.onSurface
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (covered) 0f else 1f)
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) {
                    onClick {
                        onClick()
                        true
                    }
                }
            }
            .padding(
                start = 12.dp,
                top = 12.dp,
                bottom = 12.dp,
                end = if (hasTrailing) 8.dp else 12.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = entry.iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(fgColor),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        BasicText(
            text = entry.label,
            style = TextStyle(
                color = fgColor,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = if (entry.selected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (showsSubmenu) {
            Spacer(modifier = Modifier.width(8.dp))
            Image(
                painter = painterResource(id = R.drawable.ic_chevron_right),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onSurfaceSecondary),
                modifier = Modifier.size(16.dp)
            )
        } else if (showsCheck) {
            Spacer(modifier = Modifier.width(8.dp))
            Image(
                painter = painterResource(id = R.drawable.ic_check),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.primary),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun FlPopoverDividerRow() {
    val colors = LocalFlColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .height(1.dp)
            .background(colors.divider)
    )
}

/**
 * FlClash 72dp top bar with left title + subtitle, right [FlTonalButtonGroup] (search + optional
 * collapse-all) + 10dp gap + 44dp circular overflow button, smoothly morphing into a full-width
 * 46dp rounded pill search field when [searchActive] is true.
 */
@Composable
fun FlExpandableSearchTopBar(
    title: String,
    subtitle: String? = null,
    searchActive: Boolean,
    searchQuery: String,
    searchPlaceholder: String,
    onSearchActiveChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCollapseAll: Boolean = false,
    allCollapsed: Boolean = false,
    onToggleCollapseAll: (() -> Unit)? = null,
    searchContentDescription: String? = null,
    collapseContentDescription: String? = null,
    menuContentDescription: String? = null,
    clearSearchContentDescription: String? = null
) {
    val colors = LocalFlColors.current
    val focusRequester = remember { FocusRequester() }

    val expandProgress by animateFloatAsState(
        targetValue = if (searchActive) 1f else 0f,
        animationSpec = if (searchActive) {
            spring(dampingRatio = 0.75f, stiffness = 390f)
        } else {
            spring(dampingRatio = 0.75f, stiffness = 600f)
        },
        label = "flSearchBarExpand"
    )

    LaunchedEffect(searchActive) {
        if (searchActive) {
            focusRequester.requestFocus()
        }
    }

    val clampedProgress = expandProgress.coerceIn(0f, 1f)
    val titleRowAlpha = (1f - clampedProgress * 2.2f).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val barMaxWidth = maxWidth
        val collapsedPillWidth = if (showCollapseAll && onToggleCollapseAll != null) 88.dp else 44.dp

        if (titleRowAlpha > 0.01f) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = titleRowAlpha
                        val s = 1f - 0.03f * clampedProgress
                        scaleX = s
                        scaleY = s
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    BasicText(
                        text = title,
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 24.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrEmpty()) {
                        BasicText(
                            text = subtitle,
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                val groupActions = buildList {
                    add(
                        FlTonalButtonAction(
                            iconRes = R.drawable.ic_search,
                            contentDescription = searchContentDescription,
                            onClick = { onSearchActiveChange(true) }
                        )
                    )
                    if (showCollapseAll && onToggleCollapseAll != null) {
                        add(
                            FlTonalButtonAction(
                                iconRes = if (allCollapsed) {
                                    R.drawable.ic_unfold_more
                                } else {
                                    R.drawable.ic_unfold_less
                                },
                                contentDescription = collapseContentDescription,
                                onClick = onToggleCollapseAll
                            )
                        )
                    }
                }

                FlTonalButtonGroup(actions = groupActions)

                Spacer(modifier = Modifier.width(10.dp))

                FlTonalIconButton(
                    iconRes = R.drawable.ic_more_vert,
                    contentDescription = menuContentDescription,
                    onClick = onMenuClick,
                    size = 44.dp
                )
            }
        }

        if (searchActive || expandProgress > 0.01f) {
            val pillWidth = lerp(collapsedPillWidth, barMaxWidth, clampedProgress)
            val contentAlpha = ((clampedProgress - 0.15f) / 0.55f).coerceIn(0f, 1f)

            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(pillWidth)
                    .height(46.dp)
                    .graphicsLayer {
                        alpha = (clampedProgress / 0.25f).coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .background(colors.inset)
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_search),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.onSurfaceSecondary),
                    modifier = Modifier
                        .size(18.dp)
                        .alpha(contentAlpha)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .alpha(contentAlpha),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        BasicText(
                            text = searchPlaceholder,
                            style = TextStyle(
                                color = colors.onSurfaceTertiary,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = colors.onSurface,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {}),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .alpha(contentAlpha)
                        .flElasticPress()
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                onSearchQueryChange("")
                                onSearchActiveChange(false)
                            }
                        )
                        .semantics {
                            if (clearSearchContentDescription != null) {
                                contentDescription = clearSearchContentDescription
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.onSurfaceSecondary),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
