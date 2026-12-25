package com.nghenhac.app.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Chốt chặn cuối: nhìn trước 3 mili giây rồi hạ êm chỗ quá to, đo cả đỉnh nằm giữa hai mẫu.
 * Nốt gõ ngắn thì nhả nhanh, đoạn to kéo dài thì giữ đều để tiếng không phập phồng.
 * Phải giống App/src/core/space/limiter.ts của bản PC.
 */
internal class Limiter(rate: Int, private val ceiling: Double = CEILING, private val near: Double = NEAR, ahead: Double = 0.003) {
    /** Cho qua hết, chỉ giữ độ trễ. */
    var open = false
    private val size = (rate * ahead).roundToInt()

    /** Tiếng ra trễ bấy nhiêu mẫu. */
    val wait = size + LAG
    private val left = FloatArray(wait)
    private val right = FloatArray(wait)
    private val gains = FloatArray(size) { 1f }
    private val lows = DoubleArray(size + 1)
    private val times = LongArray(size + 1)
    private val past = DoubleArray(TAPS * 4)
    private val quick = 1 - exp(-1 / (0.09 * rate))
    private val sink = 1 - exp(-1 / (0.12 * rate))
    private val rise = 1 - exp(-1 / (1.2 * rate))
    private var head = 0
    private var count = 0
    private var at = 0
    private var spot = 0
    private var seen = 0
    private var loud = 0
    private var clock = 0L
    private var held = 1.0
    private var slow = 1.0
    private var total = size.toDouble()

    fun reset() {
        left.fill(0f)
        right.fill(0f)
        gains.fill(1f)
        past.fill(0.0)
        total = size.toDouble()
        held = 1.0
        slow = 1.0
        head = 0
        count = 0
        at = 0
        spot = 0
        seen = 0
        loud = 0
        clock = 0
    }

    fun step(data: FloatArray, i: Int) {
        val wrap = size + 1
        val peak = peak(data[i].toDouble(), data[i + 1].toDouble())
        val need = if (peak > ceiling && !open) ceiling / peak else 1.0
        while (count > 0 && lows[(head + count - 1) % wrap] >= need) count--
        val tail = (head + count) % wrap
        lows[tail] = need
        times[tail] = clock
        count++
        if (times[head] <= clock - size) {
            head = (head + 1) % wrap
            count--
        }
        clock++
        val low = lows[head]
        slow = if (open) 1.0 else slow + (low - slow) * (if (low < slow) sink else rise)
        val goal = min(low, slow)
        held = if (goal < held) goal else held + (goal - held) * quick
        if (held > 0.999999) held = 1.0
        val gain = held.toFloat()
        total += gain.toDouble() - gains[spot]
        gains[spot] = gain
        spot = (spot + 1) % size
        val l = left[at]
        val r = right[at]
        left[at] = data[i]
        right[at] = data[i + 1]
        at = (at + 1) % wait
        val even = if (total > size - 1e-6) 1.0 else total / size
        data[i] = (l * even).toFloat()
        data[i + 1] = (r * even).toFloat()
    }

    private fun peak(l: Double, r: Double): Double {
        seen = (seen + 1) % TAPS
        val at = seen
        past[at] = l
        past[at + TAPS] = l
        past[at + TAPS * 2] = r
        past[at + TAPS * 3] = r
        var top = max(abs(l), abs(r))
        if (top > near) loud = TAPS
        if (loud == 0) return top
        loud--
        for (phase in PHASES) {
            var a = 0.0
            var b = 0.0
            for (i in 0 until TAPS) {
                a += phase[i] * past[at + TAPS - i]
                b += phase[i] * past[at + TAPS * 3 - i]
            }
            top = max(top, max(abs(a), abs(b)))
        }
        return top
    }

    private companion object {
        /** -1 dB, chừa chỗ cho codec Bluetooth. */
        const val CEILING = 0.891
        const val TAPS = 12
        const val LAG = 6
        const val NEAR = 0.45

        val PHASES = listOf(0.25, 0.5, 0.75).map { part ->
            DoubleArray(TAPS) { i ->
                val x = i - LAG + part
                val window = cos(PI * x / (TAPS + 1))
                sin(PI * x) / (PI * x) * window * window
            }
        }
    }
}
