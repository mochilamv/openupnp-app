package com.openupnp.app.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openupnp.app.R
import com.openupnp.app.ui.state.ActivityEventKind
import com.openupnp.app.ui.state.ActivityEventLabels
import com.openupnp.app.ui.state.ActivityEventMapper
import com.openupnp.app.ui.state.DlnaUiFormatter
import com.openupnp.app.ui.state.ServerStatusUiState
import com.openupnp.app.ui.state.UiActivityEvent
import com.openupnp.app.ui.theme.LocalDlnaColors
import com.openupnp.app.ui.theme.gradientCard
import com.openupnp.core.model.ServerLogEntry
import com.openupnp.core.model.ServerState
import kotlinx.coroutines.flow.StateFlow

@Composable
fun StatusScreen(
    status: ServerStatusUiState,
    logsFlow: StateFlow<List<ServerLogEntry>>,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extendedColors = LocalDlnaColors.current
    val view = LocalView.current
    val logs by logsFlow.collectAsStateWithLifecycle()

    val appName = stringResource(R.string.app_name)
    val startedTitle = stringResource(R.string.activity_started_title)
    val startedDescFormat = stringResource(R.string.activity_started_desc)
    val stoppedTitle = stringResource(R.string.activity_stopped_title)
    val stoppedDesc = stringResource(R.string.activity_stopped_desc)
    val errorTitle = stringResource(R.string.activity_error_title)
    val errorDescFallback = stringResource(R.string.activity_error_desc_fallback)
    val errorWifi = stringResource(R.string.activity_error_wifi)
    val errorSafMissing = stringResource(R.string.activity_error_saf_missing)
    val errorSafInvalid = stringResource(R.string.activity_error_saf_invalid)
    val errorPort = stringResource(R.string.activity_error_port)
    val errorLocalNetwork = stringResource(R.string.activity_error_local_network)
    val errorMulticast = stringResource(R.string.activity_error_multicast)
    val streamingTitle = stringResource(R.string.activity_streaming_title)
    val streamingDescFormat = stringResource(R.string.activity_streaming_desc)
    val clientTitle = stringResource(R.string.activity_client_title)
    val clientDescFormat = stringResource(R.string.activity_client_desc)

    val eventLabels = remember(
        appName,
        startedTitle,
        startedDescFormat,
        stoppedTitle,
        stoppedDesc,
        errorTitle,
        errorDescFallback,
        errorWifi,
        errorSafMissing,
        errorSafInvalid,
        errorPort,
        errorLocalNetwork,
        errorMulticast,
        streamingTitle,
        streamingDescFormat,
        clientTitle,
        clientDescFormat,
    ) {
        ActivityEventLabels(
            startedTitle = startedTitle,
            startedDescFormat = startedDescFormat,
            stoppedTitle = stoppedTitle,
            stoppedDesc = stoppedDesc,
            errorTitle = errorTitle,
            errorDescFallback = errorDescFallback,
            errorWifiDisconnected = errorWifi,
            errorSafMissing = errorSafMissing,
            errorSafInvalid = errorSafInvalid,
            errorPortOccupied = errorPort,
            errorLocalNetworkBlocked = errorLocalNetwork,
            errorMulticastBindFailed = errorMulticast,
            streamingTitle = streamingTitle,
            streamingDescFormat = streamingDescFormat,
            clientTitle = clientTitle,
            clientDescFormat = clientDescFormat,
            defaultServerName = appName,
        )
    }

    val activityEvents = remember(logs, eventLabels) {
        ActivityEventMapper.map(logs, eventLabels)
    }

    val serviceStateLabel = when (status.serverState) {
        ServerState.RUNNING -> stringResource(R.string.fgs_state_running)
        ServerState.STARTING -> stringResource(R.string.fgs_state_starting)
        ServerState.ERROR -> stringResource(R.string.fgs_state_error)
        ServerState.STOPPED -> stringResource(R.string.fgs_state_stopped)
    }

    val isRunning = status.serverState == ServerState.RUNNING
    val isStarting = status.serverState == ServerState.STARTING

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // (1) Network and service card
            item(key = "network_info_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .gradientCard(
                            brush = extendedColors.cardGrad,
                            borderColor = extendedColors.cardBorder,
                            shape = RoundedCornerShape(22.dp),
                        )
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.status_section_network),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = extendedColors.textPrimary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    StatusDetailRow(
                        label = stringResource(R.string.status_label_ipv4),
                        value = status.ipv4Address ?: stringResource(R.string.value_unavailable),
                        tabular = true,
                    )
                    HorizontalDivider(color = extendedColors.divider)
                    StatusDetailRow(
                        label = stringResource(R.string.status_label_interface),
                        value = status.wifiInterface ?: stringResource(R.string.value_disconnected),
                        monospace = true,
                    )
                    HorizontalDivider(color = extendedColors.divider)
                    StatusDetailRow(
                        label = stringResource(R.string.status_label_port),
                        value = status.httpPort.toString(),
                        tabular = true,
                    )
                    HorizontalDivider(color = extendedColors.divider)
                    StatusDetailRow(
                        label = stringResource(R.string.status_label_service),
                        value = serviceStateLabel,
                        valueColor = if (isRunning) {
                            extendedColors.onlineStatusText
                        } else {
                            extendedColors.idlePillText
                        },
                    )
                }
            }

            // (2) Quick controls row (3 equal buttons)
            item(key = "quick_controls") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickActionButton(
                        label = stringResource(R.string.action_start),
                        icon = Icons.Rounded.PlayArrow,
                        enabled = !isRunning && !isStarting,
                        brush = if (!isRunning && !isStarting) extendedColors.accentGrad else extendedColors.disabledGrad,
                        borderColor = if (!isRunning && !isStarting) Color.Transparent else extendedColors.disabledBorder,
                        contentColor = if (!isRunning && !isStarting) extendedColors.onAccent else extendedColors.disabledText,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            onStart()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionButton(
                        label = stringResource(R.string.action_stop),
                        icon = Icons.Rounded.Stop,
                        enabled = isRunning || isStarting,
                        brush = if (isRunning || isStarting) extendedColors.stopBtnGrad else extendedColors.disabledGrad,
                        borderColor = if (isRunning || isStarting) extendedColors.stopBorder else extendedColors.disabledBorder,
                        contentColor = if (isRunning || isStarting) extendedColors.stopAccent else extendedColors.disabledText,
                        onClick = onStop,
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionButton(
                        label = stringResource(R.string.action_restart),
                        icon = Icons.Rounded.RestartAlt,
                        enabled = isRunning,
                        brush = if (isRunning) extendedColors.cardGrad else extendedColors.disabledGrad,
                        borderColor = if (isRunning) extendedColors.cardBorder else extendedColors.disabledBorder,
                        contentColor = if (isRunning) extendedColors.textPrimary else extendedColors.disabledText,
                        onClick = onRestart,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // (3) Indexed media counts card (4 inner tiles)
            item(key = "media_counts_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .gradientCard(
                            brush = extendedColors.cardGrad,
                            borderColor = extendedColors.cardBorder,
                            shape = RoundedCornerShape(22.dp),
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.status_section_media_counts),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = extendedColors.textPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CountTile(
                            label = stringResource(R.string.filter_all),
                            count = status.mediaCounts.total,
                            modifier = Modifier.weight(1f),
                        )
                        CountTile(
                            label = stringResource(R.string.filter_videos),
                            count = status.mediaCounts.videos,
                            modifier = Modifier.weight(1f),
                        )
                        CountTile(
                            label = stringResource(R.string.filter_audio),
                            count = status.mediaCounts.audio,
                            modifier = Modifier.weight(1f),
                        )
                        CountTile(
                            label = stringResource(R.string.filter_images),
                            count = status.mediaCounts.images,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // (4) Friendly activity feed header
            item(key = "logs_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, start = 2.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.status_section_logs),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = extendedColors.textPrimary,
                    )
                    if (activityEvents.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.action_clear_logs),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = extendedColors.textMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onClearLogs)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (activityEvents.isEmpty()) {
                item(key = "logs_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .gradientCard(
                                brush = extendedColors.cardGrad,
                                borderColor = extendedColors.cardBorder,
                                shape = RoundedCornerShape(18.dp),
                            )
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.logs_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = extendedColors.textSecondary,
                        )
                    }
                }
            } else {
                items(
                    items = activityEvents,
                    key = { it.id },
                ) { event ->
                    ActivityEventCard(event = event)
                }
            }
        }
    }
}

@Composable
private fun StatusDetailRow(
    label: String,
    value: String,
    valueColor: Color? = null,
    tabular: Boolean = false,
    monospace: Boolean = false,
) {
    val extendedColors = LocalDlnaColors.current
    val baseStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.SansSerif,
        fontFeatureSettings = if (tabular) "tnum" else null,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
            color = extendedColors.textSecondary,
        )
        Text(
            text = value,
            style = if (monospace) baseStyle.copy(fontSize = 12.5.sp) else baseStyle,
            color = valueColor ?: extendedColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    brush: Brush,
    borderColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .gradientCard(
                brush = brush,
                borderColor = borderColor,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CountTile(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val extendedColors = LocalDlnaColors.current
    Column(
        modifier = modifier
            .gradientCard(
                brush = extendedColors.innerGrad,
                borderColor = extendedColors.innerBorder,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = extendedColors.accentText,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.SansSerif,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = extendedColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ActivityEventCard(event: UiActivityEvent) {
    val extendedColors = LocalDlnaColors.current
    val timeText = DlnaUiFormatter.formatLogTimestamp(event.timestampMs)
    val iconShape = RoundedCornerShape(12.dp)

    val (iconVector, iconTint, iconBgBrush, iconBgColor) = when (event.kind) {
        ActivityEventKind.STARTED -> Quad(
            Icons.Rounded.PowerSettingsNew,
            extendedColors.onlineIcon,
            extendedColors.onlineIconBox,
            null,
        )

        ActivityEventKind.STOPPED -> Quad(
            Icons.Rounded.PowerSettingsNew,
            extendedColors.stopAccent,
            extendedColors.stopIconBox,
            null,
        )

        ActivityEventKind.ERROR -> Quad(
            Icons.Rounded.ErrorOutline,
            extendedColors.errorText,
            null,
            extendedColors.errorSurface,
        )

        ActivityEventKind.STREAMING -> Quad(
            Icons.Rounded.Cast,
            extendedColors.accentText,
            null,
            extendedColors.accentContainer,
        )

        ActivityEventKind.CLIENT -> Quad(
            Icons.Rounded.Tv,
            extendedColors.accentText,
            null,
            extendedColors.accentContainer,
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .gradientCard(
                brush = extendedColors.cardGrad,
                borderColor = extendedColors.cardBorder,
                shape = RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(iconShape)
                .then(
                    if (iconBgBrush != null) {
                        Modifier.background(iconBgBrush, iconShape)
                    } else {
                        Modifier.background(iconBgColor ?: extendedColors.accentContainer, iconShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = event.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = extendedColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = event.description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = extendedColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            text = timeText,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.SansSerif,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = extendedColors.textMuted,
            maxLines = 1,
        )
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
