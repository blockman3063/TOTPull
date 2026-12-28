package io.blockman.totpull.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Paint as AndroidPaint
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import io.blockman.totpull.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * FlClash (`prism_ui`) continuous corner radius tokens.
 */
object FlCorners {
    val Card: Dp = 16.dp
    val Section: Dp = 26.dp
    val Sheet: Dp = 28.dp
    val Dialog: Dp = 32.dp
    val Pill: Dp = 100.dp
}

/**
 * FlClash 4-level tonal surface palette (`page`, `card`, `block`, `inset`, plus elevated `sheet`)
 * paired with primary and semantic status colors.
 */
@Immutable
data class FlColors(
    val isDark: Boolean,
    val page: Color,
    val card: Color,
    val block: Color,
    val inset: Color,
    val sheet: Color,
    val onSurface: Color,
    val onSurfaceSecondary: Color,
    val onSurfaceTertiary: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val divider: Color
)

val LocalFlColors = compositionLocalOf { flLightColors() }

object FlTheme {
    val colors: FlColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFlColors.current
}

/**
 * Static FlClash-inspired light palette seeded from TOTPull blue (#2F6FED).
 */
fun flLightColors(): FlColors = FlColors(
    isDark = false,
    page = Color(0xFFF3F4F8),
    card = Color(0xFFFFFFFF),
    block = Color(0xFFF1F3F7),
    inset = Color(0xFFE6E9F0),
    sheet = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14161A),
    onSurfaceSecondary = Color(0xFF5D626E),
    onSurfaceTertiary = Color(0xFF8C919E),
    primary = Color(0xFF2F6FED),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF0E2B6B),
    danger = Color(0xFFD93A32),
    dangerContainer = Color(0xFFF7E2E1),
    success = Color(0xFF1E9E45),
    successContainer = Color(0xFFDCEEE1),
    warning = Color(0xFFC88010),
    warningContainer = Color(0xFFF6ECDC),
    divider = Color(0x1414161A)
)

/**
 * Static FlClash-inspired dark palette seeded from TOTPull blue (#6A9BFF).
 * Dark surfaces strictly ascend in tone: page (6-10) -> card (15) -> block (21) -> inset (27),
 * while `sheet` shifts up 1 tonal step above `card`.
 */
fun flDarkColors(amoledDark: Boolean = false): FlColors = FlColors(
    isDark = true,
    page = if (amoledDark) Color.Black else Color(0xFF101216),
    card = if (amoledDark) Color(0xFF15181E) else Color(0xFF1D2026),
    block = if (amoledDark) Color(0xFF20242C) else Color(0xFF262A32),
    inset = if (amoledDark) Color(0xFF2B303A) else Color(0xFF323742),
    sheet = if (amoledDark) Color(0xFF1D2129) else Color(0xFF242830),
    onSurface = Color(0xFFF4F6FA),
    onSurfaceSecondary = Color(0xFFA0A5B2),
    onSurfaceTertiary = Color(0xFF6F7584),
    primary = Color(0xFF6A9BFF),
    onPrimary = Color(0xFF091B3D),
    primaryContainer = Color(0xFF1F3868),
    onPrimaryContainer = Color(0xFFDCE7FF),
    danger = Color(0xFFFF7B72),
    dangerContainer = Color(0xFF3A1D1C),
    success = Color(0xFF4FD98C),
    successContainer = Color(0xFF163322),
    warning = Color(0xFFE8B04B),
    warningContainer = Color(0xFF362A14),
    divider = Color(0x1AF4F6FA)
)

/**
 * Resolves Monet dynamic colors directly from platform resources on Android 12+ (API 31+),
 * falling back to TOTPull's static FlClash palette on older APIs or when [dynamicColor] is false.
 */
fun resolveFlColors(
    context: Context,
    dark: Boolean,
    dynamicColor: Boolean,
    amoledDark: Boolean
): FlColors {
    if (!dynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return if (dark) flDarkColors(amoledDark) else flLightColors()
    }

    fun sys(resId: Int): Color = Color(ContextCompat.getColor(context, resId))

    val n0 = sys(android.R.color.system_neutral1_0)
    val n10 = sys(android.R.color.system_neutral1_10)
    val n50 = sys(android.R.color.system_neutral1_50)
    val n100 = sys(android.R.color.system_neutral1_100)
    val n700 = sys(android.R.color.system_neutral1_700)
    val n800 = sys(android.R.color.system_neutral1_800)
    val n900 = sys(android.R.color.system_neutral1_900)

    val n2_200 = sys(android.R.color.system_neutral2_200)
    val n2_300 = sys(android.R.color.system_neutral2_300)
    val n2_400 = sys(android.R.color.system_neutral2_400)
    val n2_500 = sys(android.R.color.system_neutral2_500)
    val n2_600 = sys(android.R.color.system_neutral2_600)

    val a100 = sys(android.R.color.system_accent1_100)
    val a200 = sys(android.R.color.system_accent1_200)
    val a300 = sys(android.R.color.system_accent1_300)
    val a500 = sys(android.R.color.system_accent1_500)
    val a600 = sys(android.R.color.system_accent1_600)
    val a700 = sys(android.R.color.system_accent1_700)
    val a800 = sys(android.R.color.system_accent1_800)
    val a900 = sys(android.R.color.system_accent1_900)

    return if (dark) {
        val basePage = if (amoledDark) Color.Black else n900
        val cardSurface = if (amoledDark) lerp(Color.Black, n800, 0.42f) else lerp(n900, n800, 0.45f)
        val blockSurface = if (amoledDark) lerp(n900, n800, 0.72f) else n800
        val insetSurface = lerp(n800, n700, 0.65f)
        val sheetSurface = if (amoledDark) lerp(n900, n800, 0.65f) else lerp(n800, n700, 0.15f)
        val onSurf = lerp(n50, n10, 0.50f)
        FlColors(
            isDark = true,
            page = basePage,
            card = cardSurface,
            block = blockSurface,
            inset = insetSurface,
            sheet = sheetSurface,
            onSurface = onSurf,
            onSurfaceSecondary = lerp(n2_200, n2_300, 0.50f),
            onSurfaceTertiary = n2_400,
            primary = lerp(a200, a300, 0.30f),
            onPrimary = a900,
            primaryContainer = a700,
            onPrimaryContainer = a100,
            danger = Color(0xFFFF7B72),
            dangerContainer = Color(0xFF3A1D1C),
            success = Color(0xFF4FD98C),
            successContainer = Color(0xFF163322),
            warning = Color(0xFFE8B04B),
            warningContainer = Color(0xFF362A14),
            divider = onSurf.copy(alpha = 0.10f)
        )
    } else {
        val onSurf = n900
        FlColors(
            isDark = false,
            page = lerp(n50, n100, 0.28f),
            card = n0,
            block = n50,
            inset = n100,
            sheet = n0,
            onSurface = onSurf,
            onSurfaceSecondary = lerp(n2_500, n2_600, 0.45f),
            onSurfaceTertiary = n2_400,
            primary = lerp(a500, a600, 0.55f),
            onPrimary = Color.White,
            primaryContainer = a100,
            onPrimaryContainer = a800,
            danger = Color(0xFFD93A32),
            dangerContainer = Color(0xFFF7E2E1),
            success = Color(0xFF1E9E45),
            successContainer = Color(0xFFDCEEE1),
            warning = Color(0xFFC88010),
            warningContainer = Color(0xFFF6ECDC),
            divider = onSurf.copy(alpha = 0.08f)
        )
    }
}

/**
 * Root theme provider supplying [LocalFlColors] and bridging [MiuixTheme] for any remaining
 * Miuix components.
 */
@Composable
fun FlTheme(
    themeMode: String = AppPrefs.THEME_SYSTEM,
    dynamicColor: Boolean = AppPrefs.supportsDynamicColor(),
    amoledDark: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        AppPrefs.THEME_DARK -> true
        AppPrefs.THEME_LIGHT -> false
        else -> systemDark
    }
    val context = LocalContext.current
    val view = LocalView.current
    val colors = remember(context, dark, dynamicColor, amoledDark) {
        resolveFlColors(context, dark, dynamicColor, amoledDark)
    }

    if (!view.isInEditMode) {
        SideEffect {
            val activity = context.findActivity() ?: return@SideEffect
            val window = activity.window
            val barColor = colors.page.toArgb()
            @Suppress("DEPRECATION")
            window.statusBarColor = barColor
            @Suppress("DEPRECATION")
            window.navigationBarColor = barColor
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !dark
            insetsController.isAppearanceLightNavigationBars = !dark
        }
    }

    MiuixTheme(
        colors = if (dark) darkColorScheme() else lightColorScheme()
    ) {
        CompositionLocalProvider(LocalFlColors provides colors) {
            content()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// ---------------------------------------------------------------------------
// Reusable FlClash (`prism_ui`) Compose primitives
// ---------------------------------------------------------------------------

/**
 * Exact `prism_ui` `ElasticPress` physics:
 * - Swells UPWARD on press (`growth = min(0.25f, 16dp / max(w, h))`) using bouncy spring
 *   `spring(dampingRatio = 0.593f, stiffness = 311f)`.
 * - Enforces the tap-snap rule: if released before `lift >= 0.975f`, finishes rising to `0.975f`
 *   before springing back to `0f` so quick taps still feel plump and jelly-like.
 * - Rubber-band directional drag stretch: `limit = min(w, h) * (7f / 32f)`,
 *   `pull = limit * (1 - 1 / (|d| * 0.55 / limit + 1)) * sign(d)`.
 *
 * Observes [PointerEventPass.Initial] without consuming events so child clickable targets
 * continue receiving taps cleanly.
 */
fun Modifier.flElasticPress(
    enabled: Boolean = true,
    maxGrowth: Float = 0.25f,
    growthReferenceDp: Dp = 16.dp
): Modifier = composed {
    if (!enabled) return@composed this

    val density = LocalDensity.current
    val growthRefPx = with(density) { growthReferenceDp.toPx() }
    val scope = rememberCoroutineScope()
    val lift = remember { Animatable(0f) }
    val pullX = remember { Animatable(0f) }
    val pullY = remember { Animatable(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    val pressSpring = remember {
        spring<Float>(dampingRatio = 0.593f, stiffness = 311f)
    }
    val snapRiseSpring = remember {
        spring<Float>(dampingRatio = 1f, stiffness = 560f)
    }
    val trackSpring = remember {
        spring<Float>(dampingRatio = 1f, stiffness = 900f)
    }

    this
        .onSizeChanged { size = it }
        .pointerInput(enabled) {
            var liftJob: Job? = null
            var pullJob: Job? = null
            awaitPointerEventScope {
                while (true) {
                    val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                    val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                        ?: continue
                    val pointerId = down.id
                    val startPos = down.position

                    liftJob?.cancel()
                    liftJob = scope.launch {
                        lift.animateTo(1f, animationSpec = pressSpring)
                    }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == pointerId }
                        if (change == null || !change.pressed) {
                            break
                        }
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val shortest = min(w, h)
                        val limit = (shortest * (7f / 32f)).coerceAtLeast(1f)
                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        val targetX = rubberBand(dx, limit)
                        val targetY = rubberBand(dy, limit)

                        pullJob?.cancel()
                        pullJob = scope.launch {
                            launch { pullX.animateTo(targetX, animationSpec = trackSpring) }
                            launch { pullY.animateTo(targetY, animationSpec = trackSpring) }
                        }
                    }

                    pullJob?.cancel()
                    pullJob = scope.launch {
                        launch { pullX.animateTo(0f, animationSpec = pressSpring) }
                        launch { pullY.animateTo(0f, animationSpec = pressSpring) }
                    }

                    liftJob?.cancel()
                    liftJob = scope.launch {
                        if (lift.value < 0.975f) {
                            lift.animateTo(0.975f, animationSpec = snapRiseSpring)
                        }
                        lift.animateTo(0f, animationSpec = pressSpring)
                    }
                }
            }
        }
        .graphicsLayer {
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            if (w > 0f && h > 0f) {
                val longest = max(w, h)
                val growth = min(maxGrowth, growthRefPx / longest)
                val swell = 1f + growth * lift.value
                val px = pullX.value
                val py = pullY.value
                scaleX = swell * (1f + abs(px) / w * 0.5f)
                scaleY = swell * (1f + abs(py) / h * 0.5f)
                translationX = px
                translationY = py
            }
        }
}

/**
 * Clean compatibility wrapper delegating to [flElasticPress] so existing callers
 * automatically receive authentic FlClash (`prism_ui`) upward elastic swell physics.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.flJellyPress(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f
): Modifier = this.flElasticPress()

/**
 * FlClash (`prism_ui/lib/press_surface.dart` + `card_surface.dart`) subtle tonal press highlight:
 * `75ms` crisp ease-out in on touch down, `200ms` smooth ease-out release on pointer up/cancel.
 * Observes [PointerEventPass.Initial] without consuming pointer events.
 */
fun Modifier.flPressSurface(
    enabled: Boolean = true,
    shape: Shape? = null,
    highlightAlpha: Float = 0.09f
): Modifier = composed {
    if (!enabled) return@composed this

    val colors = LocalFlColors.current
    val scope = rememberCoroutineScope()
    val pressAlpha = remember { Animatable(0f) }
    val overlayTint = if (colors.isDark) Color.White else colors.onSurface

    this
        .pointerInput(enabled) {
            var animJob: Job? = null
            val cancelSlop = viewConfiguration.touchSlop * 2.5f
            awaitPointerEventScope {
                while (true) {
                    val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                    val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                        ?: continue
                    val pointerId = down.id
                    val startPos = down.position

                    animJob?.cancel()
                    animJob = scope.launch {
                        pressAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 75)
                        )
                    }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == pointerId }
                        if (change == null || !change.pressed) {
                            break
                        }
                        if ((change.position - startPos).getDistance() > cancelSlop) {
                            break
                        }
                    }

                    animJob?.cancel()
                    animJob = scope.launch {
                        pressAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 200)
                        )
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            val p = pressAlpha.value
            if (p > 0.005f) {
                val color = overlayTint.copy(alpha = (highlightAlpha * p).coerceIn(0f, 1f))
                if (shape != null) {
                    drawOutline(
                        outline = shape.createOutline(size, layoutDirection, this),
                        color = color
                    )
                } else {
                    drawRect(color = color)
                }
            }
        }
}

/**
 * Reusable FlClash tonal card surface combining [flElasticPress] and [flPressSurface].
 */
@Composable
fun FlCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(FlCorners.Card),
    backgroundColor: Color = LocalFlColors.current.card,
    elastic: Boolean = onClick != null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .then(if (elastic) Modifier.flElasticPress() else Modifier)
            .clip(shape)
            .background(backgroundColor)
            .then(if (onClick != null) Modifier.flPressSurface(shape = shape) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        role = Role.Button,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        content = content
    )
}

/**
 * Exact 1:1 port of FlClash `prism_ui/lib/switch.dart`:
 * - 52x32dp solid tonal capsule track (no outline strokes or circular ripples)
 * - 24dp resting thumb -> 34x22dp mid-travel horizontal stretch (`sin(pi * t)`)
 * - Press & drag lift toward 34-38dp brightening toward white with a soft drop shadow proud over the track
 * - 300ms `easeOutBack` travel + 200ms tap lift pulse + continuous horizontal thumb drag
 */
@Composable
fun FlSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = LocalFlColors.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()

    val effectiveEnabled = enabled && onCheckedChange != null
    val checkedState = rememberUpdatedState(checked)
    val onCheckedChangeState = rememberUpdatedState(onCheckedChange)

    val toggleAnim = remember { Animatable(if (checked) 1f else 0f) }
    val pressAnim = remember { Animatable(0f) }
    var useBackCurve by remember { mutableStateOf(true) }
    var animDirectionForward by remember { mutableStateOf(checked) }
    var dragging by remember { mutableStateOf(false) }
    var liftPulseJob by remember { mutableStateOf<Job?>(null) }

    val easeOutCubicSpec = remember {
        tween<Float>(durationMillis = 150, easing = CubicBezierEasing(0.33f, 1f, 0.68f, 1f))
    }

    fun triggerTapLiftPulse() {
        liftPulseJob?.cancel()
        liftPulseJob = scope.launch {
            pressAnim.animateTo(1f, animationSpec = easeOutCubicSpec)
            delay(200)
            pressAnim.animateTo(0f, animationSpec = easeOutCubicSpec)
        }
    }

    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        if (!dragging && abs(toggleAnim.value - target) > 1e-3f) {
            val across = abs(toggleAnim.value - target) > 0.5f
            useBackCurve = true
            animDirectionForward = checked
            if (across && effectiveEnabled && pressAnim.targetValue < 0.5f) {
                triggerTapLiftPulse()
            }
            toggleAnim.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = 300, easing = LinearEasing)
            )
        }
    }

    val trackWidthDp = 52.dp
    val trackHeightDp = 32.dp
    val travelPx = with(density) { (trackWidthDp - trackHeightDp).toPx() }
    val thumbShadowPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    val thumbPath = remember { Path() }

    val offTrackColor = if (colors.isDark) {
        colors.inset
    } else {
        lerp(colors.inset, colors.onSurface, 0.08f)
    }
    val offThumbColor = if (colors.isDark) {
        colors.onSurface.copy(alpha = 0.88f)
    } else {
        Color.White
    }

    Box(
        modifier = modifier
            .size(width = trackWidthDp, height = trackHeightDp)
            .alpha(if (effectiveEnabled) 1f else 0.45f)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                if (effectiveEnabled) {
                    onClick {
                        onCheckedChangeState.value?.invoke(!checkedState.value)
                        true
                    }
                }
            }
            .pointerInput(effectiveEnabled, layoutDirection) {
                if (!effectiveEnabled) return@pointerInput
                val rtlSign = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                val dragSlop = viewConfiguration.touchSlop * 0.45f

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val startX = down.position.x
                    var localDragging = false
                    var dragValue = toggleAnim.value
                    liftPulseJob?.cancel()
                    scope.launch {
                        pressAnim.animateTo(1f, animationSpec = easeOutCubicSpec)
                    }

                    var lastX = startX
                    var cancelled = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val dx = change.position.x - lastX
                        lastX = change.position.x

                        if (!localDragging && abs(change.position.x - startX) > dragSlop) {
                            localDragging = true
                            dragging = true
                            useBackCurve = false
                            dragValue = toggleAnim.value
                        }
                        if (localDragging) {
                            change.consume()
                            val deltaFraction = (dx * rtlSign) / max(1f, travelPx)
                            dragValue = (dragValue + deltaFraction).coerceIn(0f, 1f)
                            val snapped = dragValue
                            scope.launch { toggleAnim.snapTo(snapped) }
                        }
                    }

                    if (cancelled) {
                        dragging = false
                        scope.launch { pressAnim.animateTo(0f, animationSpec = easeOutCubicSpec) }
                        val rest = if (checkedState.value) 1f else 0f
                        scope.launch {
                            useBackCurve = true
                            animDirectionForward = checkedState.value
                            toggleAnim.animateTo(rest, tween(220, easing = LinearEasing))
                        }
                    } else if (!localDragging) {
                        val nextChecked = !checkedState.value
                        if (UiBridge.hapticFeedback.value) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        triggerTapLiftPulse()
                        onCheckedChangeState.value?.invoke(nextChecked)
                    } else {
                        dragging = false
                        scope.launch { pressAnim.animateTo(0f, animationSpec = easeOutCubicSpec) }
                        val landedChecked = dragValue >= 0.5f
                        if (landedChecked != checkedState.value) {
                            if (UiBridge.hapticFeedback.value) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onCheckedChangeState.value?.invoke(landedChecked)
                        }
                        val targetVal = if (landedChecked) 1f else 0f
                        scope.launch {
                            useBackCurve = false
                            toggleAnim.animateTo(targetVal, tween(180, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rawOn = toggleAnim.value.coerceIn(0f, 1f)
            val lift = pressAnim.value.coerceIn(0f, 1f)
            val position = if (useBackCurve) {
                if (animDirectionForward) {
                    easeOutBack(rawOn)
                } else {
                    1f - easeOutBack(1f - rawOn)
                }
            } else {
                rawOn
            }

            // 1. Solid capsule track (52x32dp)
            val trackColor = lerp(offTrackColor, colors.primary, rawOn)
            val trackCorner = size.height * 0.5f
            drawRoundRect(
                color = trackColor,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(trackCorner, trackCorner)
            )

            // 2. Morphing thumb: 24dp rest -> 34x22dp mid-travel -> 34..38dp lifted with shadow
            val stretch = sin(PI.toFloat() * rawOn)
            val restW = flLerp(24.dp.toPx(), 34.dp.toPx(), stretch)
            val restH = flLerp(24.dp.toPx(), 22.dp.toPx(), stretch)
            val heldW = 34.dp.toPx() + 4.dp.toPx() * stretch
            val heldH = 34.dp.toPx() - 2.dp.toPx() * stretch
            val thumbW = flLerp(restW, heldW, lift)
            val thumbH = flLerp(restH, heldH, lift)

            val along = size.height * 0.5f + (size.width - size.height) * position
            val centerX = if (layoutDirection == LayoutDirection.Rtl) size.width - along else along
            val centerY = size.height * 0.5f
            val thumbLeft = centerX - thumbW * 0.5f
            val thumbTop = centerY - thumbH * 0.5f
            val thumbCorner = min(thumbW, thumbH) * 0.5f

            val baseThumb = lerp(offThumbColor, colors.onPrimary, rawOn)
            val thumbColor = lerp(baseThumb, Color.White, lift * 0.85f)

            if (lift > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                thumbPath.reset()
                thumbPath.addRoundRect(
                    RoundRect(
                        left = thumbLeft,
                        top = thumbTop,
                        right = thumbLeft + thumbW,
                        bottom = thumbTop + thumbH,
                        cornerRadius = CornerRadius(thumbCorner, thumbCorner)
                    )
                )
                thumbShadowPaint.color = thumbColor.toArgb()
                thumbShadowPaint.setShadowLayer(
                    6.dp.toPx() * lift,
                    0f,
                    2.dp.toPx() * lift,
                    Color.Black.copy(alpha = 0.24f * lift).toArgb()
                )
                drawContext.canvas.nativeCanvas.drawPath(thumbPath.asAndroidPath(), thumbShadowPaint)
                thumbShadowPaint.clearShadowLayer()
            } else {
                drawRoundRect(
                    color = thumbColor,
                    topLeft = Offset(thumbLeft, thumbTop),
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(thumbCorner, thumbCorner)
                )
            }
        }
    }
}

/**
 * FlClash 26dp rounded tonal section block with an optional clean header above it.
 */
@Composable
fun FlSectionGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalFlColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (!title.isNullOrEmpty()) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FlCorners.Section))
                .background(colors.card),
            content = content
        )
    }
}

/**
 * Subtle inset hairline divider for separating rows inside [FlSectionGroup].
 */
@Composable
fun FlSectionDivider(
    modifier: Modifier = Modifier,
    horizontalInset: Dp = 16.dp
) {
    val colors = LocalFlColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset)
            .height(0.6.dp)
            .background(colors.divider)
    )
}

/**
 * Action descriptor for [FlTonalButtonGroup].
 */
@Immutable
data class FlTonalButtonAction(
    @DrawableRes val iconRes: Int,
    val contentDescription: String?,
    val active: Boolean = false,
    val onClick: () -> Unit
)

/**
 * FlClash (`prism_ui`) pill-shaped tonal button group (`44.dp` height, `colors.card` fill,
 * no outline border, wrapped in [flElasticPress]) hosting 1+ borderless icon buttons.
 */
@Composable
fun FlTonalButtonGroup(
    actions: List<FlTonalButtonAction>,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    iconSize: Dp = 22.dp
) {
    val colors = LocalFlColors.current
    FlTonalButtonGroup(
        modifier = modifier,
        height = height
    ) {
        actions.forEach { action ->
            val tint by animateColorAsState(
                targetValue = if (action.active) colors.primary else colors.onSurface,
                animationSpec = tween(durationMillis = 180),
                label = "flTonalGroupIconTint"
            )
            Box(
                modifier = Modifier
                    .size(height)
                    .clip(CircleShape)
                    .flPressSurface(shape = CircleShape)
                    .clickable(
                        role = Role.Button,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = action.onClick
                    )
                    .semantics {
                        if (action.contentDescription != null) {
                            contentDescription = action.contentDescription
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = action.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(tint),
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

/**
 * Slot-based overload of [FlTonalButtonGroup] for custom inline controls inside a `44.dp`
 * elastic tonal pill container.
 */
@Composable
fun FlTonalButtonGroup(
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    content: @Composable RowScope.() -> Unit
) {
    val colors = LocalFlColors.current
    Row(
        modifier = modifier
            .height(height)
            .flElasticPress()
            .clip(CircleShape)
            .background(colors.card),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Circular tonal icon button matching FlClash's top-bar and action controls.
 */
@Composable
fun FlTonalIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = 40.dp
) {
    val colors = LocalFlColors.current
    val interactionSource = remember { MutableInteractionSource() }

    val containerColor by animateColorAsState(
        targetValue = if (active) colors.primary else colors.card,
        animationSpec = tween(durationMillis = 200),
        label = "flIconBtnBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) colors.onPrimary else colors.onSurface,
        animationSpec = tween(durationMillis = 200),
        label = "flIconBtnFg"
    )
    val iconSize = when {
        size >= 44.dp -> 22.dp
        size >= 40.dp -> 19.dp
        else -> 17.dp
    }

    Box(
        modifier = modifier
            .size(size)
            .flElasticPress()
            .clip(CircleShape)
            .background(containerColor)
            .flPressSurface(shape = CircleShape)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(contentColor),
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Full-pill chip (34dp+ height) that inverts to primary fill + onPrimary ink when active.
 */
@Composable
fun FlPillChip(
    text: String,
    @DrawableRes iconRes: Int? = null,
    active: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalFlColors.current
    val interactionSource = remember { MutableInteractionSource() }

    val containerColor by animateColorAsState(
        targetValue = if (active) colors.primary else colors.block,
        animationSpec = tween(durationMillis = 200),
        label = "flChipBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) colors.onPrimary else colors.onSurface,
        animationSpec = tween(durationMillis = 200),
        label = "flChipFg"
    )

    val pillShape = RoundedCornerShape(FlCorners.Pill)
    Row(
        modifier = modifier
            .heightIn(min = 34.dp)
            .flElasticPress()
            .clip(pillShape)
            .background(containerColor)
            .flPressSurface(shape = pillShape)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics { selected = active }
            .padding(
                start = if (iconRes != null) 11.dp else 14.dp,
                end = 14.dp,
                top = 6.dp,
                bottom = 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(contentColor),
                modifier = Modifier.size(15.dp)
            )
        }
        BasicText(
            text = text,
            style = TextStyle(
                color = contentColor,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------
// Exact 1:1 port of FlClash `prism_ui/lib/navigation_dock.dart` + `lens_content.dart`
// ---------------------------------------------------------------------------

private const val DOCK_TRAVEL_STIFFNESS = 289f
private const val DOCK_TRAVEL_RATIO = 0.775f
private const val DOCK_FOLLOW_STIFFNESS = 1024f
private const val DOCK_FOLLOW_RATIO = 0.9f
private const val DOCK_LIFT_STIFFNESS = 400f
private const val DOCK_LIFT_RATIO = 0.8f
private const val DOCK_JELLY_STIFFNESS = 100f
private const val DOCK_JELLY_RATIO = 0.4f
private const val DOCK_PRESS_STIFFNESS = 311f
private const val DOCK_PRESS_RATIO = 0.593f
private const val DOCK_TRACK_STIFFNESS = 900f
private const val DOCK_TRACK_RATIO = 1.0f
private const val DOCK_LIFT_SNAP = 0.975f
private const val DOCK_LIFT_RELEASE = 0.06f
private const val DOCK_OVERDRAG = 0.35f
private const val DOCK_PULL_LIMIT = 7f / 32f
private const val DOCK_LENS_MAGNIFY = 0.16f
private const val DOCK_FLING_PROJECTION_SEC = 0.10f

/**
 * Exact 1:1 port of FlClash `prism_ui` `FloatingNavigationBar` + `_RenderLensTint` (`LensContent`),
 * paired with TOTPull's baseline 62dp circular primary `+` button:
 * - Continuous press, tap, horizontal finger drag, and release flick (`pos + vel * 0.10f`)
 * - Analytical spring physics (`289/0.775` tap, `1024/0.9` drag, `400/0.8` lens lift, `100/0.4` jelly)
 * - Lifted lens grows `+8dp` horizontally & `+5dp` vertically per side with soft shadow & tonal lift
 * - Velocity/braking jelly stretch (`±20%` width, `1 - stretch * 1.4` height) & dock over-edge stretch
 * - Dual-layer EvenOdd/Inner `LensContent` clip: outside in `onSurfaceSecondary` (1.0x),
 *   inside clipped to the moving lens pill in `primary` magnified by `1 + 0.16 * lift`!
 */
@Composable
fun FlFloatingDock(
    selectedTab: Int,
    codesLabel: String,
    settingsLabel: String,
    showAdd: Boolean,
    onSelectTab: (Int) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalFlColors.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current

    val clampedTab = if (selectedTab == 1) 1 else 0
    val clampedTabState = rememberUpdatedState(clampedTab)
    val onSelectTabState = rememberUpdatedState(onSelectTab)

    val dockHeight = 62.dp
    val dockInnerPad = 4.dp
    val dockInnerPadPx = with(density) { dockInnerPad.toPx() }
    val growthRefPx = with(density) { 16.dp.toPx() }
    val lensGrowXPx = with(density) { 8.dp.toPx() }
    val lensGrowYPx = with(density) { 5.dp.toPx() }
    val lensShadowBlurPx = with(density) { 10.dp.toPx() }
    val lensShadowOffsetYPx = with(density) { 5.dp.toPx() }
    val barShadowBlurPx = with(density) { 22.dp.toPx() }
    val barShadowOffsetYPx = with(density) { 8.dp.toPx() }
    val shadowColor = Color.Black.copy(alpha = if (colors.isDark) 0.44f else 0.16f)

    // Continuous analytical springs matching `FloatingNavigationBar`
    val lensSpring = remember { ContinuousSpring(clampedTab.toFloat()) }
    val liftSpring = remember { ContinuousSpring(0f) }
    val jellySpring = remember { ContinuousSpring(0f, defaultRest = 3e-3f) }
    val swellSpring = remember { ContinuousSpring(0f) }
    val stretchSpring = remember { ContinuousSpring(0f) }

    // Observable snapshot states ticked only while springs move
    var lensPos by remember { mutableFloatStateOf(clampedTab.toFloat()) }
    var liftVal by remember { mutableFloatStateOf(0f) }
    var jellyVal by remember { mutableFloatStateOf(0f) }
    var swellVal by remember { mutableFloatStateOf(0f) }
    var stretchVal by remember { mutableFloatStateOf(0f) }

    // Physics state flags (mutable refs accessed by both pointer handler & frame loop)
    val pointerDownRef = remember { booleanArrayOf(false) }
    val droppingLiftRef = remember { booleanArrayOf(false) }
    val releasingSwellRef = remember { booleanArrayOf(false) }
    val physicsWake = remember { Channel<Unit>(Channel.CONFLATED) }

    fun wakePhysics() {
        physicsWake.trySend(Unit)
    }

    // Sync external tab changes (e.g. predictive back from Settings -> Codes)
    LaunchedEffect(clampedTab) {
        if (!pointerDownRef[0] && abs(lensSpring.target - clampedTab.toFloat()) > 1e-3f) {
            lensSpring.springTo(clampedTab.toFloat(), DOCK_TRAVEL_STIFFNESS, DOCK_TRAVEL_RATIO)
            wakePhysics()
        }
    }

    // Frame-synced analytical spring solver: permanent loop that sleeps with 0 CPU when resting
    // and never cancels `withFrameNanos` during rapid pointer-move drag updates.
    LaunchedEffect(Unit) {
        while (true) {
            physicsWake.receive()
            var lastNanos = -1L
            while (lensSpring.isActive ||
                liftSpring.isActive ||
                jellySpring.isActive ||
                swellSpring.isActive ||
                stretchSpring.isActive ||
                droppingLiftRef[0] ||
                releasingSwellRef[0]
            ) {
                withFrameNanos { frameNanos ->
                    val dt = if (lastNanos < 0L) 1f / 60f else ((frameNanos - lastNanos) / 1_000_000_000.0).toFloat()
                    lastNanos = frameNanos

                    lensSpring.step(dt)
                    liftSpring.step(dt)
                    swellSpring.step(dt)
                    stretchSpring.step(dt)

                    // Exact `_wobble()` jelly stretch & braking squash from `navigation_dock.dart:1216`
                    val vel = lensSpring.velocity
                    val accel = lensSpring.acceleration
                    val braking = max(0f, -accel * sign(vel))
                    val jellyTarget = 0.20f * saturateTanh(abs(vel) / 3f) -
                        0.15f * saturateTanh(braking / 25f)
                    if (abs(jellyTarget - jellySpring.target) > 2e-3f) {
                        jellySpring.springTo(jellyTarget, DOCK_JELLY_STIFFNESS, DOCK_JELLY_RATIO)
                    }
                    jellySpring.step(dt)

                    // Exact `_dropLift()` arrival-hold rule: keep lens lifted until risen & arrived
                    if (droppingLiftRef[0] && !pointerDownRef[0] &&
                        liftSpring.value >= DOCK_LIFT_SNAP &&
                        abs(lensSpring.target - lensSpring.value) <= DOCK_LIFT_RELEASE
                    ) {
                        droppingLiftRef[0] = false
                        liftSpring.springTo(0f, DOCK_LIFT_STIFFNESS, DOCK_LIFT_RATIO)
                    }

                    // Exact ElasticPress tap-snap rule for dock bar swell
                    if (releasingSwellRef[0] && !pointerDownRef[0] && swellSpring.value >= DOCK_LIFT_SNAP) {
                        releasingSwellRef[0] = false
                        swellSpring.springTo(0f, DOCK_PRESS_STIFFNESS, DOCK_PRESS_RATIO)
                    }

                    lensPos = lensSpring.value
                    liftVal = liftSpring.value
                    jellyVal = jellySpring.value
                    swellVal = swellSpring.value
                    stretchVal = stretchSpring.value
                }
            }
        }
    }

    // Add button slot animation
    val dockSpring = spring<Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val addSlotWidth by animateDpAsState(
        targetValue = if (showAdd) dockHeight else 0.dp,
        animationSpec = dockSpring,
        label = "flDockAddSlotWidth"
    )
    val addGap by animateDpAsState(
        targetValue = if (showAdd) 12.dp else 0.dp,
        animationSpec = dockSpring,
        label = "flDockAddGap"
    )
    val addAlpha by animateFloatAsState(
        targetValue = if (showAdd) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "flDockAddAlpha"
    )
    val addVisibilityScale by animateFloatAsState(
        targetValue = if (showAdd) 1f else 0.72f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "flDockAddVisScale"
    )
    val addInteraction = remember { MutableInteractionSource() }

    val barPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    val barPath = remember { Path() }
    val lensPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    val lensDrawPath = remember { Path() }
    val outsideClipPath = remember { Path() }
    val insideClipPath = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 21.dp, end = 21.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            // Floating 2-tab pill dock with unclipped lifted lens & dual-layer LensContent
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(dockHeight)
                    .graphicsLayer {
                        val w = max(1f, size.width)
                        val h = max(1f, size.height)
                        val longest = max(w, h)
                        val growth = min(0.25f, growthRefPx / longest)
                        val swell = 1f + growth * swellVal
                        scaleX = swell * (1f + abs(stretchVal) / w * 0.5f)
                        scaleY = swell
                        translationX = stretchVal
                    }
                    .drawBehind {
                        val r = size.height * 0.5f
                        barPath.reset()
                        barPath.addRoundRect(
                            RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r))
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            barPaint.color = colors.sheet.toArgb()
                            barPaint.setShadowLayer(
                                barShadowBlurPx,
                                0f,
                                barShadowOffsetYPx,
                                shadowColor.toArgb()
                            )
                            drawContext.canvas.nativeCanvas.drawPath(barPath.asAndroidPath(), barPaint)
                            barPaint.clearShadowLayer()
                        } else {
                            drawRoundRect(
                                color = colors.sheet,
                                cornerRadius = CornerRadius(r, r)
                            )
                        }
                    }
                    .pointerInput(layoutDirection) {
                        val touchSlop = viewConfiguration.touchSlop
                        val isRtl = layoutDirection == LayoutDirection.Rtl

                        fun layoutParams(): Triple<Float, Float, Float> {
                            // Exact `_DockLayout.even` for 2 tabs
                            val innerW = max(1f, size.width - dockInnerPadPx * 2f)
                            val cellW = max(1f, (innerW - dockInnerPadPx * 2f) * 0.5f)
                            val center0 = dockInnerPadPx + cellW * 0.5f
                            return Triple(innerW, cellW, center0)
                        }

                        fun positionAt(localX: Float): Float {
                            val (_, cellW, center0) = layoutParams()
                            val dx = if (isRtl) size.width - localX else localX
                            val rawPos = ((dx - dockInnerPadPx) - center0) / cellW
                            return when {
                                rawPos < 0f -> rubberBand(rawPos, DOCK_OVERDRAG)
                                rawPos > 1f -> 1f + rubberBand(rawPos - 1f, DOCK_OVERDRAG)
                                else -> rawPos
                            }
                        }

                        fun indexAt(pos: Float): Int = if (pos < 0.5f) 0 else 1

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()

                            val tracker = VelocityTracker()
                            tracker.addPosition(down.uptimeMillis, down.position)

                            val pressX = down.position.x
                            var dragging = false
                            var pressedIndex = indexAt(positionAt(pressX))

                            pointerDownRef[0] = true
                            droppingLiftRef[0] = false
                            releasingSwellRef[0] = false

                            swellSpring.springTo(1f, DOCK_PRESS_STIFFNESS, DOCK_PRESS_RATIO)
                            liftSpring.springTo(1f, DOCK_LIFT_STIFFNESS, DOCK_LIFT_RATIO)
                            lensSpring.springTo(pressedIndex.toFloat(), DOCK_TRAVEL_STIFFNESS, DOCK_TRAVEL_RATIO)
                            wakePhysics()

                            var committed = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    committed = false
                                    break
                                }
                                tracker.addPosition(change.uptimeMillis, change.position)
                                if (!change.pressed) {
                                    change.consume()
                                    committed = true
                                    break
                                }

                                if (!dragging && abs(change.position.x - pressX) >= touchSlop) {
                                    dragging = true
                                }
                                if (dragging) {
                                    change.consume()
                                    val w = size.width.toFloat()
                                    val h = size.height.toFloat()
                                    val overshoot = change.position.x - change.position.x.coerceIn(0f, w)
                                    val pull = rubberBand(overshoot, min(w, h) * DOCK_PULL_LIMIT)
                                    stretchSpring.springTo(pull, DOCK_TRACK_STIFFNESS, DOCK_TRACK_RATIO)

                                    val pos = positionAt(change.position.x)
                                    lensSpring.springTo(pos, DOCK_FOLLOW_STIFFNESS, DOCK_FOLLOW_RATIO)
                                    val idx = indexAt(pos)
                                    if (idx != pressedIndex) {
                                        if (UiBridge.hapticFeedback.value) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        pressedIndex = idx
                                    }
                                    wakePhysics()
                                }
                            }

                            pointerDownRef[0] = false

                            // Release flick projection: `pos + vel * 0.10f`
                            if (committed && dragging) {
                                val (_, cellW, _) = layoutParams()
                                val vx = tracker.calculateVelocity().x
                                val dirSign = if (isRtl) -1f else 1f
                                val lead = (vx / max(1f, cellW)) * dirSign * DOCK_FLING_PROJECTION_SEC
                                val flickIndex = (lensSpring.target + lead)
                                    .roundToInt()
                                    .coerceIn(max(0, pressedIndex - 1), min(1, pressedIndex + 1))
                                if (flickIndex != pressedIndex) {
                                    if (UiBridge.hapticFeedback.value) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    pressedIndex = flickIndex
                                }
                            }

                            val targetIndex = if (committed) pressedIndex else clampedTabState.value
                            lensSpring.springTo(targetIndex.toFloat(), DOCK_TRAVEL_STIFFNESS, DOCK_TRAVEL_RATIO)
                            stretchSpring.springTo(0f, DOCK_PRESS_STIFFNESS, DOCK_PRESS_RATIO)

                            droppingLiftRef[0] = true
                            if (liftSpring.value >= DOCK_LIFT_SNAP &&
                                abs(lensSpring.target - lensSpring.value) <= DOCK_LIFT_RELEASE
                            ) {
                                droppingLiftRef[0] = false
                                liftSpring.springTo(0f, DOCK_LIFT_STIFFNESS, DOCK_LIFT_RATIO)
                            }

                            releasingSwellRef[0] = true
                            if (swellSpring.value >= DOCK_LIFT_SNAP) {
                                releasingSwellRef[0] = false
                                swellSpring.springTo(0f, DOCK_PRESS_STIFFNESS, DOCK_PRESS_RATIO)
                            }

                            wakePhysics()

                            if (committed && targetIndex != clampedTabState.value) {
                                onSelectTabState.value(targetIndex)
                            }
                        }
                    }
                    .padding(dockInnerPad)
            ) {
                val innerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val innerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val isRtl = layoutDirection == LayoutDirection.Rtl

                // Exact `_DockLayout.even` lens geometry + lift growth + jelly stretch/squash
                val cellW = max(1f, (innerW - dockInnerPadPx * 2f) * 0.5f)
                val baseLensW = cellW + dockInnerPadPx * 2f
                val center0 = dockInnerPadPx + cellW * 0.5f
                val logicalCenterX = center0 + lensPos * cellW
                val lensCenterX = if (isRtl) innerW - logicalCenterX else logicalCenterX

                val clampedLift = liftVal.coerceIn(0f, 1.25f)
                val lensW = max(12f, (baseLensW + lensGrowXPx * 2f * clampedLift) * (1f + jellyVal))
                val lensH = max(12f, (innerH + lensGrowYPx * 2f * clampedLift) * (1f - jellyVal * 1.4f))
                val lensRect = Rect(
                    left = lensCenterX - lensW * 0.5f,
                    top = (innerH - lensH) * 0.5f,
                    right = lensCenterX + lensW * 0.5f,
                    bottom = (innerH + lensH) * 0.5f
                )
                val lensCorner = min(lensRect.width, lensRect.height) * 0.5f
                val lensRoundRect = RoundRect(
                    left = lensRect.left,
                    top = lensRect.top,
                    right = lensRect.right,
                    bottom = lensRect.bottom,
                    cornerRadius = CornerRadius(lensCorner, lensCorner)
                )

                val liftedFraction = liftVal.coerceIn(0f, 1f)
                val liftedToneTarget = if (colors.isDark) {
                    lerp(colors.inset, Color.White, 0.14f)
                } else {
                    lerp(colors.inset, colors.card, 0.62f)
                }
                val lensFillColor = lerp(colors.inset, liftedToneTarget, liftedFraction)
                val lensShadowColor = Color.Black.copy(
                    alpha = (if (colors.isDark) 0.34f else 0.14f) * liftedFraction
                )
                val litPrimary = lerp(
                    colors.primary,
                    if (colors.isDark) Color.White else colors.primary,
                    if (colors.isDark) 0.12f * liftedFraction else 0f
                )
                val magnifyScale = 1f + DOCK_LENS_MAGNIFY * liftedFraction

                // 1. Sliding, lifting, jelly-stretching lens pill
                Canvas(modifier = Modifier.fillMaxSize()) {
                    lensDrawPath.reset()
                    lensDrawPath.addRoundRect(lensRoundRect)
                    if (liftedFraction > 0.01f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        lensPaint.color = lensFillColor.toArgb()
                        lensPaint.setShadowLayer(
                            max(1f, lensShadowBlurPx * liftedFraction),
                            0f,
                            lensShadowOffsetYPx * liftedFraction,
                            lensShadowColor.toArgb()
                        )
                        drawContext.canvas.nativeCanvas.drawPath(lensDrawPath.asAndroidPath(), lensPaint)
                        lensPaint.clearShadowLayer()
                    } else {
                        drawPath(path = lensDrawPath, color = lensFillColor)
                    }
                }

                // 2. Outside-lens layer (`PathFillType.EvenOdd`): `onSurfaceSecondary` at 1.0x
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = dockInnerPad)
                        .drawWithContent {
                            val localLens = RoundRect(
                                left = lensRoundRect.left - dockInnerPadPx,
                                top = lensRoundRect.top,
                                right = lensRoundRect.right - dockInnerPadPx,
                                bottom = lensRoundRect.bottom,
                                cornerRadius = lensRoundRect.topLeftCornerRadius
                            )
                            outsideClipPath.reset()
                            outsideClipPath.fillType = PathFillType.EvenOdd
                            outsideClipPath.addRect(Rect(-96f, -96f, size.width + 96f, size.height + 96f))
                            outsideClipPath.addRoundRect(localLens)
                            clipPath(outsideClipPath) {
                                this@drawWithContent.drawContent()
                            }
                        }
                ) {
                    FlDockTabContent(
                        label = codesLabel,
                        iconRes = R.drawable.ic_nav_codes,
                        tint = colors.onSurfaceSecondary,
                        scale = 1f,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = clampedTab == 0
                                onClick {
                                    onSelectTabState.value(0)
                                    true
                                }
                            }
                    )
                    FlDockTabContent(
                        label = settingsLabel,
                        iconRes = R.drawable.ic_settings,
                        tint = colors.onSurfaceSecondary,
                        scale = 1f,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = clampedTab == 1
                                onClick {
                                    onSelectTabState.value(1)
                                    true
                                }
                            }
                    )
                }

                // 3. Inside-lens optical layer (`LensContent` / `_RenderLensTint`):
                //    clipped strictly inside `lensPath`, tinted `primary`, magnified by `1 + 0.16 * lift`!
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = dockInnerPad)
                        .clearAndSetSemantics {}
                        .drawWithContent {
                            val localLens = RoundRect(
                                left = lensRoundRect.left - dockInnerPadPx,
                                top = lensRoundRect.top,
                                right = lensRoundRect.right - dockInnerPadPx,
                                bottom = lensRoundRect.bottom,
                                cornerRadius = lensRoundRect.topLeftCornerRadius
                            )
                            insideClipPath.reset()
                            insideClipPath.fillType = PathFillType.NonZero
                            insideClipPath.addRoundRect(localLens)
                            clipPath(insideClipPath) {
                                this@drawWithContent.drawContent()
                            }
                        }
                ) {
                    FlDockTabContent(
                        label = codesLabel,
                        iconRes = R.drawable.ic_nav_codes,
                        tint = litPrimary,
                        scale = magnifyScale,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    FlDockTabContent(
                        label = settingsLabel,
                        iconRes = R.drawable.ic_settings,
                        tint = litPrimary,
                        scale = magnifyScale,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }

            // Smoothly animated matching 62dp circular primary '+' button slot
            if (addGap > 0.dp) {
                Spacer(modifier = Modifier.width(addGap))
            }
            if (addSlotWidth > 0.dp) {
                val animatingSlot = addSlotWidth < dockHeight - 0.5.dp
                Box(
                    modifier = Modifier
                        .width(addSlotWidth)
                        .height(dockHeight)
                        .then(if (animatingSlot) Modifier.clipToBounds() else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .requiredSize(dockHeight)
                            .graphicsLayer {
                                alpha = addAlpha
                                scaleX = addVisibilityScale
                                scaleY = addVisibilityScale
                            }
                            .flElasticPress(enabled = showAdd)
                            .shadow(
                                elevation = if (showAdd) 18.dp else 0.dp,
                                shape = CircleShape,
                                ambientColor = shadowColor,
                                spotColor = shadowColor
                            )
                            .clip(CircleShape)
                            .background(colors.primary)
                            .flPressSurface(enabled = showAdd, shape = CircleShape)
                            .clickable(
                                enabled = showAdd,
                                role = Role.Button,
                                interactionSource = addInteraction,
                                indication = null,
                                onClick = onAdd
                            )
                            .semantics { contentDescription = "+" },
                        contentAlignment = Alignment.Center
                    ) {
                        val plusColor = colors.onPrimary
                        Canvas(modifier = Modifier.size(22.dp)) {
                            val stroke = 2.4.dp.toPx()
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            drawLine(
                                color = plusColor,
                                start = Offset(cx, 0f),
                                end = Offset(cx, size.height),
                                strokeWidth = stroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = plusColor,
                                start = Offset(0f, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = stroke,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlDockTabContent(
    label: String,
    @DrawableRes iconRes: Int,
    tint: Color,
    scale: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin.Center
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(1.dp))
        BasicText(
            text = label,
            style = TextStyle(
                color = tint,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------
// FlClash `prism_ui` Bottom Sheet + SheetCover Background Step-Back
// ---------------------------------------------------------------------------

/**
 * Scales and rounds the underlying page behind a rising bottom sheet (`prism_ui/lib/sheet.dart`
 * + `sheet_navigator.dart` `SheetCover`): `1.0x -> 0.93x` scale and `0dp -> 28dp` rounded corners.
 *
 * Always attaches a single permanent `graphicsLayer` node (never conditionally returning `this`),
 * preventing HWUI layer creation/destruction flashes and avoiding root recomposition when used
 * with [progressProvider].
 */
fun Modifier.flSheetCover(progressProvider: () -> Float): Modifier =
    this.graphicsLayer {
        val p = progressProvider().coerceIn(0f, 1f)
        if (p <= 0.001f) {
            scaleX = 1f
            scaleY = 1f
            clip = false
        } else {
            val s = flLerp(1f, 0.93f, p)
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(0.5f, 0.5f)
            val radiusPx = (28f * p).dp.toPx()
            shape = RoundedCornerShape(radiusPx)
            clip = true
        }
    }

/**
 * Convenience overload of [flSheetCover] accepting a direct [progress] value while keeping a
 * permanent `graphicsLayer` node to prevent HWUI layer creation flashes.
 */
fun Modifier.flSheetCover(progress: Float): Modifier =
    flSheetCover(progressProvider = { progress })

/**
 * FlClash 28dp top-radius elevated bottom sheet container (`sheet.dart` + `snap_sheet.dart`) with:
 * - Spring open/close (`dampingRatio = 0.88f, stiffness = 380f`)
 * - Vertical drag-down on the header/pill with UIKit upward rubber-band resistance & velocity throw
 * - Jump-free predictive-back blending when `visible` transitions to `false`
 * - Exact Frame-0 `graphicsLayer` translation using `this.size.height` (zero `onSizeChanged` lag)
 * - Live `onCoverProgress` callback (`0f..1f`) driving [Modifier.flSheetCover] on the page behind it
 */
@Composable
fun FlSheetContainer(
    visible: Boolean,
    backProgress: Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onCoverProgress: (Float) -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalFlColors.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val onDismissState = rememberUpdatedState(onDismiss)
    val onCoverProgressState = rememberUpdatedState(onCoverProgress)

    val sheetSpring = remember {
        spring<Float>(dampingRatio = 0.88f, stiffness = 380f)
    }
    val sheetShape = RoundedCornerShape(topStart = FlCorners.Sheet, topEnd = FlCorners.Sheet)
    val maxBackShiftPx = with(density) { 128.dp.toPx() }
    val upwardRubberLimitPx = with(density) { 48.dp.toPx() }
    val dismissDragThresholdPx = with(density) { 110.dp.toPx() }
    val dismissVelocityPx = with(density) { 650.dp.toPx() }

    var keepMounted by remember { mutableStateOf(visible) }
    var closing by remember { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var capturedCloseScale by remember { mutableFloatStateOf(1f) }
    var pendingThrowVelocityPx by remember { mutableFloatStateOf(0f) }

    val openAnim = remember { Animatable(if (visible) 1f else 0f) }
    val dragOffsetAnim = remember { Animatable(0f) }
    val lastReportedCover = remember { floatArrayOf(-1f) }
    val liveDragRef = remember { floatArrayOf(0f) }
    val nestedDragActiveRef = remember { booleanArrayOf(false) }
    val defaultSheetHeightPx = with(density) { 420.dp.toPx() }

    val clampedBack = backProgress.coerceIn(0f, 1f)
    val clampedBackState = remember { mutableFloatStateOf(clampedBack) }
    clampedBackState.floatValue = clampedBack

    DisposableEffect(Unit) {
        onDispose {
            lastReportedCover[0] = 0f
            onCoverProgressState.value(0f)
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            val wasUnmounted = !keepMounted
            closing = false
            keepMounted = true
            capturedCloseScale = 1f
            pendingThrowVelocityPx = 0f
            liveDragRef[0] = 0f
            nestedDragActiveRef[0] = false
            dragOffsetAnim.snapTo(0f)
            if (wasUnmounted) {
                openAnim.snapTo(0f)
            }
            openAnim.animateTo(targetValue = 1f, animationSpec = sheetSpring)
        } else if (keepMounted) {
            // Fold current drag & predictive-back shift seamlessly into openAnim so closing
            // starts from the exact on-screen pixel position with ZERO jump!
            val h = if (sheetHeightPx > 1f) sheetHeightPx else defaultSheetHeightPx
            val currentBack = clampedBackState.floatValue
            val backShift = currentBack * min(h * 0.42f, maxBackShiftPx)
            val dragDown = max(0f, max(dragOffsetAnim.value, liveDragRef[0]))
            val currentDownPx = (1f - openAnim.value) * h + dragDown + backShift
            val startFraction = (1f - currentDownPx / h).coerceIn(0f, 1f)
            val throwVel = pendingThrowVelocityPx
            pendingThrowVelocityPx = 0f
            liveDragRef[0] = 0f
            nestedDragActiveRef[0] = false

            capturedCloseScale = 1f - currentBack * 0.04f
            closing = true
            dragOffsetAnim.snapTo(0f)
            openAnim.snapTo(startFraction)
            openAnim.animateTo(
                targetValue = 0f,
                animationSpec = sheetSpring,
                initialVelocity = if (throwVel > 0f) -(throwVel / h) else 0f
            )
            closing = false
            keepMounted = false
            sheetHeightPx = 0f
            capturedCloseScale = 1f
            lastReportedCover[0] = 0f
            onCoverProgressState.value(0f)
        }
    }

    if (!keepMounted && !visible) return

    val visibleState = rememberUpdatedState(visible)
    val closingState = rememberUpdatedState(closing)

    // Whole-sheet NestedScrollConnection matching `prism_ui/lib/snap_sheet.dart`:
    // pulls the sheet downward once inner scrollable content reaches scrollOffset == 0,
    // consumes upward return drag before letting inner content scroll, and throws/settles on release.
    val sheetNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || !visibleState.value || closingState.value) {
                    return Offset.Zero
                }
                val current = if (nestedDragActiveRef[0]) liveDragRef[0] else dragOffsetAnim.value
                if (current > 0f && available.y < 0f) {
                    nestedDragActiveRef[0] = true
                    val next = (current + available.y).coerceAtLeast(0f)
                    val consumedY = next - current
                    liveDragRef[0] = next
                    scope.launch { dragOffsetAnim.snapTo(next) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput || !visibleState.value || closingState.value) {
                    return Offset.Zero
                }
                if (available.y > 0f) {
                    val base = if (nestedDragActiveRef[0]) liveDragRef[0] else dragOffsetAnim.value.coerceAtLeast(0f)
                    nestedDragActiveRef[0] = true
                    val next = base + available.y
                    liveDragRef[0] = next
                    scope.launch { dragOffsetAnim.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!visibleState.value || closingState.value) return Velocity.Zero
                val dragged = if (nestedDragActiveRef[0]) liveDragRef[0] else dragOffsetAnim.value
                if (dragged <= 0.5f) {
                    nestedDragActiveRef[0] = false
                    return Velocity.Zero
                }
                nestedDragActiveRef[0] = false
                val h = if (sheetHeightPx > 1f) sheetHeightPx else defaultSheetHeightPx
                val threshold = min(h * 0.28f, dismissDragThresholdPx)
                if (dragged > threshold || available.y > dismissVelocityPx) {
                    pendingThrowVelocityPx = max(0f, available.y)
                    onDismissState.value()
                } else {
                    liveDragRef[0] = 0f
                    scope.launch { dragOffsetAnim.animateTo(0f, animationSpec = sheetSpring) }
                }
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!visibleState.value || closingState.value) return Velocity.Zero
                val dragged = if (nestedDragActiveRef[0]) liveDragRef[0] else dragOffsetAnim.value
                if (dragged > 0.5f) {
                    nestedDragActiveRef[0] = false
                    val h = if (sheetHeightPx > 1f) sheetHeightPx else defaultSheetHeightPx
                    val threshold = min(h * 0.28f, dismissDragThresholdPx)
                    if (dragged > threshold || available.y > dismissVelocityPx) {
                        pendingThrowVelocityPx = max(0f, available.y)
                        onDismissState.value()
                    } else {
                        liveDragRef[0] = 0f
                        scope.launch { dragOffsetAnim.animateTo(0f, animationSpec = sheetSpring) }
                    }
                    return available
                }
                nestedDragActiveRef[0] = false
                return Velocity.Zero
            }
        }
    }

    val isFrameZeroOpening = visible && !keepMounted
    val effectiveOpenFrac = if (isFrameZeroOpening) 0f else openAnim.value
    val effectiveH = if (sheetHeightPx > 1f) sheetHeightPx else defaultSheetHeightPx
    val activeBack = if (closing || isFrameZeroOpening) 0f else clampedBack
    val rawDrag = if (closing || isFrameZeroOpening) 0f else dragOffsetAnim.value
    val visualDragY = if (rawDrag >= 0f) {
        rawDrag
    } else {
        -rubberBand(-rawDrag, upwardRubberLimitPx)
    }
    val backShiftY = activeBack * min(effectiveH * 0.42f, maxBackShiftPx)
    val coverTranslationY = (1f - effectiveOpenFrac) * effectiveH + visualDragY + backShiftY
    val effectiveCover = when {
        isFrameZeroOpening -> 0f
        sheetHeightPx <= 1f && visible && !closing -> effectiveOpenFrac.coerceIn(0f, 1f)
        else -> (1f - coverTranslationY.coerceAtLeast(0f) / effectiveH).coerceIn(0f, 1f)
    }

    SideEffect {
        if (abs(effectiveCover - lastReportedCover[0]) > 0.0005f) {
            lastReportedCover[0] = effectiveCover
            onCoverProgressState.value(effectiveCover)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Dimmed backdrop scrim synced to effective sheet cover
        if (effectiveCover > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f * effectiveCover))
                    .clickable(
                        enabled = visible && !closing,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onDismissState.value() }
                    )
            )
        }

        // Elevated sheet surface: computes translationY directly inside graphicsLayer from
        // this.size.height so Frame 0 starts 100% off-screen regardless of sheet height!
        // Supports whole-sheet vertical drag-down via BOTH NestedScrollConnection (for inner
        // verticalScroll sheets) and direct detectVerticalDragGestures (for handle & non-scrolling areas).
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { sz ->
                    if (sz.height > 0) sheetHeightPx = sz.height.toFloat()
                }
                .graphicsLayer {
                    val h = size.height.coerceAtLeast(1f)
                    val openFrac = if (visible && !keepMounted) 0f else openAnim.value
                    val liveBack = if (closing || (visible && !keepMounted)) 0f else clampedBackState.floatValue
                    val liveDrag = if (closing || (visible && !keepMounted)) 0f else dragOffsetAnim.value
                    val liveVisualDragY = if (liveDrag >= 0f) {
                        liveDrag
                    } else {
                        -rubberBand(-liveDrag, upwardRubberLimitPx)
                    }
                    val liveBackShiftY = liveBack * min(h * 0.42f, maxBackShiftPx)
                    translationY = (1f - openFrac) * h + liveVisualDragY + liveBackShiftY
                    val s = if (closing) capturedCloseScale else 1f - liveBack * 0.04f
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .clip(sheetShape)
                .background(colors.sheet)
                .nestedScroll(sheetNestedScroll)
                .pointerInput(visible, closing) {
                    if (!visible || closing) return@pointerInput
                    val tracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = {
                            nestedDragActiveRef[0] = false
                            liveDragRef[0] = dragOffsetAnim.value
                            tracker.resetTracking()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val next = liveDragRef[0] + dragAmount
                            liveDragRef[0] = next
                            scope.launch { dragOffsetAnim.snapTo(next) }
                        },
                        onDragEnd = {
                            val vy = tracker.calculateVelocity().y
                            val h = if (sheetHeightPx > 1f) sheetHeightPx else defaultSheetHeightPx
                            val threshold = min(h * 0.28f, dismissDragThresholdPx)
                            if (liveDragRef[0] > threshold || vy > dismissVelocityPx) {
                                pendingThrowVelocityPx = max(0f, vy)
                                onDismissState.value()
                            } else {
                                liveDragRef[0] = 0f
                                scope.launch {
                                    dragOffsetAnim.animateTo(0f, animationSpec = sheetSpring)
                                }
                            }
                        },
                        onDragCancel = {
                            liveDragRef[0] = 0f
                            scope.launch {
                                dragOffsetAnim.animateTo(0f, animationSpec = sheetSpring)
                            }
                        }
                    )
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            // Drag pill handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(colors.onSurfaceTertiary.copy(alpha = 0.45f))
                )
            }
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// FlClash `prism_ui/lib/dialog.dart` Floating Alert Dialog
// ---------------------------------------------------------------------------

/**
 * Exact 1:1 port of FlClash `prism_ui/lib/dialog.dart`:
 * - Entrance: `1.20f -> 1.00f` critically damped zero-bounce spring (`~380ms`) + smooth fade in
 * - Exit: holds scale on reverse (`fade-only` exit, never scales back up!)
 * - `28.dp` floating `colors.sheet` surface with subtle `flElasticPress`, `48.dp` pill action
 *   buttons (`primary` or `danger` confirm + tonal cancel), and built-in `PredictiveBackHandler`.
 */
@Composable
fun FlAlertDialog(
    visible: Boolean,
    title: String,
    message: String? = null,
    confirmText: String,
    cancelText: String? = null,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: (@Composable () -> Unit)? = null
) {
    val colors = LocalFlColors.current
    val onDismissState = rememberUpdatedState(onDismiss)
    val onConfirmState = rememberUpdatedState(onConfirm)

    var keepMounted by remember { mutableStateOf(visible) }
    val progressAnim = remember { Animatable(if (visible) 1f else 0f) }
    val backPreviewAnim = remember { Animatable(0f) }
    var heldScale by remember { mutableStateOf<Float?>(null) }

    val entrySpring = remember {
        spring<Float>(dampingRatio = 1.0f, stiffness = 500f)
    }
    val exitSpring = remember {
        spring<Float>(dampingRatio = 1.0f, stiffness = 560f)
    }

    LaunchedEffect(visible) {
        if (visible) {
            val wasUnmounted = !keepMounted
            heldScale = null
            backPreviewAnim.snapTo(0f)
            keepMounted = true
            if (wasUnmounted) {
                progressAnim.snapTo(0f)
            }
            progressAnim.animateTo(targetValue = 1f, animationSpec = entrySpring)
        } else if (keepMounted) {
            // Lock scale at current visual value so exit is strictly fade-only (matching `_AlertTransitionState`)
            val currentBase = heldScale ?: flLerp(1.20f, 1.00f, progressAnim.value)
            val backFactor = 1f - 0.06f * backPreviewAnim.value.coerceIn(0f, 1f)
            heldScale = currentBase * backFactor
            backPreviewAnim.snapTo(0f)
            progressAnim.animateTo(targetValue = 0f, animationSpec = exitSpring)
            keepMounted = false
            heldScale = null
        }
    }

    if (!keepMounted && !visible) return

    PredictiveBackHandler(enabled = visible) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backPreviewAnim.snapTo(event.progress.coerceIn(0f, 1f))
            }
            onDismissState.value()
        } catch (_: CancellationException) {
            backPreviewAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)
            )
        }
    }

    val isFrameZeroOpening = visible && !keepMounted
    val effectiveP = if (isFrameZeroOpening) 0f else progressAnim.value.coerceIn(0f, 1f)
    val backP = if (visible && !isFrameZeroOpening) backPreviewAnim.value.coerceIn(0f, 1f) else 0f
    val currentScale = (heldScale ?: flLerp(1.20f, 1.00f, effectiveP)) * (1f - 0.06f * backP)
    val scrimAlpha = (if (colors.isDark) 0.52f else 0.36f) * effectiveP * (1f - 0.45f * backP)
    val cardAlpha = effectiveP * (1f - 0.20f * backP)
    val dialogShape = RoundedCornerShape(28.dp)
    val shadowColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.18f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        // Dimmed scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha.coerceIn(0f, 1f)))
                .clickable(
                    enabled = visible,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onDismissState.value() }
                )
        )

        // Floating 28dp alert card
        Column(
            modifier = Modifier
                .padding(horizontal = 36.dp, vertical = 24.dp)
                .widthIn(min = 280.dp, max = 348.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = currentScale
                    scaleY = currentScale
                    alpha = cardAlpha.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin.Center
                }
                .flElasticPress(enabled = visible, maxGrowth = 0.04f, growthReferenceDp = 8.dp)
                .shadow(
                    elevation = 24.dp * effectiveP,
                    shape = dialogShape,
                    ambientColor = shadowColor,
                    spotColor = shadowColor
                )
                .clip(dialogShape)
                .background(colors.sheet)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(start = 26.dp, end = 26.dp, top = 22.dp)
            )

            if (!message.isNullOrEmpty() || content != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 26.dp, end = 26.dp, top = 8.dp, bottom = 20.dp)
                ) {
                    if (!message.isNullOrEmpty()) {
                        BasicText(
                            text = message,
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Normal,
                                letterSpacing = 0.sp
                            )
                        )
                    }
                    if (content != null) {
                        if (!message.isNullOrEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        content()
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(20.dp))
            }

            // 48dp pill action buttons (`primary` or `danger` confirm + tonal cancel)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (cancelText != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .flElasticPress(enabled = visible)
                            .clip(CircleShape)
                            .background(colors.block)
                            .flPressSurface(enabled = visible, shape = CircleShape)
                            .clickable(
                                enabled = visible,
                                role = Role.Button,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onDismissState.value() }
                            )
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = cancelText,
                            style = TextStyle(
                                color = colors.onSurface,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val confirmBg = if (destructive) colors.danger else colors.primary
                val confirmFg = if (destructive) Color.White else colors.onPrimary
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .flElasticPress(enabled = visible)
                        .clip(CircleShape)
                        .background(confirmBg)
                        .flPressSurface(enabled = visible, shape = CircleShape)
                        .clickable(
                            enabled = visible,
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onConfirmState.value() }
                        )
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = confirmText,
                        style = TextStyle(
                            color = confirmFg,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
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
