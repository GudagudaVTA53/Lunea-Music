package com.nghenhac.app.playback.audio

import com.nghenhac.app.data.settings.AudioPrefs
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Mười dải và các kiểu có sẵn, giống bản PC (App/src/core/sound.ts). */
internal object Eq {
    const val LIMIT = 12
    const val BASS_HZ = 90.0
    val BANDS = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val PRESETS = listOf(
        "Flat" to listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        "Pop" to listOf(-1, 0, 1, 3, 4, 3, 1, 0, 1, 1),
        "Rock" to listOf(5, 4, 3, 1, -1, -1, 1, 3, 4, 4),
        "EDM" to listOf(6, 5, 3, 0, -2, 0, 1, 3, 4, 5),
        "Hip Hop" to listOf(6, 5, 3, 2, -1, -1, 1, 0, 2, 3),
        "Jazz" to listOf(3, 2, 1, 2, -1, -1, 0, 1, 2, 3),
        "Classical" to listOf(4, 3, 2, 1, 0, 0, 0, 1, 2, 3),
        "Vocal" to listOf(-3, -2, -1, 1, 4, 4, 3, 2, 0, -1),
        "Late Night" to listOf(2, 2, 1, 1, 1, 1, 0, -1, -2, -3),
    )
}

/** Bộ chỉnh âm tự tính, công thức lọc giống Web Audio mà bản PC dùng. */
internal class ToneEffect(private val prefs: () -> AudioPrefs) {
    private class Filter(val hz: Double, val shelf: Int, channels: Int) {
        var level = 0.0
        var made = Double.NaN
        var b0 = 1.0
        var b1 = 0.0
        var b2 = 0.0
        var a1 = 0.0
        var a2 = 0.0
        val first = DoubleArray(channels)
        val second = DoubleArray(channels)

        fun make(rate: Int) {
            if (level == made) return
            made = level
            val a = 10.0.pow(level / 40)
            val w = 2 * PI * hz / rate
            val c = cos(w)
            if (shelf == 0) {
                val alpha = sin(w) / (2 * PEAK_Q)
                set(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a)
                return
            }
            val wide = sqrt(a) * sin(w) * sqrt(2.0)
            val z = shelf * c
            set(
                a * (a + 1 - (a - 1) * z + wide),
                2 * a * shelf * (a - 1 - (a + 1) * z),
                a * (a + 1 - (a - 1) * z - wide),
                a + 1 + (a - 1) * z + wide,
                -2 * shelf * (a - 1 + (a + 1) * z),
                a + 1 + (a - 1) * z - wide,
            )
        }

        private fun set(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
            this.b0 = b0 / a0
            this.b1 = b1 / a0
            this.b2 = b2 / a0
            this.a1 = a1 / a0
            this.a2 = a2 / a0
        }
    }

    private var filters = emptyList<Filter>()
    private var channels = 0
    private var rate = 0
    private var room = 0.0
    private var resting = true

    val active: Boolean get() = prefs().eqActive || !resting

    fun reset() = filters.forEach {
        it.first.fill(0.0)
        it.second.fill(0.0)
    }

    fun process(data: FloatArray, frames: Int, channels: Int, rate: Int) {
        val now = prefs()
        if (!active) return
        val fresh = channels != this.channels || rate != this.rate
        if (fresh) {
            this.channels = channels
            this.rate = rate
            filters = (listOf(Filter(Eq.BASS_HZ, LOW, channels)) + Eq.BANDS.mapIndexed { i, hz ->
                Filter(hz.toDouble(), if (i == 0) LOW else if (i == Eq.BANDS.lastIndex) HIGH else 0, channels)
            }).filter { it.hz < rate * 0.49 }
        }
        val levels = if (now.eqActive) Eq.BANDS.indices.map { now.eqLevels.getOrElse(it) { 0 } / 100.0 } else Eq.BANDS.map { 0.0 }
        val low = if (now.eqActive) now.bass / 100.0 else 0.0
        val wanted = listOf(low) + levels
        val headroom = maxOf(0.0, levels.max(), maxOf(levels[0], levels[1]) + low)
        val ease = 1 - exp(-STEP / (0.03 * rate))
        if (fresh && resting) reset()
        var from = 0
        while (from < frames) {
            val to = minOf(from + STEP, frames)
            var still = true
            filters.forEachIndexed { i, filter ->
                filter.level += (wanted[i] - filter.level) * ease
                if (abs(wanted[i] - filter.level) < 0.002) filter.level = wanted[i] else still = false
                filter.make(rate)
            }
            val before = 10.0.pow(-room / 20)
            room += (headroom - room) * ease
            if (abs(headroom - room) < 0.002) room = headroom else still = false
            val after = 10.0.pow(-room / 20)
            for (c in 0 until channels) {
                for (i in from until to) {
                    val at = i * channels + c
                    data[at] = (data[at] * (before + (after - before) * (i - from) / STEP)).toFloat()
                }
                for (f in filters) {
                    var x1 = f.first[c]
                    var x2 = f.second[c]
                    for (i in from until to) {
                        val at = i * channels + c
                        val x = data[at].toDouble()
                        val y = f.b0 * x + x1
                        x1 = f.b1 * x - f.a1 * y + x2
                        x2 = f.b2 * x - f.a2 * y
                        data[at] = y.toFloat()
                    }
                    f.first[c] = x1
                    f.second[c] = x2
                }
            }
            resting = still && !now.eqActive
            from = to
        }
        if (resting) reset()
    }

    private companion object {
        const val PEAK_Q = 1.1
        const val STEP = 64
        const val LOW = 1
        const val HIGH = -1
    }
}
