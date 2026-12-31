package io.blockman.totpull.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import io.blockman.totpull.icons.AegisIconPack
import io.blockman.totpull.icons.IconPackManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * English defaults so [IconPickerSheet] compiles without extra string resources.
 * Callers can pass localized copy.
 */
data class IconPickerLabels(
    val title: String = "Choose icon",
    val searchHint: String = "Search icons",
    val autoMatch: String = "Auto (match by issuer)",
    val autoMatchSubtitle: String = "Use the issuer name",
    val empty: String = "No matching icons",
    val noPack: String = "No icon pack installed",
    val uncategorized: String = "Uncategorized"
)

/**
 * Reusable prism_ui icon picker hosted in [FlSheetContainer].
 *
 * Search stays at the bottom and lifts with the IME. Filtered rows use
 * [Arrangement.Bottom] so results sit directly above the search bar.
 */
@Composable
fun IconPickerSheet(
    visible: Boolean,
    currentIconKey: String,
    issuer: String? = null,
    labels: IconPickerLabels = IconPickerLabels(),
    backProgress: Float = 0f,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    FlSheetContainer(
        visible = visible,
        backProgress = backProgress,
        onDismiss = onDismiss
    ) {
        IconPickerSheetContent(
            currentIconKey = currentIconKey,
            issuer = issuer,
            labels = labels,
            onSelect = { key ->
                onSelect(key)
                onDismiss()
            }
        )
    }
}

@Composable
fun IconPickerSheetContent(
    currentIconKey: String,
    issuer: String? = null,
    labels: IconPickerLabels = IconPickerLabels(),
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val packVersion = UiBridge.iconPackVersion.intValue
    var query by remember { mutableStateOf("") }
    val icons = remember(packVersion) { IconPackManager.listIcons(context) }
    val pack = remember(icons) {
        AegisIconPack.ParsedPack(uuid = "", name = "", version = "", icons = icons)
    }
    val filtered = remember(pack, query) { AegisIconPack.searchIcons(pack, query) }
    val selectedKey = currentIconKey.trim()
    val showAuto = remember(query, labels) {
        val needle = query.trim().lowercase(Locale.ROOT)
        needle.isEmpty() ||
            labels.autoMatch.lowercase(Locale.ROOT).contains(needle) ||
            labels.autoMatchSubtitle.lowercase(Locale.ROOT).contains(needle)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .imePadding()
            .padding(horizontal = 20.dp)
    ) {
        BasicText(
            text = labels.title,
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.Bottom
        ) {
            if (icons.isEmpty()) {
                item(key = "no-pack") {
                    ImportEmptySearchState(labels.noPack)
                }
            } else if (!showAuto && filtered.isEmpty()) {
                item(key = "empty") {
                    ImportEmptySearchState(labels.empty)
                }
            } else {
                item(key = "icon-group") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.block)
                    ) {
                        if (showAuto) {
                            IconPickerAutoRow(
                                issuer = issuer,
                                labels = labels,
                                selected = selectedKey.isEmpty(),
                                packVersion = packVersion,
                                onClick = { onSelect("") }
                            )
                            if (filtered.isNotEmpty()) {
                                FlSectionDivider()
                            }
                        }
                        filtered.forEachIndexed { index, icon ->
                            IconPickerIconRow(
                                icon = icon,
                                labels = labels,
                                selected = selectedKey == icon.filename,
                                packVersion = packVersion,
                                onClick = { onSelect(icon.filename) }
                            )
                            if (index != filtered.lastIndex) {
                                FlSectionDivider()
                            }
                        }
                    }
                }
            }
            item(key = "bottom-gap") {
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        ImportSearchBar(
            query = query,
            onQueryChange = { query = it },
            hint = labels.searchHint
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun IconPickerAutoRow(
    issuer: String?,
    labels: IconPickerLabels,
    selected: Boolean,
    packVersion: Int,
    onClick: () -> Unit
) {
    val previewName = issuer?.trim().orEmpty().ifEmpty { labels.autoMatch }
    IconPickerRow(
        title = labels.autoMatch,
        subtitle = labels.autoMatchSubtitle,
        selected = selected,
        filename = null,
        issuer = issuer,
        fallbackLabel = previewName,
        packVersion = packVersion,
        onClick = onClick
    )
}

@Composable
private fun IconPickerIconRow(
    icon: AegisIconPack.IconEntry,
    labels: IconPickerLabels,
    selected: Boolean,
    packVersion: Int,
    onClick: () -> Unit
) {
    IconPickerRow(
        title = icon.name.ifBlank { icon.filename },
        subtitle = icon.category?.ifBlank { null } ?: labels.uncategorized,
        selected = selected,
        filename = icon.filename,
        issuer = null,
        fallbackLabel = icon.name.ifBlank { icon.filename },
        packVersion = packVersion,
        onClick = onClick
    )
}

@Composable
private fun IconPickerRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    filename: String?,
    issuer: String?,
    fallbackLabel: String,
    packVersion: Int,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val rowBg by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "iconPickerRowBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .flElasticPress()
            .background(rowBg)
            .flPressSurface()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $subtitle"
                this.selected = selected
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconPickerPreview(
            filename = filename,
            issuer = issuer,
            fallbackLabel = fallbackLabel,
            packVersion = packVersion
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(
                    fontSize = 14.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            BasicText(
                text = subtitle,
                style = TextStyle(
                    fontSize = 12.sp,
                    color = if (selected) {
                        colors.onPrimaryContainer.copy(alpha = 0.78f)
                    } else {
                        colors.onSurfaceTertiary
                    },
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Image(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.primary),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun IconPickerPreview(
    filename: String?,
    issuer: String?,
    fallbackLabel: String,
    packVersion: Int
) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val sizePx = with(LocalDensity.current) { 36.dp.roundToPx() }
    var bitmap by remember(filename, issuer, packVersion, sizePx) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(filename, issuer, packVersion, sizePx) {
        bitmap = withContext(Dispatchers.IO) {
            if (!filename.isNullOrBlank()) {
                IconPackManager.loadIconBitmap(context, null, filename, sizePx)
            } else {
                IconPackManager.loadIconBitmap(context, issuer, "", sizePx)
            }
        }
    }
    val loaded = bitmap
    if (loaded != null && !loaded.isRecycled) {
        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        return
    }
    val letter = fallbackLabel.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.inset),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = letter,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceSecondary,
                letterSpacing = 0.sp
            )
        )
    }
}
