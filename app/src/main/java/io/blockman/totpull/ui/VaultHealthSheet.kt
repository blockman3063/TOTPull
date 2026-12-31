package io.blockman.totpull.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R

@Composable
fun VaultHealthSheet(
    visible: Boolean,
    report: VaultHealthReport,
    backProgress: Float = 0f,
    onDismiss: () -> Unit,
    onDeduplicate: () -> Unit,
    onOpenAppLock: () -> Unit,
    onBackupNow: () -> Unit,
    modifier: Modifier = Modifier,
    onCoverProgress: (Float) -> Unit = {}
) {
    FlSheetContainer(
        visible = visible,
        backProgress = backProgress,
        onDismiss = onDismiss,
        onCoverProgress = onCoverProgress,
        modifier = modifier
    ) {
        VaultHealthSheetContent(
            report = report,
            onDeduplicate = onDeduplicate,
            onOpenAppLock = onOpenAppLock,
            onBackupNow = onBackupNow
        )
    }
}

@Composable
fun VaultHealthSheetContent(
    report: VaultHealthReport,
    onDeduplicate: () -> Unit,
    onOpenAppLock: () -> Unit,
    onBackupNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    val statusLabel = when (report.status) {
        VaultHealthStatus.HEALTHY -> stringResource(R.string.vault_health_status_healthy)
        VaultHealthStatus.ATTENTION -> stringResource(R.string.vault_health_status_attention)
        VaultHealthStatus.ACTION_NEEDED -> stringResource(R.string.vault_health_status_action)
    }
    val statusColor = when (report.status) {
        VaultHealthStatus.HEALTHY -> colors.success
        VaultHealthStatus.ATTENTION -> colors.warning
        VaultHealthStatus.ACTION_NEEDED -> colors.danger
    }
    val statusBg = when (report.status) {
        VaultHealthStatus.HEALTHY -> colors.successContainer
        VaultHealthStatus.ATTENTION -> colors.warningContainer
        VaultHealthStatus.ACTION_NEEDED -> colors.dangerContainer
    }
    val issuesLabel = if (report.issuesCount == 1) {
        stringResource(R.string.vault_health_issues_one)
    } else {
        stringResource(R.string.vault_health_issues, report.issuesCount)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 8.dp)
    ) {
        BasicText(
            text = stringResource(R.string.vault_health_title),
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = stringResource(R.string.vault_health_subtitle),
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FlCorners.Section))
                    .background(colors.block)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        text = statusLabel,
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.sp
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = issuesLabel,
                        style = TextStyle(
                            color = colors.onSurfaceSecondary,
                            fontSize = 12.5.sp,
                            letterSpacing = 0.sp
                        )
                    )
                }
                BasicText(
                    text = statusLabel,
                    style = TextStyle(
                        color = statusColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(FlCorners.Pill))
                        .background(statusBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    maxLines = 1
                )
            }

            Spacer(Modifier.height(16.dp))
            BasicText(
                text = stringResource(R.string.vault_health_security),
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
                    .clip(RoundedCornerShape(FlCorners.Section))
                    .background(colors.block)
            ) {
                HealthCheckRow(
                    title = stringResource(R.string.vault_health_app_lock),
                    ok = report.appLockEnabled,
                    okLabel = stringResource(R.string.vault_health_on),
                    badLabel = stringResource(R.string.vault_health_off),
                    actionLabel = if (!report.appLockEnabled) {
                        stringResource(R.string.vault_health_action_app_lock)
                    } else {
                        null
                    },
                    onAction = onOpenAppLock
                )
                FlSectionDivider()
                HealthCheckRow(
                    title = stringResource(R.string.vault_health_backup),
                    ok = report.hasRecentEncryptedBackup,
                    okLabel = stringResource(R.string.vault_health_backup_recent),
                    badLabel = stringResource(R.string.vault_health_backup_stale),
                    actionLabel = if (!report.hasRecentEncryptedBackup) {
                        stringResource(R.string.vault_health_action_backup)
                    } else {
                        null
                    },
                    onAction = onBackupNow
                )
                FlSectionDivider()
                HealthCheckRow(
                    title = stringResource(R.string.vault_health_auto_backup),
                    ok = report.autoBackupEnabled,
                    okLabel = stringResource(R.string.vault_health_on),
                    badLabel = stringResource(R.string.vault_health_off),
                    actionLabel = null,
                    onAction = {}
                )
            }

            Spacer(Modifier.height(16.dp))
            BasicText(
                text = stringResource(R.string.vault_health_hygiene),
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
                    .clip(RoundedCornerShape(FlCorners.Section))
                    .background(colors.block)
            ) {
                HealthCountRow(
                    title = stringResource(R.string.vault_health_duplicates),
                    count = report.duplicateSecretCount,
                    actionLabel = if (report.duplicateSecretCount > 0) {
                        stringResource(R.string.vault_health_action_dedup)
                    } else {
                        null
                    },
                    onAction = onDeduplicate
                )
                FlSectionDivider()
                HealthCountRow(
                    title = stringResource(R.string.vault_health_weak),
                    count = report.weakSecretCount,
                    actionLabel = null,
                    onAction = {}
                )
                FlSectionDivider()
                HealthCountRow(
                    title = stringResource(R.string.vault_health_missing_issuer),
                    count = report.missingIssuerCount,
                    actionLabel = null,
                    onAction = {}
                )
                FlSectionDivider()
                HealthCountRow(
                    title = stringResource(R.string.vault_health_ungrouped),
                    count = report.ungroupedCount,
                    actionLabel = null,
                    onAction = {}
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HealthCheckRow(
    title: String,
    ok: Boolean,
    okLabel: String,
    badLabel: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    val colors = FlTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText(
                text = title,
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
            HealthPill(
                text = if (ok) okLabel else badLabel,
                background = if (ok) colors.successContainer else colors.warningContainer,
                contentColor = if (ok) colors.success else colors.warning
            )
        }
        if (!actionLabel.isNullOrEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                HealthActionPill(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
private fun HealthCountRow(
    title: String,
    count: Int,
    actionLabel: String?,
    onAction: () -> Unit
) {
    val colors = FlTheme.colors
    val ok = count == 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText(
                text = title,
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
            HealthPill(
                text = if (ok) {
                    stringResource(R.string.vault_health_none)
                } else {
                    count.toString()
                },
                background = if (ok) colors.successContainer else colors.warningContainer,
                contentColor = if (ok) colors.success else colors.warning
            )
        }
        if (!actionLabel.isNullOrEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                HealthActionPill(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
private fun HealthPill(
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
private fun HealthActionPill(
    text: String,
    onClick: () -> Unit
) {
    val colors = FlTheme.colors
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .flElasticPress()
            .clip(CircleShape)
            .background(colors.primaryContainer)
            .flPressSurface(shape = CircleShape)
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.primary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
