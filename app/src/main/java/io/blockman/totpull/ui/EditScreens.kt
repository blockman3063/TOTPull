package io.blockman.totpull.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import android.view.WindowManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpStore
import io.blockman.totpull.TrashStore
import io.blockman.totpull.icons.IconPackManager
import io.blockman.totpull.icons.PackIconItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun Activity.applySecureScreenFromPrefs() {
    val enabled = AppPrefs.secureScreen(this)
    val flags = window.attributes.flags
    val currentlySecure = (flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
    if (currentlySecure == enabled) {
        return
    }
    if (enabled) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

@Composable
fun EditorTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    FlTheme(
        themeMode = AppPrefs.themeMode(context),
        dynamicColor = AppPrefs.dynamicColor(context),
        amoledDark = AppPrefs.amoledDark(context),
        content = content
    )
}

@Composable
fun EditScreenTopBar(
    title: String,
    onBack: () -> Unit,
    onSave: () -> Unit
) {
    val colors = FlTheme.colors
    val backDesc = stringResource(R.string.import_back)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .flElasticPress()
                .clip(CircleShape)
                .background(colors.card)
                .flPressSurface(shape = CircleShape)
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
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        FlPillChip(
            text = stringResource(R.string.save),
            active = true,
            onClick = onSave
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditEntryScreen(
    entryId: String?,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { TotpStore(context) }
    val entries = remember { store.load() }
    var entry by remember {
        val id = entryId
        val existing = if (id != null) entries.firstOrNull { it.id == id } else null
        mutableStateOf(existing ?: TotpEntry().apply {
            if (id != null) this.id = id
            type = TotpEntry.TYPE_TOTP
        })
    }
    val isNew = remember(entryId, entries) {
        entryId == null || entries.none { it.id == entryId }
    }
    var form by remember(entry.id) { mutableStateOf(EditEntryFormState.fromEntry(entry)) }
    var initialSnapshot by remember(entry.id) { mutableStateOf(form.snapshot()) }
    var fieldErrors by remember { mutableStateOf<Map<EditEntryField, EditEntryValidationError>>(emptyMap()) }
    var secretRevealed by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showIconPicker by remember { mutableStateOf(false) }
    var iconPickerBackProgress by remember { mutableFloatStateOf(0f) }
    val packVersion = UiBridge.iconPackVersion.intValue
    var packIcons by remember { mutableStateOf<List<PackIconItem>>(emptyList()) }
    LaunchedEffect(packVersion) {
        packIcons = withContext(Dispatchers.IO) {
            IconPackManager.listAllPackIcons(context)
        }
    }
    val iconPackInstalled = packIcons.isNotEmpty()
    val backProgress = remember { Animatable(0f) }
    val onFinishedState = rememberUpdatedState(onFinished)

    val groupSuggestions = remember(entries) {
        entries.mapNotNull { e ->
            e.group?.trim()?.takeIf { it.isNotEmpty() }
        }.distinct().sortedBy { it.lowercase(Locale.getDefault()) }
    }

    val hasUnsaved = form.snapshot() != initialSnapshot
    val title = stringResource(if (isNew) R.string.edit_title_new else R.string.edit_title)

    fun requestExit() {
        if (!hasUnsaved) {
            onFinishedState.value()
        } else {
            showDiscard = true
        }
    }

    BackHandler(enabled = showIconPicker) {
        showIconPicker = false
        iconPickerBackProgress = 0f
    }

    BackHandler(enabled = hasUnsaved && !showDiscard && !showDelete && !showIconPicker) {
        showDiscard = true
    }

    PredictiveBackHandler(
        enabled = showIconPicker && !showDiscard && !showDelete
    ) { progressFlow ->
        try {
            progressFlow.collect { event ->
                iconPickerBackProgress = event.progress.coerceIn(0f, 1f)
            }
            showIconPicker = false
            iconPickerBackProgress = 0f
        } catch (_: CancellationException) {
            iconPickerBackProgress = 0f
        }
    }

    PredictiveBackHandler(
        enabled = hasUnsaved && !showDiscard && !showDelete && !showIconPicker
    ) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            showDiscard = true
            backProgress.snapTo(0f)
        } catch (_: CancellationException) {
            backProgress.animateTo(0f, spring())
        }
    }

    fun save() {
        val result = EditEntryValidation.validate(form)
        fieldErrors = result.fieldErrors
        if (!result.isValid) {
            return
        }
        val updated = EditEntryValidation.applyToEntry(form, entry)
        val list = store.load().toMutableList()
        val index = list.indexOfFirst { it.id == updated.id }
        if (index >= 0) {
            list[index] = updated
        } else {
            list.add(updated)
        }
        store.save(list)
        onFinishedState.value()
    }

    fun deleteEntry() {
        val list = store.load().toMutableList()
        val removed = list.filter { it.id == entry.id }
        list.removeAll { it.id == entry.id }
        store.save(list)
        if (removed.isNotEmpty()) {
            TrashStore(context).moveToTrash(removed)
        }
        onFinishedState.value()
    }

    val colors = FlTheme.colors
    val scroll = rememberScrollState()
    var previewTick by remember { mutableStateOf(0) }
    LaunchedEffect(form.type, form.secret, form.period, form.digits, form.algorithm, form.counter) {
        while (true) {
            delay(1000L)
            previewTick++
        }
    }
    val preview = remember(form, previewTick) { EditEntryValidation.preview(form) }
    val effective = EditEntryValidation.effectiveTypeUi(form)
    val hotp = form.type == EditEntryTypeOption.HOTP
    val steam = form.type == EditEntryTypeOption.STEAM

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.page)
            .graphicsLayer {
                val p = backProgress.value
                val scale = 1f - 0.04f * p
                scaleX = scale
                scaleY = scale
            }
    ) {
        EditScreenTopBar(
            title = title,
            onBack = ::requestExit,
            onSave = ::save
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            FlSectionGroup {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BasicText(
                            text = stringResource(R.string.edit_live_preview),
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        BasicText(
                            text = preview?.subtitle.orEmpty(),
                            style = TextStyle(
                                color = colors.onSurfaceSecondary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        text = preview?.code ?: "— —",
                        style = TextStyle(
                            color = colors.primary,
                            fontSize = 28.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp
                        )
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            FlSectionGroup(title = stringResource(R.string.field_name)) {
                EditTextFieldRow(
                    value = form.name,
                    onValueChange = { form = form.copy(name = it); fieldErrors = fieldErrors - EditEntryField.SECRET },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
                )
                FlSectionDivider()
                EditLabeledField(stringResource(R.string.field_issuer)) {
                    EditTextFieldRow(
                        value = form.issuer,
                        onValueChange = { form = form.copy(issuer = it) }
                    )
                }
                if (iconPackInstalled) {
                    FlSectionDivider()
                    EditIconSelectorRow(
                        iconKey = form.iconKey,
                        issuer = form.issuer.ifBlank { form.name },
                        packVersion = packVersion,
                        onClick = {
                            iconPickerBackProgress = 0f
                            showIconPicker = true
                        }
                    )
                }
                FlSectionDivider()
                EditLabeledField(
                    label = stringResource(R.string.field_group),
                    hint = stringResource(R.string.field_group_hint)
                ) {
                    EditTextFieldRow(
                        value = form.group,
                        onValueChange = { form = form.copy(group = it) }
                    )
                    if (groupSuggestions.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            groupSuggestions.forEach { folder ->
                                FlPillChip(
                                    text = folder,
                                    active = form.group.trim() == folder,
                                    onClick = { form = form.copy(group = folder) }
                                )
                            }
                        }
                    }
                }
                FlSectionDivider()
                EditLabeledField(stringResource(R.string.field_note)) {
                    EditTextFieldRow(
                        value = form.note,
                        onValueChange = { form = form.copy(note = it) },
                        singleLine = false,
                        minLines = 2
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            FlSectionGroup(title = stringResource(R.string.field_secret)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            value = form.secret,
                            onValueChange = {
                                form = form.copy(secret = it)
                                fieldErrors = fieldErrors - EditEntryField.SECRET
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.onSurface,
                                fontSize = 15.sp,
                                fontFamily = FontFamily.Monospace
                            ),
                            visualTransformation = if (secretRevealed) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .flElasticPress()
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { secretRevealed = !secretRevealed },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_eye_off),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(
                                    if (secretRevealed) colors.primary else colors.onSurfaceSecondary
                                ),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    fieldErrors[EditEntryField.SECRET]?.let { err ->
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            text = stringResource(errorString(err)),
                            style = TextStyle(color = colors.danger, fontSize = 12.sp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .align(Alignment.End)
                            .flElasticPress()
                            .clip(RoundedCornerShape(FlCorners.Pill))
                            .background(colors.inset)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                val secret = EditEntryValidation.normalizeSecretInput(form.secret)
                                if (secret.isEmpty()) {
                                    fieldErrors = fieldErrors + (EditEntryField.SECRET to EditEntryValidationError.SecretRequired)
                                    return@clickable
                                }
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                if (cm != null) {
                                    val clip = ClipData.newPlainText("secret", secret)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val extras = PersistableBundle()
                                        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                        clip.description.setExtras(extras)
                                    }
                                    cm.setPrimaryClip(clip)
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.edit_secret_copied),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colors.primary),
                            modifier = Modifier.size(16.dp)
                        )
                        BasicText(
                            text = stringResource(R.string.edit_copy_secret),
                            style = TextStyle(
                                color = colors.primary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            FlSectionGroup(title = stringResource(R.string.field_type)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EditEntryTypeOption.entries.forEach { option ->
                            FlPillChip(
                                text = option.label,
                                active = form.type == option,
                                onClick = {
                                    form = EditEntryValidation.effectiveTypeUi(form.copy(type = option))
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    BasicText(
                        text = stringResource(R.string.field_algorithm),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EditEntryValidation.algorithmOptions.forEach { (storage, label) ->
                            FlPillChip(
                                text = label,
                                active = effective.algorithm == storage,
                                onClick = {
                                    if (!steam) {
                                        form = form.copy(algorithm = storage)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (!hotp) {
                Spacer(Modifier.height(18.dp))
                FlSectionGroup {
                    if (!steam) {
                        EditLabeledField(stringResource(R.string.field_period)) {
                            EditTextFieldRow(
                                value = form.period,
                                onValueChange = {
                                    form = form.copy(period = it)
                                    fieldErrors = fieldErrors - EditEntryField.PERIOD
                                },
                                keyboardType = KeyboardType.Number
                            )
                            fieldErrors[EditEntryField.PERIOD]?.let {
                                Spacer(Modifier.height(4.dp))
                                BasicText(
                                    text = stringResource(R.string.edit_invalid_period),
                                    style = TextStyle(color = colors.danger, fontSize = 12.sp)
                                )
                            }
                        }
                        FlSectionDivider()
                    }
                    EditLabeledField(stringResource(R.string.field_digits)) {
                        if (steam) {
                            BasicText(
                                text = "5",
                                style = TextStyle(color = colors.onSurface, fontSize = 15.sp)
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                EditEntryValidation.digitOptions.forEach { digit ->
                                    FlPillChip(
                                        text = digit.toString(),
                                        active = form.digits == digit.toString(),
                                        onClick = {
                                            form = form.copy(digits = digit.toString())
                                            fieldErrors = fieldErrors - EditEntryField.DIGITS
                                        }
                                    )
                                }
                            }
                            fieldErrors[EditEntryField.DIGITS]?.let {
                                Spacer(Modifier.height(4.dp))
                                BasicText(
                                    text = stringResource(R.string.edit_invalid_digits),
                                    style = TextStyle(color = colors.danger, fontSize = 12.sp)
                                )
                            }
                        }
                    }
                }
            }

            if (hotp) {
                Spacer(Modifier.height(18.dp))
                FlSectionGroup(title = stringResource(R.string.field_counter)) {
                    EditTextFieldRow(
                        value = form.counter,
                        onValueChange = { form = form.copy(counter = it) },
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            FlSectionGroup(title = stringResource(R.string.field_pin)) {
                EditTextFieldRow(
                    value = form.pin,
                    onValueChange = { form = form.copy(pin = it) },
                    keyboardType = KeyboardType.NumberPassword,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }

            Spacer(Modifier.height(18.dp))
            FlSectionGroup {
                val sourceLabel = remember(entry) {
                    if (!entry.sourcePackage.isNullOrEmpty()) {
                        val display = entry.displaySource()
                        if (display.isEmpty() || display == entry.sourcePackage) {
                            entry.sourcePackage
                        } else {
                            "$display\n${entry.sourcePackage}"
                        }
                    } else {
                        context.getString(R.string.local_source)
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    BasicText(
                        text = stringResource(R.string.field_source),
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = sourceLabel,
                        style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 15.sp)
                    )
                    Spacer(Modifier.height(12.dp))
                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                    val lastUsed = if (entry.lastUsedAt > 0) {
                        fmt.format(Date(entry.lastUsedAt))
                    } else {
                        context.getString(R.string.never)
                    }
                    BasicText(
                        text = stringResource(R.string.field_usage) + ": ${entry.usageCount}\n" +
                            stringResource(R.string.field_last_used) + ": $lastUsed",
                        style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 12.sp)
                    )
                }
            }

            if (!isNew) {
                Spacer(Modifier.height(20.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .flElasticPress()
                        .clip(RoundedCornerShape(FlCorners.Section))
                        .background(colors.card)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showDelete = true }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = stringResource(R.string.delete),
                        style = TextStyle(
                            color = colors.danger,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }
    }

    FlAlertDialog(
        visible = showDiscard,
        title = stringResource(R.string.edit_discard_title),
        message = stringResource(R.string.edit_discard_message),
        confirmText = stringResource(R.string.edit_discard),
        cancelText = stringResource(R.string.cancel),
        destructive = false,
        onConfirm = {
            showDiscard = false
            onFinishedState.value()
        },
        onDismiss = { showDiscard = false }
    )

    FlAlertDialog(
        visible = showDelete,
        title = stringResource(R.string.delete_title),
        message = stringResource(R.string.delete_message, entry.displayName()),
        confirmText = stringResource(R.string.delete),
        cancelText = stringResource(R.string.cancel),
        destructive = true,
        onConfirm = {
            showDelete = false
            deleteEntry()
        },
        onDismiss = { showDelete = false }
    )

    IconPickerSheet(
        visible = showIconPicker,
        currentIconKey = form.iconKey,
        icons = packIcons,
        issuer = form.issuer.ifBlank { form.name },
        labels = IconPickerLabels(
            title = stringResource(R.string.icon_picker_title),
            searchHint = stringResource(R.string.icon_picker_search),
            autoMatch = stringResource(R.string.icon_picker_auto),
            autoMatchSubtitle = stringResource(R.string.icon_picker_auto_subtitle),
            empty = stringResource(R.string.icon_picker_empty),
            noPack = stringResource(R.string.icon_picker_no_pack),
            uncategorized = stringResource(R.string.icon_picker_uncategorized)
        ),
        backProgress = iconPickerBackProgress,
        onSelect = { key -> form = form.copy(iconKey = key.trim()) },
        onDismiss = {
            showIconPicker = false
            iconPickerBackProgress = 0f
        }
    )
    }
}

@Composable
private fun EditIconSelectorRow(
    iconKey: String,
    issuer: String,
    packVersion: Int,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val auto = iconKey.isBlank()
    val sizePx = with(LocalDensity.current) { 36.dp.roundToPx() }
    var bitmap by remember(iconKey, issuer, packVersion, sizePx) {
        mutableStateOf(IconPackManager.peekCachedIconBitmap(issuer, iconKey, sizePx))
    }
    LaunchedEffect(iconKey, issuer, packVersion, sizePx) {
        val current = bitmap
        if (current != null && !current.isRecycled) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            IconPackManager.loadIconBitmap(context, issuer, iconKey, sizePx)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val loaded = bitmap
        if (loaded != null && !loaded.isRecycled) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        } else {
            val letter = issuer.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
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
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = stringResource(R.string.field_icon),
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                )
            )
            BasicText(
                text = if (auto) {
                    stringResource(R.string.icon_picker_auto)
                } else {
                    iconKey
                },
                style = TextStyle(
                    color = colors.onSurfaceTertiary,
                    fontSize = 12.sp,
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (auto) {
            BasicText(
                text = stringResource(R.string.icon_auto_badge),
                style = TextStyle(
                    color = colors.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(colors.primaryContainer)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Image(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.onSurfaceTertiary),
            modifier = Modifier.size(16.dp)
        )
    }
}

data class EditGroupUiState(
    val packageName: String,
    val title: String,
    val sourceLine: String,
    val packageLine: String,
    val countLine: String,
    val typesLine: String,
    val syncable: Boolean,
    val entryCount: Int,
    val displayTitleForDelete: String
)

object EditGroupModel {
    fun load(activity: Activity, pkg: String, entries: List<TotpEntry>): EditGroupUiState {
        var count = 0
        var currentTitle = ""
        val typeCounts = linkedMapOf<String, Int>()
        for (e in entries) {
            val rowKey = e.sourcePackage.orEmpty()
            if (rowKey != pkg) {
                continue
            }
            count++
            if (currentTitle.isEmpty()) {
                currentTitle = e.displaySource()
            }
            val type = when {
                e.isSteam -> "Steam"
                e.isSupported -> e.type
                else -> activity.getString(R.string.settings_type_other)
            }
            typeCounts[type] = (typeCounts[type] ?: 0) + 1
        }
        if (currentTitle.isEmpty()) {
            currentTitle = if (pkg.isEmpty()) {
                activity.getString(R.string.local_source)
            } else {
                pkg
            }
        }
        val types = typeCounts.entries.joinToString("  ·  ") { "${it.key} × ${it.value}" }
            .ifEmpty { "-" }
        val target = MainActivity.findTarget(pkg)
        val source = when {
            target != null -> target.label(activity)
            pkg.isEmpty() -> activity.getString(R.string.local_source)
            else -> activity.getString(R.string.settings_unknown_source)
        }
        return EditGroupUiState(
            packageName = pkg,
            title = currentTitle,
            sourceLine = activity.getString(R.string.settings_label_source) + ": $source",
            packageLine = activity.getString(R.string.settings_label_package) + ": " +
                if (pkg.isEmpty()) activity.getString(R.string.settings_no_package) else pkg,
            countLine = activity.getString(R.string.settings_label_count) + ": " +
                activity.getString(R.string.entry_count, count),
            typesLine = activity.getString(R.string.settings_label_types) + ": $types",
            syncable = MainActivity.findTarget(pkg) != null,
            entryCount = count,
            displayTitleForDelete = currentTitle
        )
    }
}

@Composable
fun EditGroupScreen(
    packageName: String,
    onFinished: () -> Unit,
    onSyncRequest: (String) -> Unit,
    onExportRequest: (String) -> Unit
) {
    val context = LocalContext.current
    val store = remember { TotpStore(context) }
    val activity = context as Activity
    val model = remember(packageName) {
        EditGroupModel.load(activity, packageName, store.load())
    }
    var name by remember { mutableStateOf(model.title.trim()) }
    val initialName = remember { model.title.trim() }
    var showDiscard by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val onFinishedState = rememberUpdatedState(onFinished)
    val hasUnsaved = name.trim() != initialName
    val colors = FlTheme.colors
    val scroll = rememberScrollState()

    fun requestExit() {
        if (!hasUnsaved) {
            onFinishedState.value()
        } else {
            showDiscard = true
        }
    }

    BackHandler(enabled = hasUnsaved && !showDiscard && !showDelete) {
        showDiscard = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.page)
    ) {
        EditScreenTopBar(
            title = stringResource(R.string.edit_group_title),
            onBack = ::requestExit,
            onSave = {
                val trimmed = name.trim()
                if (trimmed.isEmpty()) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.group_rename_blank),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@EditScreenTopBar
                }
                val list = store.load().toMutableList()
                for (e in list) {
                    if (e.sourcePackage.orEmpty() == packageName) {
                        e.sourceLabel = trimmed
                    }
                }
                store.save(list)
                onFinishedState.value()
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            FlSectionGroup(title = stringResource(R.string.settings_label_name)) {
                EditTextFieldRow(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            FlSectionGroup {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    BasicText(
                        text = model.sourceLine,
                        style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 13.sp)
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = model.packageLine,
                        style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 13.sp)
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = model.countLine,
                        style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 13.sp)
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        text = model.typesLine,
                        style = TextStyle(color = colors.onSurfaceSecondary, fontSize = 13.sp)
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            FlSectionGroup {
                if (model.syncable) {
                    EditGroupActionRow(
                        label = stringResource(R.string.group_menu_sync),
                        labelColor = colors.primary,
                        onClick = { onSyncRequest(packageName) }
                    )
                    FlSectionDivider()
                }
                EditGroupActionRow(
                    label = stringResource(R.string.group_menu_export),
                    onClick = {
                        val hasAny = store.load().any { it.sourcePackage.orEmpty() == packageName }
                        if (!hasAny) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.group_export_empty),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            onExportRequest(packageName)
                        }
                    }
                )
                FlSectionDivider()
                EditGroupActionRow(
                    label = stringResource(R.string.group_menu_delete),
                    labelColor = colors.danger,
                    onClick = { showDelete = true }
                )
            }
        }
    }

    FlAlertDialog(
        visible = showDiscard,
        title = stringResource(R.string.edit_discard_title),
        message = stringResource(R.string.edit_discard_message),
        confirmText = stringResource(R.string.edit_discard),
        cancelText = stringResource(R.string.cancel),
        onConfirm = {
            showDiscard = false
            onFinishedState.value()
        },
        onDismiss = { showDiscard = false }
    )

    FlAlertDialog(
        visible = showDelete,
        title = stringResource(R.string.delete_group_title),
        message = stringResource(
            R.string.delete_group_message,
            model.displayTitleForDelete,
            model.entryCount
        ),
        confirmText = stringResource(R.string.delete),
        cancelText = stringResource(R.string.cancel),
        destructive = true,
        onConfirm = {
            showDelete = false
            val list = store.load().toMutableList()
            list.removeAll { it.sourcePackage.orEmpty() == packageName }
            store.save(list)
            onFinishedState.value()
        },
        onDismiss = { showDelete = false }
    )
}

@Composable
private fun EditGroupActionRow(
    label: String,
    labelColor: Color? = null,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .flElasticPress()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = labelColor ?: colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}

@Composable
private fun EditLabeledField(
    label: String,
    hint: String? = null,
    content: @Composable () -> Unit
) {
    val colors = FlTheme.colors
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        BasicText(
            text = label,
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        )
        if (!hint.isNullOrEmpty()) {
            Spacer(Modifier.height(2.dp))
            BasicText(
                text = hint,
                style = TextStyle(color = colors.onSurfaceTertiary, fontSize = 12.sp)
            )
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun EditTextFieldRow(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    val colors = FlTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(color = colors.onSurface, fontSize = 15.sp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        cursorBrush = SolidColor(colors.primary),
        modifier = modifier.fillMaxWidth()
    )
}

@StringRes
private fun errorString(error: EditEntryValidationError): Int {
    return when (error) {
        EditEntryValidationError.SecretRequired -> R.string.secret_required
        EditEntryValidationError.SecretInvalid -> R.string.manual_invalid
        EditEntryValidationError.PeriodInvalid -> R.string.edit_invalid_period
        EditEntryValidationError.DigitsInvalid -> R.string.edit_invalid_digits
    }
}