package com.openupnp.core.server

import com.openupnp.core.model.DlnaDefaults
import java.net.InetSocketAddress
import java.net.ServerSocket

object PortProber {
    private val fallbackPorts = listOf(8080, 8081, 8082, 8088, 8200, 8888, 9090, 9190)

    fun findAlternativePort(occupiedPort: Int): Int? {
        val candidates = buildList {
            for (delta in 1..10) {
                val p = occupiedPort + delta
                if (p in DlnaDefaults.MIN_PORT..DlnaDefaults.MAX_PORT) add(p)
            }
            for (p in fallbackPorts) {
                if (p != occupiedPort && p !in this) add(p)
            }
        }
        for (candidate in candidates) {
            if (isPortAvailable(candidate)) {
                return candidate
            }
        }
        return null
    }

    fun isPortAvailable(port: Int): Boolean {
        if (port !in DlnaDefaults.MIN_PORT..DlnaDefaults.MAX_PORT) return false
        return runCatching {
            ServerSocket().use { socket ->
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(port))
            }
            true
        }.getOrDefault(false)
    }
}
