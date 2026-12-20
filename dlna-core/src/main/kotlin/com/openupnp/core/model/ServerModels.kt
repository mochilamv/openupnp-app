package com.openupnp.core.model

object DlnaDefaults {
    const val FRIENDLY_NAME = "OpenUPnP"
    const val HTTP_PORT = 8080
    const val MIN_PORT = 1024
    const val MAX_PORT = 65535
    const val INCLUDE_SUBFOLDERS = true
    const val STREAM_CHUNK_BYTES = 65_536
    const val SSDP_MULTICAST_GROUP = "239.255.255.250"
    const val SSDP_PORT = 1900
    const val SSDP_MAX_AGE_SECONDS = 1800
    const val SSDP_ALIVE_INTERVAL_MS = 600_000L
    const val SSDP_TTL = 4
    const val SERVER_HEADER = "Android/UPnP/1.1 OpenUPnP/1.0"
    const val MAX_LOG_ENTRIES = 200
}

enum class ServerState {
    STOPPED,
    STARTING,
    RUNNING,
    ERROR,
}

enum class LogSource {
    SSDP,
    HTTP,
    SOAP,
    SYSTEM,
}

data class ServerLogEntry(
    val id: Long,
    val timestampMs: Long,
    val source: LogSource,
    val method: String,
    val detail: String,
    val statusCode: Int? = null,
)

data class ServerConfig(
    val friendlyName: String = DlnaDefaults.FRIENDLY_NAME,
    val port: Int = DlnaDefaults.HTTP_PORT,
    val udn: String,
    val includeSubfolders: Boolean = DlnaDefaults.INCLUDE_SUBFOLDERS,
) {
    init {
        require(port in DlnaDefaults.MIN_PORT..DlnaDefaults.MAX_PORT) {
            "Port must be within ${DlnaDefaults.MIN_PORT}..${DlnaDefaults.MAX_PORT}, got $port"
        }
        require(udn.isNotBlank()) { "UDN must not be blank" }
        require(isSafeToken(udn)) { "UDN contains unsafe control, whitespace, or XML characters" }
    }

    val effectiveFriendlyName: String
        get() = friendlyName.trim().ifEmpty { DlnaDefaults.FRIENDLY_NAME }

    companion object {
        // Prevent CRLF/header/XML injection through device UDN.
        fun isSafeToken(value: String): Boolean =
            value.isNotEmpty() && value.all { ch ->
                ch in '!'..'~' && ch != '<' && ch != '>' && ch != '"' && ch != '\'' && ch != '&'
            }
    }
}

sealed interface DlnaError {
    data object WifiDisconnected : DlnaError
    data object SafFolderMissing : DlnaError
    data object SafFolderInvalidOrRevoked : DlnaError
    data class PortOccupied(val requestedPort: Int, val suggestedPort: Int?) : DlnaError
    data class LocalNetworkBlocked(val detail: String) : DlnaError
    data class MulticastBindFailed(val detail: String) : DlnaError
    data class UnexpectedFailure(val detail: String) : DlnaError
}

sealed interface PortValidationResult {
    data class Valid(val port: Int) : PortValidationResult
    data object Empty : PortValidationResult
    data object NotANumber : PortValidationResult
    data class OutOfRange(val port: Int) : PortValidationResult
}

object PortValidator {
    fun validate(raw: String): PortValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return PortValidationResult.Empty
        val parsed = trimmed.toIntOrNull() ?: return PortValidationResult.NotANumber
        if (parsed !in DlnaDefaults.MIN_PORT..DlnaDefaults.MAX_PORT) {
            return PortValidationResult.OutOfRange(parsed)
        }
        return PortValidationResult.Valid(parsed)
    }
}
