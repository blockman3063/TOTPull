package io.blockman.totpull.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import io.blockman.totpull.icons.DownloadProgress
import io.blockman.totpull.icons.DownloadStage
import io.blockman.totpull.icons.IconPackManager
import io.blockman.totpull.icons.IconPackSource
import io.blockman.totpull.icons.UpdateCheckResult
import io.blockman.totpull.icons.UpdateCheckState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun IconPackSheetContent(onDismiss: () -> Unit) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val packVersion = UiBridge.iconPackVersion.intValue
    var listEpoch by remember { mutableIntStateOf(0) }
    val installed = remember(packVersion, listEpoch) { IconPackManager.installedPacks(context) }
    var importBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeSourceId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf(DownloadProgress()) }
    val packCheckResults = remember { mutableStateMapOf<String, UpdateCheckResult>() }
    var bulkChecking by remember { mutableStateOf(false) }

    val downloading = downloadProgress.stage != DownloadStage.IDLE
    val anyPackChecking = packCheckResults.values.any { it.state == UpdateCheckState.CHECKING }
    val actionsEnabled = !importBusy && !downloading && !bulkChecking && !anyPackChecking

    val importFailed = stringResource(R.string.icon_pack_import_failed)
    val installedToast = stringResource(R.string.icon_pack_installed)
    val removedToast = stringResource(R.string.icon_pack_removed)
    val updatedToast = stringResource(R.string.icon_pack_updated)
    val skipToast = stringResource(R.string.icon_pack_skip_download)
    val downloadFailed = stringResource(R.string.icon_pack_download_failed)
    val mainExecutor = context.mainExecutor

    fun bumpList() {
        listEpoch++
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importBusy = true
        errorMessage = null
        statusMessage = context.getString(R.string.icon_pack_importing)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.importFromUri(context, uri)
            }
            importBusy = false
            statusMessage = null
            if (result.ok) {
                errorMessage = null
                bumpList()
                Toast.makeText(context, installedToast, Toast.LENGTH_SHORT).show()
            } else {
                errorMessage = importFailed
            }
        }
    }

    fun startDownload(sourceId: String) {
        if (!actionsEnabled) return
        errorMessage = null
        statusMessage = null
        activeSourceId = sourceId
        downloadProgress = DownloadProgress(DownloadStage.DOWNLOADING, 0L, -1L)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.downloadPresetPack(context, sourceId) { progress ->
                    mainExecutor.execute { downloadProgress = progress }
                }
            }
            activeSourceId = null
            downloadProgress = DownloadProgress()
            bumpList()
            when {
                result.ok && result.alreadyUpToDate -> Toast.makeText(context, skipToast, Toast.LENGTH_SHORT).show()
                result.ok && result.updatedFromVersion.isNotBlank() ->
                    Toast.makeText(context, updatedToast, Toast.LENGTH_SHORT).show()
                result.ok -> Toast.makeText(context, installedToast, Toast.LENGTH_SHORT).show()
                else -> {
                    errorMessage = downloadFailed
                    Toast.makeText(context, downloadFailed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun checkPack(sourceId: String) {
        if (!actionsEnabled || sourceId.isBlank()) return
        packCheckResults[sourceId] = UpdateCheckResult(
            state = UpdateCheckState.CHECKING,
            downloadUrl = ""
        )
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                IconPackManager.checkPresetPackUpdate(context, sourceId)
            }
            packCheckResults[sourceId] = result
        }
    }

    fun checkAllOnline() {
        val online = installed.filter { it.sourceId.isNotBlank() }.map { it.sourceId }.distinct()
        if (online.isEmpty() || !actionsEnabled) return
        bulkChecking = true
        scope.launch {
            for (sourceId in online) {
                packCheckResults[sourceId] = UpdateCheckResult(
                    state = UpdateCheckState.CHECKING,
                    downloadUrl = ""
                )
                val result = withContext(Dispatchers.IO) {
                    IconPackManager.checkPresetPackUpdate(context, sourceId)
                }
                packCheckResults[sourceId] = result
            }
            bulkChecking = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp)
    ) {
        BasicText(
            text = stringResource(R.string.icon_pack_title),
            style = TextStyle(
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            InstalledPacksSection(
                installed = installed,
                packCheckResults = packCheckResults,
                actionsEnabled = actionsEnabled,
                onMoveUp = { IconPackManager.movePackUp(context, it); bumpList() },
                onMoveDown = { IconPackManager.movePackDown(context, it); bumpList() },
                onRemove = { id ->
                    IconPackManager.removePack(context, id)
                    packCheckResults.keys.toList().forEach { packCheckResults.remove(it) }
                    bumpList()
                    Toast.makeText(context, removedToast, Toast.LENGTH_SHORT).show()
                },
                onCheckUpdate = { checkPack(it) },
                onApplyUpdate = { startDownload(it) },
                onCheckAll = { checkAllOnline() }
            )
            PresetSourcesSection(
                sources = IconPackManager.PRESET_SOURCES,
                installed = installed,
                activeSourceId = activeSourceId,
                downloadProgress = downloadProgress,
                actionsEnabled = actionsEnabled,
                packCheckResults = packCheckResults,
                onDownload = { startDownload(it) }
            )
            ImportSection(
                enabled = actionsEnabled,
                statusMessage = statusMessage,
                errorMessage = errorMessage,
                onImport = {
                    picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                }
            )
        }
    }
}

@Composable
private fun InstalledPacksSection(
    installed: List<IconPackManager.PackMeta>,
    packCheckResults: Map<String, UpdateCheckResult>,
    actionsEnabled: Boolean,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onRemove: (String) -> Unit,
    onCheckUpdate: (String) -> Unit,
    onApplyUpdate: (String) -> Unit,
    onCheckAll: () -> Unit
) {
    val colors = FlTheme.colors
    val onlineInstalled = installed.any { it.sourceId.isNotBlank() }
    Column(modifier = Modifier.fillMaxWidth()) {
        FlSectionGroup(title = stringResource(R.string.icon_pack_section_installed)) {
            BasicText(
                text = stringResource(R.string.icon_pack_priority_hint),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            if (installed.isEmpty()) {
                BasicText(
                    text = stringResource(R.string.icon_pack_installed_empty),
                    style = TextStyle(
                        color = colors.onSurfaceTertiary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        letterSpacing = 0.sp
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            } else {
                installed.forEachIndexed { index, meta ->
                    if (index > 0) {
                        FlSectionDivider()
                    }
                    val checkKey = meta.sourceId.ifBlank { meta.id }
                    val checkResult = packCheckResults[checkKey]
                    InstalledPackRow(
                        rank = index + 1,
                        meta = meta,
                        isFirst = index == 0,
                        isLast = index == installed.lastIndex,
                        checkResult = checkResult,
                        actionsEnabled = actionsEnabled,
                        onMoveUp = { onMoveUp(meta.id) },
                        onMoveDown = { onMoveDown(meta.id) },
                        onRemove = { onRemove(meta.id) },
                        onCheckUpdate = {
                            if (meta.sourceId.isNotBlank()) onCheckUpdate(meta.sourceId)
                        },
                        onApplyUpdate = {
                            if (meta.sourceId.isNotBlank()) onApplyUpdate(meta.sourceId)
                        }
                    )
                }
            }
        }
        if (onlineInstalled) {
            Spacer(Modifier.height(10.dp))
            IconPackActionRow(
                iconRes = R.drawable.ic_check,
                label = stringResource(R.string.icon_pack_check_all_updates),
                enabled = actionsEnabled,
                onClick = onCheckAll
            )
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun InstalledPackRow(
    rank: Int,
    meta: IconPackManager.PackMeta,
    isFirst: Boolean,
    isLast: Boolean,
    checkResult: UpdateCheckResult?,
    actionsEnabled: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onCheckUpdate: () -> Unit,
    onApplyUpdate: () -> Unit
) {
    val colors = FlTheme.colors
    val version = meta.releaseTag.ifBlank { meta.version }
    val hashShort = shortPackSha8(meta.sha256)
    val metaLine = if (hashShort.isNotBlank()) {
        stringResource(
            R.string.icon_pack_row_meta_hash,
            version,
            meta.iconCount,
            hashShort
        )
    } else {
        stringResource(R.string.icon_pack_row_meta, version, meta.iconCount)
    }
    val checkingLabel = stringResource(R.string.icon_pack_checking)
    val upToDateLabel = stringResource(R.string.icon_pack_up_to_date)
    val checkFailedLabel = stringResource(R.string.icon_pack_check_failed)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.primaryContainer)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                BasicText(
                    text = stringResource(R.string.icon_pack_priority_badge, rank),
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer,
                        letterSpacing = 0.sp
                    )
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = meta.name,
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    text = metaLine,
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = colors.onSurfaceSecondary,
                        letterSpacing = 0.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (meta.sourceId.isNotBlank() && checkResult != null && checkResult.state != UpdateCheckState.IDLE) {
            Spacer(Modifier.height(6.dp))
            val statusText = when (checkResult.state) {
                UpdateCheckState.CHECKING -> checkingLabel
                UpdateCheckState.UP_TO_DATE -> iconPackUpToDateText(
                    version = checkResult.localVersion.ifBlank { checkResult.remoteVersion },
                    sha256 = checkResult.localSha256.ifBlank { checkResult.remoteSha256 },
                    fallback = upToDateLabel
                )
                UpdateCheckState.UPDATE_AVAILABLE -> stringResource(
                    R.string.icon_pack_update_available,
                    checkResult.remoteVersion.ifBlank { shortPackSha8(checkResult.remoteSha256) }
                )
                UpdateCheckState.ERROR -> if (checkResult.error.isBlank()) {
                    checkFailedLabel
                } else {
                    stringResource(R.string.icon_pack_check_failed_detail, checkResult.error)
                }
                else -> null
            }
            if (statusText != null) {
                BasicText(
                    text = statusText,
                    style = TextStyle(
                        color = if (checkResult.state == UpdateCheckState.ERROR) colors.danger else colors.onSurfaceSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconPackChipButton(
                label = stringResource(R.string.icon_pack_move_up),
                enabled = actionsEnabled && !isFirst,
                onClick = onMoveUp
            )
            IconPackChipButton(
                label = stringResource(R.string.icon_pack_move_down),
                enabled = actionsEnabled && !isLast,
                onClick = onMoveDown
            )
            if (meta.sourceId.isNotBlank()) {
                IconPackChipButton(
                    label = stringResource(R.string.icon_pack_check_update),
                    enabled = actionsEnabled,
                    onClick = onCheckUpdate
                )
                if (checkResult?.state == UpdateCheckState.UPDATE_AVAILABLE) {
                    IconPackChipButton(
                        label = stringResource(R.string.icon_pack_action_update),
                        enabled = actionsEnabled,
                        primary = true,
                        onClick = onApplyUpdate
                    )
                }
            }
            IconPackChipButton(
                label = stringResource(R.string.icon_pack_remove),
                enabled = actionsEnabled,
                danger = true,
                onClick = onRemove
            )
        }
    }
}

@Composable
private fun PresetSourcesSection(
    sources: List<IconPackSource>,
    installed: List<IconPackManager.PackMeta>,
    activeSourceId: String?,
    downloadProgress: DownloadProgress,
    actionsEnabled: Boolean,
    packCheckResults: Map<String, UpdateCheckResult>,
    onDownload: (String) -> Unit
) {
    val colors = FlTheme.colors
    FlSectionGroup(title = stringResource(R.string.icon_pack_section_presets)) {
        sources.forEachIndexed { index, source ->
            if (index > 0) {
                FlSectionDivider()
            }
            val installedMeta = installed.firstOrNull { it.id == source.id || it.sourceId == source.id }
            val active = activeSourceId == source.id
            val downloading = active && downloadProgress.stage != DownloadStage.IDLE
            PresetSourceRow(
                source = source,
                installedMeta = installedMeta,
                downloading = downloading,
                downloadProgress = if (active) downloadProgress else DownloadProgress(),
                checkResult = packCheckResults[source.id],
                actionsEnabled = actionsEnabled && !downloading,
                onDownload = { onDownload(source.id) }
            )
        }
    }
}

@Composable
private fun PresetSourceRow(
    source: IconPackSource,
    installedMeta: IconPackManager.PackMeta?,
    downloading: Boolean,
    downloadProgress: DownloadProgress,
    checkResult: UpdateCheckResult?,
    actionsEnabled: Boolean,
    onDownload: () -> Unit
) {
    val colors = FlTheme.colors
    val description = presetDescription(source.id)
    val version = installedMeta?.releaseTag?.ifBlank { installedMeta.version }.orEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        BasicText(
            text = source.name,
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        BasicText(
            text = description,
            style = TextStyle(
                fontSize = 12.5.sp,
                color = colors.onSurfaceSecondary,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            )
        )
        if (installedMeta != null) {
            Spacer(Modifier.height(4.dp))
            val badge = if (version.isNotBlank()) {
                stringResource(R.string.icon_pack_installed_badge, version)
            } else {
                stringResource(R.string.icon_pack_installed_short)
            }
            BasicText(
                text = badge,
                style = TextStyle(
                    fontSize = 12.sp,
                    color = colors.primary,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                )
            )
        }
        if (downloading) {
            Spacer(Modifier.height(8.dp))
            IconPackProgressCard(progress = downloadProgress)
        }
        Spacer(Modifier.height(8.dp))
        val label = when {
            installedMeta != null && checkResult?.state == UpdateCheckState.UPDATE_AVAILABLE ->
                stringResource(R.string.icon_pack_action_update)
            installedMeta != null -> stringResource(R.string.icon_pack_action_update)
            else -> stringResource(R.string.icon_pack_download_preset)
        }
        IconPackChipButton(
            label = label,
            enabled = actionsEnabled,
            primary = true,
            onClick = onDownload
        )
    }
}

@Composable
private fun ImportSection(
    enabled: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onImport: () -> Unit
) {
    val colors = FlTheme.colors
    FlSectionGroup(title = stringResource(R.string.icon_pack_section_import)) {
        BasicText(
            text = stringResource(R.string.icon_pack_hint),
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
        if (statusMessage != null) {
            BasicText(
                text = statusMessage,
                style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 13.sp, letterSpacing = 0.sp),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
        if (errorMessage != null) {
            BasicText(
                text = errorMessage,
                style = TextStyle(color = colors.danger, fontSize = 13.sp, letterSpacing = 0.sp),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
        IconPackActionRow(
            iconRes = R.drawable.ic_folder,
            label = stringResource(R.string.icon_pack_import),
            enabled = enabled,
            onClick = onImport
        )
    }
}

@Composable
private fun IconPackChipButton(
    label: String,
    enabled: Boolean,
    danger: Boolean = false,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val bg = when {
        danger -> colors.danger.copy(alpha = 0.12f)
        primary -> colors.primaryContainer
        else -> colors.inset
    }
    val fg = when {
        danger -> colors.danger
        primary -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .alpha(if (enabled) 1f else 0.48f)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = fg,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun IconPackActionRow(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    val tint = if (danger) colors.danger else colors.onSurface
    val iconTint = if (danger) colors.danger else colors.onSurfaceSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(iconTint),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(14.dp))
        BasicText(
            text = label,
            style = TextStyle(
                color = tint,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun IconPackProgressCard(progress: DownloadProgress) {
    val colors = FlTheme.colors
    val extracting = progress.stage == DownloadStage.EXTRACTING
    val fraction = progress.fraction
    val determinate = !extracting && fraction != null
    val animatedFraction by animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = tween(durationMillis = 180),
        label = "iconPackDownloadFraction"
    )
    val infinite = rememberInfiniteTransition(label = "iconPackDownloadIndeterminate")
    val indeterminateShift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "iconPackDownloadShift"
    )
    val label = when {
        extracting -> stringResource(R.string.icon_pack_progress_extracting)
        progress.percent != null && progress.totalBytes > 0L -> stringResource(
            R.string.icon_pack_progress_downloading,
            progress.percent ?: 0,
            formatIconPackBytes(progress.bytesRead),
            formatIconPackBytes(progress.totalBytes)
        )
        else -> stringResource(
            R.string.icon_pack_progress_downloading_unknown,
            formatIconPackBytes(progress.bytesRead)
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.block)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.inset)
        ) {
            if (determinate) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primary)
                )
            } else {
                val barFraction = 0.34f
                val start = (indeterminateShift * (1f + barFraction)) - barFraction
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barFraction)
                        .height(6.dp)
                        .align(Alignment.CenterStart)
                        .graphicsLayer {
                            translationX = start * size.width / barFraction
                        }
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(colors.primary)
                )
            }
        }
    }
}

@Composable
private fun presetDescription(sourceId: String): String = when (sourceId) {
    "aegis-icons" -> stringResource(R.string.icon_pack_preset_aegis_icons)
    "delta-aegis-icons" -> stringResource(R.string.icon_pack_preset_delta)
    "aegis-simple-icons" -> stringResource(R.string.icon_pack_preset_simple)
    "aegis-simple-icons-outlined" -> stringResource(R.string.icon_pack_preset_simple_outlined)
    else -> ""
}

internal fun shortPackSha8(sha256: String): String {
    val trimmed = sha256.trim()
    return if (trimmed.length <= 8) trimmed else trimmed.substring(0, 8)
}

internal fun formatIconPackBytes(bytes: Long): String {
    val safe = if (bytes < 0L) 0L else bytes
    if (safe < 1024L) {
        return "$safe B"
    }
    val kb = safe / 1024.0
    if (kb < 1024.0) {
        return String.format(Locale.US, "%.1f KB", kb)
    }
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}

@Composable
internal fun iconPackUpToDateText(version: String, sha256: String, fallback: String): String {
    val hash = shortPackSha8(sha256)
    return when {
        version.isNotBlank() && hash.isNotBlank() ->
            stringResource(R.string.icon_pack_up_to_date_detail, version, hash)
        version.isNotBlank() ->
            stringResource(R.string.icon_pack_up_to_date_version, version)
        hash.isNotBlank() ->
            stringResource(R.string.icon_pack_up_to_date_hash, hash)
        else -> fallback
    }
}