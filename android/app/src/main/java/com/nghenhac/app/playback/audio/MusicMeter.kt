package com.nghenhac.app.playback.audio

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max

/** Nhạc đang mạnh cỡ nào. */
data class MusicMood(
    /** 0 = rất êm, 1 = rất mạnh, có so với chính bài đang phát. */
    val intensity: Float,
    /** Dương = đang dồn lên, âm = đang lắng xuống, tính bằng dB. */
    val trend: Float = 0f,
)

/**
 * Đo độ mạnh của nhạc đang phát để Femme nhảy theo.
 * Chỉ đọc mẫu âm thanh, không sửa, nên bit-perfect vẫn đúng từng bit. Không ai xem thì không đo.
 */
class MusicMeter {
    private val watchers = AtomicInteger()

    @Volatile private var mood: MusicMood? = null
    @Volatile private var updatedAtMs = 0L

    // Phần dưới chỉ luồng phát nhạc đụng tới.
    private var sum = 0.0
    private var count = 0
    private var started = false
    private var shortDb = 0f
    private var longDb = 0f
    private var usualDb = 0f

    fun startWatching() {
        watchers.incrementAndGet()
    }

    fun stopWatching() {
        if (watchers.decrementAndGet() == 0) mood = null
    }

    /** null = không đo được (nhạc không qua app ở dạng mẫu thô) hoặc chưa đủ dữ liệu. */
    fun read(nowMs: Long): MusicMood? = mood?.takeIf { nowMs - updatedAtMs < STALE_MS }

    /** Sang bài khác: quên mức to nhỏ của bài cũ. */
    internal fun newTrack() {
        started = false
        sum = 0.0
        count = 0
    }

    internal fun feed(buffer: ByteBuffer, encoding: Int, channels: Int, sampleRate: Int, nowMs: Long) {
        val bytes = Pcm.bytes(encoding)
        if (watchers.get() == 0) {
            started = false
            return
        }
        if (bytes == 0 || channels <= 0 || sampleRate <= 0) return
        val input = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        // Lấy một phần tư số mẫu là đủ để biết to hay nhỏ.
        val step = bytes * channels * STRIDE
        val window = sampleRate / STRIDE / WINDOWS_PER_SECOND
        var at = input.position()
        while (at + bytes <= input.limit()) {
            val sample = when (encoding) {
                C.ENCODING_PCM_16BIT -> input.getShort(at) / 32768f
                C.ENCODING_PCM_24BIT -> (input.getShort(at + 1)) / 32768f
                C.ENCODING_PCM_32BIT -> input.getInt(at) / 2147483648f
                else -> input.getFloat(at)
            }
            sum += sample * sample
            if (++count >= window) {
                addWindow((10 * log10(max(sum / count, 1e-6))).toFloat(), nowMs)
                sum = 0.0
                count = 0
            }
            at += step
        }
    }

    private fun addWindow(db: Float, nowMs: Long) {
        if (!started) {
            started = true
            shortDb = db
            longDb = db
            usualDb = db
        }
        shortDb += (db - shortDb) * SHORT_STEP
        longDb += (db - longDb) * LONG_STEP
        usualDb += (db - usualDb) * USUAL_STEP
        // So với mức quen thuộc của bài: nhiều bài thu rất to suốt từ đầu tới cuối, chỉ đo độ to thì lúc nào cũng mạnh.
        val inSong = (0.5f + (shortDb - usualDb) / SONG_RANGE_DB).coerceIn(0f, 1f)
        val loud = ((shortDb + 30f) / 22f).coerceIn(0f, 1f)
        mood = MusicMood(intensity = 0.5f * loud + 0.5f * inSong, trend = shortDb - longDb)
        updatedAtMs = nowMs
    }

    private companion object {
        const val STRIDE = 4
        const val WINDOWS_PER_SECOND = 20
        const val STALE_MS = 3_000L
        const val SONG_RANGE_DB = 8f

        fun smoothing(seconds: Float) = 1 - exp(-1f / WINDOWS_PER_SECOND / seconds)

        val SHORT_STEP = smoothing(0.7f)
        val LONG_STEP = smoothing(5f)
        val USUAL_STEP = smoothing(25f)
    }
}
