package com.nghenhac.app.playback.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Một dải lọc. [kind]: 1 = low shelf, 0 = peaking, -1 = high shelf. */
data class Band(val kind: Int, val hz: Double, val gain: Double, val q: Double)

/** Bộ lọc bậc hai cho hai kênh. Phải giống App/src/core/space/biquad.ts của bản PC. */
internal class Biquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val s = DoubleArray(4)

    fun tune(kind: Int, hz: Double, dB: Double, q: Double, rate: Int): Biquad {
        val a = 10.0.pow(dB / 40)
        val w = 2 * PI * hz / rate
        val c = cos(w)
        val alpha = sin(w) / (2 * q)
        if (kind == 0) return set(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a)
        val wide = 2 * sqrt(a) * alpha
        val z = kind * c
        return set(
            a * (a + 1 - (a - 1) * z + wide),
            2 * a * kind * (a - 1 - (a + 1) * z),
            a * (a + 1 - (a - 1) * z - wide),
            a + 1 + (a - 1) * z + wide,
            -2 * kind * (a - 1 + (a + 1) * z),
            a + 1 + (a - 1) * z - wide,
        )
    }

    /** Chỉ cho qua một dải quanh [hz], để đo. */
    fun pass(hz: Double, q: Double, rate: Int): Biquad {
        val w = 2 * PI * hz / rate
        val alpha = sin(w) / (2 * q)
        return set(alpha, 0.0, -alpha, 1 + alpha, -2 * cos(w), 1 - alpha)
    }

    fun set(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double): Biquad {
        this.b0 = b0 / a0
        this.b1 = b1 / a0
        this.b2 = b2 / a0
        this.a1 = a1 / a0
        this.a2 = a2 / a0
        return this
    }

    /** [side]: 0 = trái, 2 = phải. */
    fun run(side: Int, x: Double): Double {
        val y = b0 * x + s[side]
        s[side] = b1 * x - a1 * y + s[side + 1]
        s[side + 1] = b2 * x - a2 * y
        return y
    }

    fun clear() = s.fill(0.0)

    /** Công suất đi qua ở tần số [hz]. */
    fun power(hz: Double, rate: Int): Double {
        val w = 2 * PI * hz / rate
        val c = cos(w)
        val d = cos(2 * w)
        val top = b0 * b0 + b1 * b1 + b2 * b2 + 2 * (b0 * b1 + b1 * b2) * c + 2 * b0 * b2 * d
        val low = 1 + a1 * a1 + a2 * a2 + 2 * (a1 + a1 * a2) * c + 2 * a2 * d
        return top / low
    }
}

/** Bộ lọc K của chuẩn ITU-R BS.1770, đo độ to gần với tai nghe thấy. */
internal fun weighting(rate: Int): Pair<Biquad, Biquad> {
    val k = tan(PI * 1681.974450955533 / rate)
    val q = 0.7071752369554196
    val high = 10.0.pow(3.999843853973347 / 20)
    val mid = high.pow(0.4996667741545416)
    val head = Biquad().set(
        high + mid * k / q + k * k, 2 * (k * k - high), high - mid * k / q + k * k,
        1 + k / q + k * k, 2 * (k * k - 1), 1 - k / q + k * k,
    )
    val j = tan(PI * 38.13547087602444 / rate)
    val p = 0.5003270373238773
    val over = 1 + j / p + j * j
    return head to Biquad().set(over, -2 * over, over, over, 2 * (j * j - 1), 1 - j / p + j * j)
}

/** Độ to của vài giây vừa rồi, để so hai bản tiếng ở cùng âm lượng. */
internal class Loudness(rate: Int) {
    var power = 0.0
        private set

    /** Tạm ngừng cập nhật. */
    var hold = false
    private val head: Biquad
    private val cut: Biquad
    private val ease = 1 / (3.0 * rate)
    private var seen = 0L

    init {
        val (a, b) = weighting(rate)
        head = a
        cut = b
    }

    fun step(left: Double, right: Double): Double {
        val l = cut.run(0, head.run(0, left))
        val r = cut.run(2, head.run(2, right))
        val now = l * l + r * r
        if (hold) return now
        seen++
        power += (now - power) * max(ease, 1.0 / seen)
        return now
    }
}
