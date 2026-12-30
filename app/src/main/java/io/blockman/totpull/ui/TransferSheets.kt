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

internal val TRANSFER_SHEET_MAX_HEIGHT = 640.dp

@Composable
internal fun TransferSheetContent(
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
internal fun TransferEntryRow(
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
internal fun TransferStatusPill(text: String, compact: Boolean = false) {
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
