package com.openupnp.app.ui.state

import android.content.Context
import com.openupnp.app.R
import com.openupnp.core.model.DlnaError
import com.openupnp.core.model.MediaType
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DlnaUiFormatter {
    private val ptBrLocale = Locale.forLanguageTag("pt-BR")

    fun formatError(context: Context, error: DlnaError): String = when (error) {
        DlnaError.WifiDisconnected ->
            context.getString(R.string.error_wifi_disconnected)

        DlnaError.SafFolderMissing ->
            context.getString(R.string.error_saf_missing)

        DlnaError.SafFolderInvalidOrRevoked ->
            context.getString(R.string.error_saf_invalid)

        is DlnaError.PortOccupied -> {
            if (error.suggestedPort != null) {
                context.getString(R.string.error_port_occupied_suggested, error.requestedPort, error.suggestedPort)
            } else {
                context.getString(R.string.error_port_occupied, error.requestedPort)
            }
        }

        is DlnaError.LocalNetworkBlocked ->
            context.getString(R.string.error_local_network_blocked)

        is DlnaError.MulticastBindFailed ->
            context.getString(R.string.error_multicast_bind_failed)

        is DlnaError.UnexpectedFailure ->
            context.getString(R.string.error_unexpected, error.detail)
    }

    fun formatFileSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val symbols = DecimalFormatSymbols(ptBrLocale)
        val oneDecimal = DecimalFormat("0.#", symbols)
        val twoDecimals = DecimalFormat("0.##", symbols)
        val kb = safe / 1024.0
        if (kb < 1024.0) return "${oneDecimal.format(kb)} KB"
        val mb = kb / 1024.0
        if (mb < 1024.0) return "${oneDecimal.format(mb)} MB"
        val gb = mb / 1024.0
        return "${twoDecimals.format(gb)} GB"
    }

    fun formatMediaTypeLabel(context: Context, type: MediaType): String = when (type) {
        MediaType.VIDEO -> context.getString(R.string.media_type_video)
        MediaType.AUDIO -> context.getString(R.string.media_type_audio)
        MediaType.IMAGE -> context.getString(R.string.media_type_image)
    }

    fun formatLogTimestamp(timestampMs: Long): String {
        val formatter = SimpleDateFormat("HH:mm:ss", ptBrLocale)
        return formatter.format(Date(timestampMs))
    }
}
