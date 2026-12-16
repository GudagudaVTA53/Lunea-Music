package com.nghenhac.app.data.info

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.net.toUri
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.openBuiltin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/** Giải mã bài nhạc ra tiếng mono 16 kHz, cắt thành từng đoạn WAV nhỏ để AI nghe chép lời. */
class SongDecoder(private val context: Context) {

    /** Mỗi phần tử là một đoạn dài [PART_SECONDS]. Rỗng = không đọc được. Bài quá dài chỉ lấy [MAX_MINUTES] phút đầu. */
    suspend fun decode(track: Track): List<ByteArray> = withContext(Dispatchers.IO) {
        val parts = Parts()
        try {
            read(track, parts)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // File lỗi giữa chừng thì vẫn dùng phần đã đọc được.
        }
        parts.finish()
    }

    private suspend fun read(track: Track, parts: Parts) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val uri = track.contentUri.toUri()
            val builtin = context.openBuiltin(uri)
            if (builtin != null) builtin.use { extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            else extractor.setDataSource(context, uri, null)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return
            extractor.selectTrack(index)
            val format = extractor.getTrackFormat(index)
            codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec.configure(format, null, null, 0)
            codec.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            while (!parts.full && idle < MAX_IDLE) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(WAIT_US)
                    if (i >= 0) {
                        val size = extractor.readSampleData(checkNotNull(codec.getInputBuffer(i)), 0)
                        if (size < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, WAIT_US)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = codec.outputFormat
                    rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
                if (o < 0) {
                    idle++
                    continue
                }
                idle = 0
                val buffer = checkNotNull(codec.getOutputBuffer(o)).order(ByteOrder.nativeOrder())
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                val frames = info.size / channels / if (isFloat) 4 else 2
                repeat(frames) {
                    var sum = 0f
                    repeat(channels) { sum += if (isFloat) buffer.getFloat() else buffer.getShort() / 32768f }
                    parts.add(sum / channels, rate)
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    /** Hạ tần số bằng cách lấy trung bình các mẫu, đủ rõ để nghe ra lời. */
    private class Parts {
        private val done = ArrayList<ByteArray>()
        private var now = newPart()
        private var sum = 0f
        private var count = 0
        private var phase = 0L

        val full get() = done.size * PART_SECONDS >= MAX_MINUTES * 60

        fun add(sample: Float, rate: Int) {
            sum += sample
            count++
            phase += RATE
            while (phase >= rate) {
                phase -= rate
                val value = if (count > 0) sum / count else sample
                now.putShort((value.coerceIn(-1f, 1f) * 32767).toInt().toShort())
                sum = 0f
                count = 0
                if (!now.hasRemaining()) close()
            }
        }

        private fun close() {
            if (!full) done += wav(now)
            now = newPart()
        }

        fun finish(): List<ByteArray> {
            // Đoạn cuối ngắn hơn 1 giây thì bỏ.
            if (now.position() > RATE * 2) close()
            return done
        }

        private fun newPart() = ByteBuffer.allocate(PART_SECONDS * RATE * 2).order(ByteOrder.LITTLE_ENDIAN)

        private fun wav(pcm: ByteBuffer): ByteArray {
            val size = pcm.position()
            return ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
                .putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
                .put("data".toByteArray()).putInt(size).put(pcm.array(), 0, size).array()
        }
    }

    companion object {
        const val PART_SECONDS = 90
        private const val MAX_MINUTES = 12
        private const val RATE = 16_000
        private const val WAIT_US = 10_000L
        private const val MAX_IDLE = 500
    }
}
