package com.openupnp.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openupnp.app.data.NetworkInfoProvider
import com.openupnp.app.ui.components.DlnaBottomBar
import com.openupnp.app.ui.components.DlnaTopBar
import com.openupnp.app.ui.screens.FilesScreen
import com.openupnp.app.ui.screens.SettingsSheet
import com.openupnp.app.ui.screens.StatusScreen
import com.openupnp.app.ui.state.BottomTab
import com.openupnp.app.ui.state.DlnaViewModel
import com.openupnp.app.ui.theme.OpenUpnpTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        setContent {
            val viewModel: DlnaViewModel = viewModel()
            val settings by viewModel.settingsState.collectAsStateWithLifecycle()
            val statusState by viewModel.statusUiState.collectAsStateWithLifecycle()
            val filesState by viewModel.filesUiState.collectAsStateWithLifecycle()

            var selectedTab by rememberSaveable { mutableStateOf(BottomTab.FILES) }
            var showSettings by rememberSaveable { mutableStateOf(false) }
            var isBatteryExempt by rememberSaveable { mutableStateOf(checkBatteryExempt()) }

            DisposableEffect(settings.isDarkTheme) {
                val barStyle = if (settings.isDarkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                onDispose {}
            }

            val notificationPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { _ -> }

            val localNetworkPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted) {
                    viewModel.startServer()
                }
            }

            val folderPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri: Uri? ->
                if (uri != null) {
                    viewModel.onFolderPicked(uri)
                }
            }

            LaunchedEffect(Unit) {
                if (ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            // Refresh SAF media and battery optimization status whenever returning to the app.
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.refreshMedia()
                isBatteryExempt = checkBatteryExempt()
            }

            val requestLocalNetworkOrOpenSettings = {
                if (NetworkInfoProvider.isLocalNetworkPermissionEnforcedOnDevice(this@MainActivity) &&
                    !NetworkInfoProvider.hasLocalNetworkPermission(this@MainActivity)
                ) {
                    localNetworkPermLauncher.launch(NetworkInfoProvider.PERMISSION_ACCESS_LOCAL_NETWORK)
                } else {
                    openAppDetailsSettings()
                }
            }

            OpenUpnpTheme(
                isDarkTheme = settings.isDarkTheme,
                accentMode = settings.accentMode,
                customAccentHex = settings.customAccentHex,
            ) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        DlnaTopBar(
                            isDarkTheme = settings.isDarkTheme,
                            onToggleTheme = viewModel::toggleTheme,
                            onOpenSettings = {
                                isBatteryExempt = checkBatteryExempt()
                                showSettings = true
                            },
                        )
                    },
                    bottomBar = {
                        DlnaBottomBar(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                        )
                    },
                ) { innerPadding ->
                    when (selectedTab) {
                        BottomTab.FILES -> FilesScreen(
                            status = statusState,
                            files = filesState,
                            onToggleServer = viewModel::toggleServer,
                            onPickFolder = { folderPickerLauncher.launch(null) },
                            onRefreshMedia = viewModel::refreshMedia,
                            onSelectFilter = viewModel::selectFilter,
                            onApplySuggestedPort = viewModel::applySuggestedPortAndStart,
                            onRequestLocalNetworkAccess = requestLocalNetworkOrOpenSettings,
                            modifier = Modifier.padding(innerPadding),
                        )

                        BottomTab.STATUS -> StatusScreen(
                            status = statusState,
                            logsFlow = viewModel.logsState,
                            onStart = viewModel::startServer,
                            onStop = viewModel::stopServer,
                            onRestart = viewModel::restartServer,
                            onClearLogs = viewModel::clearLogs,
                            modifier = Modifier.padding(innerPadding),
                        )
                    }

                    if (showSettings) {
                        SettingsSheet(
                            settings = settings,
                            isBatteryExempt = isBatteryExempt,
                            onDismiss = { showSettings = false },
                            onSave = { name, port, subfolders, disableVibration, accentMode, customHex ->
                                viewModel.saveSettings(
                                    friendlyName = name,
                                    port = port,
                                    includeSubfolders = subfolders,
                                    disableActivationVibration = disableVibration,
                                    accentMode = accentMode,
                                    customAccentHex = customHex,
                                )
                            },
                            onOpenBatteryOptimization = ::openBatteryOptimizationSettings,
                        )
                    }
                }
            }
        }
    }

    private fun checkBatteryExempt(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openBatteryOptimizationSettings() {
        val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val launched = runCatching {
            startActivity(batteryIntent)
            true
        }.getOrDefault(false)
        if (!launched) {
            openAppDetailsSettings()
        }
    }

    private fun openAppDetailsSettings() {
        val detailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        runCatching { startActivity(detailsIntent) }
    }
}
