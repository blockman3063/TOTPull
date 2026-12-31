package io.blockman.totpull.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import io.blockman.totpull.TrashEntry

/**
 * Localizable copy for [TrashSheet] and [TrashSheetContent]. Callers can omit this to use the
 * built-in English defaults or pass `stringResource(...)` values from their screen.
 */
@Immutable
data class TrashSheetLabels(
    val title: String = "Trash",
    val subtitle: String = "Deleted items are kept for 30 days before permanent removal.",
    val emptyTitle: String = "Trash is empty",
    val emptySubtitle: String = "Deleted codes will appear here for 30 days.",
    val restore: String = "Restore",
    val deletePermanently: String = "Delete",
    val emptyTrash: String = "Empty trash",
    val unnamed: String = "Unnamed",
    val countFormat: (Int) -> String = { count -> if (count == 1) "1 item" else "$count items" },
    val remainingDaysFormat: (Int) -> String = { days ->
        when {
            days <= 0 -> "Expiring"
            days == 1 -> "1 day left"
            else -> "$days days left"
        }
    }
)

/**
 * Standalone `prism_ui` bottom sheet wrapping [TrashSheetContent] inside [FlSheetContainer].
 * Callers that already host an [FlSheetContainer] can embed [TrashSheetContent] directly.
 */
@Composable
fun TrashSheet(
    visible: Boolean,
    backProgress: Float = 0f,
    entries: List<TrashEntry>,
    onDismiss: () -> Unit,
    onRestore: (TrashEntry) -> Unit,
    onDeletePermanently: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
    onCoverProgress: (Float) -> Unit = {},
    labels: TrashSheetLabels = TrashSheetLabels(),
    nowMs: Long = System.currentTimeMillis()
) {
    FlSheetContainer(
        visible = visible,
        backProgress = backProgress,
        onDismiss = onDismiss,
        onCoverProgress = onCoverProgress,
        modifier = modifier
    ) {
        TrashSheetContent(
            entries = entries,
            onRestore = onRestore,
            onDeletePermanently = onDeletePermanently,
            onEmptyTrash = onEmptyTrash,
            labels = labels,
            nowMs = nowMs
        )
    }
}

/**
 * Reusable `prism_ui` Recycle Bin sheet body displaying newest-first [TrashEntry] items with
 * type pills, remaining-days badges, per-item Restore / Delete permanently actions, and a footer
 * Empty trash callback (for App Lock re-auth + confirmation in the host screen).
 */
@Composable
fun TrashSheetContent(
    entries: List<TrashEntry>,
    onRestore: (TrashEntry) -> Unit,
    onDeletePermanently: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier,
    labels: TrashSheetLabels = TrashSheetLabels(),
    nowMs: Long = System.currentTimeMillis()
) {
    val colors = FlTheme.colors
    val haptics = LocalHapticFeedback.current

    fun tickHaptic() {
        if (UiBridge.hapticFeedback.value) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 8.dp)
    ) {
        // Header: title + count pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText(
                text = labels.title,
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (entries.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = labels.countFormat(entries.size),
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.block)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = labels.subtitle,
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(14.dp))

        if (entries.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FlCorners.Section))
                    .background(colors.block)
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.inset),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_delete),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                BasicText(
                    text = labels.emptyTitle,
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp,
                        textAlign = TextAlign.Center
                    )
                )
                Spacer(Modifier.height(4.dp))
                BasicText(
                    text = labels.emptySubtitle,
                    style = TextStyle(
                        color = colors.onSurfaceSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        letterSpacing = 0.sp,
                        textAlign = TextAlign.Center
                    )
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .clip(RoundedCornerShape(FlCorners.Section))
                    .background(colors.block)
            ) {
                itemsIndexed(
                    items = entries,
                    key = { index, item -> "${item.entry.id}#$index" }
                ) { index, item ->
                    if (index > 0) {
                        FlSectionDivider()
                    }
                    TrashEntryRow(
                        item = item,
                        nowMs = nowMs,
                        labels = labels,
                        onRestore = {
                            tickHaptic()
                            onRestore(item)
                        },
                        onDeletePermanently = {
                            tickHaptic()
                            onDeletePermanently(item)
                        }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Footer destructive pill button: triggers host callback for App Lock + confirmation.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .flElasticPress()
                    .clip(CircleShape)
                    .background(colors.dangerContainer)
                    .flPressSurface(shape = CircleShape)
                    .clickable(
                        role = Role.Button,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            tickHaptic()
                            onEmptyTrash()
                        }
                    )
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = labels.emptyTrash,
                    style = TextStyle(
                        color = colors.danger,
                        fontSize = 14.5.sp,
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

@Composable
private fun TrashEntryRow(
    item: TrashEntry,
    nowMs: Long,
    labels: TrashSheetLabels,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    val colors = FlTheme.colors
    val entry = item.entry
    val issuer = entry.issuer?.trim().orEmpty()
    val account = entry.name?.trim().orEmpty()
    val title = when {
        issuer.isNotEmpty() -> issuer
        account.isNotEmpty() -> account
        else -> labels.unnamed
    }
    val subtitle = when {
        issuer.isNotEmpty() && account.isNotEmpty() -> account
        else -> ""
    }
    val typeLabel = entry.type?.trim().orEmpty().ifEmpty { "TOTP" }
    val remaining = item.remainingDays(nowMs)
    val urgent = remaining <= 3
    val badgeBg = if (urgent) colors.warningContainer else colors.inset
    val badgeFg = if (urgent) colors.warning else colors.onSurfaceSecondary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = title,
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
                if (subtitle.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = subtitle,
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            letterSpacing = 0.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrashBadgePill(
                    text = typeLabel,
                    background = colors.primaryContainer,
                    contentColor = colors.primary
                )
                TrashBadgePill(
                    text = labels.remainingDaysFormat(remaining),
                    background = badgeBg,
                    contentColor = badgeFg
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrashActionPill(
                text = labels.restore,
                background = colors.primaryContainer,
                contentColor = colors.primary,
                accessibilityLabel = "${labels.restore} $title",
                onClick = onRestore
            )
            TrashActionPill(
                text = labels.deletePermanently,
                background = colors.dangerContainer,
                contentColor = colors.danger,
                accessibilityLabel = "${labels.deletePermanently} $title",
                onClick = onDeletePermanently
            )
        }
    }
}

@Composable
private fun TrashBadgePill(
    text: String,
    background: Color,
    contentColor: Color
) {
    BasicText(
        text = text,
        style = TextStyle(
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(background)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        maxLines = 1
    )
}

@Composable
private fun TrashActionPill(
    text: String,
    background: Color,
    contentColor: Color,
    accessibilityLabel: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(background)
            .flPressSurface(shape = RoundedCornerShape(FlCorners.Pill))
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .semantics { contentDescription = accessibilityLabel }
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = contentColor,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
