package io.blockman.totpull.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.Capabilities
import io.blockman.totpull.HookStatus
import io.blockman.totpull.LocaleHelper
import io.blockman.totpull.R
import io.blockman.totpull.backup.AutoBackupPolicy
import io.blockman.totpull.backup.AutoBackupPrefs
import io.blockman.totpull.icons.IconPackManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil

private const val MOCK_TOTP_CODE = "482 916"
private const val MOCK_TOTP_PERIOD_MS = 30_000L

private enum class OnboardingMode {
    FULL,
    XPOSED,
    ROOT,
    UNPRIVILEGED
}

private data class OnboardingEnvSnapshot(
    val mode: OnboardingMode,
    val hasRoot: Boolean,
    val rootState: Int,
    val moduleReady: Boolean,
    val xposedApi: Int,
    val installedCount: Int,
    val scopedInstalledCount: Int
) {
    val unscopedInstalledCount: Int
        get() = (installedCount - scopedInstalledCount).coerceAtLeast(0)
}

@Composable
fun FirstLaunchOnboardingScreen(
    onComplete: () -> Unit,
    onStartImport: () -> Unit,
    onOpenAutoBackupSettings: () -> Unit = {},
    overlayBlockingBack: Boolean = false
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val iconPackState = rememberIconPackManagerState()
    val rootOverlayCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val stepCount = OnboardingPolicy.ONBOARDING_STEP_COUNT
    val initialPage = remember {
        OnboardingPolicy.clampOnboardingPage(UiBridge.onboardingPageIndex.intValue, stepCount)
    }
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { stepCount }
    )

    // Keep UiBridge.onboardingPageIndex synced so a locale-switch recreate() restores the exact step.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            UiBridge.onboardingPageIndex.intValue =
                OnboardingPolicy.clampOnboardingPage(page, stepCount)
        }
    }

    val pageIndex = pagerState.currentPage
    val onFirstPage = pageIndex == 0
    val onLastPage = pageIndex == stepCount - 1

    BackHandler(enabled = !overlayBlockingBack && !iconPackState.blockingBack) {
        if (pageIndex > 0) {
            scope.launch { pagerState.animateScrollToPage(pageIndex - 1) }
        } else {
            onComplete()
        }
    }

    val infoVersion = UiBridge.infoVersion.intValue
    val moduleReadySignal = UiBridge.moduleReady.value
    val env = remember(context, infoVersion, moduleReadySignal) {
        val hasRoot = Capabilities.hasRoot(context)
        val rootState = Capabilities.cachedRootState(context)
        val moduleReady = HookStatus.isActive() || (moduleReadySignal == true)
        val targets = UiBridge.host?.extractTargets().orEmpty()
        val installedCount = SettingsScopeStatus.installedCount(targets)
        val scopedInstalledCount = SettingsScopeStatus.scopedInstalledCount(targets)
        val mode = when {
            moduleReady && hasRoot -> OnboardingMode.FULL
            moduleReady -> OnboardingMode.XPOSED
            hasRoot -> OnboardingMode.ROOT
            else -> OnboardingMode.UNPRIVILEGED
        }
        OnboardingEnvSnapshot(
            mode = mode,
            hasRoot = hasRoot,
            rootState = rootState,
            moduleReady = moduleReady,
            xposedApi = HookStatus.API,
            installedCount = installedCount,
            scopedInstalledCount = scopedInstalledCount
        )
    }

    var clipboardTimeoutMs by remember {
        mutableLongStateOf(AppPrefs.clipboardClearTimeoutMs(context))
    }

    val progressFraction by animateFloatAsState(
        targetValue = (pageIndex + 1).toFloat() / stepCount.toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
        label = "onboardingProgress"
    )

    val bottomBarSpring = remember { spring<androidx.compose.ui.unit.IntSize>(dampingRatio = 0.85f, stiffness = 420f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.page)
            .onGloballyPositioned { coords -> rootOverlayCoords[0] = coords }
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header: step counter + animated progress bar + Skip pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.block)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = stringResource(
                        R.string.onboarding_v2_step_progress,
                        pageIndex + 1,
                        stepCount
                    ),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    )
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.inset)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction.coerceIn(0.05f, 1f))
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primary)
                )
            }

            OnboardingSkipPill(
                text = stringResource(R.string.onboarding_v2_skip),
                onClick = onComplete
            )
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !iconPackState.isDragging,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            beyondViewportPageCount = 1
        ) { page ->
            val heroModifier = Modifier.onboardingParallax(pagerState, page)
            when (page) {
                0 -> WelcomeAppearanceStep(heroModifier = heroModifier)
                1 -> EnvironmentCheckStep(
                    env = env,
                    heroModifier = heroModifier
                )
                2 -> PrivacySetupStep(
                    clipboardTimeoutMs = clipboardTimeoutMs,
                    onClipboardTimeoutSelected = { timeoutMs ->
                        AppPrefs.setClipboardClearTimeoutMs(context, timeoutMs)
                        clipboardTimeoutMs = AppPrefs.clipboardClearTimeoutMs(context)
                    },
                    heroModifier = heroModifier
                )
                3 -> BackupAndIconsStep(
                    iconPackState = iconPackState,
                    overlayCoordsProvider = { rootOverlayCoords[0] },
                    onOpenAutoBackupSettings = onOpenAutoBackupSettings,
                    heroModifier = heroModifier
                )
                else -> ReadySummaryStep(
                    env = env,
                    heroModifier = heroModifier
                )
            }
        }

        // Bottom navigation bar with fluid animated layout transitions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = bottomBarSpring)
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 20.dp)
        ) {
            OnboardingPageIndicators(
                pageCount = stepCount,
                currentPage = pageIndex,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = !onFirstPage,
                    enter = expandHorizontally(
                        animationSpec = bottomBarSpring,
                        expandFrom = Alignment.Start
                    ) + fadeIn(tween(200)),
                    exit = shrinkHorizontally(
                        animationSpec = bottomBarSpring,
                        shrinkTowards = Alignment.Start
                    ) + fadeOut(tween(150))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OnboardingSecondaryButton(
                            text = stringResource(R.string.onboarding_v2_back),
                            onClick = {
                                if (pageIndex > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pageIndex - 1) }
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .widthIn(min = 104.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                }
                OnboardingPrimaryPill(
                    onClick = {
                        if (onLastPage) {
                            onStartImport()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    OnboardingPolicy.clampOnboardingPage(pageIndex + 1, stepCount)
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    AnimatedContent(
                        targetState = onLastPage,
                        transitionSpec = {
                            fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                        },
                        label = "onboardingPrimaryCtaLabel"
                    ) { isLast ->
                        BasicText(
                            text = stringResource(
                                if (isLast) R.string.onboarding_v2_start_importing
                                else R.string.onboarding_v2_next
                            ),
                            style = TextStyle(
                                color = colors.onPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = onLastPage,
                enter = expandVertically(
                    animationSpec = bottomBarSpring,
                    expandFrom = Alignment.Top
                ) + fadeIn(tween(200)),
                exit = shrinkVertically(
                    animationSpec = bottomBarSpring,
                    shrinkTowards = Alignment.Top
                ) + fadeOut(tween(150))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(10.dp))
                    OnboardingSecondaryButton(
                        text = stringResource(R.string.onboarding_v2_enter_vault),
                        onClick = onComplete,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    IconPackManagerOverlays(
        state = iconPackState,
        enabled = !overlayBlockingBack
    )
    }
}

private fun Modifier.onboardingParallax(
    pagerState: PagerState,
    page: Int
): Modifier = graphicsLayer {
    val distance = pagerState.getOffsetDistanceInPages(page).coerceIn(0f, 1f)
    val signedOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
    val scale = 1f - 0.08f * distance
    scaleX = scale
    scaleY = scale
    alpha = 1f - 0.35f * distance
    translationX = signedOffset * 32.dp.toPx()
}

// ---------------------------------------------------------------------------
// Step 1: Welcome & Appearance / Language
// ---------------------------------------------------------------------------

@Composable
private fun WelcomeAppearanceStep(heroModifier: Modifier) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val themeMode = UiBridge.themeMode.value
    val dynamicColor = UiBridge.dynamicColor.value
    val amoledDark = UiBridge.amoledDark.value
    val currentLocale = remember(context) { LocaleHelper.current(context) }
    val selectedLangTag = when {
        currentLocale.startsWith("zh") -> "zh-CN"
        currentLocale.startsWith("en") -> "en"
        else -> ""
    }

    OnboardingStepScaffold(
        title = stringResource(R.string.onboarding_v2_step1_title),
        subtitle = stringResource(R.string.onboarding_v2_step1_subtitle),
        hero = { LiveMockTotpCard(modifier = heroModifier) }
    ) {
        FlSectionGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.onboarding_v2_language_title),
                    style = TextStyle(
                        color = FlTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Spacer(Modifier.height(10.dp))
                OnboardingSegmentedBar(
                    options = listOf(
                        "" to stringResource(R.string.settings_theme_system),
                        "zh-CN" to "\u7B80\u4F53\u4E2D\u6587",
                        "en" to "English"
                    ),
                    selectedKey = selectedLangTag,
                    onSelect = { tag ->
                        if (tag != selectedLangTag) {
                            if (UiBridge.hapticFeedback.value) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            UiBridge.host?.onSelectLanguage(tag)
                        }
                    }
                )
            }

            FlSectionDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.onboarding_v2_theme_title),
                    style = TextStyle(
                        color = FlTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Spacer(Modifier.height(10.dp))
                OnboardingSegmentedBar(
                    options = listOf(
                        AppPrefs.THEME_SYSTEM to stringResource(R.string.settings_theme_system),
                        AppPrefs.THEME_LIGHT to stringResource(R.string.settings_theme_light),
                        AppPrefs.THEME_DARK to stringResource(R.string.settings_theme_dark)
                    ),
                    selectedKey = themeMode,
                    onSelect = { mode ->
                        if (mode != themeMode) {
                            if (UiBridge.hapticFeedback.value) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            UiBridge.host?.onThemeModeChanged(mode)
                        }
                    }
                )
            }

            if (AppPrefs.supportsDynamicColor()) {
                FlSectionDivider()
                OnboardingSwitchRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    subtitle = stringResource(R.string.settings_dynamic_color_hint),
                    checked = dynamicColor,
                    onCheckedChange = { UiBridge.host?.onDynamicColorChanged(it) }
                )
            }

            FlSectionDivider()
            OnboardingSwitchRow(
                title = stringResource(R.string.settings_amoled_dark),
                subtitle = stringResource(R.string.settings_amoled_hint),
                checked = amoledDark,
                onCheckedChange = { UiBridge.host?.onAmoledDarkChanged(it) }
            )
        }
    }
}

@Composable
private fun LiveMockTotpCard(modifier: Modifier = Modifier) {
    val colors = FlTheme.colors
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            nowMs = System.currentTimeMillis()
            delay(100L)
        }
    }
    val remainingMs = MOCK_TOTP_PERIOD_MS - (nowMs % MOCK_TOTP_PERIOD_MS)
    val fraction = (remainingMs.toFloat() / MOCK_TOTP_PERIOD_MS.toFloat()).coerceIn(0f, 1f)
    val secondsLeft = ceil(remainingMs / 1000.0).toInt().coerceIn(1, 30)
    val urgent = secondsLeft <= 5

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FlCorners.Card))
            .background(colors.card)
            .border(
                width = 1.dp,
                color = colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f),
                shape = RoundedCornerShape(FlCorners.Card)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OnboardingStatusBadge(
                text = stringResource(R.string.onboarding_v2_preview_badge),
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer
            )
            Box(
                modifier = Modifier.size(34.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 3.dp.toPx()
                    val inset = strokeWidth / 2f
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    drawArc(
                        color = colors.inset,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = if (urgent) colors.danger else colors.primary,
                        startAngle = -90f,
                        sweepAngle = 360f * fraction,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
                BasicText(
                    text = "${secondsLeft}",
                    style = TextStyle(
                        color = if (urgent) colors.danger else colors.onSurfaceSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_nav_codes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = stringResource(R.string.onboarding_v2_preview_issuer),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = stringResource(R.string.onboarding_v2_preview_account),
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 12.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = MOCK_TOTP_CODE,
                style = TextStyle(
                    color = if (urgent) colors.danger else colors.onSurface,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                    letterSpacing = 0.6.sp
                ),
                maxLines = 1
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Step 2: Device Environment & Xposed Scope Check
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnvironmentCheckStep(
    env: OnboardingEnvSnapshot,
    heroModifier: Modifier
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val scopeBusy = UiBridge.scopeActionBusy.value
    val rootDetecting = UiBridge.rootDetecting.value
    val modeTitle = onboardingModeLabel(env.mode)
    val modeDesc = stringResource(
        when (env.mode) {
            OnboardingMode.FULL -> R.string.onboarding_v2_mode_full_desc
            OnboardingMode.XPOSED -> R.string.onboarding_v2_mode_xposed_desc
            OnboardingMode.ROOT -> R.string.onboarding_v2_mode_root_desc
            OnboardingMode.UNPRIVILEGED -> R.string.onboarding_v2_mode_unprivileged_desc
        }
    )
    val modeIcon = when (env.mode) {
        OnboardingMode.FULL, OnboardingMode.XPOSED -> R.drawable.ic_lsposed
        OnboardingMode.ROOT -> R.drawable.ic_root_hash
        OnboardingMode.UNPRIVILEGED -> R.drawable.ic_lock
    }
    val modeToneBg = when (env.mode) {
        OnboardingMode.FULL -> colors.successContainer
        OnboardingMode.XPOSED, OnboardingMode.ROOT -> colors.primaryContainer
        OnboardingMode.UNPRIVILEGED -> colors.warningContainer
    }
    val modeToneFg = when (env.mode) {
        OnboardingMode.FULL -> colors.success
        OnboardingMode.XPOSED, OnboardingMode.ROOT -> colors.onPrimaryContainer
        OnboardingMode.UNPRIVILEGED -> colors.warning
    }
    val rootStatusLabel = stringResource(
        when {
            env.hasRoot -> R.string.row_root_granted
            env.rootState == Capabilities.ROOT_TIMEOUT -> R.string.row_root_timeout
            env.rootState == Capabilities.ROOT_DENIED -> R.string.row_root_denied
            else -> R.string.row_root_unknown
        }
    )

    fun recheckPermissions() {
        val xposedNow = HookStatus.isActive()
        if (xposedNow) {
            Capabilities.setModuleReady(context, true)
            UiBridge.setModuleReady(true)
        }
        val rootNow = Capabilities.hasRoot(context)
        UiBridge.refreshInfo()
        val toastRes = when {
            xposedNow -> R.string.onboarding_v2_recheck_xposed_active
            rootNow -> R.string.onboarding_v2_recheck_root_active
            else -> R.string.onboarding_v2_recheck_still_limited
        }
        Toast.makeText(context, context.getString(toastRes), Toast.LENGTH_SHORT).show()
    }

    OnboardingStepScaffold(
        title = stringResource(R.string.onboarding_v2_step2_title),
        subtitle = stringResource(R.string.onboarding_v2_step2_subtitle),
        hero = {
            Column(
                modifier = heroModifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FlCorners.Card))
                    .background(
                        if (env.mode == OnboardingMode.UNPRIVILEGED) {
                            colors.warningContainer
                        } else {
                            colors.card
                        }
                    )
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (env.mode == OnboardingMode.UNPRIVILEGED) {
                                    colors.warning.copy(alpha = 0.16f)
                                } else {
                                    modeToneBg
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(modeIcon),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(modeToneFg),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = modeTitle,
                            style = TextStyle(
                                color = if (env.mode == OnboardingMode.UNPRIVILEGED) {
                                    colors.warning
                                } else {
                                    colors.onSurface
                                },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = stringResource(
                                R.string.onboarding_v2_detected_apps,
                                env.installedCount
                            ),
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 13.sp
                            )
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                BasicText(
                    text = modeDesc,
                    style = TextStyle(
                        color = if (env.mode == OnboardingMode.UNPRIVILEGED) {
                            colors.onSurface.copy(alpha = 0.85f)
                        } else {
                            colors.onSurfaceSecondary
                        },
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                )
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OnboardingStatusBadge(
                        text = if (env.moduleReady) {
                            "${stringResource(R.string.row_lsposed)} · ${stringResource(R.string.row_lsposed_on)}"
                        } else {
                            "${stringResource(R.string.row_lsposed)} · ${stringResource(R.string.row_lsposed_off)}"
                        },
                        containerColor = if (env.moduleReady) colors.successContainer else colors.card,
                        contentColor = if (env.moduleReady) colors.success else colors.warning
                    )
                    if (env.moduleReady && env.xposedApi > 0) {
                        OnboardingStatusBadge(
                            text = "API ${env.xposedApi}",
                            containerColor = colors.block,
                            contentColor = colors.onSurface
                        )
                    }
                    OnboardingStatusBadge(
                        text = "${stringResource(R.string.row_root)} · $rootStatusLabel",
                        containerColor = if (env.hasRoot) colors.successContainer else colors.card,
                        contentColor = if (env.hasRoot) colors.success else colors.warning
                    )
                    if (env.mode == OnboardingMode.ROOT) {
                        OnboardingStatusBadge(
                            text = stringResource(R.string.onboarding_v2_mode_missing_xposed_badge),
                            containerColor = colors.warningContainer,
                            contentColor = colors.warning
                        )
                    } else if (env.mode == OnboardingMode.XPOSED) {
                        OnboardingStatusBadge(
                            text = stringResource(R.string.onboarding_v2_mode_missing_root_badge),
                            containerColor = colors.warningContainer,
                            contentColor = colors.warning
                        )
                    }
                    if (env.moduleReady && env.installedCount > 0) {
                        OnboardingStatusBadge(
                            text = stringResource(
                                R.string.onboarding_v2_scoped_apps,
                                env.scopedInstalledCount,
                                env.installedCount
                            ),
                            containerColor = colors.block,
                            contentColor = colors.onSurface
                        )
                    }
                }
            }
        }
    ) {
        if (env.moduleReady && env.unscopedInstalledCount > 0) {
            FlSectionGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    BasicText(
                        text = stringResource(
                            R.string.onboarding_v2_request_scope_hint,
                            env.unscopedInstalledCount
                        ),
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    OnboardingActionPill(
                        text = stringResource(R.string.onboarding_v2_request_scope),
                        iconRes = R.drawable.ic_lsposed,
                        enabled = !scopeBusy,
                        onClick = { UiBridge.host?.onRequestModuleScope() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        } else if (env.moduleReady && env.installedCount > 0) {
            FlSectionGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(colors.successContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colors.success),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_scope_all_ready),
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (!env.hasRoot) {
            FlSectionGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.warningContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_root_hash),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(colors.warning),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            text = stringResource(R.string.onboarding_v2_root_guide_title),
                            style = TextStyle(
                                color = colors.onSurface,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_root_guide_body),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    OnboardingActionPill(
                        text = stringResource(
                            if (rootDetecting) R.string.cap_detecting
                            else R.string.onboarding_v2_request_root
                        ),
                        iconRes = R.drawable.ic_root_hash,
                        enabled = !rootDetecting,
                        onClick = { UiBridge.host?.onRedetectRoot() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (!env.moduleReady) {
            FlSectionGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.warningContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_lsposed),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(colors.warning),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            text = stringResource(R.string.onboarding_v2_xposed_guide_title),
                            style = TextStyle(
                                color = colors.onSurface,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_xposed_guide_body),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    OnboardingActionPill(
                        text = stringResource(R.string.onboarding_v2_recheck_permissions),
                        iconRes = R.drawable.ic_check,
                        enabled = true,
                        onClick = { recheckPermissions() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (env.mode == OnboardingMode.UNPRIVILEGED) {
            FlSectionGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = stringResource(R.string.onboarding_v2_unprivileged_note_title),
                            style = TextStyle(
                                color = colors.onSurface,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = stringResource(R.string.onboarding_v2_unprivileged_note_body),
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Step 3: Privacy & App Lock Quick Setup
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrivacySetupStep(
    clipboardTimeoutMs: Long,
    onClipboardTimeoutSelected: (Long) -> Unit,
    heroModifier: Modifier
) {
    val colors = FlTheme.colors
    val haptics = LocalHapticFeedback.current
    val appLockEnabled = UiBridge.appLockEnabled.value
    val secureScreen = UiBridge.secureScreen.value

    OnboardingStepScaffold(
        title = stringResource(R.string.onboarding_v2_step3_title),
        subtitle = stringResource(R.string.onboarding_v2_step3_subtitle),
        hero = {
            Column(
                modifier = heroModifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FlCorners.Card))
                    .background(colors.card)
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(
                                if (appLockEnabled) R.drawable.ic_fingerprint else R.drawable.ic_lock
                            ),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = stringResource(R.string.onboarding_v2_privacy_preview_title),
                            style = TextStyle(
                                color = colors.onSurface,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = stringResource(R.string.onboarding_v2_privacy_preview_subtitle),
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OnboardingStatusBadge(
                        text = "${stringResource(R.string.onboarding_v2_summary_app_lock)} · " +
                            stringResource(
                                if (appLockEnabled) R.string.onboarding_v2_app_lock_enabled
                                else R.string.onboarding_v2_status_off
                            ),
                        containerColor = if (appLockEnabled) colors.primaryContainer else colors.block,
                        contentColor = if (appLockEnabled) colors.onPrimaryContainer else colors.onSurfaceSecondary
                    )
                    OnboardingStatusBadge(
                        text = "${stringResource(R.string.settings_secure_screen)} · " +
                            stringResource(
                                if (secureScreen) R.string.onboarding_v2_status_on
                                else R.string.onboarding_v2_status_off
                            ),
                        containerColor = if (secureScreen) colors.primaryContainer else colors.block,
                        contentColor = if (secureScreen) colors.onPrimaryContainer else colors.onSurfaceSecondary
                    )
                }
            }
        }
    ) {
        FlSectionGroup {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_app_lock_title),
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_app_lock_subtitle),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    )
                }
                if (appLockEnabled) {
                    OnboardingStatusBadge(
                        text = stringResource(R.string.onboarding_v2_app_lock_enabled),
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        onClick = { UiBridge.requestAppLockSheet(AppLockSetupMode.CHANGE) }
                    )
                } else {
                    FlPillChip(
                        text = stringResource(R.string.onboarding_v2_app_lock_setup),
                        active = true,
                        onClick = { UiBridge.requestAppLockSheet(AppLockSetupMode.ENABLE) }
                    )
                }
            }

            FlSectionDivider()

            OnboardingSwitchRow(
                title = stringResource(R.string.settings_secure_screen),
                subtitle = stringResource(R.string.settings_secure_screen_hint),
                checked = secureScreen,
                onCheckedChange = { UiBridge.host?.onSecureScreenChanged(it) }
            )

            FlSectionDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.settings_clipboard_clear),
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = stringResource(R.string.settings_clipboard_clear_hint),
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                )
                Spacer(Modifier.height(10.dp))
                OnboardingSegmentedBar(
                    options = listOf(
                        AppPrefs.CLIPBOARD_CLEAR_OFF_MS to stringResource(R.string.settings_clipboard_clear_off),
                        AppPrefs.CLIPBOARD_CLEAR_30S_MS to stringResource(R.string.onboarding_v2_clipboard_30s_short),
                        AppPrefs.CLIPBOARD_CLEAR_60S_MS to stringResource(R.string.onboarding_v2_clipboard_60s_short)
                    ),
                    selectedKey = clipboardTimeoutMs,
                    onSelect = { ms ->
                        if (ms != clipboardTimeoutMs) {
                            if (UiBridge.hapticFeedback.value) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onClipboardTimeoutSelected(ms)
                        }
                    }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Step 4: Auto-Backup & Preset Icon Packs
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackupAndIconsStep(
    iconPackState: IconPackManagerState,
    overlayCoordsProvider: () -> LayoutCoordinates?,
    onOpenAutoBackupSettings: () -> Unit,
    heroModifier: Modifier
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val autoBackupRevision = UiBridge.autoBackupRevision.intValue
    val intervalDays = remember(autoBackupRevision) { AutoBackupPrefs.intervalDays(context) }
    val passphraseSet = remember(autoBackupRevision) { AutoBackupPrefs.hasWrappedPassword(context) }
    val installedPacks = iconPackState.orderedPacks

    LaunchedEffect(iconPackState.installed) {
        iconPackState.ensureOnlineChecked()
    }

    IconPackInstalledReorderList(
        packs = installedPacks,
        packCheckResults = iconPackState.packCheckResults,
        activeSourceId = iconPackState.activeSourceId,
        downloadProgress = iconPackState.downloadProgress,
        onDragActiveChanged = { active -> iconPackState.isDragging = active },
        onReorder = { newOrder -> iconPackState.updateOrder(newOrder) },
        onReorderCommit = { ids -> iconPackState.commitOrder(ids) },
        onOpenMenu = { meta, anchorCoords ->
            iconPackState.openMenu(meta, anchorCoords, overlayCoordsProvider())
        },
        onAddWhenEmpty = { iconPackState.openAddSheet() },
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        headerItemCount = 4,
        contentPadding = PaddingValues(top = 10.dp, bottom = 14.dp),
        headerContent = {
            item(key = "__onboarding_step4_hero__") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(4.dp))
                    Column(
                        modifier = heroModifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FlCorners.Card))
                            .background(colors.card)
                            .padding(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_export),
                                    contentDescription = null,
                                    colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = stringResource(R.string.onboarding_v2_backup_preview_title),
                                    style = TextStyle(
                                        color = colors.onSurface,
                                        fontSize = 16.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                                Spacer(Modifier.height(2.dp))
                                BasicText(
                                    text = stringResource(R.string.onboarding_v2_backup_preview_subtitle),
                                    style = TextStyle(
                                        color = colors.onSurfaceSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OnboardingStatusBadge(
                                text = "${stringResource(R.string.auto_backup_title)} · " +
                                    onboardingAutoBackupLabel(intervalDays),
                                containerColor = if (intervalDays > AutoBackupPolicy.INTERVAL_OFF) {
                                    colors.primaryContainer
                                } else {
                                    colors.block
                                },
                                contentColor = if (intervalDays > AutoBackupPolicy.INTERVAL_OFF) {
                                    colors.onPrimaryContainer
                                } else {
                                    colors.onSurfaceSecondary
                                }
                            )
                            OnboardingStatusBadge(
                                text = if (installedPacks.isEmpty()) {
                                    stringResource(R.string.onboarding_v2_summary_icon_packs_none)
                                } else {
                                    stringResource(
                                        R.string.onboarding_v2_summary_icon_packs_count,
                                        installedPacks.size
                                    )
                                },
                                containerColor = if (installedPacks.isNotEmpty()) {
                                    colors.primaryContainer
                                } else {
                                    colors.block
                                },
                                contentColor = if (installedPacks.isNotEmpty()) {
                                    colors.onPrimaryContainer
                                } else {
                                    colors.onSurfaceSecondary
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }
            item(key = "__onboarding_step4_title__") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_step4_title),
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 24.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_step4_subtitle),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }
            item(key = "__onboarding_step4_autobackup__") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlSectionGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                BasicText(
                                    text = stringResource(R.string.auto_backup_title),
                                    style = TextStyle(
                                        color = colors.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                                Spacer(Modifier.height(2.dp))
                                BasicText(
                                    text = buildString {
                                        append(onboardingAutoBackupLabel(intervalDays))
                                        append(" · ")
                                        append(
                                            stringResource(
                                                if (passphraseSet) R.string.auto_backup_passphrase_set
                                                else R.string.auto_backup_passphrase_none
                                            )
                                        )
                                    },
                                    style = TextStyle(
                                        color = colors.onSurfaceSecondary,
                                        fontSize = 12.5.sp
                                    )
                                )
                            }
                            FlPillChip(
                                text = stringResource(R.string.onboarding_v2_auto_backup_open),
                                active = intervalDays == AutoBackupPolicy.INTERVAL_OFF,
                                onClick = onOpenAutoBackupSettings
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            item(key = "__onboarding_step4_icon_header__") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicText(
                            text = stringResource(R.string.onboarding_v2_icon_pack_section_title),
                            style = TextStyle(
                                color = colors.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        if (iconPackState.onlineInstalled) {
                            val checkEnabled = !iconPackState.anyChecking && !iconPackState.downloading
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(FlCorners.Pill))
                                    .alpha(if (checkEnabled) 1f else 0.5f)
                                    .background(colors.card)
                                    .clickable(enabled = checkEnabled) {
                                        iconPackState.checkAllOnline()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                BasicText(
                                    text = stringResource(R.string.icon_pack_check_all_updates),
                                    style = TextStyle(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        FlTonalIconButton(
                            iconRes = R.drawable.ic_add,
                            contentDescription = stringResource(R.string.onboarding_v2_icon_pack_add_action),
                            onClick = { iconPackState.openAddSheet() },
                            size = 38.dp
                        )
                    }
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_icon_pack_section_hint),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        ),
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .padding(bottom = 8.dp)
                    )
                }
            }
        },
        emptyContent = {
            FlSectionGroup {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    BasicText(
                        text = stringResource(R.string.icon_pack_installed_empty),
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = stringResource(R.string.onboarding_v2_icon_pack_empty_hint),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    OnboardingActionPill(
                        text = stringResource(R.string.onboarding_v2_icon_pack_add_action),
                        iconRes = R.drawable.ic_add,
                        enabled = true,
                        onClick = { iconPackState.openAddSheet() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        footerContent = {
            if (installedPacks.isNotEmpty()) {
                item(key = "__onboarding_step4_add_more__") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(8.dp))
                        OnboardingActionPill(
                            text = stringResource(R.string.onboarding_v2_icon_pack_add_action),
                            iconRes = R.drawable.ic_add,
                            enabled = true,
                            onClick = { iconPackState.openAddSheet() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    )
}

// ---------------------------------------------------------------------------
// Step 5: Ready to Go Summary
// ---------------------------------------------------------------------------

@Composable
private fun ReadySummaryStep(
    env: OnboardingEnvSnapshot,
    heroModifier: Modifier
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val autoBackupRevision = UiBridge.autoBackupRevision.intValue
    val iconPackVersion = UiBridge.iconPackVersion.intValue

    val currentLocale = remember(context) { LocaleHelper.current(context) }
    val langLabel = when {
        currentLocale.startsWith("zh") -> "\u7B80\u4F53\u4E2D\u6587"
        currentLocale.startsWith("en") -> "English"
        else -> stringResource(R.string.language_system)
    }
    val themeLabel = stringResource(
        when (UiBridge.themeMode.value) {
            AppPrefs.THEME_LIGHT -> R.string.settings_theme_light
            AppPrefs.THEME_DARK -> R.string.settings_theme_dark
            else -> R.string.settings_theme_system
        }
    )
    val intervalDays = remember(autoBackupRevision) { AutoBackupPrefs.intervalDays(context) }
    val packCount = remember(iconPackVersion) { IconPackManager.installedPacks(context).size }

    OnboardingStepScaffold(
        title = stringResource(R.string.onboarding_v2_step5_title),
        subtitle = stringResource(R.string.onboarding_v2_step5_subtitle),
        hero = {
            Box(
                modifier = heroModifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(colors.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
                        modifier = Modifier.size(42.dp)
                    )
                }
            }
        }
    ) {
        FlSectionGroup {
            OnboardingSummaryRow(
                label = stringResource(R.string.onboarding_v2_summary_appearance),
                value = "$langLabel · $themeLabel",
                active = true
            )
            FlSectionDivider()
            OnboardingSummaryRow(
                label = stringResource(R.string.onboarding_v2_summary_mode),
                value = onboardingModeLabel(env.mode),
                active = env.mode != OnboardingMode.UNPRIVILEGED
            )
            FlSectionDivider()
            OnboardingSummaryRow(
                label = stringResource(R.string.onboarding_v2_summary_app_lock),
                value = stringResource(
                    if (UiBridge.appLockEnabled.value) R.string.onboarding_v2_app_lock_enabled
                    else R.string.onboarding_v2_status_off
                ),
                active = UiBridge.appLockEnabled.value
            )
            FlSectionDivider()
            OnboardingSummaryRow(
                label = stringResource(R.string.onboarding_v2_summary_backup),
                value = onboardingAutoBackupLabel(intervalDays),
                active = intervalDays > AutoBackupPolicy.INTERVAL_OFF
            )
            FlSectionDivider()
            OnboardingSummaryRow(
                label = stringResource(R.string.onboarding_v2_summary_icon_packs),
                value = if (packCount > 0) {
                    stringResource(R.string.onboarding_v2_summary_icon_packs_count, packCount)
                } else {
                    stringResource(R.string.onboarding_v2_summary_icon_packs_none)
                },
                active = packCount > 0
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Shared Onboarding UI Primitives (prism_ui visual language)
// ---------------------------------------------------------------------------

@Composable
private fun OnboardingStepScaffold(
    title: String,
    subtitle: String,
    hero: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = FlTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        hero()
        Spacer(Modifier.height(22.dp))
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = subtitle,
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 14.5.sp,
                lineHeight = 21.sp
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(18.dp))
        content()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun onboardingModeLabel(mode: OnboardingMode): String = stringResource(
    when (mode) {
        OnboardingMode.FULL -> R.string.onboarding_v2_mode_full
        OnboardingMode.XPOSED -> R.string.onboarding_v2_mode_xposed
        OnboardingMode.ROOT -> R.string.onboarding_v2_mode_root
        OnboardingMode.UNPRIVILEGED -> R.string.onboarding_v2_mode_unprivileged
    }
)

@Composable
private fun onboardingAutoBackupLabel(intervalDays: Int): String = stringResource(
    when (intervalDays) {
        AutoBackupPolicy.INTERVAL_DAILY -> R.string.auto_backup_daily
        AutoBackupPolicy.INTERVAL_EVERY_3_DAYS -> R.string.auto_backup_every_3_days_short
        AutoBackupPolicy.INTERVAL_WEEKLY -> R.string.auto_backup_weekly
        else -> R.string.auto_backup_off
    }
)

@Composable
private fun OnboardingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            BasicText(
                text = title,
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = subtitle,
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                )
            )
        }
        FlSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun <T> OnboardingSegmentedBar(
    options: List<Pair<T, String>>,
    selectedKey: T,
    onSelect: (T) -> Unit
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.inset)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (key, label) ->
            val selected = key == selectedKey
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(if (selected) colors.primary else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(key) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = label,
                    style = TextStyle(
                        color = if (selected) colors.onPrimary else colors.onSurfaceSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun OnboardingStatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: (() -> Unit)? = null
) {
    val mod = Modifier
        .clip(RoundedCornerShape(FlCorners.Pill))
        .background(containerColor)
        .let { base ->
            if (onClick != null) {
                base
                    .flElasticPress()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
            } else {
                base
            }
        }
        .padding(horizontal = 10.dp, vertical = 5.dp)
    Box(modifier = mod, contentAlignment = Alignment.Center) {
        BasicText(
            text = text,
            style = TextStyle(
                color = contentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OnboardingActionPill(
    text: String,
    @DrawableRes iconRes: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    val shape = RoundedCornerShape(FlCorners.Pill)
    Row(
        modifier = modifier
            .height(38.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .then(if (enabled) Modifier.flElasticPress() else Modifier)
            .clip(shape)
            .background(colors.primaryContainer)
            .then(if (enabled) Modifier.flPressSurface(shape = shape) else Modifier)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.onPrimaryContainer,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OnboardingSummaryRow(
    label: String,
    value: String,
    active: Boolean
) {
    val colors = FlTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium
            ),
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        OnboardingStatusBadge(
            text = value,
            containerColor = if (active) colors.primaryContainer else colors.inset,
            contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceSecondary
        )
    }
}

@Composable
private fun OnboardingSkipPill(text: String, onClick: () -> Unit) {
    val colors = FlTheme.colors
    Box(
        modifier = Modifier
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.block)
            .flPressSurface(shape = RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun OnboardingPageIndicators(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pageCount) { index ->
            val selected = index == currentPage
            val width by animateDpAsState(
                targetValue = if (selected) 24.dp else 8.dp,
                animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f),
                label = "onboardingDotWidth"
            )
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(width)
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(if (selected) colors.primary else colors.inset)
            )
        }
    }
}

@Composable
private fun OnboardingPrimaryPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = FlTheme.colors
    Box(
        modifier = modifier
            .height(48.dp)
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.primary)
            .flPressSurface(shape = RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun OnboardingSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    Box(
        modifier = modifier
            .height(44.dp)
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.block)
            .flPressSurface(shape = RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}
