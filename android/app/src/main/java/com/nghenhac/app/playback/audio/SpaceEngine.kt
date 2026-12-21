package com.nghenhac.app.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Chạy bộ lọc không gian trên nhạc. Phải giống App/src/core/space/engine.ts của bản PC. */
internal class SpaceEngine(private val rate: Int, private val clock: OrbitClock) {
    private val block = SpaceDesign.blockOf(rate)
    private val n = block * 2
    private val half = block
    private val fft = Fft(n)
    private val slots = ceil(SpaceDesign.TAIL_SECONDS * rate / block).toInt()
    private val heard = List(slots) { List(2) { Wave(half + 1) } }
    private var slot = 0
    private val input = List(2) { FloatArray(n) }
    private val output = List(2) { FloatArray(block) }
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val sum = List(2) { Wave(half + 1) }
    private val path = Wave(half + 1)
    private val guard = PeakGuard(rate)
    private val flat = Space(
        room = List(4) { i -> listOf(Wave(half + 1).also { if (i == 0 || i == 3) it.re.fill(1f) }) },
        near = null,
        far = null,
        lags = DoubleArray(SpaceDesign.ANGLES),
        level = 1f,
    )
    private var now: Space? = null
    private var next: Space? = flat
    private var at = 0
    private var intro = block

    fun use(space: Space?) {
        next = space ?: flat
    }

    fun reset() {
        heard.forEach { pair -> pair.forEach(Wave::clear) }
        input.forEach { it.fill(0f) }
        output.forEach { it.fill(0f) }
        guard.reset()
        at = 0
    }

    fun process(data: FloatArray, frames: Int) {
        val (outLeft, outRight) = output
        val (inLeft, inRight) = input
        for (i in 0 until frames) {
            val left = data[i * 2]
            val right = data[i * 2 + 1]
            data[i * 2] = outLeft[at]
            data[i * 2 + 1] = outRight[at]
            if (intro > 0) {
                val fade = intro-- / block.toFloat()
                data[i * 2] += left * fade
                data[i * 2 + 1] += right * fade
            }
            inLeft[block + at] = left
            inRight[block + at] = right
            guard.step(data, i * 2)
            if (++at == block) {
                at = 0
                turn()
            }
        }
    }

    private fun turn() {
        input[0].copyInto(re)
        input[1].copyInto(im)
        fft.run(re, im)
        val (l, r) = heard[slot]
        for (k in 0..half) {
            val j = (n - k) and (n - 1)
            l.re[k] = (re[k] + re[j]) / 2
            l.im[k] = (im[k] - im[j]) / 2
            r.re[k] = (im[k] + im[j]) / 2
            r.im[k] = (re[j] - re[k]) / 2
        }
        val was = now
        next?.let { now = it }
        next = null
        val before = clock.angle
        val orbiting = now?.near != null
        if (orbiting) clock.angle = (before + 2 * PI * block / (rate * ORBIT_SECONDS)) % (2 * PI)
        val moving = now !== was || orbiting
        if (moving && was != null) {
            gather(was, before)
            for (i in 0 until block) {
                val fade = 1 - (i + 1) / block.toFloat()
                output[0][i] = re[block + i] * fade
                output[1][i] = im[block + i] * fade
            }
        } else {
            output.forEach { it.fill(0f) }
        }
        gather(checkNotNull(now), clock.angle)
        for (i in 0 until block) {
            val fade = if (moving) (i + 1) / block.toFloat() else 1f
            output[0][i] += re[block + i] * fade
            output[1][i] += im[block + i] * fade
        }
        input.forEach { it.copyInto(it, 0, block, n) }
        slot = (slot + 1) % slots
    }

    private fun gather(space: Space, angle: Double) {
        sum.forEach(Wave::clear)
        for (p in space.room[0].indices) {
            val (l, r) = heard[(slot - p + slots) % slots]
            mix(l, space.room[0][p], sum[0])
            mix(l, space.room[1][p], sum[1])
            mix(r, space.room[2][p], sum[0])
            mix(r, space.room[3][p], sum[1])
        }
        if (space.near != null && space.far != null) {
            val (l, r) = heard[slot]
            val spread = SpaceDesign.SPREAD * PI / 180
            place(space, space.near, space.far, angle - spread, l)
            place(space, space.near, space.far, angle + spread, r)
        }
        val level = space.level
        val (a, b) = sum
        for (k in 0..half) {
            re[k] = (a.re[k] - b.im[k]) * level
            im[k] = (a.im[k] + b.re[k]) * level
            if (k == 0 || k == half) continue
            re[n - k] = (a.re[k] + b.im[k]) * level
            im[n - k] = (b.re[k] - a.im[k]) * level
        }
        fft.run(re, im, true)
    }

    private fun place(space: Space, near: List<Wave>, far: List<Wave>, angle: Double, from: Wave) {
        val at = acos(cos(angle).coerceIn(-1.0, 1.0)) * 180 / PI / SpaceDesign.STEP
        val row = min(at.toInt(), SpaceDesign.ANGLES - 2)
        val part = at - row
        val lag = space.lags[row] + (space.lags[row + 1] - space.lags[row]) * part
        val right = if (sin(angle) > 0) 1 else 0
        aim(near, row, part.toFloat(), SpaceDesign.SAFE_SECONDS)
        mix(from, path, sum[right])
        aim(far, row, part.toFloat(), SpaceDesign.SAFE_SECONDS + lag)
        mix(from, path, sum[1 - right])
    }

    private fun aim(table: List<Wave>, row: Int, part: Float, lag: Double) {
        val a = table[row]
        val b = table[row + 1]
        val turn = -2 * PI * lag * rate / n
        val stepC = cos(turn)
        val stepS = sin(turn)
        var c = 1.0
        var s = 0.0
        for (k in 0..half) {
            val x = a.re[k] + (b.re[k] - a.re[k]) * part
            val y = a.im[k] + (b.im[k] - a.im[k]) * part
            path.re[k] = (x * c - y * s).toFloat()
            path.im[k] = if (k == half) 0f else (x * s + y * c).toFloat()
            val t = c * stepC - s * stepS
            s = c * stepS + s * stepC
            c = t
        }
    }

    private fun mix(a: Wave, b: Wave, to: Wave) {
        val ar = a.re
        val ai = a.im
        val br = b.re
        val bi = b.im
        val re = to.re
        val im = to.im
        for (k in re.indices) {
            re[k] += ar[k] * br[k] - ai[k] * bi[k]
            im[k] += ar[k] * bi[k] + ai[k] * br[k]
        }
    }

    private companion object {
        const val ORBIT_SECONDS = 12.0
    }
}

/** Nhìn trước 1,5 mili giây để hạ âm lượng êm trước chỗ quá to, nhờ vậy không bị rè. */
internal class PeakGuard(rate: Int) {
    private val size = (rate * 0.0015).roundToInt()
    private val left = FloatArray(size)
    private val right = FloatArray(size)
    private val gains = FloatArray(size) { 1f }
    private val lows = DoubleArray(size + 1)
    private val times = LongArray(size + 1)
    private val release = 1 - exp(-1 / (0.12 * rate))
    private var head = 0
    private var count = 0
    private var at = 0
    private var clock = 0L
    private var held = 1.0
    private var total = size.toDouble()

    fun reset() {
        left.fill(0f)
        right.fill(0f)
        gains.fill(1f)
        total = size.toDouble()
        held = 1.0
        head = 0
        count = 0
        at = 0
        clock = 0
    }

    fun step(data: FloatArray, i: Int) {
        val wrap = size + 1
        val peak = max(abs(data[i]), abs(data[i + 1]))
        val need = if (peak > CEILING) CEILING.toDouble() / peak else 1.0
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
        held = if (low < held) low else held + (low - held) * release
        val gain = held.toFloat()
        total += (gain - gains[at]).toDouble()
        gains[at] = gain
        val l = left[at]
        val r = right[at]
        left[at] = data[i]
        right[at] = data[i + 1]
        at = (at + 1) % size
        val even = min(1.0, total / size).toFloat()
        data[i] = l * even
        data[i + 1] = r * even
    }

    private companion object {
        const val CEILING = 0.98f
    }
}
