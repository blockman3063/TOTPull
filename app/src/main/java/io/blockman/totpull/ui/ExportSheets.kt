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

internal enum class ExportSubPage { FORMATS, TRANSFER }

@Composable
internal fun ExportSheetContent(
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
internal fun ExportFormatsPage(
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
                    title = stringResource(R.string.export_twofas_encrypted_title),
                    badge = stringResource(R.string.export_twofas_badge),
                    description = stringResource(R.string.export_twofas_encrypted_desc),
                    onClick = { onPick(ExportFormats.TWOFAS_ENCRYPTED) }
                )
                FlSectionDivider()
                ExportFormatRow(
                    title = stringResource(R.string.export_twofas_plain_title),
                    badge = stringResource(R.string.export_twofas_badge),
                    description = stringResource(R.string.export_twofas_plain_desc),
                    onClick = { onPick(ExportFormats.TWOFAS_PLAIN) }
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
internal fun ExportFeaturedCard(onClick: () -> Unit) {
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
internal fun ExportFormatRow(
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
