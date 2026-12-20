package com.openupnp.app.service

import android.content.Context
import android.net.wifi.WifiManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import com.openupnp.app.R
import com.openupnp.app.data.AppSettings
import com.openupnp.app.data.NetworkInfoProvider
import com.openupnp.app.data.SafIndexResult
import com.openupnp.app.data.SafMediaContentSource
import com.openupnp.app.data.SafMediaIndexer
import com.openupnp.app.data.SettingsRepository
import com.openupnp.core.dlna.ContainerLabels
import com.openupnp.core.model.DlnaDefaults
import com.openupnp.core.model.DlnaError
import com.openupnp.core.model.LogSource
import com.openupnp.core.model.MediaIndexSnapshot
import com.openupnp.core.model.ServerConfig
import com.openupnp.core.model.ServerLogEntry
import com.openupnp.core.model.ServerState
import com.openupnp.core.server.DlnaHttpServer
import com.openupnp.core.server.PortProber
import com.openupnp.core.server.SsdpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.BindException
import java.net.SocketException
import java.util.concurrent.atomic.AtomicLong

data class ServerRuntimeStatus(
    val state: ServerState = ServerState.STOPPED,
    val isForegroundActive: Boolean = false,
    val boundIp: String? = null,
    val boundInterface: String? = null,
    val activePort: Int = DlnaDefaults.HTTP_PORT,
    val activeFriendlyName: String = DlnaDefaults.FRIENDLY_NAME,
    val error: DlnaError? = null,
)

data class MediaLibraryState(
    val snapshot: MediaIndexSnapshot = MediaIndexSnapshot(),
    val isIndexing: Boolean = false,
    val folderError: DlnaError? = null,
)

class DlnaServerController(
    private val context: Context,
    val settingsRepository: SettingsRepository,
    val networkInfoProvider: NetworkInfoProvider,
    val mediaIndexer: SafMediaIndexer,
) {
    private val lifecycleMutex = Mutex()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val logIdGen = AtomicLong(1L)
    private val mediaContentSource = SafMediaContentSource(context)

    // Separate immutable StateFlows ensure incoming SSDP/HTTP logs never recompose media lists.
    private val _serverStatus = MutableStateFlow(ServerRuntimeStatus())
    val serverStatus: StateFlow<ServerRuntimeStatus> = _serverStatus.asStateFlow()

    private val _mediaLibrary = MutableStateFlow(MediaLibraryState())
    val mediaLibrary: StateFlow<MediaLibraryState> = _mediaLibrary.asStateFlow()

    private val _logs = MutableStateFlow<List<ServerLogEntry>>(emptyList())
    val logs: StateFlow<List<ServerLogEntry>> = _logs.asStateFlow()

    @Volatile
    private var httpServer: DlnaHttpServer? = null
    @Volatile
    private var ssdpEngine: SsdpEngine? = null
    @Volatile
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile
    private var wifiLock: WifiManager.WifiLock? = null

    fun hasActiveResources(): Boolean =
        httpServer != null || ssdpEngine != null || multicastLock?.isHeld == true || wifiLock?.isHeld == true

    suspend fun refreshMediaIndex(forceRefresh: Boolean = true): SafIndexResult {
        val settings = settingsRepository.settingsFlow.first()
        return indexWithSettings(settings, forceRefresh = forceRefresh)
    }

    suspend fun startServer(foregroundActive: Boolean): ServerRuntimeStatus = lifecycleMutex.withLock {
        startServerLocked(foregroundActive)
    }

    private suspend fun startServerLocked(foregroundActive: Boolean): ServerRuntimeStatus {
        val settings = settingsRepository.settingsFlow.first()
        val udn = settingsRepository.ensureServerUdn()

        _serverStatus.update {
            it.copy(
                state = ServerState.STARTING,
                isForegroundActive = foregroundActive,
                activePort = settings.httpPort,
                activeFriendlyName = settings.friendlyName,
                error = null,
            )
        }

        // Always stop stale sockets and release Wi-Fi locks before validating preconditions
        // so early failure paths can never leak active engines or locks.
        withContext(Dispatchers.IO) {
            stopEnginesLocked()
        }

        val netInfo = networkInfoProvider.refresh()
        if (!netInfo.isWifiConnected || netInfo.ipv4Address.isNullOrBlank()) {
            return failStartLocked(DlnaError.WifiDisconnected, settings)
        }

        if (!NetworkInfoProvider.hasLocalNetworkPermission(context)) {
            return failStartLocked(
                DlnaError.LocalNetworkBlocked(NetworkInfoProvider.PERMISSION_ACCESS_LOCAL_NETWORK),
                settings,
            )
        }

        when (indexWithSettings(settings, forceRefresh = true)) {
            SafIndexResult.FolderMissing -> return failStartLocked(DlnaError.SafFolderMissing, settings)
            SafIndexResult.FolderInvalidOrRevoked -> return failStartLocked(DlnaError.SafFolderInvalidOrRevoked, settings)
            is SafIndexResult.Success -> Unit
        }

        val config = ServerConfig(
            friendlyName = settings.friendlyName,
            port = settings.httpPort,
            udn = udn,
            includeSubfolders = settings.includeSubfolders,
        )

        val labels = ContainerLabels(
            root = config.effectiveFriendlyName,
            all = context.getString(R.string.dlna_container_all),
            videos = context.getString(R.string.dlna_container_videos),
            audio = context.getString(R.string.dlna_container_audio),
            images = context.getString(R.string.dlna_container_images),
        )

        val localIp = netInfo.ipv4Address
        return withContext(Dispatchers.IO) {
            try {
                acquireWifiLocksLocked()

                val newHttp = DlnaHttpServer(
                    config = config,
                    localIpProvider = { networkInfoProvider.networkInfo.value.ipv4Address ?: localIp },
                    snapshotProvider = { mediaIndexer.currentSnapshot() },
                    mediaContentSource = mediaContentSource,
                    containerLabels = labels,
                    onLog = ::appendLog,
                )

                try {
                    newHttp.start()
                } catch (bindEx: BindException) {
                    val suggested = PortProber.findAlternativePort(config.port)
                    stopEnginesLocked()
                    return@withContext failStartOnIo(DlnaError.PortOccupied(config.port, suggested), settings)
                } catch (secEx: SecurityException) {
                    stopEnginesLocked()
                    return@withContext failStartOnIo(
                        DlnaError.LocalNetworkBlocked(secEx.message ?: "SecurityException"),
                        settings,
                    )
                }

                httpServer = newHttp

                val newSsdp = SsdpEngine(
                    config = config,
                    localIpProvider = { networkInfoProvider.networkInfo.value.ipv4Address ?: localIp },
                    httpPortProvider = { newHttp.boundPort },
                    onLog = ::appendLog,
                )

                try {
                    newSsdp.start()
                } catch (secEx: SecurityException) {
                    stopEnginesLocked()
                    return@withContext failStartOnIo(
                        DlnaError.LocalNetworkBlocked(secEx.message ?: "SecurityException"),
                        settings,
                    )
                } catch (ioEx: IOException) {
                    stopEnginesLocked()
                    val error = if (isPermissionDeniedSocketError(ioEx)) {
                        DlnaError.LocalNetworkBlocked(ioEx.message ?: ioEx.javaClass.simpleName)
                    } else {
                        DlnaError.MulticastBindFailed(ioEx.message ?: ioEx.javaClass.simpleName)
                    }
                    return@withContext failStartOnIo(error, settings)
                }

                ssdpEngine = newSsdp
                val running = ServerRuntimeStatus(
                    state = ServerState.RUNNING,
                    isForegroundActive = foregroundActive,
                    boundIp = localIp,
                    boundInterface = netInfo.interfaceName,
                    activePort = newHttp.boundPort,
                    activeFriendlyName = config.effectiveFriendlyName,
                    error = null,
                )
                _serverStatus.value = running
                vibrateStateChange(settings)
                appendLog(
                    LogSource.SYSTEM,
                    "START",
                    "Online http://$localIp:${newHttp.boundPort} (${config.effectiveFriendlyName})",
                    null,
                )
                running
            } catch (ex: Throwable) {
                stopEnginesLocked()
                failStartOnIo(DlnaError.UnexpectedFailure(ex.message ?: ex.javaClass.simpleName), settings)
            }
        }
    }

    suspend fun stopServer() = lifecycleMutex.withLock {
        stopServerLocked(emitVibration = true)
    }

    private suspend fun stopServerLocked(emitVibration: Boolean) {
        val wasRunning = _serverStatus.value.state == ServerState.RUNNING
        withContext(Dispatchers.IO) {
            stopEnginesLocked()
        }
        val settings = settingsRepository.settingsFlow.first()
        _serverStatus.value = ServerRuntimeStatus(
            state = ServerState.STOPPED,
            isForegroundActive = false,
            boundIp = null,
            boundInterface = null,
            activePort = settings.httpPort,
            activeFriendlyName = settings.friendlyName,
            error = null,
        )
        if (emitVibration && wasRunning) {
            vibrateStateChange(settings)
        }
        appendLog(LogSource.SYSTEM, "STOP", "Server stopped cleanly", null)
    }

    fun stopServerAsync() {
        cleanupScope.launch {
            stopServer()
        }
    }

    suspend fun restartServer(foregroundActive: Boolean): ServerRuntimeStatus = lifecycleMutex.withLock {
        val wasRunning = _serverStatus.value.state == ServerState.RUNNING
        stopServerLocked(emitVibration = false)
        val result = startServerLocked(foregroundActive)
        if (wasRunning && result.state != ServerState.RUNNING) {
            vibrateStateChange(settingsRepository.settingsFlow.first())
        }
        result
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun clearError() {
        _serverStatus.update { current ->
            if (current.state == ServerState.ERROR) {
                current.copy(state = ServerState.STOPPED, error = null)
            } else {
                current.copy(error = null)
            }
        }
    }

    private suspend fun indexWithSettings(
        settings: AppSettings,
        forceRefresh: Boolean,
    ): SafIndexResult {
        _mediaLibrary.update { it.copy(isIndexing = true) }
        val result = mediaIndexer.indexFolder(
            treeUriString = settings.safTreeUri,
            includeSubfolders = settings.includeSubfolders,
            forceRefresh = forceRefresh,
        )
        when (result) {
            is SafIndexResult.Success -> {
                _mediaLibrary.value = MediaLibraryState(
                    snapshot = result.snapshot,
                    isIndexing = false,
                    folderError = null,
                )
            }

            SafIndexResult.FolderMissing -> {
                _mediaLibrary.value = MediaLibraryState(
                    snapshot = MediaIndexSnapshot(),
                    isIndexing = false,
                    folderError = null,
                )
            }

            SafIndexResult.FolderInvalidOrRevoked -> {
                _mediaLibrary.value = MediaLibraryState(
                    snapshot = MediaIndexSnapshot(),
                    isIndexing = false,
                    folderError = DlnaError.SafFolderInvalidOrRevoked,
                )
            }
        }
        return result
    }

    private suspend fun failStartLocked(error: DlnaError, settings: AppSettings): ServerRuntimeStatus {
        withContext(Dispatchers.IO) {
            stopEnginesLocked()
        }
        return failStartOnIo(error, settings)
    }

    private fun failStartOnIo(error: DlnaError, settings: AppSettings): ServerRuntimeStatus {
        val status = ServerRuntimeStatus(
            state = ServerState.ERROR,
            isForegroundActive = false,
            boundIp = null,
            boundInterface = null,
            activePort = settings.httpPort,
            activeFriendlyName = settings.friendlyName,
            error = error,
        )
        _serverStatus.value = status
        appendLog(LogSource.SYSTEM, "ERROR", error.toString(), null)
        return status
    }

    private fun stopEnginesLocked() {
        runCatching { ssdpEngine?.stop() }
        ssdpEngine = null
        runCatching { httpServer?.stop() }
        httpServer = null
        releaseWifiLocksLocked()
    }

    private fun acquireWifiLocksLocked() {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return
        if (multicastLock == null) {
            multicastLock = wifiManager.createMulticastLock("OpenUPnP:Multicast").apply {
                setReferenceCounted(false)
            }
        }
        if (multicastLock?.isHeld == false) {
            multicastLock?.acquire()
        }

        if (wifiLock == null) {
            wifiLock = wifiManager.createWifiLock(
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY,
                "OpenUPnP:WifiLock",
            ).apply {
                setReferenceCounted(false)
            }
        }
        if (wifiLock?.isHeld == false) {
            wifiLock?.acquire()
        }
    }

    private fun releaseWifiLocksLocked() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun isPermissionDeniedSocketError(ex: IOException): Boolean {
        val msg = ex.message?.lowercase().orEmpty()
        return ex is SocketException && (
            msg.contains("eperm") ||
                msg.contains("eacces") ||
                msg.contains("permission denied") ||
                msg.contains("operation not permitted")
            )
    }

    private fun vibrateStateChange(settings: AppSettings) {
        if (settings.disableActivationVibration) return
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            ?: return
        val vibrator = vibratorManager.defaultVibrator
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createOneShot(
            STATE_CHANGE_VIBRATION_MS,
            VibrationEffect.DEFAULT_AMPLITUDE,
        )
        val attributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
        runCatching { vibrator.vibrate(effect, attributes) }
    }

    private fun appendLog(source: LogSource, method: String, detail: String, statusCode: Int?) {
        val entry = ServerLogEntry(
            id = logIdGen.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            source = source,
            method = method,
            detail = detail,
            statusCode = statusCode,
        )
        _logs.update { existing ->
            val next = ArrayList<ServerLogEntry>(minOf(existing.size + 1, DlnaDefaults.MAX_LOG_ENTRIES))
            next.add(entry)
            val keep = (DlnaDefaults.MAX_LOG_ENTRIES - 1).coerceAtMost(existing.size)
            for (i in 0 until keep) {
                next.add(existing[i])
            }
            next
        }
    }

    companion object {
        private const val STATE_CHANGE_VIBRATION_MS = 85L
    }
}
