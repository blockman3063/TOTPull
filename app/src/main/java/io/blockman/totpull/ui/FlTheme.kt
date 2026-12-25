package io.blockman.totpull.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import io.blockman.totpull.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
 * FlClash jelly-elastic press physics: squashes smoothly to [pressedScale] on press,
 * rebounds with a lively bouncy spring on release, and settles cleanly on cancel.
 */
fun Modifier.flJellyPress(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f
): Modifier = composed {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource) {
        var animJob: Job? = null
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    animJob?.cancel()
                    animJob = launch {
                        scale.animateTo(
                            targetValue = pressedScale,
                            animationSpec = tween(durationMillis = 90)
                        )
                    }
                }
                is PressInteraction.Release -> {
                    val pressJob = animJob
                    animJob = launch {
                        pressJob?.join()
                        scale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = 0.45f,
                                stiffness = 420f
                            )
                        )
                    }
                }
                is PressInteraction.Cancel -> {
                    animJob?.cancel()
                    animJob = launch {
                        scale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                }
            }
        }
    }
    this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * FlClash 52x32dp solid tonal switch without outline strokes or circular ripple rings.
 * The thumb smoothly glides on a bouncy spring and stretches like jelly when pressed.
 */
@Composable
fun FlSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = LocalFlColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val offTrackColor = if (colors.isDark) {
        colors.inset
    } else {
        lerp(colors.inset, colors.onSurface, 0.08f)
    }
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.primary else offTrackColor,
        animationSpec = tween(durationMillis = 200),
        label = "flSwitchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) {
            colors.onPrimary
        } else if (colors.isDark) {
            colors.onSurface.copy(alpha = 0.88f)
        } else {
            Color.White
        },
        animationSpec = tween(durationMillis = 200),
        label = "flSwitchThumb"
    )
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = 420f
        ),
        label = "flSwitchProgress"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (pressed) 30.dp else 24.dp,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = 480f
        ),
        label = "flSwitchThumbWidth"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (pressed) 22.dp else 24.dp,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = 480f
        ),
        label = "flSwitchThumbHeight"
    )

    val trackWidth = 52.dp
    val trackHeight = 32.dp
    val edgeInset = 4.dp
    val travel = trackWidth - edgeInset * 2 - thumbWidth

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = edgeInset),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = travel * progress)
                .size(width = thumbWidth, height = thumbHeight)
                .clip(CircleShape)
                .background(thumbColor)
        )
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
    val iconSize = if (size >= 40.dp) 19.dp else 17.dp

    Box(
        modifier = modifier
            .size(size)
            .flJellyPress(interactionSource = interactionSource, pressedScale = 0.90f)
            .clip(CircleShape)
            .background(containerColor)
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
 * Full-pill chip (36dp height) that inverts to primary fill + onPrimary ink when active.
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

    Row(
        modifier = modifier
            .heightIn(min = 34.dp)
            .flJellyPress(interactionSource = interactionSource, pressedScale = 0.92f)
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(containerColor)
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

/**
 * FlClash 62dp floating pill NavigationDock ([ Codes | Settings ] with a spring-animated
 * sliding active pill) paired with a smoothly animated 62dp circular primary '+' button
 * (12dp gap) on the same baseline, backed by a soft vertical fade scrim.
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
    val clampedTab = if (selectedTab == 1) 1 else 0
    val dockHeight = 62.dp
    val dockInnerPad = 4.dp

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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        colors.page.copy(alpha = 0.88f),
                        colors.page
                    )
                )
            )
            .navigationBarsPadding()
            .padding(start = 21.dp, end = 21.dp, top = 18.dp, bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            // Floating two-tab pill dock
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(dockHeight)
                    .clip(CircleShape)
                    .background(colors.sheet)
                    .border(0.6.dp, colors.divider, CircleShape)
                    .padding(dockInnerPad)
            ) {
                val slotWidth = maxWidth / 2f
                val pillOffset by animateDpAsState(
                    targetValue = slotWidth * clampedTab,
                    animationSpec = spring(
                        dampingRatio = 0.62f,
                        stiffness = 360f
                    ),
                    label = "flDockPillOffset"
                )
                val activePillColor = if (colors.isDark) {
                    colors.primaryContainer
                } else {
                    colors.primaryContainer.copy(alpha = 0.85f)
                }

                // Sliding spring active pill lens
                Box(
                    modifier = Modifier
                        .offset(x = pillOffset)
                        .width(slotWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(activePillColor)
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    FlDockTabItem(
                        label = codesLabel,
                        iconRes = R.drawable.ic_nav_codes,
                        active = clampedTab == 0,
                        onClick = { onSelectTab(0) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    FlDockTabItem(
                        label = settingsLabel,
                        iconRes = R.drawable.ic_settings,
                        active = clampedTab == 1,
                        onClick = { onSelectTab(1) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }

            // Smoothly animated matching 62dp circular primary '+' button slot
            if (addGap > 0.dp) {
                Spacer(modifier = Modifier.width(addGap))
            }
            if (addSlotWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .width(addSlotWidth)
                        .height(dockHeight)
                        .clipToBounds(),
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
                            .flJellyPress(
                                interactionSource = addInteraction,
                                pressedScale = 0.90f
                            )
                            .clip(CircleShape)
                            .background(colors.primary)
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
private fun FlDockTabItem(
    label: String,
    @DrawableRes iconRes: Int,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalFlColors.current
    val tint by animateColorAsState(
        targetValue = if (active) colors.onPrimaryContainer else colors.onSurfaceSecondary,
        animationSpec = tween(durationMillis = 200),
        label = "flDockTabTint"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .flJellyPress(interactionSource = interactionSource, pressedScale = 0.90f)
            .clip(CircleShape)
            .clickable(
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics { selected = active },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        BasicText(
            text = label,
            style = TextStyle(
                color = tint,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * FlClash 28dp top-radius elevated bottom sheet container with drag pill and predictive-back
 * progress support ([backProgress] in 0f..1f).
 */
@Composable
fun FlSheetContainer(
    visible: Boolean,
    backProgress: Float,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalFlColors.current
    val progress = backProgress.coerceIn(0f, 1f)
    val sheetShape = RoundedCornerShape(topStart = FlCorners.Sheet, topEnd = FlCorners.Sheet)

    Box(modifier = modifier.fillMaxSize()) {
        // Dimmed backdrop scrim
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(durationMillis = 200)),
            exit = fadeOut(animationSpec = tween(durationMillis = 180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f * (1f - progress * 0.65f)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Elevated sheet surface
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                initialOffsetY = { it }
            ),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 200),
                targetOffsetY = { it }
            ),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = progress * 96.dp.toPx()
                        val s = 1f - progress * 0.04f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(sheetShape)
                    .background(colors.sheet)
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
                        .padding(top = 10.dp, bottom = 12.dp),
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
}
