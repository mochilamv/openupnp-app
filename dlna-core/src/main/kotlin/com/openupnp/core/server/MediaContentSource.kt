package com.openupnp.core.server

import com.openupnp.core.model.MediaItem
import java.io.Closeable
import java.io.IOException

interface SeekableMediaStream : Closeable {
    val totalLength: Long

    @Throws(IOException::class)
    fun seek(position: Long)

    @Throws(IOException::class)
    fun read(buffer: ByteArray, offset: Int, length: Int): Int
}

interface MediaContentSource {
    @Throws(IOException::class)
    fun open(item: MediaItem): SeekableMediaStream?
}

class ByteArrayMediaStream(
    private val data: ByteArray,
) : SeekableMediaStream {
    private var cursor: Int = 0

    override val totalLength: Long
        get() = data.size.toLong()

    override fun seek(position: Long) {
        if (position < 0L || position > data.size.toLong()) {
            throw IOException("Seek position out of bounds: $position / ${data.size}")
        }
        cursor = position.toInt()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (cursor >= data.size) return -1
        val toRead = minOf(length, data.size - cursor)
        System.arraycopy(data, cursor, buffer, offset, toRead)
        cursor += toRead
        return toRead
    }

    override fun close() {
        // No external resources to release for in-memory buffer.
    }
}
