package com.openupnp.app.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.openupnp.core.model.MediaItem
import com.openupnp.core.server.MediaContentSource
import com.openupnp.core.server.SeekableMediaStream
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

class SafMediaContentSource(
    private val context: Context,
) : MediaContentSource {
    @Throws(IOException::class)
    override fun open(item: MediaItem): SeekableMediaStream? {
        val uri = runCatching { Uri.parse(item.documentUri) }.getOrNull() ?: return null
        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (ex: SecurityException) {
            throw IOException("SAF permission denied for media item", ex)
        } catch (ex: IllegalArgumentException) {
            throw IOException("Invalid SAF URI for media item", ex)
        } ?: return null
        return try {
            FileChannelMediaStream(pfd, fallbackLength = item.sizeBytes)
        } catch (ex: Throwable) {
            runCatching { pfd.close() }
            if (ex is IOException) throw ex
            throw IOException("Failed to open SAF FileChannel", ex)
        }
    }

    private class FileChannelMediaStream(
        private val pfd: ParcelFileDescriptor,
        fallbackLength: Long,
    ) : SeekableMediaStream {
        private val inputStream = FileInputStream(pfd.fileDescriptor)
        private val channel: FileChannel = inputStream.channel

        override val totalLength: Long = runCatching { channel.size() }
            .getOrElse { pfd.statSize }
            .takeIf { it >= 0L }
            ?: fallbackLength.coerceAtLeast(0L)

        @Throws(IOException::class)
        override fun seek(position: Long) {
            if (position < 0L) throw IOException("Negative seek position: $position")
            channel.position(position)
        }

        @Throws(IOException::class)
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val byteBuffer = ByteBuffer.wrap(buffer, offset, length)
            return channel.read(byteBuffer)
        }

        override fun close() {
            runCatching { channel.close() }
            runCatching { inputStream.close() }
            runCatching { pfd.close() }
        }
    }
}
