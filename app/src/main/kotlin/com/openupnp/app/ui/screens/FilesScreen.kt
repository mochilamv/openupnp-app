package com.openupnp.app.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openupnp.app.R
import com.openupnp.app.ui.components.StatusSummaryCard
import com.openupnp.app.ui.state.DlnaUiFormatter
import com.openupnp.app.ui.state.FilesLibraryUiState
import com.openupnp.app.ui.state.ServerStatusUiState
import com.openupnp.app.ui.theme.LocalDlnaColors
import com.openupnp.app.ui.theme.gradientCard
import com.openupnp.core.model.MediaCounts
import com.openupnp.core.model.MediaFilter
import com.openupnp.core.model.MediaItem
import com.openupnp.core.model.ServerState
import kotlinx.coroutines.launch

@Composable
fun FilesScreen(
    status: ServerStatusUiState,
    files: FilesLibraryUiState,
    onToggleServer: () -> Unit,
    onPickFolder: () -> Unit,
    onRefreshMedia: () -> Unit,
    onSelectFilter: (MediaFilter) -> Unit,
    onApplySuggestedPort: (Int) -> Unit,
    onRequestLocalNetworkAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extendedColors = LocalDlnaColors.current
    val refreshRotation = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // (1) Status summary card
                item(key = "status_card") {
                    StatusSummaryCard(
                        status = status,
                        onApplySuggestedPort = onApplySuggestedPort,
                        onPickFolder = onPickFolder,
                        onRequestLocalNetworkAccess = onRequestLocalNetworkAccess,
                    )
                }

                // (2) Primary horizontal power CTA
                item(key = "primary_action") {
                    ServerPowerPillButton(
                        serverState = status.serverState,
                        onClick = onToggleServer,
                    )
                }

                // (3) Folder picker card (no trailing chevron)
                item(key = "folder_picker") {
                    FolderPickerButton(
                        formattedPath = files.formattedFolderPath,
                        onClick = onPickFolder,
                    )
                }

                // (4) Shared media header + pill filter chips
                item(key = "media_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val countLabel = when (files.totalCount) {
                                0 -> stringResource(R.string.shared_media_header_zero)
                                1 -> stringResource(R.string.shared_media_header_one)
                                else -> stringResource(R.string.shared_media_header_many, files.totalCount)
                            }
                            Text(
                                text = countLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = extendedColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )

                            if (files.isIndexing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = extendedColors.accentText,
                                )
                            } else if (files.hasFolderSelected) {
                                IconButton(
                                    onClick = {
                                        onRefreshMedia()
                                        coroutineScope.launch {
                                            refreshRotation.snapTo(0f)
                                            refreshRotation.animateTo(
                                                targetValue = 360f,
                                                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                                            )
                                        }
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.cd_refresh_media),
                                        tint = extendedColors.accentText,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .rotate(refreshRotation.value),
                                    )
                                }
                            }
                        }

                        MediaFilterChipRow(
                            counts = files.counts,
                            selectedFilter = files.selectedFilter,
                            onSelectFilter = onSelectFilter,
                        )
                    }
                }

                // Intentionally kept flat: no cards, no dividers, no thumbnails, no per-item icons.
                if (files.filteredItems.isEmpty()) {
                    item(key = "media_empty") {
                        val emptyText = when {
                            files.isIndexing -> stringResource(R.string.media_indexing)
                            !files.hasFolderSelected -> stringResource(R.string.media_empty_no_folder)
                            files.totalCount == 0 -> stringResource(R.string.media_empty_folder)
                            else -> stringResource(R.string.media_empty_filter)
                        }
                        Text(
                            text = emptyText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = extendedColors.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    items(
                        items = files.filteredItems,
                        key = { it.id },
                    ) { item ->
                        FlatMediaRow(item = item)
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerPowerPillButton(
    serverState: ServerState,
    onClick: () -> Unit,
) {
    val extendedColors = LocalDlnaColors.current
    val view = LocalView.current
    val isRunning = serverState == ServerState.RUNNING
    val isStarting = serverState == ServerState.STARTING
    val willStart = !isRunning && !isStarting

    val cardBrush = if (isRunning) extendedColors.stopCardGrad else extendedColors.accentGrad
    val cardBorder = if (isRunning) extendedColors.stopBorder else extendedColors.accentBorder
    val iconBoxShape = RoundedCornerShape(16.dp)
    val iconTint = if (isRunning) extendedColors.stopAccent else extendedColors.onAccent
    val titleColor = if (isRunning) extendedColors.textPrimary else extendedColors.onAccent
    val subtitleColor = if (isRunning) {
        extendedColors.textSecondary
    } else {
        extendedColors.onAccent.copy(alpha = 0.84f)
    }

    val title = when (serverState) {
        ServerState.RUNNING -> stringResource(R.string.action_stop_server)
        ServerState.STARTING -> stringResource(R.string.action_starting_server)
        else -> stringResource(R.string.action_start_server)
    }
    val subtitle = when (serverState) {
        ServerState.RUNNING -> stringResource(R.string.action_stop_server_subtitle)
        ServerState.STARTING -> stringResource(R.string.action_starting_server_subtitle)
        else -> stringResource(R.string.action_start_server_subtitle)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .gradientCard(
                brush = cardBrush,
                borderColor = cardBorder,
                shape = RoundedCornerShape(26.dp),
            )
            .clickable(
                enabled = !isStarting,
                onClick = {
                    if (willStart) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    onClick()
                },
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(iconBoxShape)
                .then(
                    if (isRunning) {
                        Modifier.background(extendedColors.stopIconBox, iconBoxShape)
                    } else {
                        Modifier.background(extendedColors.accentIconBox, iconBoxShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isStarting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.4.dp,
                    color = iconTint,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.3.sp,
                ),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = subtitleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FolderPickerButton(
    formattedPath: String?,
    onClick: () -> Unit,
) {
    val extendedColors = LocalDlnaColors.current
    val pathText = formattedPath ?: stringResource(R.string.folder_none_selected)
    val iconShape = RoundedCornerShape(13.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .gradientCard(
                brush = extendedColors.cardGrad,
                borderColor = extendedColors.cardBorder,
                shape = RoundedCornerShape(22.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(iconShape)
                .background(extendedColors.accentContainer, iconShape)
                .border(1.dp, extendedColors.cardBorder, iconShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = extendedColors.accentText,
                modifier = Modifier.size(21.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.action_choose_folder).uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.35.sp,
                ),
                color = extendedColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pathText,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = extendedColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MediaFilterChipRow(
    counts: MediaCounts,
    selectedFilter: MediaFilter,
    onSelectFilter: (MediaFilter) -> Unit,
) {
    val extendedColors = LocalDlnaColors.current
    val allLabel = stringResource(R.string.filter_all)
    val videosLabel = stringResource(R.string.filter_videos)
    val audioLabel = stringResource(R.string.filter_audio)
    val imagesLabel = stringResource(R.string.filter_images)

    // Keep "Todos" visible; expose category chips only when count >= 1.
    val filters = buildList {
        add(MediaFilter.ALL to allLabel)
        if (counts.videos > 0) add(MediaFilter.VIDEO to videosLabel)
        if (counts.audio > 0) add(MediaFilter.AUDIO to audioLabel)
        if (counts.images > 0) add(MediaFilter.IMAGE to imagesLabel)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((filter, label) in filters) {
            val selected = selectedFilter == filter
            val shape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .then(
                        if (selected) {
                            Modifier.background(extendedColors.accentGrad, shape)
                        } else {
                            Modifier
                                .background(extendedColors.chipGrad, shape)
                                .border(1.dp, extendedColors.chipBorder, shape)
                        },
                    )
                    .clickable { onSelectFilter(filter) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) extendedColors.onAccent else extendedColors.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FlatMediaRow(item: MediaItem) {
    val context = LocalContext.current
    val extendedColors = LocalDlnaColors.current
    val typeLabel = DlnaUiFormatter.formatMediaTypeLabel(context, item.mediaType)
    val sizeLabel = DlnaUiFormatter.formatFileSize(item.sizeBytes)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = item.displayName,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = extendedColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.media_item_meta, typeLabel, sizeLabel),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = extendedColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
