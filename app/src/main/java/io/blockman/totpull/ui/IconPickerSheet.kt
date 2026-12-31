package io.blockman.totpull.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import io.blockman.totpull.icons.IconPackManager
import io.blockman.totpull.icons.IconPackRegistry
import io.blockman.totpull.icons.PackIconItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

internal val ICON_PICKER_SHEET_MAX_HEIGHT = 640.dp
private const val ICON_PICKER_GRID_COLUMNS = 4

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
    val uncategorized: String = "Uncategorized",
    val allPacks: String = "All"
)

internal data class IconPickerPackOption(
    val packId: String,
    val packName: String,
    val count: Int
)

internal fun extractIconPickerPackOptions(icons: List<PackIconItem>): List<IconPickerPackOption> {
    val counts = LinkedHashMap<String, Pair<String, Int>>()
    for (item in icons) {
        val existing = counts[item.packId]
        if (existing == null) {
            counts[item.packId] = item.packName to 1
        } else {
            counts[item.packId] = existing.first to (existing.second + 1)
        }
    }
    return counts.map { (id, info) ->
        IconPickerPackOption(packId = id, packName = info.first, count = info.second)
    }
}

internal fun resolveActiveIconPickerPackId(
    packOptions: List<IconPickerPackOption>,
    selectedPackId: String?
): String? {
    if (packOptions.size < 2 || selectedPackId == null) return null
    return selectedPackId.takeIf { id -> packOptions.any { it.packId == id } }
}

internal fun filterIconPickerItems(
    icons: List<PackIconItem>,
    activePackId: String?,
    query: String
): List<PackIconItem> {
    val byPack = if (activePackId == null) {
        icons
    } else {
        icons.filter { it.packId == activePackId }
    }
    return IconPackRegistry.searchPackIcons(byPack, query)
}

internal fun formatIconDisplayLabel(name: String, filename: String): String {
    val raw = name.trim().ifBlank { filename.trim() }
    val base = raw.replace('\\', '/').substringAfterLast('/')
    val lower = base.lowercase(Locale.ROOT)
    val stripped = when {
        lower.endsWith(".svg") || lower.endsWith(".png") || lower.endsWith(".jpg") ->
            base.dropLast(4)
        lower.endsWith(".webp") || lower.endsWith(".jpeg") ->
            base.dropLast(5)
        else -> base
    }
    return stripped.trim().ifEmpty { base.ifEmpty { raw } }
}

internal fun isIconSelectionMatch(selectedKey: String, item: PackIconItem): Boolean {
    val trimmed = selectedKey.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed == item.qualifiedKey) return true
    val (packId, filename) = IconPackRegistry.parseIconKey(trimmed)
    return packId == null && filename == item.entry.filename
}

/**
 * Reusable prism_ui icon picker hosted in [FlSheetContainer].
 *
 * Uses a virtualized 4-column [LazyVerticalGrid] with bounded height so only
 * visible icon tiles compose and decode SVGs/PNGs on [Dispatchers.IO].
 * Search and pack filter chips stay anchored at the bottom (lifting with the IME),
 * and the grid uses [Arrangement.Bottom] so filtered results sit directly above
 * the search chrome within thumb reach.
 */
@Composable
fun IconPickerSheet(
    visible: Boolean,
    currentIconKey: String,
    icons: List<PackIconItem>,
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
            icons = icons,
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
    icons: List<PackIconItem>,
    issuer: String? = null,
    labels: IconPickerLabels = IconPickerLabels(),
    onSelect: (String) -> Unit
) {
    val colors = FlTheme.colors
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val maxSheetHeight = (screenHeightDp - 100.dp).coerceIn(280.dp, ICON_PICKER_SHEET_MAX_HEIGHT)

    val uniqueIcons = remember(icons) { icons.distinctBy { it.qualifiedKey } }
    val packOptions = remember(uniqueIcons) { extractIconPickerPackOptions(uniqueIcons) }
    var query by remember { mutableStateOf("") }
    var selectedPackId by remember { mutableStateOf<String?>(null) }
    val activePackId = remember(packOptions, selectedPackId) {
        resolveActiveIconPickerPackId(packOptions, selectedPackId)
    }
    val filtered = remember(uniqueIcons, activePackId, query) {
        filterIconPickerItems(uniqueIcons, activePackId, query)
    }
    val selectedKey = currentIconKey.trim()
    val showPackTags = packOptions.size >= 2 && activePackId == null
    val packVersion = UiBridge.iconPackVersion.intValue
    val showAuto = remember(query, labels) {
        val needle = query.trim().lowercase(Locale.ROOT)
        needle.isEmpty() ||
            labels.autoMatch.lowercase(Locale.ROOT).contains(needle) ||
            labels.autoMatchSubtitle.lowercase(Locale.ROOT).contains(needle)
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(query, activePackId) {
        if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
            gridState.scrollToItem(0)
        }
    }

    val hasIcons = uniqueIcons.isNotEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasIcons) {
                    Modifier
                        .heightIn(max = maxSheetHeight)
                        .height(maxSheetHeight)
                } else {
                    Modifier
                        .heightIn(max = maxSheetHeight)
                        .wrapContentHeight()
                }
            )
            .imePadding()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText(
                text = labels.title,
                style = TextStyle(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.weight(1f)
            )
            if (hasIcons) {
                BasicText(
                    text = filtered.size.toString(),
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceSecondary,
                        letterSpacing = 0.sp
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.inset)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        if (!hasIcons) {
            ImportEmptySearchState(labels.noPack)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(ICON_PICKER_GRID_COLUMNS),
                state = gridState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!showAuto && filtered.isEmpty()) {
                    item(
                        key = "empty",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        ImportEmptySearchState(labels.empty)
                    }
                } else {
                    if (showAuto) {
                        item(
                            key = "auto",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            IconPickerAutoCard(
                                issuer = issuer,
                                labels = labels,
                                selected = selectedKey.isEmpty(),
                                packVersion = packVersion,
                                onClick = { onSelect("") }
                            )
                        }
                    }
                    items(
                        items = filtered,
                        key = { it.qualifiedKey }
                    ) { item ->
                        IconPickerGridTile(
                            item = item,
                            selected = isIconSelectionMatch(selectedKey, item),
                            showPackTag = showPackTags,
                            packVersion = packVersion,
                            onClick = { onSelect(item.qualifiedKey) }
                        )
                    }
                }
            }
        }

        if (packOptions.size >= 2) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlPillChip(
                    text = labels.allPacks,
                    active = activePackId == null,
                    onClick = { selectedPackId = null }
                )
                packOptions.forEach { pack ->
                    FlPillChip(
                        text = pack.packName,
                        active = activePackId == pack.packId,
                        onClick = { selectedPackId = pack.packId }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        ImportSearchBar(
            query = query,
            onQueryChange = { query = it },
            hint = labels.searchHint
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun IconPickerAutoCard(
    issuer: String?,
    labels: IconPickerLabels,
    selected: Boolean,
    packVersion: Int,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val cardShape = RoundedCornerShape(16.dp)
    val cardBg by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.block,
        animationSpec = tween(durationMillis = 180),
        label = "iconPickerAutoBg"
    )
    val previewName = issuer?.trim().orEmpty().ifEmpty { labels.autoMatch }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .flElasticPress(maxGrowth = 0.03f)
            .clip(cardShape)
            .background(cardBg)
            .then(
                if (selected) {
                    Modifier.border(1.5.dp, colors.primary, cardShape)
                } else {
                    Modifier
                }
            )
            .flPressSurface(shape = cardShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${labels.autoMatch}, ${labels.autoMatchSubtitle}"
                this.selected = selected
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconPickerPreview(
            packId = null,
            filename = null,
            issuer = issuer,
            fallbackLabel = previewName,
            packVersion = packVersion,
            size = 40.dp,
            cornerRadius = 10.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = labels.autoMatch,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            BasicText(
                text = labels.autoMatchSubtitle,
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
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.onPrimary),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun IconPickerGridTile(
    item: PackIconItem,
    selected: Boolean,
    showPackTag: Boolean,
    packVersion: Int,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val tileShape = RoundedCornerShape(16.dp)
    val tileBg by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.block,
        animationSpec = tween(durationMillis = 180),
        label = "iconPickerTileBg"
    )
    val title = formatIconDisplayLabel(item.entry.name, item.entry.filename)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .flElasticPress(maxGrowth = 0.04f)
            .clip(tileShape)
            .background(tileBg)
            .then(
                if (selected) {
                    Modifier.border(1.5.dp, colors.primary, tileShape)
                } else {
                    Modifier
                }
            )
            .flPressSurface(shape = tileShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, ${item.packName}"
                this.selected = selected
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconPickerPreview(
                packId = item.packId,
                filename = item.entry.filename,
                issuer = null,
                fallbackLabel = title,
                packVersion = packVersion,
                size = 44.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = title,
                style = TextStyle(
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            if (showPackTag) {
                BasicText(
                    text = item.packName,
                    style = TextStyle(
                        fontSize = 9.5.sp,
                        color = if (selected) {
                            colors.onPrimaryContainer.copy(alpha = 0.72f)
                        } else {
                            colors.onSurfaceTertiary
                        },
                        textAlign = TextAlign.Center,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.onPrimary),
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}

@Composable
private fun IconPickerPreview(
    packId: String?,
    filename: String?,
    issuer: String?,
    fallbackLabel: String,
    packVersion: Int,
    size: Dp,
    cornerRadius: Dp
) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val shape = RoundedCornerShape(cornerRadius)
    var bitmap by remember(packId, filename, issuer, packVersion, sizePx) {
        mutableStateOf(
            if (!filename.isNullOrBlank() && !packId.isNullOrBlank()) {
                IconPackManager.peekCachedIconBitmapForPack(packId, filename, sizePx)
            } else if (!filename.isNullOrBlank()) {
                IconPackManager.peekCachedIconBitmap(null, filename, sizePx)
            } else {
                IconPackManager.peekCachedIconBitmap(issuer, "", sizePx)
            }
        )
    }
    LaunchedEffect(packId, filename, issuer, packVersion, sizePx) {
        val current = bitmap
        if (current != null && !current.isRecycled) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            if (!filename.isNullOrBlank() && !packId.isNullOrBlank()) {
                IconPackManager.loadIconBitmapForPack(context, packId, filename, sizePx)
            } else if (!filename.isNullOrBlank()) {
                IconPackManager.loadIconBitmap(context, null, filename, sizePx)
            } else {
                IconPackManager.loadIconBitmap(context, issuer, "", sizePx)
            }
        }
    }
    val loaded = bitmap
    if (loaded != null && !loaded.isRecycled) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size)
            )
        }
        return
    }
    val letter = fallbackLabel.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(colors.inset),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = letter,
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceSecondary,
                letterSpacing = 0.sp
            )
        )
    }
}
