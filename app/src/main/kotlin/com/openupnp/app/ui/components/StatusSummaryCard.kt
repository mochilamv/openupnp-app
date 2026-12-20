package com.openupnp.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openupnp.app.R
import com.openupnp.app.ui.state.DlnaUiFormatter
import com.openupnp.app.ui.state.ServerStatusUiState
import com.openupnp.app.ui.theme.LocalDlnaColors
import com.openupnp.app.ui.theme.gradientCard
import com.openupnp.core.model.DlnaError
import com.openupnp.core.model.ServerState

@Composable
fun StatusSummaryCard(
    status: ServerStatusUiState,
    onApplySuggestedPort: (Int) -> Unit,
    onPickFolder: () -> Unit,
    onRequestLocalNetworkAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val extendedColors = LocalDlnaColors.current

    val isOnline = status.serverState == ServerState.RUNNING
    val isStarting = status.serverState == ServerState.STARTING
    val isError = status.serverState == ServerState.ERROR

    val titleText = when (status.serverState) {
        ServerState.RUNNING -> stringResource(R.string.status_title_online)
        ServerState.STARTING -> stringResource(R.string.status_title_starting)
        ServerState.ERROR -> stringResource(R.string.status_title_error)
        ServerState.STOPPED -> stringResource(R.string.status_title_offline)
    }

    val pillText = when (status.serverState) {
        ServerState.RUNNING -> stringResource(R.string.status_state_streaming)
        ServerState.STARTING -> stringResource(R.string.status_state_starting)
        ServerState.ERROR -> stringResource(R.string.status_state_attention)
        ServerState.STOPPED -> stringResource(R.string.status_state_inactive)
    }

    val subtitleText = if (!status.ipv4Address.isNullOrBlank()) {
        stringResource(
            R.string.status_subtitle_endpoint_clean,
            status.ipv4Address,
            status.httpPort,
        )
    } else {
        stringResource(
            R.string.status_subtitle_no_wifi_clean,
            status.httpPort,
        )
    }

    val cardGrad = if (isOnline) extendedColors.onlineGrad else extendedColors.cardGrad
    val cardBorder = if (isOnline) extendedColors.onlineBorder else extendedColors.cardBorder
    val iconBoxGrad = if (isOnline) extendedColors.onlineIconBox else extendedColors.iconBoxGrad
    val iconBoxBorder = if (isOnline) extendedColors.onlineBorder else extendedColors.iconBoxBorder
    val iconTint = when {
        isOnline -> extendedColors.onlineIcon
        isStarting -> extendedColors.accentText
        isError -> extendedColors.errorText
        else -> extendedColors.textSecondary
    }

    val pillBg = when {
        isOnline -> extendedColors.onlinePillBg
        isError -> extendedColors.errorSurface
        else -> extendedColors.idlePillBg
    }
    val pillTextColor = when {
        isOnline -> extendedColors.onlinePillText
        isError -> extendedColors.errorText
        else -> extendedColors.idlePillText
    }
    val dotColor = when {
        isOnline -> extendedColors.onlineDot
        isStarting -> extendedColors.accentSolid
        isError -> extendedColors.errorText
        else -> extendedColors.idleDot
    }

    val pulseAlpha: Float
    val pulseScale: Float
    if (isOnline || isStarting) {
        val transition = rememberInfiniteTransition(label = "status_pulse")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.52f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_alpha",
        )
        val s by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.84f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_scale",
        )
        pulseAlpha = a
        pulseScale = s
    } else {
        pulseAlpha = 1f
        pulseScale = 1f
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .gradientCard(
                    brush = cardGrad,
                    borderColor = cardBorder,
                    shape = RoundedCornerShape(24.dp),
                )
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .gradientCard(
                        brush = iconBoxGrad,
                        borderColor = iconBoxBorder,
                        shape = RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cast,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = extendedColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = extendedColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .scale(pulseScale)
                        .alpha(pulseAlpha)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = pillText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = pillTextColor,
                    maxLines = 1,
                )
            }
        }

        val activeError = status.error
        if (activeError != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = extendedColors.errorSurface,
                border = BorderStroke(1.dp, extendedColors.errorBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = extendedColors.errorText,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp),
                        )
                        Text(
                            text = DlnaUiFormatter.formatError(context, activeError),
                            style = MaterialTheme.typography.bodyMedium,
                            color = extendedColors.errorText,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    when (activeError) {
                        is DlnaError.PortOccupied -> {
                            val suggested = activeError.suggestedPort
                            if (suggested != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                TextButton(onClick = { onApplySuggestedPort(suggested) }) {
                                    Text(
                                        text = stringResource(R.string.action_use_suggested_port, suggested),
                                        color = extendedColors.accentText,
                                    )
                                }
                            }
                        }

                        DlnaError.SafFolderMissing,
                        DlnaError.SafFolderInvalidOrRevoked,
                        -> {
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(onClick = onPickFolder) {
                                Text(
                                    text = stringResource(R.string.action_pick_folder_short),
                                    color = extendedColors.accentText,
                                )
                            }
                        }

                        is DlnaError.LocalNetworkBlocked -> {
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(onClick = onRequestLocalNetworkAccess) {
                                Text(
                                    text = stringResource(R.string.action_review_network_permission),
                                    color = extendedColors.accentText,
                                )
                            }
                        }

                        else -> Unit
                    }
                }
            }
        }
    }
}
