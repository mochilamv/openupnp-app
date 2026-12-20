package com.openupnp.core.dlna

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class StorageVolumeLabels(
    val internalStorage: String,
    val externalStorage: String,
    val downloads: String,
)

object SafPathFormatter {
    /**
     * Converts a Storage Access Framework (SAF) tree URI into a clean, human-readable path.
     * Examples:
     * - content://com.android.externalstorage.documents/tree/primary%3AMovies%2FSeries
     *   -> "<internalStorage>/Movies/Series"
     * - content://com.android.externalstorage.documents/tree/primary%3A
     *   -> "<internalStorage>"
     * - content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AVideos
     *   -> "<externalStorage> (1A2B-3C4D)/Videos"
     */
    fun formatTreeUri(rawUri: String?, labels: StorageVolumeLabels): String? {
        if (rawUri.isNullOrBlank()) return null
        val treeMarker = "/tree/"
        val treeIdx = rawUri.indexOf(treeMarker)
        if (treeIdx < 0) return rawUri

        val encodedTreeId = rawUri.substring(treeIdx + treeMarker.length)
            .substringBefore("/document/")
            .substringBefore('?')
        val decoded = runCatching {
            URLDecoder.decode(encodedTreeId, StandardCharsets.UTF_8.name())
        }.getOrDefault(encodedTreeId)

        if (decoded.startsWith("msd:", ignoreCase = true) ||
            rawUri.contains("com.android.providers.downloads.documents", ignoreCase = true)
        ) {
            val sub = decoded.substringAfter(':', "").trim('/')
            return if (sub.isEmpty()) labels.downloads else "${labels.downloads}/$sub"
        }

        val colonIdx = decoded.indexOf(':')
        if (colonIdx < 0) {
            return decoded.trim('/').ifEmpty { labels.internalStorage }
        }

        val volume = decoded.substring(0, colonIdx).trim()
        val relative = decoded.substring(colonIdx + 1).trim('/')

        val rootLabel = when {
            volume.equals("primary", ignoreCase = true) -> labels.internalStorage
            volume.equals("home", ignoreCase = true) -> "${labels.internalStorage}/Documents"
            volume.isEmpty() -> labels.internalStorage
            else -> "${labels.externalStorage} ($volume)"
        }

        return if (relative.isEmpty()) rootLabel else "$rootLabel/$relative"
    }
}
