package com.nghenhac.app.data.library

import android.content.Context
import com.nghenhac.app.data.info.decodeMono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.pow
import kotlin.math.sqrt

class Waves(private val context: Context, private val tracks: TrackDao) {
    private val dir = File(context.filesDir, "song-nhac")
    private val lock = Mutex()

    suspend fun get(trackId: Long): FloatArray? = withContext(Dispatchers.Default) {
        val track = tracks.get(trackId) ?: return@withContext null
        val file = File(dir, "$trackId-${track.dateModified}")
        read(file)?.let { return@withContext it }
        if (track.durationMs > LONGEST_MS) return@withContext null
        delay(SETTLE_MS)
        lock.withLock {
            read(file) ?: measure(track)?.also { save(file, trackId, it) }
        }
    }

    private suspend fun measure(track: Track): FloatArray? {
        val levels = Levels()
        try {
            context.decodeMono(track, { false }, levels::add)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return waveBars(levels.done, BARS)
    }

    private class Levels {
        val done = ArrayList<Float>()
        private var sum = 0f
        private var count = 0

        fun add(sample: Float, rate: Int) {
            sum += sample * sample
            if (++count < rate / PER_SECOND) return
            done += sqrt(sum / count)
            sum = 0f
            count = 0
        }
    }

    private fun read(file: File): FloatArray? = try {
        file.readBytes().takeIf { it.size == BARS }?.let { bytes -> FloatArray(BARS) { (bytes[it].toInt() and 0xff) / 255f } }
    } catch (_: IOException) {
        null
    }

    private fun save(file: File, trackId: Long, bars: FloatArray) {
        try {
            dir.mkdirs()
            dir.listFiles { old -> old.name.startsWith("$trackId-") }?.forEach { it.delete() }
            file.writeBytes(ByteArray(BARS) { (bars[it] * 255).toInt().toByte() })
        } catch (_: IOException) {
        }
    }

    companion object {
        const val BARS = 160
        private const val PER_SECOND = 20
        private const val LONGEST_MS = 20 * 60_000L
        private const val SETTLE_MS = 800L
    }
}

internal fun waveBars(levels: List<Float>, count: Int): FloatArray? {
    if (levels.size < count) return null
    val raw = FloatArray(count) { i ->
        val from = (i.toLong() * levels.size / count).toInt()
        val to = ((i + 1).toLong() * levels.size / count).toInt()
        var sum = 0f
        for (k in from until to) sum += levels[k] * levels[k]
        sqrt(sum / (to - from))
    }
    val top = raw.max()
    if (top <= 0f) return null
    val low = raw.sorted()[count / 10]
    val span = (top - low).takeIf { it > 0f } ?: 1f
    return FloatArray(count) { (0.14f + 0.86f * ((raw[it] - low) / span).coerceAtLeast(0f).pow(1.5f)).coerceAtMost(1f) }
}
