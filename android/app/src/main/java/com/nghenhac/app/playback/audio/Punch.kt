package com.nghenhac.app.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tan

/**
 * Trầm sâu hơn, nhịp chắc hơn, giọng hát rõ ở giữa và to hơn.
 * Tiếng trầm có Limiter riêng nên cú trống không kéo giọng hát xuống theo.
 * Khi tắt thì chỉ giữ độ trễ, từng mẫu vẫn nguyên.
 * Phải giống App/src/core/space/punch.ts của bản PC.
 */
internal class Punch(rate: Int) {
    /** Một cú gõ nổi lên bao nhiêu so với tiếng ngay trước đó, 0..1. */
    private class Hits(rate: Int) {
        private var fast = 0.0
        private var slow = 0.0
        private var size = 0.0
        private val fall = ease(0.05, rate)
        private val rise = ease(0.06, rate)
        private val sink = ease(0.25, rate)
        private val soft = ease(0.002, rate)

        fun step(level: Double): Double {
            fast = if (level > fast) level else fast + (level - fast) * fall
            slow += (fast - slow) * (if (fast > slow) rise else sink)
            val now = if (fast > 0.01) (fast / (slow + 1e-4) - STEADY).coerceIn(0.0, 1.0) else 0.0
            size += (now - size) * soft
            return size
        }
    }

    private val lowA: Biquad
    private val lowB: Biquad
    private val voice = Biquad().pass(2400.0, 0.7, rate)
    private val kicks = Hits(rate)
    private val snaps = Hits(rate)
    private val deep = Limiter(rate, LOW_CEILING, Double.POSITIVE_INFINITY, LOW_AHEAD)
    private val rest = Limiter(rate, REST_CEILING, Double.POSITIVE_INFINITY, REST_AHEAD)

    /** Tiếng trầm ra chậm hơn nên phần còn lại phải chờ. */
    private val line = FloatArray((deep.wait - rest.wait) * 2)
    private var at = 0
    private val part = FloatArray(2)
    private val ease = ease(0.03, rate)
    private var want = 0.0
    private var amount = 0.0

    init {
        // Hai nửa của một bộ lọc thông thấp êm; phần còn lại là những gì nó bỏ ra, nên cộng lại đúng bằng bản gốc.
        val a = tan(PI * LOW_HZ / rate)
        lowA = Biquad().set(a, a, 0.0, 1 + a, a - 1, 0.0)
        lowB = Biquad().set(a, a, 0.0, 1 + a, a - 1, 0.0)
    }

    fun use(on: Boolean) {
        want = if (on) 1.0 else 0.0
    }

    fun step(data: FloatArray, i: Int) {
        if (want != amount) {
            amount += (want - amount) * ease
            if (abs(want - amount) < 1e-4) amount = want
        }
        rest.open = amount == 0.0
        if (amount == 0.0) {
            part.fill(0f)
        } else {
            val left = data[i].toDouble()
            val right = data[i + 1].toDouble()
            val l = lowB.run(0, lowA.run(0, left))
            val r = lowB.run(2, lowA.run(2, right))
            val x = left - l
            val y = right - r
            val kick = kicks.step(max(abs(l), abs(r)))
            val snap = snaps.step(max(abs(x), abs(y)))
            val middle = voice.run(0, (x + y) / 2) * VOICE * amount
            val low = 1 + (LOW * (1 + KICK * kick) - 1) * amount
            val high = 1 + (DRIVE * (1 + SNAP * snap) - 1) * amount
            part[0] = (l * low).toFloat()
            part[1] = (r * low).toFloat()
            data[i] = ((x + middle) * high).toFloat()
            data[i + 1] = ((y + middle) * high).toFloat()
        }
        deep.step(part, 0)
        rest.step(data, i)
        val x = line[at]
        val y = line[at + 1]
        line[at] = data[i]
        line[at + 1] = data[i + 1]
        data[i] = x
        data[i + 1] = y
        at = (at + 2) % line.size
        if (part[0] != 0f || part[1] != 0f) {
            data[i] += part[0]
            data[i + 1] += part[1]
        }
    }

    fun reset() {
        lowA.clear()
        lowB.clear()
        voice.clear()
        deep.reset()
        rest.reset()
        line.fill(0f)
    }

    private companion object {
        const val LOW_HZ = 130.0
        /** Nốt ngân tự dao động chừng này, vượt lên nữa mới là cú gõ. */
        const val STEADY = 1.2
        const val KICK = 0.75
        const val SNAP = 0.35
        const val VOICE = 0.55

        /** Nửa bước sóng của nốt trầm nhất, để Limiter đứng yên trong từng bước sóng và không gây rè. */
        const val LOW_AHEAD = 0.012
        const val REST_AHEAD = 0.004
        const val LOW_CEILING = 0.82
        const val REST_CEILING = 0.88

        /** 2 dB cho cả bản nhạc, thêm 4 dB cho phần trầm. */
        val DRIVE = 10.0.pow(2.0 / 20)
        val LOW = 10.0.pow(6.0 / 20)

        fun ease(seconds: Double, rate: Int) = 1 - exp(-1 / (seconds * rate))
    }
}
