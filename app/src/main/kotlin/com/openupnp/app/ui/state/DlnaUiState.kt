package com.openupnp.app.ui.state

import androidx.compose.runtime.Immutable
import com.openupnp.core.model.DlnaDefaults
import com.openupnp.core.model.DlnaError
import com.openupnp.core.model.MediaCounts
import com.openupnp.core.model.MediaFilter
import com.openupnp.core.model.MediaItem
import com.openupnp.core.model.ServerState

enum class BottomTab {
    FILES,
    STATUS,
}

@Immutable
data class ServerStatusUiState(
    val serverState: ServerState = ServerState.STOPPED,
    val isForegroundActive: Boolean = false,
    val isWifiConnected: Boolean = false,
    val ipv4Address: String? = null,
    val wifiInterface: String? = null,
    val httpPort: Int = DlnaDefaults.HTTP_PORT,
    val friendlyName: String = DlnaDefaults.FRIENDLY_NAME,
    val mediaCounts: MediaCounts = MediaCounts(),
    val error: DlnaError? = null,
)

@Immutable
data class FilesLibraryUiState(
    val formattedFolderPath: String? = null,
    val hasFolderSelected: Boolean = false,
    val selectedFilter: MediaFilter = MediaFilter.ALL,
    val filteredItems: List<MediaItem> = emptyList(),
    val totalCount: Int = 0,
    val counts: MediaCounts = MediaCounts(),
    val isIndexing: Boolean = false,
    val folderError: DlnaError? = null,
)
