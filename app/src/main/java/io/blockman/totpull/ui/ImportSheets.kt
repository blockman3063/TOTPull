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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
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

/** `prism_ui/lib/page_transition.dart` `_pushSpring`: 300ms critically damped. */
internal const val IMPORT_PUSH_STIFFNESS = 438.65f
internal const val IMPORT_PUSH_SPEED = 9f
internal const val IMPORT_COVERED_SLIDE = 0.3f
internal val IMPORT_COVERED_DIM = Color(0x1A000000)
internal val IMPORT_LEVEL2_HEIGHT = 560.dp
internal const val IMPORT_PKG_AEGIS = "com.beemdevelopment.aegis"
internal const val IMPORT_PKG_AZURE = "com.azure.authenticator"

internal data class ImportFileFormat(
    val titleRes: Int,
    val descRes: Int,
    val extensions: String,
    val keywords: String
)

internal val IMPORT_FILE_FORMATS = listOf(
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
        R.string.import_format_ente,
        R.string.import_format_ente_desc,
        ".txt / .json",
        "ente auth authenticator otpauth json txt export"
    ),
    ImportFileFormat(
        R.string.import_format_keepass,
        R.string.import_format_keepass_desc,
        ".xml / .csv",
        "keepass keepassxc keepassdx xml csv totp"
    ),
    ImportFileFormat(
        R.string.import_format_csv,
        R.string.import_format_csv_desc,
        ".csv / .tsv",
        "generic csv tsv keepassxc 1password spreadsheet"
    )
)

@Composable
internal fun ImportSheetContent(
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
    var transferHeightPx by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(1f) }
    var navJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val routeHeightsPx = remember(density.density, density.fontScale) {
        mutableStateMapOf<String, Float>()
    }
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
                transferHeightPx = 0f
            }
        }
    }

    fun pushPage(next: ImportSubPage) {
        if (next == topPage || backCommitInFlight) return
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
        val sameRequest = transferRequest === request
        Snapshot.withMutableSnapshot {
            if (!sameRequest) {
                transferHeightPx = 0f
            }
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
        if (backCommitInFlight) return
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
    val activeRoutePkg = routeTarget?.packageName
    fun heightOf(page: ImportSubPage): Float = when (page) {
        ImportSubPage.ROOT -> rootHeightPx
        ImportSubPage.FILE_FORMATS, ImportSubPage.FROM_APP -> level2Px
        ImportSubPage.FROM_APP_ROUTE -> activeRoutePkg?.let { routeHeightsPx[it] } ?: 0f
        ImportSubPage.TRANSFER -> transferHeightPx
    }
    val rawTopHeight = heightOf(topPage)
    val rawUnderHeight = underPage?.let { heightOf(it) } ?: rawTopHeight
    val displayHeightPx = resolveImportDisplayHeightPx(
        topHeightPx = rawTopHeight,
        underHeightPx = rawUnderHeight,
        hasUnderPage = underPage != null,
        progress = progress
    )

    val showing = buildList {
        underPage?.let { add(it) }
        add(topPage)
    }.distinct()

    val measuringTransfer = topPage == ImportSubPage.TRANSFER &&
        underPage == null &&
        transferHeightPx <= 1f
    val wrapTransfer = topPage == ImportSubPage.TRANSFER && underPage == null
    val fillContainer = shouldFillImportCardContainer(
        measuringTransfer = measuringTransfer,
        wrapTransfer = wrapTransfer,
        displayHeightPx = displayHeightPx
    )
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
                    fillContainer = fillContainer,
                    onMeasuredHeight = { measured ->
                        when (page) {
                            ImportSubPage.ROOT -> if (measured > 1f) rootHeightPx = measured
                            ImportSubPage.FROM_APP_ROUTE -> if (measured > 1f && activeRoutePkg != null) {
                                routeHeightsPx[activeRoutePkg] = measured
                            }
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
internal fun ImportCardLayer(
    isTop: Boolean,
    isUnder: Boolean,
    progress: Float,
    fillHeight: Boolean,
    onMeasuredHeight: (Float) -> Unit,
    fillContainer: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = FlTheme.colors
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.roundToPx() }
    val maxMeasureHeightPx = with(density) {
        min(TRANSFER_SHEET_MAX_HEIGHT.roundToPx(), screenHeightPx).coerceAtLeast(1)
    }
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dir = if (ltr) 1f else -1f
    val covered = (1f - progress).coerceIn(0f, 1f)
    val underCover = progress.coerceIn(0f, 1f)
    val moving = progress < 0.999f
    val shadowAlpha = importCardShadowAlpha(progress)
    val cardFillsHeight = fillHeight || fillContainer
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (cardFillsHeight) Modifier.fillMaxHeight() else Modifier.wrapContentHeight())
            .zIndex(if (isTop) 1f else 0f)
            .graphicsLayer {
                translationX = when {
                    isTop -> dir * size.width * covered
                    isUnder -> -dir * IMPORT_COVERED_SLIDE * size.width * underCover
                    else -> 0f
                }
            }
            .then(
                if (isTop && shadowAlpha > 0f) {
                    Modifier.drawBehind {
                        val sigma = 12.dp.toPx()
                        val shadowW = 3f * sigma
                        val shares = floatArrayOf(0.5f, 0.3085f, 0.1587f, 0.0668f, 0.0228f, 0f)
                        val stops = floatArrayOf(0f, 1f / 6f, 1f / 3f, 0.5f, 2f / 3f, 1f)
                        val shadowColors = shares.map {
                            Color.Black.copy(alpha = 0.04f * shadowAlpha * it)
                        }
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
            .background(colors.sheet)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    when {
                        fillHeight -> Modifier.fillMaxHeight()
                        fillContainer -> Modifier.layout { measurable, constraints ->
                            // Use a finite maxHeight so nested verticalScroll pages (e.g. ROOT)
                            // never receive Constraints.Infinity while still reporting natural height.
                            val maxH = if (constraints.hasBoundedHeight) {
                                maxOf(constraints.maxHeight, maxMeasureHeightPx)
                            } else {
                                maxMeasureHeightPx
                            }
                            val placeable = measurable.measure(
                                constraints.copy(minHeight = 0, maxHeight = maxH)
                            )
                            val reportedHeight = if (constraints.hasBoundedHeight) {
                                min(placeable.height, constraints.maxHeight)
                            } else {
                                placeable.height
                            }
                            layout(placeable.width, reportedHeight) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                        else -> Modifier.wrapContentHeight()
                    }
                )
                .onSizeChanged { size ->
                    if (!fillHeight) onMeasuredHeight(size.height.toFloat())
                }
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
internal fun ImportRootPage(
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
internal fun ImportFromAppEntryCard(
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
internal fun ImportSubPageHeader(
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
internal fun rememberImportSearchImeLift(): Dp {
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
internal fun ImportSearchBar(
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
                    .semantics { contentDescription = hint }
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
internal fun ImportEmptySearchState(text: String) {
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
internal fun ImportFileFormatsPage(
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
internal fun ImportAutoDetectRow(onClick: () -> Unit) {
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
internal fun ImportFileFormatRow(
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
internal fun ImportFromAppPage(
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
internal fun ImportAppTargetRow(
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
internal fun ImportAppRoutePage(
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
internal fun ImportAppRouteRow(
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
internal fun ImportActionTile(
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
            .semantics { contentDescription = title }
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
