package com.nghenhac.app.data.sorting

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.nghenhac.app.data.library.openBuiltin
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Nghe thử một đoạn giữa bài (không phát ra loa) để đo nhịp (BPM) và độ mạnh.
 * Chạy hoàn toàn trên máy, không cần mạng.
 *
 * Cách đo đơn giản, đủ để chia nhóm Cháy / Chill / Ngủ, không chính xác như phần mềm chuyên dụng:
 * - Độ mạnh: độ to trung bình + mức dồn dập (âm lượng thay đổi nhiều và liên tục).
 * - Nhịp: tìm chu kỳ lặp lại của các lần âm lượng bật lên (tiếng trống).
 */
class AudioAnalyzer(private val context: Context) {

    data class Result(val bpm: Float?, val energy: Float)

    /** Trả null nếu không đọc được file (định dạng lạ, file hỏng). */
    fun analyze(uri: Uri, durationMs: Long): Result? {
        val envelope = readEnvelope(uri, durationMs) ?: return null
        if (envelope.rms.size < MIN_FRAMES) return null
        return Result(
            bpm = estimateBpm(envelope),
            energy = estimateEnergy(envelope),
        )
    }

    /** Độ to của từng khung ngắn (~23 ms) trong đoạn nghe thử. */
    private class Envelope(val rms: FloatArray, val framesPerSecond: Float)

    private fun readEnvelope(uri: Uri, durationMs: Long): Envelope? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val builtin = context.openBuiltin(uri)
            if (builtin != null) {
                builtin.use { extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            } else {
                extractor.setDataSource(context, uri, null)
            }
            val trackIndex = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            // Bắt đầu ở khoảng 1/3 bài: thường đã qua đoạn dạo đầu.
            val startUs = durationMs * 1000L / 3
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floatPcm = false
            val maxSamples = sampleRate.toLong() * SECONDS_TO_READ

            val frames = ArrayList<Float>(SECONDS_TO_READ * 50)
            var acc = 0.0
            var accCount = 0
            var monoRead = 0L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            var loops = 0
            // Giới hạn số vòng để file lỗi không làm treo.
            while (!outputDone && monoRead < maxSamples && loops++ < MAX_LOOPS) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIndex >= 0 -> {
                        val buffer = codec.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        // Gộp các kênh thành một (mono) rồi tính độ to theo từng khung.
                        if (floatPcm) {
                            val fb = buffer.asFloatBuffer()
                            while (fb.remaining() >= channels) {
                                var sum = 0f
                                repeat(channels) { sum += fb.get() }
                                val s = sum / channels
                                acc += s * s; accCount++; monoRead++
                                if (accCount == FRAME) { frames += sqrt(acc / FRAME).toFloat(); acc = 0.0; accCount = 0 }
                            }
                        } else {
                            val sb = buffer.asShortBuffer()
                            while (sb.remaining() >= channels) {
                                var sum = 0f
                                repeat(channels) { sum += sb.get() / 32768f }
                                val s = sum / channels
                                acc += s * s; accCount++; monoRead++
                                if (accCount == FRAME) { frames += sqrt(acc / FRAME).toFloat(); acc = 0.0; accCount = 0 }
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            return Envelope(frames.toFloatArray(), sampleRate.toFloat() / FRAME)
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    /** Tìm chu kỳ lặp lại của tiếng trống trong khoảng 60-180 BPM. */
    private fun estimateBpm(env: Envelope): Float? {
        val rms = env.rms
        // Độ "bật lên": phần tăng của âm lượng so với khung trước.
        val onset = FloatArray(rms.size)
        for (i in 1 until rms.size) onset[i] = max(0f, rms[i] - rms[i - 1])
        val mean = onset.average().toFloat()
        for (i in onset.indices) onset[i] -= mean

        val fps = env.framesPerSecond
        val minLag = (fps * 60f / 180f).toInt().coerceAtLeast(1)
        val maxLag = (fps * 60f / 60f).toInt().coerceAtMost(onset.size / 2)
        if (maxLag <= minLag) return null

        var bestLag = -1
        var best = 0.0
        var total = 0.0
        for (lag in minLag..maxLag) {
            var sum = 0.0
            for (i in lag until onset.size) sum += onset[i] * onset[i - lag]
            // Ưu tiên nhẹ nhịp quanh 120 vì hay bị nhầm gấp đôi / gấp rưỡi.
            val bpm = 60f * fps / lag
            val weight = 1.0 - 0.3 * kotlin.math.abs(log2(bpm / 120f))
            val score = sum * weight
            total += kotlin.math.abs(sum)
            if (score > best) { best = score; bestLag = lag }
        }
        // Không có nhịp rõ (nhạc không trống, ambient...).
        if (bestLag < 0 || total == 0.0 || best / total * (maxLag - minLag + 1) < CLEAR_BEAT_RATIO) return null
        return 60f * fps / bestLag
    }

    private fun estimateEnergy(env: Envelope): Float {
        val rms = env.rms
        val meanRms = rms.average().toFloat().coerceAtLeast(1e-6f)
        // Độ to: -30 dB (rất nhỏ) .. -8 dB (rất to) → 0..1.
        val db = 20f * log10(meanRms)
        val loud = ((db + 30f) / 22f).coerceIn(0f, 1f)
        // Độ dồn dập: âm lượng thay đổi bao nhiêu giữa các khung so với độ to trung bình.
        var flux = 0.0
        for (i in 1 until rms.size) flux += kotlin.math.abs(rms[i] - rms[i - 1])
        val busy = ((flux / (rms.size - 1) / meanRms).toFloat() / 0.35f).coerceIn(0f, 1f)
        return (0.6f * loud + 0.4f * busy).coerceIn(0f, 1f)
    }

    private fun log2(x: Float): Double = kotlin.math.ln(x.toDouble()) / kotlin.math.ln(2.0)

    private companion object {
        const val SECONDS_TO_READ = 25
        const val FRAME = 1024
        const val MIN_FRAMES = 200
        const val TIMEOUT_US = 10_000L
        const val MAX_LOOPS = 20_000
        const val CLEAR_BEAT_RATIO = 2.0
    }
}
