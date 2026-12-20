package com.openupnp.core.dlna

import com.openupnp.core.model.MediaType

data class DlnaMediaSpec(
    val extension: String,
    val mimeType: String,
    val mediaType: MediaType,
    val upnpClass: String,
    val contentFeatures: String,
    val transferMode: String = "Streaming",
) {
    val protocolInfo: String
        get() = "http-get:*:$mimeType:$contentFeatures"
}

object MimeAndDlnaProfile {
    // DLNA flags: streaming transfer + background + connection stalling + v1.5
    private const val STREAMING_FLAGS = "01700000000000000000000000000000"
    private const val INTERACTIVE_FLAGS = "00D00000000000000000000000000000"

    private val mp4Spec = DlnaMediaSpec(
        extension = "mp4",
        mimeType = "video/mp4",
        mediaType = MediaType.VIDEO,
        upnpClass = "object.item.videoItem",
        contentFeatures = "DLNA.ORG_PN=AVC_MP4_HP_HD_AAC;DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val mkvSpec = DlnaMediaSpec(
        extension = "mkv",
        mimeType = "video/x-matroska",
        mediaType = MediaType.VIDEO,
        upnpClass = "object.item.videoItem",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val aviSpec = DlnaMediaSpec(
        extension = "avi",
        mimeType = "video/x-msvideo",
        mediaType = MediaType.VIDEO,
        upnpClass = "object.item.videoItem",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val mp3Spec = DlnaMediaSpec(
        extension = "mp3",
        mimeType = "audio/mpeg",
        mediaType = MediaType.AUDIO,
        upnpClass = "object.item.audioItem.musicTrack",
        contentFeatures = "DLNA.ORG_PN=MP3;DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val flacSpec = DlnaMediaSpec(
        extension = "flac",
        mimeType = "audio/flac",
        mediaType = MediaType.AUDIO,
        upnpClass = "object.item.audioItem.musicTrack",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val aacSpec = DlnaMediaSpec(
        extension = "aac",
        mimeType = "audio/aac",
        mediaType = MediaType.AUDIO,
        upnpClass = "object.item.audioItem.musicTrack",
        contentFeatures = "DLNA.ORG_PN=AAC_ADTS_320;DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val jpgSpec = DlnaMediaSpec(
        extension = "jpg",
        mimeType = "image/jpeg",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_PN=JPEG_LRG;DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val pngSpec = DlnaMediaSpec(
        extension = "png",
        mimeType = "image/png",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_PN=PNG_LRG;DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val webpSpec = DlnaMediaSpec(
        extension = "webp",
        mimeType = "image/webp",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val heicSpec = DlnaMediaSpec(
        extension = "heic",
        mimeType = "image/heic",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val heifSpec = DlnaMediaSpec(
        extension = "heif",
        mimeType = "image/heif",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val avifSpec = DlnaMediaSpec(
        extension = "avif",
        mimeType = "image/avif",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val tiffSpec = DlnaMediaSpec(
        extension = "tiff",
        mimeType = "image/tiff",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val icoSpec = DlnaMediaSpec(
        extension = "ico",
        mimeType = "image/x-icon",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val svgSpec = DlnaMediaSpec(
        extension = "svg",
        mimeType = "image/svg+xml",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val gifSpec = DlnaMediaSpec(
        extension = "gif",
        mimeType = "image/gif",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_PN=GIF_LRG;DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val bmpSpec = DlnaMediaSpec(
        extension = "bmp",
        mimeType = "image/bmp",
        mediaType = MediaType.IMAGE,
        upnpClass = "object.item.imageItem.photo",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
        transferMode = "Interactive",
    )

    private val movSpec = DlnaMediaSpec(
        extension = "mov",
        mimeType = "video/quicktime",
        mediaType = MediaType.VIDEO,
        upnpClass = "object.item.videoItem",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val webmSpec = DlnaMediaSpec(
        extension = "webm",
        mimeType = "video/webm",
        mediaType = MediaType.VIDEO,
        upnpClass = "object.item.videoItem",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val tsSpec = DlnaMediaSpec(
        extension = "ts",
        mimeType = "video/mp2t",
        mediaType = MediaType.VIDEO,
        upnpClass = "object.item.videoItem",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val threeGpSpec = DlnaMediaSpec(
        extension = "3gp",
        mimeType = "video/3gpp",
        mediaType = MediaType.VIDEO,
        upnpClass = "object.item.videoItem",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val m4aSpec = DlnaMediaSpec(
        extension = "m4a",
        mimeType = "audio/mp4",
        mediaType = MediaType.AUDIO,
        upnpClass = "object.item.audioItem.musicTrack",
        contentFeatures = "DLNA.ORG_PN=AAC_ISO_320;DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val wavSpec = DlnaMediaSpec(
        extension = "wav",
        mimeType = "audio/wav",
        mediaType = MediaType.AUDIO,
        upnpClass = "object.item.audioItem.musicTrack",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val oggSpec = DlnaMediaSpec(
        extension = "ogg",
        mimeType = "audio/ogg",
        mediaType = MediaType.AUDIO,
        upnpClass = "object.item.audioItem.musicTrack",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val opusSpec = DlnaMediaSpec(
        extension = "opus",
        mimeType = "audio/opus",
        mediaType = MediaType.AUDIO,
        upnpClass = "object.item.audioItem.musicTrack",
        contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
    )

    private val SAFE_MIME_REGEX = Regex("^[a-z0-9][a-z0-9.+-]*/[a-z0-9][a-z0-9.+-]*$")

    private val byExtension: Map<String, DlnaMediaSpec> = mapOf(
        "mp4" to mp4Spec,
        "m4v" to mp4Spec,
        "mkv" to mkvSpec,
        "avi" to aviSpec,
        "mov" to movSpec,
        "webm" to webmSpec,
        "ts" to tsSpec,
        "m2ts" to tsSpec,
        "3gp" to threeGpSpec,
        "mp3" to mp3Spec,
        "flac" to flacSpec,
        "aac" to aacSpec,
        "m4a" to m4aSpec,
        "wav" to wavSpec,
        "ogg" to oggSpec,
        "opus" to opusSpec,
        "jpg" to jpgSpec,
        "jpeg" to jpgSpec,
        "png" to pngSpec,
        "webp" to webpSpec,
        "heic" to heicSpec,
        "heif" to heifSpec,
        "avif" to avifSpec,
        "tif" to tiffSpec,
        "tiff" to tiffSpec,
        "ico" to icoSpec,
        "svg" to svgSpec,
        "gif" to gifSpec,
        "bmp" to bmpSpec,
    )

    private val byMime: Map<String, DlnaMediaSpec> = mapOf(
        "video/mp4" to mp4Spec,
        "video/x-m4v" to mp4Spec,
        "video/x-matroska" to mkvSpec,
        "video/mkv" to mkvSpec,
        "video/x-msvideo" to aviSpec,
        "video/avi" to aviSpec,
        "video/msvideo" to aviSpec,
        "video/quicktime" to movSpec,
        "video/webm" to webmSpec,
        "video/mp2t" to tsSpec,
        "video/3gpp" to threeGpSpec,
        "audio/mpeg" to mp3Spec,
        "audio/mp3" to mp3Spec,
        "audio/flac" to flacSpec,
        "audio/x-flac" to flacSpec,
        "audio/aac" to aacSpec,
        "audio/aacp" to aacSpec,
        "audio/x-aac" to aacSpec,
        "audio/mp4" to m4aSpec,
        "audio/x-m4a" to m4aSpec,
        "audio/wav" to wavSpec,
        "audio/x-wav" to wavSpec,
        "audio/ogg" to oggSpec,
        "audio/opus" to opusSpec,
        "image/jpeg" to jpgSpec,
        "image/jpg" to jpgSpec,
        "image/png" to pngSpec,
        "image/webp" to webpSpec,
        "image/heic" to heicSpec,
        "image/heif" to heifSpec,
        "image/avif" to avifSpec,
        "image/tiff" to tiffSpec,
        "image/x-icon" to icoSpec,
        "image/vnd.microsoft.icon" to icoSpec,
        "image/svg+xml" to svgSpec,
        "image/gif" to gifSpec,
        "image/bmp" to bmpSpec,
    )

    val allSpecs: List<DlnaMediaSpec> = listOf(
        mp4Spec,
        mkvSpec,
        aviSpec,
        movSpec,
        webmSpec,
        tsSpec,
        threeGpSpec,
        mp3Spec,
        flacSpec,
        aacSpec,
        m4aSpec,
        wavSpec,
        oggSpec,
        opusSpec,
        jpgSpec,
        pngSpec,
        webpSpec,
        heicSpec,
        heifSpec,
        avifSpec,
        tiffSpec,
        icoSpec,
        svgSpec,
        gifSpec,
        bmpSpec,
    )

    val sourceProtocolInfoCsv: String = allSpecs.joinToString(",") { it.protocolInfo }

    fun resolve(displayName: String, reportedMime: String?): DlnaMediaSpec? {
        val ext = extractExtension(displayName)
        val normalizedMime = normalizeSafeMime(reportedMime)

        // Avoid misclassifying TypeScript source files (.ts) as MPEG-TS video when the provider reports text/*.
        if (ext == "ts" && normalizedMime != null && normalizedMime.startsWith("text/")) {
            return null
        }

        if (ext != null) {
            byExtension[ext]?.let { return it }
        }
        if (normalizedMime != null) {
            byMime[normalizedMime]?.let { return it }
            genericSpecForMime(normalizedMime, ext)?.let { return it }
        }
        return null
    }

    fun resolveByMime(mimeType: String): DlnaMediaSpec {
        val normalized = normalizeSafeMime(mimeType)
        if (normalized != null) {
            byMime[normalized]?.let { return it }
            genericSpecForMime(normalized, null)?.let { return it }
        }
        return mp4Spec
    }

    private fun normalizeSafeMime(rawMime: String?): String? {
        val candidate = rawMime?.substringBefore(';')?.trim()?.lowercase() ?: return null
        if (candidate.isEmpty() || !SAFE_MIME_REGEX.matches(candidate)) return null
        return candidate
    }

    private fun genericSpecForMime(normalizedMime: String, ext: String?): DlnaMediaSpec? {
        val extension = ext ?: normalizedMime.substringAfter('/')
        return when {
            normalizedMime.startsWith("image/") -> DlnaMediaSpec(
                extension = extension,
                mimeType = normalizedMime,
                mediaType = MediaType.IMAGE,
                upnpClass = "object.item.imageItem.photo",
                contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$INTERACTIVE_FLAGS",
                transferMode = "Interactive",
            )

            normalizedMime.startsWith("video/") -> DlnaMediaSpec(
                extension = extension,
                mimeType = normalizedMime,
                mediaType = MediaType.VIDEO,
                upnpClass = "object.item.videoItem",
                contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
            )

            normalizedMime.startsWith("audio/") -> DlnaMediaSpec(
                extension = extension,
                mimeType = normalizedMime,
                mediaType = MediaType.AUDIO,
                upnpClass = "object.item.audioItem.musicTrack",
                contentFeatures = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=$STREAMING_FLAGS",
            )

            else -> null
        }
    }

    private fun extractExtension(fileName: String): String? {
        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex >= fileName.length - 1) return null
        return fileName.substring(dotIndex + 1).lowercase()
    }
}
