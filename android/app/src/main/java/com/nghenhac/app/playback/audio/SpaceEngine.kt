package com.nghenhac.app.playback.audio

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Chạy bộ lọc không gian trên nhạc. Phải giống App/src/core/space/engine.ts của bản PC. */
internal class SpaceEngine(private val rate: Int, private val clock: OrbitClock) {
    private val block = SpaceDesign.blockOf(rate)
    private val n = block * 2
    private val half = block
    private val fft = Fft(n)
    private val slots = ceil(SpaceDesign.TAIL_SECONDS * rate / block).toInt()
    private val heard = List(slots) { List(7) { Wave(half + 1) } }
    private var slot = 0
    private val input = List(2) { FloatArray(n) }
    private val output = List(2) { FloatArray(block) }
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val sum = List(2) { Wave(half + 1) }
    private val path = Wave(half + 1)
    private val split = Split(rate, block)
    private val parts = List(3) { FloatArray(n) }

    /** Bài hát chờ bộ tách làm xong để mọi phần ra cùng lúc. */
    private val line = List(2) { FloatArray(block * Split.LATE) }
    private val fresh = FloatArray(block)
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
        (input + parts + line).forEach { it.fill(0f) }
        split.reset()
        output.forEach { it.fill(0f) }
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
            if (++at == block) {
                at = 0
                turn()
            }
        }
    }

    private fun turn() {
        split.turn(input[0], input[1], block)
        split.center.copyInto(parts[0], block)
        split.air[0].copyInto(parts[1], block)
        split.air[1].copyInto(parts[2], block)
        for (c in 0 until 2) {
            input[c].copyInto(fresh, 0, block, n)
            line[c].copyInto(input[c], block, 0, block)
            line[c].copyInto(line[c], 0, block, line[c].size)
            fresh.copyInto(line[c], line[c].size - block)
        }
        val all = heard[slot]
        val middle = all[MIDDLE]
        input[0].copyInto(re)
        input[1].copyInto(im)
        pair(all[LEFT], all[LEFT + 1])
        parts[0].copyInto(re)
        im.fill(0f)
        fft.run(re, im)
        re.copyInto(middle.re, 0, 0, half + 1)
        im.copyInto(middle.im, 0, 0, half + 1)
        parts[1].copyInto(re)
        parts[2].copyInto(im)
        pair(all[AIR], all[AIR + 1])
        val was = now
        next?.let { now = it }
        next = null
        now?.tail?.let {
            val (bySide, byMiddle, byAir) = checkNotNull(now).send.map { it.toFloat() }
            for (c in 0 until 2) {
                val to = all[SEND + c]
                val side = all[LEFT + c]
                val air = all[AIR + c]
                for (k in 0..half) {
                    to.re[k] = side.re[k] * bySide + middle.re[k] * byMiddle + air.re[k] * byAir
                    to.im[k] = side.im[k] * bySide + middle.im[k] * byMiddle + air.im[k] * byAir
                }
            }
        }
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
        parts.forEach { it.copyInto(it, 0, block, n) }
        slot = (slot + 1) % slots
    }

    /** Phổ của hai kênh cùng đi qua một phép biến đổi. */
    private fun pair(l: Wave, r: Wave) {
        fft.run(re, im)
        for (k in 0..half) {
            val j = (n - k) and (n - 1)
            l.re[k] = (re[k] + re[j]) / 2
            l.im[k] = (im[k] - im[j]) / 2
            r.re[k] = (im[k] + im[j]) / 2
            r.im[k] = (re[j] - re[k]) / 2
        }
    }

    private fun through(filters: List<List<Wave>>, first: Int) {
        for (p in filters[0].indices) {
            val from = heard[(slot - p + slots) % slots]
            for (i in filters.indices) mix(from[first + i / 2], filters[i][p], sum[i % 2])
        }
    }

    private fun gather(space: Space, angle: Double) {
        sum.forEach(Wave::clear)
        space.room?.let { through(it, LEFT) }
        space.center?.let { through(it, MIDDLE) }
        space.air?.let { through(it, AIR) }
        space.tail?.let { through(it, SEND) }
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

        /** Chỗ của từng phần trong [heard]; bên phải nằm ngay sau bên trái. */
        const val LEFT = 0
        const val MIDDLE = 2
        const val AIR = 3
        const val SEND = 5
    }
}
