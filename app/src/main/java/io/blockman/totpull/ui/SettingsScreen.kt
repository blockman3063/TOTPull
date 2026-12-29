package io.blockman.totpull.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import io.blockman.totpull.Capabilities
import io.blockman.totpull.HookStatus
import io.blockman.totpull.LocaleHelper
import io.blockman.totpull.R

private sealed class SettingsLocalConfirm {
    data object ClearVault : SettingsLocalConfirm()
    data class Deduplicate(val duplicateCount: Int) : SettingsLocalConfirm()
}

/**
 * Pure Compose FlClash-style Settings & status page replacing the legacy XML InfoPage.
 */
@Composable
fun SettingsScreen(
    onOpenFolderManager: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    onRequestClearVault: (() -> Unit)? = null,
    onRequestDeduplicate: (() -> Unit)? = null
) {
    val colors = FlTheme.colors
    val context = LocalContext.current

    var localConfirm by remember { mutableStateOf<SettingsLocalConfirm?>(null) }
    var displayedLocalConfirm by remember { mutableStateOf<SettingsLocalConfirm?>(null) }
    if (localConfirm != null) {
        displayedLocalConfirm = localConfirm
    }

    // Read infoVersion so capability updates trigger recomposition.
    val infoVersion = UiBridge.infoVersion.intValue
    val setupDone = UiBridge.setupDone.value

    val hasRoot = remember(infoVersion) { Capabilities.hasRoot(context) }
    val rootState = remember(infoVersion) { Capabilities.cachedRootState(context) }
    val rootDecided = remember(infoVersion) { Capabilities.isRootDecided(context) }
    // The live framework binding, not the remembered probe result: it has to agree with what
    // the import sheet enables.
    val moduleOk = HookStatus.isActive()
    val scopedCount = remember(infoVersion) { HookStatus.getScopedPackages().size }
    val scopeActionBusy = UiBridge.scopeActionBusy.value
    var fastPath by remember(infoVersion) { mutableStateOf(Capabilities.fastPathEnabled(context)) }

    val themeMode = UiBridge.themeMode.value
    val dynamicColor = UiBridge.dynamicColor.value
    val amoledDark = UiBridge.amoledDark.value
    val secureScreen = UiBridge.secureScreen.value
    val hideCodes = UiBridge.hideCodes.value
    val nextCodePreview = UiBridge.nextCodePreview.value
    val hapticFeedback = UiBridge.hapticFeedback.value

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.page)
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
        // Page title
        BasicText(
            text = stringResource(R.string.nav_settings),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 27.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 12.dp, bottom = 14.dp, start = 4.dp)
        )

        // 1. Status Card (6 modes matching InfoPage.java)
        StatusModeCard(
            hasRoot = hasRoot,
            rootState = rootState,
            rootDecided = rootDecided,
            moduleOk = moduleOk,
            setupDone = setupDone,
            onSetupStart = { UiBridge.host?.onSetupStart() }
        )

        Spacer(Modifier.height(18.dp))

        // 2. Appearance
        FlSectionGroup(title = stringResource(R.string.settings_appearance)) {
            ThemeModeRow(
                selectedMode = themeMode,
                onSelectMode = { mode -> UiBridge.host?.onThemeModeChanged(mode) }
            )
            if (AppPrefs.supportsDynamicColor()) {
                FlSectionDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    checked = dynamicColor,
                    onCheckedChange = { UiBridge.host?.onDynamicColorChanged(it) }
                )
            }
            FlSectionDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.settings_amoled_dark),
                checked = amoledDark,
                onCheckedChange = { UiBridge.host?.onAmoledDarkChanged(it) }
            )
            FlSectionDivider()
            val langTag = LocaleHelper.current(context)
            val langLabel = when (langTag) {
                "zh-CN" -> stringResource(R.string.language_zh)
                "en" -> stringResource(R.string.language_en)
                else -> stringResource(R.string.language_system)
            }
            SettingsClickableRow(
                title = stringResource(R.string.language),
                value = langLabel,
                onClick = { UiBridge.host?.onPickLanguage() }
            )
        }

        Spacer(Modifier.height(18.dp))

        // 3. Privacy & display
        FlSectionGroup(title = stringResource(R.string.settings_privacy)) {
            SettingsSwitchRow(
                title = stringResource(R.string.settings_secure_screen),
                checked = secureScreen,
                onCheckedChange = { UiBridge.host?.onSecureScreenChanged(it) }
            )
            FlSectionDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.settings_hide_codes),
                checked = hideCodes,
                onCheckedChange = { UiBridge.host?.onHideCodesChanged(it) }
            )
            FlSectionDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.settings_next_code),
                checked = nextCodePreview,
                onCheckedChange = { UiBridge.host?.onNextCodePreviewChanged(it) }
            )
            FlSectionDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.settings_haptic),
                checked = hapticFeedback,
                onCheckedChange = { UiBridge.host?.onHapticFeedbackChanged(it) }
            )
        }

        Spacer(Modifier.height(18.dp))

        // 4. Permissions (tap the Root row to re-detect)
        FlSectionGroup(title = stringResource(R.string.info_section_perm)) {
            val rootDetecting = UiBridge.rootDetecting.value
            val rootValueText: String
            val rootValueColor: Color
            when {
                rootDetecting -> {
                    rootValueText = stringResource(R.string.cap_detecting)
                    rootValueColor = colors.onSurfaceSecondary
                }
                rootState == Capabilities.ROOT_GRANTED -> {
                    rootValueText = stringResource(R.string.row_root_granted)
                    rootValueColor = colors.success
                }
                rootState == Capabilities.ROOT_TIMEOUT -> {
                    rootValueText = stringResource(R.string.row_root_timeout)
                    rootValueColor = colors.danger
                }
                rootDecided -> {
                    rootValueText = stringResource(R.string.row_root_denied)
                    rootValueColor = colors.onSurfaceSecondary
                }
                else -> {
                    rootValueText = stringResource(R.string.row_root_unknown)
                    rootValueColor = colors.onSurfaceSecondary
                }
            }
            SettingsValueRow(
                iconRes = R.drawable.ic_root_hash,
                title = stringResource(R.string.row_root),
                value = rootValueText,
                valueColor = rootValueColor,
                iconTint = if (hasRoot) colors.success else colors.onSurfaceTertiary.copy(alpha = 0.35f),
                onClickLabel = stringResource(R.string.cap_detect),
                onClick = { if (!rootDetecting) UiBridge.host?.onRedetectRoot() }
            )
            FlSectionDivider()
            SettingsValueRow(
                iconRes = R.drawable.ic_lsposed,
                title = stringResource(R.string.row_lsposed),
                value = if (moduleOk) {
                    stringResource(
                        R.string.row_lsposed_detail,
                        HookStatus.FRAMEWORK, HookStatus.API, scopedCount
                    )
                } else {
                    stringResource(R.string.row_lsposed_off)
                },
                valueColor = if (moduleOk) colors.success else colors.onSurfaceSecondary,
                iconTint = if (moduleOk) colors.success else colors.onSurfaceTertiary.copy(alpha = 0.35f)
            )
            FlSectionDivider()
            SettingsClickableRow(
                iconRes = R.drawable.ic_lsposed,
                title = stringResource(R.string.scope_request_action),
                enabled = moduleOk && !scopeActionBusy,
                onClick = { UiBridge.host?.onRequestModuleScope() }
            )
            FlSectionDivider()
            SettingsClickableRow(
                iconRes = R.drawable.ic_root_hash,
                title = stringResource(R.string.scope_restart_action),
                enabled = hasRoot && moduleOk && !scopeActionBusy,
                onClick = { UiBridge.host?.onRestartScopedApps() }
            )
            FlSectionDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.row_fast),
                checked = fastPath && hasRoot,
                enabled = hasRoot,
                onCheckedChange = { enabled ->
                    fastPath = enabled
                    UiBridge.host?.onFastPathChanged(enabled)
                }
            )
            FlSectionDivider()
            SettingsClickableRow(
                iconRes = R.drawable.ic_tools,
                title = stringResource(R.string.hot_reload),
                onClick = { UiBridge.host?.onHotReload() }
            )
        }

        Spacer(Modifier.height(18.dp))

        // 5. Data & backup
        FlSectionGroup(title = stringResource(R.string.settings_data_backup)) {
            SettingsClickableRow(
                iconRes = R.drawable.ic_export,
                title = stringResource(R.string.row_export),
                onClick = { UiBridge.host?.onExportAll() }
            )
            FlSectionDivider()
            SettingsClickableRow(
                iconRes = R.drawable.ic_tools,
                title = stringResource(R.string.tool_deduplicate),
                onClick = {
                    if (onRequestDeduplicate != null) {
                        onRequestDeduplicate()
                    } else {
                        val dups = CodesOrder.findDuplicateIds(UiBridge.host?.entries() ?: emptyList())
                        if (dups.isEmpty()) {
                            UiBridge.host?.onDeduplicateVault()
                        } else {
                            localConfirm = SettingsLocalConfirm.Deduplicate(dups.size)
                        }
                    }
                }
            )
            FlSectionDivider()
            SettingsClickableRow(
                iconRes = R.drawable.ic_folder,
                title = stringResource(R.string.tool_manage_folders),
                onClick = onOpenFolderManager
            )
            FlSectionDivider()
            SettingsClickableRow(
                iconRes = R.drawable.ic_delete,
                title = stringResource(R.string.row_clear_vault),
                titleColor = colors.danger,
                iconTint = colors.danger,
                onClick = {
                    if (onRequestClearVault != null) {
                        onRequestClearVault()
                    } else {
                        localConfirm = SettingsLocalConfirm.ClearVault
                    }
                }
            )
        }

        Spacer(Modifier.height(18.dp))

        // 6. About
        FlSectionGroup(title = stringResource(R.string.info_section_about)) {
            val version = remember { UiBridge.host?.appVersionName() ?: "1.0" }
            val targets = remember(infoVersion) {
                (UiBridge.host?.supportedAppLabels() ?: emptyList()).joinToString(" · ")
            }
            SettingsValueRow(
                title = stringResource(R.string.row_version),
                value = version,
                valueColor = colors.onSurfaceSecondary
            )
            FlSectionDivider()
            SettingsStackedRow(
                title = stringResource(R.string.row_target),
                value = targets
            )
        }

        // Scroll clearance for floating FlFloatingDock
        Spacer(Modifier.height(116.dp))
        Spacer(Modifier.navigationBarsPadding())
    }

        // Fallback local FlAlertDialog when SettingsScreen is hosted standalone outside MainScreen
        if (onRequestClearVault == null || onRequestDeduplicate == null) {
            val titleText: String
            val messageText: String?
            val confirmBtnText: String
            when (val d = displayedLocalConfirm) {
                SettingsLocalConfirm.ClearVault -> {
                    titleText = stringResource(R.string.clear_vault_title)
                    messageText = stringResource(
                        if (UiBridge.vaultReadFailed.value) {
                            R.string.clear_vault_message_corrupted
                        } else {
                            R.string.clear_vault_message
                        }
                    )
                    confirmBtnText = stringResource(R.string.clear_vault_confirm)
                }
                is SettingsLocalConfirm.Deduplicate -> {
                    titleText = stringResource(R.string.dedup_confirm_title)
                    messageText = stringResource(R.string.dedup_confirm_message, d.duplicateCount)
                    confirmBtnText = stringResource(R.string.delete)
                }
                null -> {
                    titleText = ""
                    messageText = null
                    confirmBtnText = stringResource(R.string.delete)
                }
            }
            FlAlertDialog(
                visible = localConfirm != null,
                title = titleText,
                message = messageText,
                confirmText = confirmBtnText,
                cancelText = stringResource(R.string.cancel),
                destructive = true,
                onConfirm = {
                    val target = localConfirm ?: displayedLocalConfirm
                    localConfirm = null
                    when (target) {
                        SettingsLocalConfirm.ClearVault -> UiBridge.host?.onClearVault()
                        is SettingsLocalConfirm.Deduplicate -> UiBridge.host?.onDeduplicateVault()
                        null -> Unit
                    }
                },
                onDismiss = { localConfirm = null }
            )
        }
    }
}

@Composable
private fun StatusModeCard(
    hasRoot: Boolean,
    rootState: Int,
    rootDecided: Boolean,
    moduleOk: Boolean,
    setupDone: Boolean,
    onSetupStart: () -> Unit
) {
    val colors = FlTheme.colors
    val titleRes: Int
    val containerColor: Color
    val accentColor: Color

    when {
        hasRoot && moduleOk -> {
            titleRes = R.string.info_level_full
            containerColor = colors.successContainer
            accentColor = colors.success
        }
        hasRoot -> {
            titleRes = R.string.info_level_partial
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
        moduleOk -> {
            titleRes = R.string.info_level_module
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
        rootState == Capabilities.ROOT_TIMEOUT -> {
            titleRes = R.string.info_level_busy
            containerColor = colors.dangerContainer
            accentColor = colors.danger
        }
        rootDecided -> {
            titleRes = R.string.info_level_standard
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
        else -> {
            titleRes = R.string.info_level_undetected
            containerColor = colors.warningContainer
            accentColor = colors.warning
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FlCorners.Section))
            .background(containerColor)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        BasicText(
            text = stringResource(R.string.info_badge),
            style = TextStyle(
                color = accentColor.copy(alpha = 0.85f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = stringResource(titleRes),
            style = TextStyle(
                color = accentColor,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            )
        )
        if (!setupDone) {
            Spacer(Modifier.height(14.dp))
            val startInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .flElasticPress()
                    .clip(CircleShape)
                    .background(colors.primary)
                    .clickable(
                        interactionSource = startInteraction,
                        indication = null,
                        onClick = onSetupStart
                    )
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = stringResource(R.string.cap_start),
                    style = TextStyle(
                        color = colors.onPrimary,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun ThemeModeRow(
    selectedMode: String,
    onSelectMode: (String) -> Unit
) {
    val colors = FlTheme.colors
    val selectedIndex = when (selectedMode) {
        AppPrefs.THEME_LIGHT -> 1
        AppPrefs.THEME_DARK -> 2
        else -> 0
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        BasicText(
            text = stringResource(R.string.settings_theme),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(FlCorners.Pill))
                .background(colors.block)
                .padding(4.dp)
        ) {
            val slotWidth = maxWidth / 3f
            val indicatorOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 360f
                ),
                label = "themeSegmentIndicator"
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.primary)
            )
            Row(modifier = Modifier.fillMaxSize()) {
                ThemeSegment(
                    label = stringResource(R.string.settings_theme_system),
                    selected = selectedMode == AppPrefs.THEME_SYSTEM,
                    onClick = { onSelectMode(AppPrefs.THEME_SYSTEM) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ThemeSegment(
                    label = stringResource(R.string.settings_theme_light),
                    selected = selectedMode == AppPrefs.THEME_LIGHT,
                    onClick = { onSelectMode(AppPrefs.THEME_LIGHT) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ThemeSegment(
                    label = stringResource(R.string.settings_theme_dark),
                    selected = selectedMode == AppPrefs.THEME_DARK,
                    onClick = { onSelectMode(AppPrefs.THEME_DARK) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun ThemeSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onSurfaceSecondary,
        animationSpec = tween(durationMillis = 200),
        label = "themeSegmentText"
    )
    Box(
        modifier = modifier
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = textColor,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed && enabled) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "settingsSwitchRowBg"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "settingsSwitchRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .background(rowBg)
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = title,
            style = TextStyle(
                color = if (enabled) colors.onSurface else colors.onSurfaceTertiary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(12.dp))
        FlSwitch(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            enabled = enabled
        )
    }
}

@Composable
private fun SettingsValueRow(
    title: String,
    value: String,
    valueColor: Color,
    @DrawableRes iconRes: Int? = null,
    iconTint: Color? = null,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val clickModifier = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .background(if (pressed) pressedOverlay else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = onClickLabel,
                onClick = onClick
            )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickModifier)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconTint ?: colors.onSurfaceSecondary),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
            text = value,
            style = TextStyle(
                color = valueColor,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsClickableRow(
    title: String,
    onClick: () -> Unit,
    value: String? = null,
    @DrawableRes iconRes: Int? = null,
    titleColor: Color? = null,
    iconTint: Color? = null,
    enabled: Boolean = true
) {
    val colors = FlTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay = if (colors.isDark) Color(0x1FFFFFFF) else Color(0x12000000)
    val rowBg by animateColorAsState(
        targetValue = if (pressed && enabled) pressedOverlay else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 80 else 200),
        label = "settingsClickRowBg"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "settingsClickRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .graphicsLayer {
                scaleX = rowScale
                scaleY = rowScale
            }
            .background(rowBg)
            .alpha(if (enabled) 1f else 0.52f)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(
                    (iconTint ?: colors.onSurfaceSecondary).copy(alpha = if (enabled) 1f else 0.45f)
                ),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        BasicText(
            text = title,
            style = TextStyle(
                color = titleColor ?: colors.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!value.isNullOrEmpty()) {
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = value,
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Image(
            painter = painterResource(id = R.drawable.ic_chevron_right),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsStackedRow(
    title: String,
    value: String
) {
    val colors = FlTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp)
    ) {
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            )
        )
        if (value.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = value,
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp
                )
            )
        }
    }
}
