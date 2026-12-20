package com.openupnp.app.ui.state

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openupnp.app.DlnaApplication
import com.openupnp.app.R
import com.openupnp.app.data.AccentMode
import com.openupnp.app.data.AppSettings
import com.openupnp.app.service.DlnaForegroundService
import com.openupnp.core.dlna.SafPathFormatter
import com.openupnp.core.dlna.StorageVolumeLabels
import com.openupnp.core.model.DlnaDefaults
import com.openupnp.core.model.MediaFilter
import com.openupnp.core.model.ServerLogEntry
import com.openupnp.core.model.ServerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DlnaViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DlnaApplication
    private val settingsRepo = app.settingsRepository
    private val controller = app.serverController
    private val networkProvider = app.networkInfoProvider

    private val selectedFilter = MutableStateFlow(MediaFilter.ALL)

    private val storageLabels = StorageVolumeLabels(
        internalStorage = app.getString(R.string.storage_internal),
        externalStorage = app.getString(R.string.storage_external),
        downloads = app.getString(R.string.storage_downloads),
    )

    val settingsState: StateFlow<AppSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings(),
    )

    // Decoupled from logs so high-frequency SSDP/HTTP traffic never recomposes server summary or media lists.
    val statusUiState: StateFlow<ServerStatusUiState> = combine(
        controller.serverStatus,
        networkProvider.networkInfo,
        settingsRepo.settingsFlow,
        controller.mediaLibrary,
    ) { runtime, net, settings, library ->
        ServerStatusUiState(
            serverState = runtime.state,
            isForegroundActive = runtime.isForegroundActive,
            isWifiConnected = net.isWifiConnected,
            ipv4Address = if (runtime.state == ServerState.RUNNING) {
                net.ipv4Address ?: runtime.boundIp
            } else {
                net.ipv4Address
            },
            wifiInterface = if (runtime.state == ServerState.RUNNING) {
                net.interfaceName ?: runtime.boundInterface
            } else {
                net.interfaceName
            },
            httpPort = if (runtime.state == ServerState.RUNNING) runtime.activePort else settings.httpPort,
            friendlyName = settings.friendlyName,
            mediaCounts = library.snapshot.counts,
            error = runtime.error ?: library.folderError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ServerStatusUiState(),
    )

    // Completely independent of controller.logs and server runtime ticks.
    val filesUiState: StateFlow<FilesLibraryUiState> = combine(
        controller.mediaLibrary,
        selectedFilter,
        settingsRepo.settingsFlow,
    ) { library, filter, settings ->
        val formattedPath = SafPathFormatter.formatTreeUri(settings.safTreeUri, storageLabels)
        val counts = library.snapshot.counts
        val effectiveFilter = when (filter) {
            MediaFilter.ALL -> MediaFilter.ALL
            MediaFilter.VIDEO -> if (counts.videos > 0) filter else MediaFilter.ALL
            MediaFilter.AUDIO -> if (counts.audio > 0) filter else MediaFilter.ALL
            MediaFilter.IMAGE -> if (counts.images > 0) filter else MediaFilter.ALL
        }
        FilesLibraryUiState(
            formattedFolderPath = formattedPath,
            hasFolderSelected = !settings.safTreeUri.isNullOrBlank(),
            selectedFilter = effectiveFilter,
            filteredItems = library.snapshot.filterBy(effectiveFilter),
            totalCount = counts.total,
            counts = counts,
            isIndexing = library.isIndexing,
            folderError = library.folderError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FilesLibraryUiState(),
    )

    val logsState: StateFlow<List<ServerLogEntry>> = controller.logs

    init {
        viewModelScope.launch {
            settingsRepo.ensureServerUdn()
            controller.refreshMediaIndex(forceRefresh = false)
        }
    }

    fun toggleTheme() {
        viewModelScope.launch {
            val currentDark = settingsState.value.isDarkTheme
            settingsRepo.setDarkTheme(!currentDark)
        }
    }

    fun setDarkTheme(isDark: Boolean) {
        viewModelScope.launch {
            settingsRepo.setDarkTheme(isDark)
        }
    }

    fun selectFilter(filter: MediaFilter) {
        selectedFilter.value = filter
    }

    fun onFolderPicked(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            settingsRepo.setSafTreeUri(uri.toString())
            controller.clearError()
            controller.refreshMediaIndex(forceRefresh = true)
        }
    }

    fun refreshMedia() {
        viewModelScope.launch {
            controller.refreshMediaIndex(forceRefresh = true)
        }
    }

    fun toggleServer() {
        val current = controller.serverStatus.value.state
        if (current == ServerState.RUNNING || current == ServerState.STARTING) {
            stopServer()
        } else {
            startServer()
        }
    }

    fun startServer() {
        DlnaForegroundService.start(app)
    }

    fun stopServer() {
        DlnaForegroundService.stop(app)
    }

    fun restartServer() {
        DlnaForegroundService.restart(app)
    }

    fun applySuggestedPortAndStart(suggestedPort: Int) {
        viewModelScope.launch {
            val current = settingsRepo.settingsFlow.first()
            settingsRepo.updateServerSettings(
                friendlyName = current.friendlyName,
                httpPort = suggestedPort,
                includeSubfolders = current.includeSubfolders,
            )
            controller.clearError()
            DlnaForegroundService.start(app)
        }
    }

    fun saveSettings(
        friendlyName: String,
        port: Int,
        includeSubfolders: Boolean,
        disableActivationVibration: Boolean,
        accentMode: AccentMode,
        customAccentHex: String,
    ) {
        viewModelScope.launch {
            val prev = settingsRepo.settingsFlow.first()
            settingsRepo.updateServerSettings(
                friendlyName = friendlyName,
                httpPort = port,
                includeSubfolders = includeSubfolders,
                disableActivationVibration = disableActivationVibration,
                accentMode = accentMode,
                customAccentHex = customAccentHex,
            )
            if (prev.includeSubfolders != includeSubfolders) {
                controller.refreshMediaIndex(forceRefresh = true)
            }
            val normalizedName = friendlyName.trim().ifEmpty { DlnaDefaults.FRIENDLY_NAME }
            val safePort = port.coerceIn(DlnaDefaults.MIN_PORT, DlnaDefaults.MAX_PORT)
            val runtime = controller.serverStatus.value
            val needsRestart = prev.friendlyName != normalizedName ||
                prev.httpPort != safePort ||
                runtime.activeFriendlyName != normalizedName ||
                runtime.activePort != safePort
            if (needsRestart && runtime.state == ServerState.RUNNING) {
                DlnaForegroundService.restart(app)
            }
        }
    }

    fun resetSettingsToDefaults() {
        viewModelScope.launch {
            val prev = settingsRepo.settingsFlow.first()
            settingsRepo.resetToDefaults()
            if (!prev.includeSubfolders) {
                controller.refreshMediaIndex(forceRefresh = true)
            }
            if (controller.serverStatus.value.state == ServerState.RUNNING) {
                DlnaForegroundService.restart(app)
            }
        }
    }

    fun clearLogs() {
        controller.clearLogs()
    }
}
