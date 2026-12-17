package com.nghenhac.app.playback

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.nghenhac.app.data.youtube.StreamKind
import com.nghenhac.app.data.youtube.YouTubeStream
import com.nghenhac.app.data.youtube.YouTubeStreamFailure
import com.nghenhac.app.data.youtube.YouTubeStreams
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.InterruptedIOException

/** File trong máy đọc như cũ, địa chỉ "ytb:" thì đi qua [YouTubeDataSource]. */
class AppDataSourceFactory(context: Context, private val streams: () -> YouTubeStreams) : DataSource.Factory {
    private val local = DefaultDataSource.Factory(context)

    override fun createDataSource(): DataSource = object : DataSource {
        private val listeners = ArrayList<TransferListener>()
        private var current: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
        }

        override fun open(dataSpec: DataSpec): Long {
            val isYouTube = dataSpec.uri.scheme == YOUTUBE_SCHEME || dataSpec.uri.scheme == YOUTUBE_VIDEO_SCHEME
            val source = if (isYouTube) YouTubeDataSource(streams()) else local.createDataSource()
            listeners.forEach(source::addTransferListener)
            current = source
            return source.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            checkNotNull(current).read(buffer, offset, length)

        override fun getUri(): Uri? = current?.uri

        override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders.orEmpty()

        override fun close() {
            current?.close()
            current = null
        }
    }
}

/**
 * Tải tiếng hoặc hình của một bài YouTube theo từng khúc.
 * Xin cả file một lần thì YouTube chỉ nhả nhỏ giọt, xin từng khúc mới nhanh.
 */
private class YouTubeDataSource(private val streams: YouTubeStreams) : DataSource {
    private val http = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(10_000)
        .createDataSource()

    private lateinit var spec: DataSpec
    private var stream: YouTubeStream? = null
    private var position = 0L
    private var end = C.LENGTH_UNSET.toLong()

    private val isVideo get() = spec.uri.scheme == YOUTUBE_VIDEO_SCHEME

    override fun addTransferListener(transferListener: TransferListener) = http.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        position = dataSpec.position
        stream = resolve(null)
        openChunk()
        val total = totalSize()
        end = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> minOf(position + dataSpec.length, total ?: Long.MAX_VALUE)
            else -> total ?: C.LENGTH_UNSET.toLong()
        }
        return if (end == C.LENGTH_UNSET.toLong()) end else end - position
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position == end) return C.RESULT_END_OF_INPUT
        val wanted = if (end == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), end - position).toInt()
        var count = http.read(buffer, offset, wanted)
        if (count == C.RESULT_END_OF_INPUT) {
            if (end == C.LENGTH_UNSET.toLong()) return count
            openChunk()
            count = http.read(buffer, offset, wanted)
            if (count == C.RESULT_END_OF_INPUT) throw IOException("empty chunk")
        }
        position += count
        return count
    }

    /** Địa chỉ bị từ chối giữa chừng thì xin địa chỉ mới rồi tải tiếp đúng chỗ. */
    private fun openChunk() {
        var tries = 0
        while (true) {
            val from = checkNotNull(stream)
            http.close()
            try {
                val url = if (isVideo) from.videoUrl ?: throw IOException("no video") else from.audioUrl
                val size = if (isVideo) VIDEO_CHUNK else AUDIO_CHUNK
                http.open(
                    DataSpec.Builder()
                        .setUri(url.toUri())
                        .setHttpRequestHeaders(from.headers)
                        .setPosition(position)
                        .setLength(if (end == C.LENGTH_UNSET.toLong()) size else minOf(size, end - position))
                        .build(),
                )
                val fileSize = totalSize()
                if (end != C.LENGTH_UNSET.toLong() && spec.length == C.LENGTH_UNSET.toLong() && fileSize != null && fileSize != end) throw IOException("other file")
                return
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode !in REJECTED || ++tries > MAX_TRIES) throw e
                stream = resolve(from)
            }
        }
    }

    private fun totalSize(): Long? = http.responseHeaders.entries
        .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
        ?.value?.firstOrNull()?.substringAfterLast('/')?.toLongOrNull()

    private fun resolve(rejected: YouTubeStream?): YouTubeStream = try {
        runBlocking { streams.resolve(spec.uri.schemeSpecificPart, if (isVideo) StreamKind.VIDEO else StreamKind.AUDIO, rejected = rejected) }
    } catch (e: InterruptedException) {
        // Trình phát hủy lượt tải này (qua bài, tua).
        Thread.currentThread().interrupt()
        throw InterruptedIOException().apply { initCause(e) }
    }

    override fun getUri(): Uri? = if (stream == null) null else spec.uri

    override fun getResponseHeaders(): Map<String, List<String>> = http.responseHeaders

    override fun close() {
        stream = null
        http.close()
    }

    private companion object {
        const val AUDIO_CHUNK = 1L shl 20
        const val VIDEO_CHUNK = 4L shl 20
        const val MAX_TRIES = 4
        val REJECTED = setOf(403, 404, 410)
    }
}

/** Lỗi do bài YouTube không phát được, để trình phát tự qua bài. */
internal fun PlaybackException.isUnavailable(): Boolean =
    generateSequence(cause) { it.cause }.any { it is YouTubeStreamFailure && it.unavailable }

internal fun PlaybackException.isStreamFailure(): Boolean =
    errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE &&
        errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED &&
        errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
