package com.openupnp.core.server

import com.openupnp.core.dlna.UpnpConstants
import com.openupnp.core.model.DlnaDefaults
import com.openupnp.core.model.LogSource
import com.openupnp.core.model.ServerConfig
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

data class SsdpMSearchRequest(
    val st: String,
    val mxSeconds: Int,
)

data class SsdpTarget(
    val notificationType: String,
    val usn: String,
)

internal class SsdpRateLimiter(
    private val burstCapacity: Double = 8.0,
    private val refillPerSecond: Double = 4.0,
    private val maxTrackedPeers: Int = 128,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private data class Bucket(var tokens: Double, var lastMs: Long)

    private val buckets = LinkedHashMap<String, Bucket>(32, 0.75f, true)

    @Synchronized
    fun tryConsume(peerKey: String): Boolean {
        val now = clockMs()
        val bucket = buckets[peerKey]
        if (bucket == null) {
            if (buckets.size >= maxTrackedPeers) {
                val eldest = buckets.entries.iterator().next().key
                buckets.remove(eldest)
            }
            buckets[peerKey] = Bucket(tokens = burstCapacity - 1.0, lastMs = now)
            return true
        }
        val elapsedSec = ((now - bucket.lastMs).coerceAtLeast(0L)) / 1000.0
        bucket.tokens = (bucket.tokens + elapsedSec * refillPerSecond).coerceAtMost(burstCapacity)
        bucket.lastMs = now
        return if (bucket.tokens >= 1.0) {
            bucket.tokens -= 1.0
            true
        } else {
            false
        }
    }
}

object SsdpProtocol {
    fun allTargets(udn: String): List<SsdpTarget> = listOf(
        SsdpTarget("upnp:rootdevice", "uuid:$udn::upnp:rootdevice"),
        SsdpTarget("uuid:$udn", "uuid:$udn"),
        SsdpTarget(UpnpConstants.DEVICE_TYPE_MEDIA_SERVER, "uuid:$udn::${UpnpConstants.DEVICE_TYPE_MEDIA_SERVER}"),
        SsdpTarget(
            UpnpConstants.SERVICE_TYPE_CONTENT_DIRECTORY,
            "uuid:$udn::${UpnpConstants.SERVICE_TYPE_CONTENT_DIRECTORY}",
        ),
        SsdpTarget(
            UpnpConstants.SERVICE_TYPE_CONNECTION_MANAGER,
            "uuid:$udn::${UpnpConstants.SERVICE_TYPE_CONNECTION_MANAGER}",
        ),
    )

    fun parseMSearch(rawPacket: String): SsdpMSearchRequest? {
        val lines = rawPacket.split("\r\n", "\n")
        if (lines.isEmpty()) return null
        val startParts = lines[0].trim().split(' ').filter { it.isNotEmpty() }
        // UPnP Device Architecture 1.1 section 1.3.2: request-URI MUST be '*'.
        if (startParts.size < 3 ||
            !startParts[0].equals("M-SEARCH", ignoreCase = true) ||
            startParts[1] != "*" ||
            !startParts[2].startsWith("HTTP/1.", ignoreCase = true)
        ) {
            return null
        }

        val headers = HashMap<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase(Locale.US)
                val value = line.substring(colon + 1).trim()
                headers[key] = value
            }
        }

        val man = headers["man"]?.trim()?.trim('"')
        if (!man.equals("ssdp:discover", ignoreCase = true)) return null

        val st = headers["st"]?.trim()
        if (st.isNullOrEmpty() || st.any { it == '\r' || it == '\n' }) return null

        val mx = headers["mx"]?.toIntOrNull()?.coerceIn(1, 5) ?: 1
        return SsdpMSearchRequest(st = st, mxSeconds = mx)
    }

    fun isValidMSearchSource(address: InetAddress, port: Int): Boolean {
        // Reject port 1900 (prevents SSDP UDP reflection loops) and non-unicast addresses.
        if (port !in 1..65535 || port == DlnaDefaults.SSDP_PORT) return false
        if (address.isMulticastAddress || address.isAnyLocalAddress) return false
        if (address.hostAddress == "255.255.255.255") return false
        return true
    }

    fun matchingTargets(st: String, udn: String): List<SsdpTarget> {
        val targets = allTargets(udn)
        if (st.equals("ssdp:all", ignoreCase = true)) {
            return targets
        }
        return targets.filter { it.notificationType.equals(st, ignoreCase = true) }
    }

    fun buildSearchResponse(
        target: SsdpTarget,
        locationUrl: String,
        bootId: Int,
        configId: Int = 1,
        dateHeader: String = DlnaHttpServer.httpDateNow(),
    ): String {
        require(!locationUrl.contains('\r') && !locationUrl.contains('\n')) { "Invalid LOCATION URL" }
        return buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("CACHE-CONTROL: max-age=").append(DlnaDefaults.SSDP_MAX_AGE_SECONDS).append("\r\n")
            append("DATE: ").append(dateHeader).append("\r\n")
            append("EXT:\r\n")
            append("LOCATION: ").append(locationUrl).append("\r\n")
            append("SERVER: ").append(DlnaDefaults.SERVER_HEADER).append("\r\n")
            append("ST: ").append(target.notificationType).append("\r\n")
            append("USN: ").append(target.usn).append("\r\n")
            append("BOOTID.UPNP.ORG: ").append(bootId).append("\r\n")
            append("CONFIGID.UPNP.ORG: ").append(configId).append("\r\n")
            append("\r\n")
        }
    }

    fun buildNotifyAlive(
        target: SsdpTarget,
        locationUrl: String,
        bootId: Int,
        configId: Int = 1,
    ): String {
        require(!locationUrl.contains('\r') && !locationUrl.contains('\n')) { "Invalid LOCATION URL" }
        return buildString {
            append("NOTIFY * HTTP/1.1\r\n")
            append("HOST: ").append(DlnaDefaults.SSDP_MULTICAST_GROUP).append(':').append(DlnaDefaults.SSDP_PORT).append("\r\n")
            append("CACHE-CONTROL: max-age=").append(DlnaDefaults.SSDP_MAX_AGE_SECONDS).append("\r\n")
            append("LOCATION: ").append(locationUrl).append("\r\n")
            append("NT: ").append(target.notificationType).append("\r\n")
            append("NTS: ssdp:alive\r\n")
            append("SERVER: ").append(DlnaDefaults.SERVER_HEADER).append("\r\n")
            append("USN: ").append(target.usn).append("\r\n")
            append("BOOTID.UPNP.ORG: ").append(bootId).append("\r\n")
            append("CONFIGID.UPNP.ORG: ").append(configId).append("\r\n")
            append("\r\n")
        }
    }

    fun buildNotifyByebye(
        target: SsdpTarget,
        bootId: Int,
        configId: Int = 1,
    ): String = buildString {
        append("NOTIFY * HTTP/1.1\r\n")
        append("HOST: ").append(DlnaDefaults.SSDP_MULTICAST_GROUP).append(':').append(DlnaDefaults.SSDP_PORT).append("\r\n")
        append("NT: ").append(target.notificationType).append("\r\n")
        append("NTS: ssdp:byebye\r\n")
        append("USN: ").append(target.usn).append("\r\n")
        append("BOOTID.UPNP.ORG: ").append(bootId).append("\r\n")
        append("CONFIGID.UPNP.ORG: ").append(configId).append("\r\n")
        append("\r\n")
    }
}

class SsdpEngine(
    private val config: ServerConfig,
    private val localIpProvider: () -> String,
    private val httpPortProvider: () -> Int,
    private val onLog: (LogSource, String, String, Int?) -> Unit = { _, _, _, _ -> },
) {
    @Volatile
    private var multicastSocket: MulticastSocket? = null
    private var multicastGroup: InetSocketAddress? = null
    private var boundInterface: NetworkInterface? = null
    private var scope: CoroutineScope? = null
    private var listenJob: Job? = null
    private var aliveJob: Job? = null
    private val rateLimiter = SsdpRateLimiter()
    private val exceptionHandler = CoroutineExceptionHandler { _, ex ->
        onLog(LogSource.SYSTEM, "SSDP_ERR", ex.javaClass.simpleName, null)
    }
    private val bootId: Int = ((System.currentTimeMillis() / 1000L) and 0x7FFFFFFF).toInt().coerceAtLeast(1)

    @Throws(IOException::class)
    fun start() {
        check(multicastSocket == null) { "SSDP engine is already running" }
        val groupInet = InetAddress.getByName(DlnaDefaults.SSDP_MULTICAST_GROUP)
        val groupAddr = InetSocketAddress(groupInet, DlnaDefaults.SSDP_PORT)
        val localIp = localIpProvider()
        val netIf = findNetworkInterfaceForIp(localIp)

        val socket = MulticastSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(DlnaDefaults.SSDP_PORT))
            timeToLive = DlnaDefaults.SSDP_TTL
            if (netIf != null) {
                runCatching { networkInterface = netIf }
            }
        }

        try {
            if (netIf != null) {
                socket.joinGroup(groupAddr, netIf)
            } else {
                @Suppress("DEPRECATION")
                socket.joinGroup(groupInet)
            }
        } catch (ex: IOException) {
            runCatching { socket.close() }
            throw ex
        }

        multicastSocket = socket
        multicastGroup = groupAddr
        boundInterface = netIf

        val replyPermits = Semaphore(MAX_CONCURRENT_REPLIES)
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
        scope = engineScope
        onLog(LogSource.SSDP, "BIND", "Multicast 239.255.255.250:1900 (${netIf?.name ?: "default"})", null)

        listenJob = engineScope.launch {
            receiveLoop(socket, engineScope, replyPermits)
        }

        aliveJob = engineScope.launch {
            sendAliveBurst(socket, groupInet)
            delay(250L)
            sendAliveBurst(socket, groupInet)
            while (isActive && !socket.isClosed) {
                delay(DlnaDefaults.SSDP_ALIVE_INTERVAL_MS)
                sendAliveBurst(socket, groupInet)
            }
        }
    }

    fun stop() {
        val socket = multicastSocket
        val groupAddr = multicastGroup
        val netIf = boundInterface

        aliveJob?.cancel()
        aliveJob = null
        listenJob?.cancel()
        listenJob = null

        if (socket != null && !socket.isClosed && groupAddr != null) {
            runCatching {
                sendByebyeBurst(socket, groupAddr.address)
                sendByebyeBurst(socket, groupAddr.address)
            }
            runCatching {
                if (netIf != null) {
                    socket.leaveGroup(groupAddr, netIf)
                } else {
                    @Suppress("DEPRECATION")
                    socket.leaveGroup(groupAddr.address)
                }
            }
            runCatching { socket.close() }
        }

        multicastSocket = null
        multicastGroup = null
        boundInterface = null
        scope?.cancel()
        scope = null
    }

    private fun receiveLoop(
        socket: MulticastSocket,
        engineScope: CoroutineScope,
        replyPermits: Semaphore,
    ) {
        val buffer = ByteArray(2048)
        while (!socket.isClosed) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (_: SocketException) {
                break
            } catch (_: IOException) {
                if (socket.isClosed) break
                continue
            }

            val senderAddress = packet.address ?: continue
            val senderPort = packet.port
            if (!SsdpProtocol.isValidMSearchSource(senderAddress, senderPort)) continue

            val text = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
            val request = SsdpProtocol.parseMSearch(text) ?: continue
            val matches = SsdpProtocol.matchingTargets(request.st, config.udn)
            if (matches.isEmpty()) continue

            val peerIp = senderAddress.hostAddress ?: continue
            if (!rateLimiter.tryConsume(peerIp)) continue
            if (!replyPermits.tryAcquire()) continue

            onLog(LogSource.SSDP, "M-SEARCH", "ST=${request.st} ($peerIp:$senderPort)", null)

            val released = AtomicBoolean(false)
            val releaseOnce = {
                if (released.compareAndSet(false, true)) {
                    replyPermits.release()
                }
            }
            val job = engineScope.launch {
                try {
                    val maxDelayMs = (request.mxSeconds.coerceAtMost(3) * 250L).coerceAtLeast(50L)
                    delay(Random.nextLong(10L, maxDelayMs))
                    val location = currentLocationUrl()
                    for (target in matches) {
                        if (socket.isClosed) break
                        val responseBytes = SsdpProtocol.buildSearchResponse(
                            target = target,
                            locationUrl = location,
                            bootId = bootId,
                        ).toByteArray(StandardCharsets.UTF_8)
                        val replyPacket = DatagramPacket(
                            responseBytes,
                            responseBytes.size,
                            senderAddress,
                            senderPort,
                        )
                        runCatching { socket.send(replyPacket) }
                    }
                    onLog(
                        LogSource.SSDP,
                        "REPLY",
                        "${matches.size} targets -> $peerIp:$senderPort",
                        200,
                    )
                } finally {
                    releaseOnce()
                }
            }
            job.invokeOnCompletion { releaseOnce() }
        }
    }

    private fun sendAliveBurst(socket: MulticastSocket, groupInet: InetAddress) {
        if (socket.isClosed) return
        val location = currentLocationUrl()
        val targets = SsdpProtocol.allTargets(config.udn)
        for (target in targets) {
            val bytes = SsdpProtocol.buildNotifyAlive(
                target = target,
                locationUrl = location,
                bootId = bootId,
            ).toByteArray(StandardCharsets.UTF_8)
            val packet = DatagramPacket(bytes, bytes.size, groupInet, DlnaDefaults.SSDP_PORT)
            runCatching { socket.send(packet) }
        }
        onLog(LogSource.SSDP, "NOTIFY", "ssdp:alive (${targets.size} targets)", null)
    }

    private fun sendByebyeBurst(socket: MulticastSocket, groupInet: InetAddress) {
        if (socket.isClosed) return
        val targets = SsdpProtocol.allTargets(config.udn)
        for (target in targets) {
            val bytes = SsdpProtocol.buildNotifyByebye(
                target = target,
                bootId = bootId,
            ).toByteArray(StandardCharsets.UTF_8)
            val packet = DatagramPacket(bytes, bytes.size, groupInet, DlnaDefaults.SSDP_PORT)
            runCatching { socket.send(packet) }
        }
        onLog(LogSource.SSDP, "NOTIFY", "ssdp:byebye (${targets.size} targets)", null)
    }

    private fun currentLocationUrl(): String {
        val ip = localIpProvider().ifBlank { "127.0.0.1" }
        val port = httpPortProvider()
        return "http://$ip:$port${UpnpConstants.PATH_DEVICE_XML}"
    }

    private fun findNetworkInterfaceForIp(localIp: String): NetworkInterface? {
        if (localIp.isBlank()) return null
        return runCatching {
            val addr = InetAddress.getByName(localIp)
            NetworkInterface.getByInetAddress(addr)
        }.getOrNull()
    }

    companion object {
        private const val MAX_CONCURRENT_REPLIES = 16
    }
}
