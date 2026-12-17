package com.nghenhac.app.data.youtube.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.youtube.StreamKind
import com.nghenhac.app.data.youtube.YouTubeStream
import com.nghenhac.app.data.youtube.YouTubeStreams
import com.nghenhac.app.data.youtube.thumbnailAt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

/** Kiểu file muốn tải. */
sealed interface DownloadFormat {
    /** Tiếng gốc của YouTube, hay nhất. */
    data object Original : DownloadFormat
    data class Mp3(val kbps: Int) : DownloadFormat
    data class Mp4(val height: Int) : DownloadFormat
}

data class DownloadRequest(val videoId: String, val title: String, val artist: String, val thumbnail: String?)

/**
 * Tải một bài hoặc video YouTube vào máy. Nhạc vào Music/YTB nên Thư viện tự thấy, video vào Movies/YTB.
 * Chạy bằng WorkManager nên thoát màn hình vẫn tải tiếp.
 */
class YouTubeDownload(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val streams = context.appContainer.youTubeStreams

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val folder = File(applicationContext.cacheDir, "ytb-$id")
        try {
            folder.mkdirs()
            download(folder)
            toast("Đã tải: $title")
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            toast("Tải không được: $title")
            Result.failure()
        } finally {
            folder.deleteRecursively()
        }
    }

    private suspend fun download(folder: File) {
        val videoId = checkNotNull(inputData.getString(KEY_ID))
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val artist = inputData.getString(KEY_ARTIST).orEmpty()
        val height = inputData.getInt(KEY_HEIGHT, 0)
        val kbps = inputData.getInt(KEY_KBPS, 0)
        val name = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ")
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimStart('.').take(120).ifBlank { videoId }

        if (height > 0) {
            val sound = File(folder, "a")
            val picture = File(folder, "v")
            fetch(videoId, StreamKind.MP4, height, sound) { it.audioUrl }
            fetch(videoId, StreamKind.MP4, height, picture) { it.videoUrl ?: throw IOException("no video") }
            val result = File(folder, "out.mp4")
            mergeMp4(sound, picture, result)
            save(result, "$name (${heightLabel(height)}).mp4", "video/mp4", video = true)
            return
        }

        val source = File(folder, "a")
        fetch(videoId, StreamKind.AUDIO, YouTubeStreams.MAX_HEIGHT, source) { it.audioUrl }
        // Thiếu ảnh bìa thì vẫn lưu nhạc.
        val cover = inputData.getString(KEY_THUMBNAIL)?.let { url ->
            try {
                applicationContext.appContainer.net.image(url.thumbnailAt(COVER_PX))
            } catch (_: IOException) {
                null
            }
        }
        val tags = AudioTags(title, artist, cover)
        val result = File(folder, "out")
        when {
            kbps > 0 -> {
                toMp3(source, result, kbps, tags)
                save(result, "$name.mp3", "audio/mpeg")
            }
            toOgg(source, result, tags) -> save(result, "$name.ogg", "audio/ogg")
            // Hiếm khi YouTube không có Opus, lúc đó tiếng gốc là AAC.
            else -> save(source, "$name.m4a", "audio/mp4")
        }
    }

    /** Tải từng khúc, vì xin cả file một lần thì YouTube nhả rất chậm. Bị từ chối thì đổi nguồn và tải lại. */
    private suspend fun fetch(videoId: String, kind: StreamKind, height: Int, file: File, url: (YouTubeStream) -> String) {
        var stream = streams.resolve(videoId, kind, height)
        val part = Part()
        var tries = 0
        while (true) {
            val before = part.position
            try {
                return fetch(url(stream), stream.headers, file, part)
            } catch (e: IOException) {
                if (part.position > before) tries = 0
                if (++tries > MAX_TRIES) throw e
                stream = streams.resolve(videoId, kind, height, rejected = stream)
            }
        }
    }

    private class Part(var position: Long = 0L, var total: Long = Long.MAX_VALUE)

    private suspend fun fetch(url: String, headers: Map<String, String>, file: File, part: Part) {
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(part.position)
            out.seek(part.position)
            while (part.position < part.total) {
                currentCoroutineContext().ensureActive()
                val connection = URL(url).openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 15_000
                    headers.forEach(connection::setRequestProperty)
                    connection.setRequestProperty("Range", "bytes=${part.position}-${part.position + CHUNK - 1}")
                    if (connection.responseCode != HttpURLConnection.HTTP_PARTIAL) throw IOException("HTTP ${connection.responseCode}")
                    val total = connection.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                        ?: throw IOException("no length")
                    if (total != part.total && part.position > 0) {
                        part.position = 0
                        part.total = Long.MAX_VALUE
                        throw IOException("other file")
                    }
                    part.total = total
                    val bytes = connection.inputStream.use { it.readBytes() }
                    if (bytes.isEmpty()) throw IOException("empty chunk")
                    out.write(bytes)
                    part.position += bytes.size
                } finally {
                    connection.disconnect()
                }
            }
        }
    }

    /** @return false nếu tiếng không phải Opus. */
    private suspend fun toOgg(source: File, target: File, tags: AudioTags): Boolean = withTrack(source, "audio/") { extractor, format ->
        if (format.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_AUDIO_OPUS) return@withTrack false
        val head = format.getByteBuffer("csd-0")?.let { ByteArray(it.remaining()).also(it.duplicate()::get) }
            ?.takeIf { String(it.copyOf(8)) == "OpusHead" }
            ?: OggOpusWriter.defaultHead(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        target.outputStream().buffered().use { out ->
            val writer = OggOpusWriter(out, head, tags)
            val buffer = ByteBuffer.allocate(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                writer.write(buffer.array().copyOf(size))
                extractor.advance()
            }
            writer.finish()
        }
        true
    }

    private suspend fun toMp3(source: File, target: File, kbps: Int, tags: AudioTags) = withTrack(source, "audio/") { extractor, format ->
        val codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            target.outputStream().buffered().use { out ->
                var writer: Mp3Writer? = null
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var shorts = ShortArray(0)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (!inputDone) {
                        val index = codec.dequeueInputBuffer(WAIT_US)
                        if (index >= 0) {
                            val size = extractor.readSampleData(checkNotNull(codec.getInputBuffer(index)), 0)
                            if (size < 0) {
                                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val index = codec.dequeueOutputBuffer(info, WAIT_US)
                    if (index < 0) continue
                    if (info.size > 0) {
                        val mp3 = writer ?: codec.outputFormat.let {
                            Mp3Writer(
                                out,
                                sampleRate = it.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                                channels = it.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                                kbps = kbps,
                                tags = tags,
                            )
                        }.also { writer = it }
                        val buffer = checkNotNull(codec.getOutputBuffer(index))
                        buffer.position(info.offset).limit(info.offset + info.size)
                        val pcm = buffer.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                        val count = pcm.remaining()
                        if (shorts.size < count) shorts = ShortArray(count)
                        pcm.get(shorts, 0, count)
                        mp3.write(shorts, count)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                (writer ?: throw IOException("no sound")).finish()
            }
        } finally {
            codec.release()
        }
    }

    /** Ghép hình và tiếng vào một file MP4, không nén lại. */
    private suspend fun mergeMp4(sound: File, picture: File, target: File) = withTrack(sound, "audio/") { audio, audioFormat ->
        withTrack(picture, "video/") { video, videoFormat ->
            val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val audioTrack = muxer.addTrack(audioFormat)
                val videoTrack = muxer.addTrack(videoFormat)
                muxer.start()
                val most = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
                val buffer = ByteBuffer.allocate(maxOf(most, SAMPLE_BUFFER))
                val info = MediaCodec.BufferInfo()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    // sampleTime âm là đã hết. Xen kẽ theo thời gian để phát không bị khựng.
                    val fromVideo = video.sampleTime >= 0 && (audio.sampleTime < 0 || video.sampleTime <= audio.sampleTime)
                    val from = if (fromVideo) video else audio
                    if (from.sampleTime < 0) break
                    val size = from.readSampleData(buffer, 0)
                    if (size < 0) break
                    val key = if (from.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    info.set(0, size, from.sampleTime, key)
                    muxer.writeSampleData(if (fromVideo) videoTrack else audioTrack, buffer, info)
                    from.advance()
                }
                muxer.stop()
            } finally {
                muxer.release()
            }
        }
    }

    private inline fun <T> withTrack(file: File, type: String, block: (MediaExtractor, MediaFormat) -> T): T {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith(type)
            } ?: throw IOException("no track")
            extractor.selectTrack(index)
            return block(extractor, extractor.getTrackFormat(index))
        } finally {
            extractor.release()
        }
    }

    private fun save(file: File, name: String, mime: String, video: Boolean = false) {
        val root = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            val folder = File(Environment.getExternalStoragePublicDirectory(root), FOLDER).apply { mkdirs() }
            val target = File(folder, name)
            file.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(applicationContext, arrayOf(target.path), arrayOf(mime), null)
            return
        }
        val resolver = applicationContext.contentResolver
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val table = if (video) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Audio.Media.getContentUri(volume)
        val uri = resolver.insert(
            table,
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$root/$FOLDER")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            },
        ) ?: throw IOException("insert")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("open")).use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null) // không để lại file dở dang
            throw e
        }
    }

    private suspend fun toast(text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val KEY_ID = "id"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_THUMBNAIL = "thumbnail"
        private const val KEY_HEIGHT = "height"
        private const val KEY_KBPS = "kbps"
        private const val FOLDER = "YTB"
        private const val COVER_PX = 544
        private const val CHUNK = 4L shl 20
        private const val SAMPLE_BUFFER = 4 shl 20
        private const val MAX_TRIES = 4
        private const val WAIT_US = 10_000L

        fun start(context: Context, request: DownloadRequest, format: DownloadFormat) {
            val work = OneTimeWorkRequestBuilder<YouTubeDownload>()
                .setInputData(
                    workDataOf(
                        KEY_ID to request.videoId,
                        KEY_TITLE to request.title,
                        KEY_ARTIST to request.artist,
                        KEY_THUMBNAIL to request.thumbnail,
                        KEY_HEIGHT to ((format as? DownloadFormat.Mp4)?.height ?: 0),
                        KEY_KBPS to ((format as? DownloadFormat.Mp3)?.kbps ?: 0),
                    ),
                )
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .addTag(tag(request.videoId))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("${tag(request.videoId)}-$format", ExistingWorkPolicy.KEEP, work)
        }

        /** Bài này có đang tải không. */
        fun running(context: Context, videoId: String): Flow<Boolean> =
            WorkManager.getInstance(context).getWorkInfosByTagFlow(tag(videoId)).map { list -> list.any { !it.state.isFinished } }

        /** Video khung lạ (1012 điểm) vẫn gọi theo cỡ quen thuộc gần nhất (1080p). */
        fun heightLabel(height: Int): String = "${COMMON_HEIGHTS.minBy { kotlin.math.abs(it - height) }}p"

        private val COMMON_HEIGHTS = listOf(144, 240, 360, 480, 720, 1080)

        private fun tag(videoId: String) = "ytb-download-$videoId"
    }
}
