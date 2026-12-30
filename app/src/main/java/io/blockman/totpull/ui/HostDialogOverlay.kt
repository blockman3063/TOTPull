package io.blockman.totpull.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R

@Composable
internal fun HostDialogOverlay() {
    val password = UiBridge.passwordPromptRequest.value
    val folder = UiBridge.folderRenameRequest.value
    val restore = UiBridge.totpullRestoreRequest.value
    val deeplink = UiBridge.deeplinkBatchRequest.value
    val alert = UiBridge.hostAlertRequest.value
    val working = UiBridge.workingVisible.value

    if (password != null) {
        var typed by remember(password) { mutableStateOf("") }
        FlAlertDialog(
            visible = true,
            title = password.title,
            confirmText = stringResource(android.R.string.ok),
            cancelText = stringResource(R.string.cancel),
            onConfirm = {
                val value = typed
                UiBridge.passwordPromptRequest.value = null
                password.onSubmit.onPassword(value)
            },
            onDismiss = {
                UiBridge.passwordPromptRequest.value = null
                password.onCancel.run()
            },
            content = {
                HostDialogField(
                    value = typed,
                    onValueChange = { typed = it },
                    hint = password.hint,
                    password = true
                )
            }
        )
    }

    if (folder != null) {
        var typed by remember(folder) { mutableStateOf(folder.current) }
        FlAlertDialog(
            visible = true,
            title = stringResource(
                if (folder.ungrouped) R.string.folder_rename_ungrouped_title
                else R.string.folder_rename_title
            ),
            confirmText = stringResource(R.string.save),
            cancelText = stringResource(R.string.cancel),
            onConfirm = {
                val value = typed.trim()
                UiBridge.folderRenameRequest.value = null
                folder.onSubmit.onRename(value)
            },
            onDismiss = {
                UiBridge.folderRenameRequest.value = null
                folder.onCancel.run()
            },
            content = {
                HostDialogField(
                    value = typed,
                    onValueChange = { typed = it },
                    hint = stringResource(R.string.field_group),
                    password = false
                )
            }
        )
    }

    if (restore != null) {
        FlAlertDialog(
            visible = true,
            title = stringResource(R.string.import_totpull_restore_title),
            message = stringResource(R.string.import_totpull_restore_message),
            confirmText = stringResource(R.string.import_totpull_restore_layout),
            cancelText = stringResource(R.string.import_totpull_entries_only),
            onConfirm = {
                UiBridge.totpullRestoreRequest.value = null
                restore.onRestoreLayout.run()
            },
            onDismiss = {
                UiBridge.totpullRestoreRequest.value = null
                restore.onEntriesOnly.run()
            }
        )
    }

    if (deeplink != null) {
        FlAlertDialog(
            visible = true,
            title = stringResource(R.string.deeplink_batch_title),
            confirmText = stringResource(R.string.close),
            cancelText = stringResource(R.string.cancel),
            onConfirm = {
                UiBridge.deeplinkBatchRequest.value = null
                deeplink.onCancel.run()
            },
            onDismiss = {
                UiBridge.deeplinkBatchRequest.value = null
                deeplink.onCancel.run()
            },
            content = {
                Column(Modifier.fillMaxWidth()) {
                    deeplink.items.forEachIndexed { index, item ->
                        val colors = FlTheme.colors
                        BasicText(
                            text = item.label + if (item.sent) {
                                stringResource(R.string.deeplink_batch_sent_mark)
                            } else {
                                ""
                            },
                            style = TextStyle(
                                color = if (item.sent) colors.primary else colors.onSurface,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    UiBridge.deeplinkBatchRequest.value = null
                                    deeplink.onPick.onPick(index)
                                }
                                .padding(vertical = 10.dp)
                        )
                    }
                }
            }
        )
    }

    if (alert != null) {
        FlAlertDialog(
            visible = true,
            title = alert.title,
            message = alert.message,
            confirmText = alert.confirmText,
            onConfirm = { UiBridge.hostAlertRequest.value = null },
            onDismiss = { UiBridge.hostAlertRequest.value = null }
        )
    }

    if (working) {
        val colors = FlTheme.colors
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 36.dp)
                    .widthIn(min = 220.dp, max = 320.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.sheet)
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BasicText(
                    text = UiBridge.workingMessage.value.ifBlank {
                        stringResource(R.string.import_aegis_working)
                    },
                    style = TextStyle(
                        color = colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
        }
    }
}

@Composable
private fun HostDialogField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    password: Boolean
) {
    val colors = FlTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.inset)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            BasicText(
                text = hint,
                style = TextStyle(color = colors.onSurfaceTertiary, fontSize = 14.sp)
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else KeyboardType.Text
            ),
            textStyle = TextStyle(color = colors.onSurface, fontSize = 15.sp),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
