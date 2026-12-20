package com.openupnp.app.ui.state

import com.openupnp.core.model.LogSource
import com.openupnp.core.model.ServerLogEntry
import kotlin.math.abs

enum class ActivityEventKind {
    STARTED,
    STOPPED,
    ERROR,
    STREAMING,
    CLIENT,
}

data class ActivityEventLabels(
    val startedTitle: String = "Server started",
    val startedDescFormat: String = "%1\$s at %2\$s",
    val stoppedTitle: String = "Server stopped",
    val stoppedDesc: String = "Stopped on local network",
    val errorTitle: String = "Server error",
    val errorDescFallback: String = "Check Wi-Fi connection and selected folder",
    val errorWifiDisconnected: String = "Wi-Fi disconnected",
    val errorSafMissing: String = "No folder selected",
    val errorSafInvalid: String = "Folder permission invalid or revoked",
    val errorPortOccupied: String = "HTTP port already in use",
    val errorLocalNetworkBlocked: String = "Local network access blocked",
    val errorMulticastBindFailed: String = "Failed to start SSDP discovery",
    val streamingTitle: String = "Streaming media",
    val streamingDescFormat: String = "%1\$s - %2\$s",
    val clientTitle: String = "Player connected",
    val clientDescFormat: String = "Device %1\$s",
    val defaultServerName: String = "OpenUPnP",
    val unknownDevice: String = "LAN",
)

data class UiActivityEvent(
    val id: String,
    val kind: ActivityEventKind,
    val title: String,
    val description: String,
    val timestampMs: Long,
)

/**
 * Maps raw SSDP/HTTP/SOAP/SYSTEM logs into user-friendly activity feed events,
 * coalescing rapid range requests and deduplicating repeated client polls.
 */
object ActivityEventMapper {
    const val CLIENT_DEDUP_WINDOW_MS = 30_000L
    const val STREAM_COALESCE_WINDOW_MS = 10_000L
    const val MAX_EVENTS = 30

    private val START_REGEX = Regex("""^Online\s+https?://([^\s]+)(?:\s+\((.+)\))?$""")
    private val PAREN_END_REGEX = Regex("""\(([^()]+)\)\s*$""")
    private val RANGE_BRACKET_REGEX = Regex("""\s+\[\d+-\d+]\s+\([^()]+\)\s*$""")

    fun map(
        logsNewestFirst: List<ServerLogEntry>,
        labels: ActivityEventLabels = ActivityEventLabels(),
        maxEvents: Int = MAX_EVENTS,
    ): List<UiActivityEvent> {
        if (logsNewestFirst.isEmpty() || maxEvents <= 0) return emptyList()

        val result = ArrayList<UiActivityEvent>(minOf(logsNewestFirst.size, maxEvents))
        val lastClientTsByIp = HashMap<String, Long>()
        val lastStreamTsByKey = HashMap<String, Long>()

        for (entry in logsNewestFirst) {
            if (result.size >= maxEvents) break

            val mapped = when (entry.source) {
                LogSource.SYSTEM -> mapSystem(entry, labels)
                LogSource.HTTP -> mapHttp(entry, labels, lastClientTsByIp, lastStreamTsByKey)
                LogSource.SOAP -> mapSoap(entry, labels, lastClientTsByIp)
                LogSource.SSDP -> mapSsdp(entry, labels, lastClientTsByIp)
            }

            if (mapped != null) {
                result.add(mapped)
            }
        }
        return result
    }

    private fun mapSystem(
        entry: ServerLogEntry,
        labels: ActivityEventLabels,
    ): UiActivityEvent? = when (entry.method) {
        "START" -> {
            val match = START_REGEX.find(entry.detail.trim())
            val endpoint = match?.groupValues?.getOrNull(1).orEmpty().ifBlank { entry.detail }
            val name = match?.groupValues?.getOrNull(2).orEmpty().ifBlank { labels.defaultServerName }
            UiActivityEvent(
                id = "sys-start-${entry.id}",
                kind = ActivityEventKind.STARTED,
                title = labels.startedTitle,
                description = labels.startedDescFormat.format(name, endpoint),
                timestampMs = entry.timestampMs,
            )
        }

        "STOP" -> UiActivityEvent(
            id = "sys-stop-${entry.id}",
            kind = ActivityEventKind.STOPPED,
            title = labels.stoppedTitle,
            description = labels.stoppedDesc,
            timestampMs = entry.timestampMs,
        )

        "ERROR" -> UiActivityEvent(
            id = "sys-err-${entry.id}",
            kind = ActivityEventKind.ERROR,
            title = labels.errorTitle,
            description = formatSystemError(entry.detail, labels),
            timestampMs = entry.timestampMs,
        )

        else -> null
    }

    private fun mapHttp(
        entry: ServerLogEntry,
        labels: ActivityEventLabels,
        lastClientTsByIp: MutableMap<String, Long>,
        lastStreamTsByKey: MutableMap<String, Long>,
    ): UiActivityEvent? {
        if (entry.method != "GET") return null
        val code = entry.statusCode ?: return null
        if (code != 200 && code != 206) return null

        val detail = entry.detail.trim()
        if (detail.startsWith("/")) {
            val isDiscoveryPath = detail.startsWith("/device.xml") ||
                detail.startsWith("/description.xml") ||
                detail.startsWith("/ ")
            if (!isDiscoveryPath) return null
            val ip = extractParenIp(detail) ?: labels.unknownDevice
            return acceptClientEvent(entry, ip, labels, lastClientTsByIp)
        }

        // Media GET 200/206: "<fileName> [start-end] (<ip>)" (206) or "<fileName> (<ip>)" (200)
        val ip = extractParenIp(detail) ?: labels.unknownDevice
        val fileName = when {
            code == 206 && RANGE_BRACKET_REGEX.containsMatchIn(detail) ->
                detail.replace(RANGE_BRACKET_REGEX, "").trim()

            PAREN_END_REGEX.containsMatchIn(detail) ->
                detail.replace(PAREN_END_REGEX, "").trim()

            else -> detail
        }.ifBlank { "media" }

        val dedupKey = "$fileName|$ip"
        val prevTs = lastStreamTsByKey[dedupKey]
        if (prevTs != null && abs(prevTs - entry.timestampMs) <= STREAM_COALESCE_WINDOW_MS) {
            return null
        }
        lastStreamTsByKey[dedupKey] = entry.timestampMs

        return UiActivityEvent(
            id = "stream-${entry.id}",
            kind = ActivityEventKind.STREAMING,
            title = labels.streamingTitle,
            description = labels.streamingDescFormat.format(fileName, ip),
            timestampMs = entry.timestampMs,
        )
    }

    private fun mapSoap(
        entry: ServerLogEntry,
        labels: ActivityEventLabels,
        lastClientTsByIp: MutableMap<String, Long>,
    ): UiActivityEvent? {
        if (entry.method != "Browse" || entry.statusCode != 200) return null
        val ip = entry.detail.trim().substringAfterLast(' ').ifBlank { labels.unknownDevice }
        return acceptClientEvent(entry, ip, labels, lastClientTsByIp)
    }

    private fun mapSsdp(
        entry: ServerLogEntry,
        labels: ActivityEventLabels,
        lastClientTsByIp: MutableMap<String, Long>,
    ): UiActivityEvent? {
        if (entry.method != "M-SEARCH") return null
        val raw = extractParenIp(entry.detail) ?: return null
        val ip = stripPort(raw)
        return acceptClientEvent(entry, ip, labels, lastClientTsByIp)
    }

    private fun acceptClientEvent(
        entry: ServerLogEntry,
        ip: String,
        labels: ActivityEventLabels,
        lastClientTsByIp: MutableMap<String, Long>,
    ): UiActivityEvent? {
        val prevTs = lastClientTsByIp[ip]
        if (prevTs != null && abs(prevTs - entry.timestampMs) <= CLIENT_DEDUP_WINDOW_MS) {
            return null
        }
        lastClientTsByIp[ip] = entry.timestampMs
        return UiActivityEvent(
            id = "client-${entry.id}",
            kind = ActivityEventKind.CLIENT,
            title = labels.clientTitle,
            description = labels.clientDescFormat.format(ip),
            timestampMs = entry.timestampMs,
        )
    }

    private fun extractParenIp(detail: String): String? =
        PAREN_END_REGEX.find(detail)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

    private fun stripPort(hostPort: String): String {
        val idx = hostPort.lastIndexOf(':')
        return if (idx > 0 && !hostPort.contains(']')) hostPort.substring(0, idx) else hostPort
    }

    private fun formatSystemError(rawDetail: String, labels: ActivityEventLabels): String {
        val trimmed = rawDetail.trim()
        return when {
            trimmed.startsWith("WifiDisconnected") -> labels.errorWifiDisconnected
            trimmed.startsWith("SafFolderMissing") -> labels.errorSafMissing
            trimmed.startsWith("SafFolderInvalidOrRevoked") -> labels.errorSafInvalid
            trimmed.startsWith("PortOccupied") -> labels.errorPortOccupied
            trimmed.startsWith("LocalNetworkBlocked") -> labels.errorLocalNetworkBlocked
            trimmed.startsWith("MulticastBindFailed") -> labels.errorMulticastBindFailed
            else -> labels.errorDescFallback
        }
    }
}
