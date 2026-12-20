package com.openupnp.core.model

enum class MediaType {
    VIDEO,
    AUDIO,
    IMAGE,
}

enum class MediaFilter {
    ALL,
    VIDEO,
    AUDIO,
    IMAGE,
}

data class MediaItem(
    val id: String,
    val documentUri: String,
    val displayName: String,
    val mimeType: String,
    val mediaType: MediaType,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val relativePath: String = "",
)

data class MediaCounts(
    val total: Int = 0,
    val videos: Int = 0,
    val audio: Int = 0,
    val images: Int = 0,
) {
    companion object {
        fun from(items: List<MediaItem>): MediaCounts {
            var videos = 0
            var audio = 0
            var images = 0
            for (item in items) {
                when (item.mediaType) {
                    MediaType.VIDEO -> videos++
                    MediaType.AUDIO -> audio++
                    MediaType.IMAGE -> images++
                }
            }
            return MediaCounts(
                total = items.size,
                videos = videos,
                audio = audio,
                images = images,
            )
        }
    }
}

data class MediaIndexSnapshot(
    val items: List<MediaItem> = emptyList(),
    val byId: Map<String, MediaItem> = emptyMap(),
    val counts: MediaCounts = MediaCounts(),
    val systemUpdateId: Int = 1,
) {
    fun filterBy(filter: MediaFilter): List<MediaItem> = when (filter) {
        MediaFilter.ALL -> items
        MediaFilter.VIDEO -> items.filter { it.mediaType == MediaType.VIDEO }
        MediaFilter.AUDIO -> items.filter { it.mediaType == MediaType.AUDIO }
        MediaFilter.IMAGE -> items.filter { it.mediaType == MediaType.IMAGE }
    }

    companion object {
        fun create(items: List<MediaItem>, systemUpdateId: Int): MediaIndexSnapshot {
            val sorted = items.sortedBy { it.displayName.lowercase() }
            return MediaIndexSnapshot(
                items = sorted,
                byId = sorted.associateBy { it.id },
                counts = MediaCounts.from(sorted),
                systemUpdateId = systemUpdateId,
            )
        }
    }
}
