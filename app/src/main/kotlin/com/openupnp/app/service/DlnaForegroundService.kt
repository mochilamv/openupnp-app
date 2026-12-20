package com.openupnp.app.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.openupnp.app.DlnaApplication
import com.openupnp.core.model.ServerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DlnaForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var latestStartId: Int = -1

    private val controller: DlnaServerController
        get() = (application as DlnaApplication).serverController

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    controller.stopServer()
                    if (startId == latestStartId && !controller.hasActiveResources()) {
                        stopForegroundAndSelf(startId)
                    }
                }
                return START_NOT_STICKY
            }

            ACTION_RESTART -> {
                if (!promoteToForegroundSafely(isStarting = true, endpoint = null)) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                serviceScope.launch {
                    val status = controller.restartServer(foregroundActive = true)
                    handlePostStart(status, startId)
                }
                return START_NOT_STICKY
            }

            ACTION_START -> {
                if (!promoteToForegroundSafely(isStarting = true, endpoint = null)) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                serviceScope.launch {
                    val status = controller.startServer(foregroundActive = true)
                    handlePostStart(status, startId)
                }
                return START_NOT_STICKY
            }

            else -> {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        val state = controller.serverStatus.value.state
        if (controller.hasActiveResources() || state == ServerState.RUNNING || state == ServerState.STARTING) {
            controller.stopServerAsync()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun handlePostStart(status: ServerRuntimeStatus, startId: Int) {
        if (startId != latestStartId) {
            // A newer command has already superseded this start/restart request.
            return
        }
        if (status.state == ServerState.RUNNING) {
            val endpoint = status.boundIp?.let { "$it:${status.activePort}" }
            val notification = DlnaNotificationFactory.buildRunningNotification(
                context = this,
                friendlyName = status.activeFriendlyName,
                endpoint = endpoint,
                isStarting = false,
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(DlnaNotificationFactory.NOTIFICATION_ID, notification)
        } else {
            stopForegroundAndSelf(startId)
        }
    }

    private fun promoteToForegroundSafely(isStarting: Boolean, endpoint: String?): Boolean {
        val currentName = controller.serverStatus.value.activeFriendlyName
        val notification = DlnaNotificationFactory.buildRunningNotification(
            context = this,
            friendlyName = currentName,
            endpoint = endpoint,
            isStarting = isStarting,
        )
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        return runCatching {
            ServiceCompat.startForeground(
                this,
                DlnaNotificationFactory.NOTIFICATION_ID,
                notification,
                fgsType,
            )
            true
        }.getOrDefault(false)
    }

    private fun stopForegroundAndSelf(startId: Int) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    companion object {
        const val ACTION_START = "com.openupnp.app.action.START"
        const val ACTION_STOP = "com.openupnp.app.action.STOP"
        const val ACTION_RESTART = "com.openupnp.app.action.RESTART"

        fun start(context: Context) {
            val intent = Intent(context, DlnaForegroundService::class.java).apply {
                action = ACTION_START
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, DlnaForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            val delivered = runCatching {
                context.startService(intent)
                true
            }.getOrDefault(false)
            if (!delivered) {
                (context.applicationContext as? DlnaApplication)?.serverController?.stopServerAsync()
            }
        }

        fun restart(context: Context) {
            val intent = Intent(context, DlnaForegroundService::class.java).apply {
                action = ACTION_RESTART
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
