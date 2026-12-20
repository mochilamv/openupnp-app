package com.openupnp.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address

data class WifiNetworkInfo(
    val isWifiConnected: Boolean = false,
    val ipv4Address: String? = null,
    val interfaceName: String? = null,
)

class NetworkInfoProvider(private val context: Context) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _networkInfo = MutableStateFlow(queryCurrentWifiInfo())
    val networkInfo: StateFlow<WifiNetworkInfo> = _networkInfo.asStateFlow()

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refresh()
        }

        override fun onLost(network: Network) {
            refresh()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            refresh()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refresh()
        }
    }

    init {
        registerCallbackSafely()
    }

    fun refresh(): WifiNetworkInfo {
        val current = queryCurrentWifiInfo()
        _networkInfo.value = current
        return current
    }

    fun queryCurrentWifiInfo(): WifiNetworkInfo {
        // Resolve local IPv4 strictly via ConnectivityManager.getLinkProperties() (never deprecated WifiManager).
        val activeNetwork = connectivityManager.activeNetwork
        val activeInfo = activeNetwork?.let { extractWifiInfo(it) }
        if (activeInfo != null && activeInfo.isWifiConnected) {
            return activeInfo
        }

        // Fallback across all active networks in case cellular is primary while Wi-Fi LAN is also connected.
        @Suppress("DEPRECATION")
        val allNetworks = runCatching { connectivityManager.allNetworks }.getOrNull().orEmpty()
        for (network in allNetworks) {
            val info = extractWifiInfo(network)
            if (info != null && info.isWifiConnected) {
                return info
            }
        }
        return WifiNetworkInfo()
    }

    private fun extractWifiInfo(network: Network): WifiNetworkInfo? {
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null

        val linkProps = connectivityManager.getLinkProperties(network) ?: return null
        val ipv4 = linkProps.linkAddresses
            .asSequence()
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { addr -> !addr.isLoopbackAddress && !addr.isLinkLocalAddress }
            ?.hostAddress

        return WifiNetworkInfo(
            isWifiConnected = ipv4 != null,
            ipv4Address = ipv4,
            interfaceName = linkProps.interfaceName,
        )
    }

    private fun registerCallbackSafely() {
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            connectivityManager.registerNetworkCallback(request, wifiCallback)
        }
    }

    companion object {
        const val PERMISSION_ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

        fun isLocalNetworkPermissionEnforcedOnDevice(context: Context): Boolean {
            return runCatching {
                context.packageManager.getPermissionInfo(PERMISSION_ACCESS_LOCAL_NETWORK, 0)
                true
            }.getOrDefault(false)
        }

        fun hasLocalNetworkPermission(context: Context): Boolean {
            if (!isLocalNetworkPermissionEnforcedOnDevice(context)) return true
            return ContextCompat.checkSelfPermission(
                context,
                PERMISSION_ACCESS_LOCAL_NETWORK,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
}
