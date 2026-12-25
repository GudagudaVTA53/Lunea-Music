package com.nghenhac.app.playback.audio

import com.nghenhac.app.data.settings.SpatialMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal class Wave(val re: FloatArray, val im: FloatArray) {
    constructor(size: Int) : this(FloatArray(size), FloatArray(size))

    fun clear() {
        re.fill(0f)
        im.fill(0f)
    }
}

/** Mỗi bộ lọc hai đường là một nguồn ra hai tai, bốn đường là trái ra hai tai rồi phải ra hai tai. */
internal class Space(
    val room: List<List<Wave>>? = null,
    /** Phần thêm vào [room] cho tiếng ở giữa. */
    val center: List<List<Wave>>? = null,
    /** Phần thêm vào [room] cho tiếng vang có sẵn trong bài. */
    val air: List<List<Wave>>? = null,
    /** Tiếng vang dài, và mức gửi vào đó của hai bên, ở giữa, tiếng vang có sẵn. */
    val tail: List<List<Wave>>? = null,
    val send: DoubleArray = DoubleArray(3),
    val near: List<Wave>?,
    val far: List<Wave>?,
    val lags: DoubleArray,
    val level: Float,
)

internal class Ears(bytes: ByteArray) {
    private val levels = ShortArray(SpaceDesign.ANGLES * 2 * SpaceDesign.BINS)
    val lags = DoubleArray(SpaceDesign.ANGLES)

    init {
        val all = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        all.get(levels)
        for (i in lags.indices) lags[i] = all.get() / 1e6
    }

    fun level(angle: Int, far: Boolean, hz: Double): Double {
        val row = (angle * 2 + if (far) 1 else 0) * SpaceDesign.BINS
        val at = min(hz / (SpaceDesign.TOP / (SpaceDesign.BINS - 1)), SpaceDesign.BINS - 1.0)
        val low = min(at.toInt(), SpaceDesign.BINS - 2)
        val a = levels[row + low]
        return (a + (levels[row + low + 1] - a) * (at - low)) / 100
    }
}

/** Dựng bộ lọc âm thanh không gian. Cách tính và mọi con số phải giống hệt App/src/core/space/design.ts của bản PC. */
internal class SpaceDesign private constructor(private val ears: Ears, private val rate: Int, private val body: Double) {
    private class Spectrum(val re: DoubleArray, val im: DoubleArray)

    private val block = blockOf(rate)
    private val n = block * 2
    private val half = n / 2
    private val fft = Fft(n)

    private fun pole(hz: Double) = 1 - exp(-2 * PI * hz / rate)

    private fun minimum(levelOf: (Int) -> Double): DoubleArray {
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (k in 0..half) {
            re[k] = levelOf(k) * ln(10.0) / 20
            re[(n - k) % n] = re[k]
        }
        fft.run(re, im, true)
        for (i in 1 until half) {
            re[i] *= 2.0
            re[n - i] = 0.0
        }
        im.fill(0.0)
        fft.run(re, im)
        for (k in 0 until n) {
            val size = exp(re[k])
            val turn = im[k]
            re[k] = size * cos(turn)
            im[k] = size * sin(turn)
        }
        fft.run(re, im, true)
        val keep = half / 2
        for (i in keep / 2 until keep) re[i] *= 0.5 + 0.5 * cos(PI * (i - keep / 2) / (keep / 2))
        re.fill(0.0, keep)
        return re
    }

    private fun ear(row: Int, far: Boolean, amount: Double) = minimum { k -> ears.level(row, far, k.toDouble() * rate / n) * amount }

    private fun wave(ir: DoubleArray, lag: Double? = null): Spectrum {
        val re = ir.copyOf()
        val im = DoubleArray(n)
        fft.run(re, im)
        if (lag == null) return Spectrum(re, im)
        for (k in 0..half) {
            val turn = -2 * PI * k * lag / n
            val edge = cos(PI / 2 * max(0.0, (k.toDouble() / half - 0.9) / 0.1))
            val soft = edge * edge
            val c = cos(turn) * soft
            val s = sin(turn) * soft
            val a = re[k] * c - im[k] * s
            val b = if (k == half) 0.0 else re[k] * s + im[k] * c
            re[k] = a
            im[k] = b
            if (k in 1 until half) {
                re[n - k] = a
                im[n - k] = -b
            }
        }
        return Spectrum(re, im)
    }

    private fun shift(ir: DoubleArray, lag: Double): DoubleArray {
        val moved = wave(ir, lag)
        fft.run(moved.re, moved.im, true)
        return moved.re
    }

    private fun source(azimuth: Double, amount: Double): Pair<DoubleArray, DoubleArray> {
        val at = abs(azimuth) / STEP
        val row = min(floor(at).toInt(), ANGLES - 2)
        val part = at - row
        val side = { far: Boolean ->
            val a = ear(row, far, amount)
            val b = ear(row + 1, far, amount)
            DoubleArray(n) { a[it] + (b[it] - a[it]) * part }
        }
        val lag = (ears.lags[row] + (ears.lags[row + 1] - ears.lags[row]) * part) * amount
        val near = shift(side(false), SAFE_SECONDS * rate)
        val far = shift(side(true), (SAFE_SECONDS + lag) * rate)
        return if (azimuth > 0) far to near else near to far
    }

    private fun lay(ir: DoubleArray, seconds: Double, gain: Double, target: DoubleArray, cut: Double = 0.0) {
        val from = (seconds * rate).roundToInt()
        val step = if (cut > 0) pole(cut) else 1.0
        val floor = if (cut > 0) pole(180.0) else 0.0
        var high = 0.0
        var low = 0.0
        var deep = 0.0
        for (i in 0 until min(2 * block, target.size - from)) {
            high += ((if (i < block) ir[i] else 0.0) - high) * step
            low += (high - low) * floor
            deep += (high - low - deep) * floor
            target[from + i] += (high - low - deep) * gain
        }
    }

    /** Tăng phần khác nhau giữa hai kênh từ tần số hz trở lên, tiếng trầm và giọng hát ở giữa giữ nguyên. */
    private fun spread(paths: List<DoubleArray>, hz: Double, gain: Double) {
        val step = pole(hz)
        for (e in 0 until 2) {
            val a = paths[e]
            val b = paths[2 + e]
            var low = 0.0
            for (i in a.indices) {
                val mid = (a[i] + b[i]) / 2
                val side = (a[i] - b[i]) / 2
                low += (side - low) * step
                val wide = low + (side - low) * gain
                a[i] = mid + wide
                b[i] = mid - wide
            }
        }
    }

    /** Trầm đầy và tiếng cao thoáng hơn, tính bằng dB. */
    private fun contour(hz: Double, depth: Double) = 9 * depth * body / (1 + square(hz / 110)) + 4 * depth * body / (1 + square(6500 / max(hz, 1.0)))

    private fun widen(paths: List<DoubleArray>, center: List<DoubleArray>, depth: Double) {
        val tone = minimum { k -> contour(k.toDouble() * rate / n, depth) }
        // Hai loa nhận phần dội ngược dấu nhau: nghe rộng ra, trộn về một loa thì tự triệt tiêu.
        val air = DoubleArray(paths[0].size)
        for ((seconds, gain) in AIR) lay(tone, seconds, gain * depth, air, 7000.0)
        for (i in air.indices) {
            paths[0][i] = tone[i] + air[i]
            paths[1][i] = -air[i]
            paths[2][i] = air[i]
            paths[3][i] = tone[i] - air[i]
            // Tiếng ở giữa không nhận phần dội, giọng hát ra loa vẫn liền và rõ.
            center[0][i] = -2 * air[i]
            center[1][i] = 2 * air[i]
        }
        spread(paths, 220.0, 1 + 1.8 * depth)
    }

    private fun surround(paths: List<DoubleArray>, center: List<DoubleArray>, loose: List<DoubleArray>, depth: Double) {
        val (near, far) = source(-(50 + 35 * depth), 0.6 + 0.4 * depth)
        val a = wave(near)
        val b = wave(far)
        val total = DoubleArray(half + 2)
        for (k in 0..half) {
            val mid = square(a.re[k] + b.re[k]) + square(a.im[k] + b.im[k])
            val side = square(a.re[k] - b.re[k]) + square(a.im[k] - b.im[k])
            total[k + 1] = total[k] + 0.85 * mid + 0.15 * side
        }
        val flat = wave(
            minimum { k ->
                val from = max(0, floor(k * 0.84).toInt())
                val to = min(half, ceil(k * 1.19).toInt())
                contour(k.toDouble() * rate / n, depth) + (-10 * log10((total[to + 1] - total[from]) / (to - from + 1) + 1e-9)).coerceIn(-12.0, 12.0)
            },
        )
        for ((ear, targets) in listOf(a to listOf(0, 3), b to listOf(1, 2))) {
            val re = DoubleArray(n) { ear.re[it] * flat.re[it] - ear.im[it] * flat.im[it] }
            val im = DoubleArray(n) { ear.re[it] * flat.im[it] + ear.im[it] * flat.re[it] }
            fft.run(re, im, true)
            for (t in targets) lay(re, 0.0, 1.0, paths[t])
        }
        spread(paths, 250.0, 1 + 1.1 * depth)
        for ((seconds, azimuth, gain) in EARLY) {
            val (left, right) = source(azimuth, 1.0)
            val level = gain * depth * SIDE_ROOM
            lay(left, seconds, level, paths[0], 7000.0)
            lay(right, seconds, level, paths[1], 7000.0)
            lay(right, seconds * 1.07, level, paths[2], 7000.0)
            lay(left, seconds * 1.07, level, paths[3], 7000.0)
            val close = gain * depth * CENTER_NEAR
            lay(left, seconds, close, center[0], 7000.0)
            lay(right, seconds, close, center[1], 7000.0)
            lay(right, seconds * 1.07, close, center[0], 7000.0)
            lay(left, seconds * 1.07, close, center[1], 7000.0)
        }
        val (back, over) = source(-115.0, 1.0)
        val wrap = 0.4 * depth
        for ((ir, target, gain) in listOf(
            Triple(back, 0, wrap), Triple(over, 1, wrap), Triple(back, 2, -wrap), Triple(over, 3, -wrap),
            Triple(over, 0, -wrap), Triple(back, 1, -wrap), Triple(over, 2, wrap), Triple(back, 3, wrap),
        )) lay(ir, 0.0098, gain, paths[target], 7500.0)
        // Tiếng vang có sẵn trong bài được đặt thêm ra hai bên và phía sau.
        for ((seconds, azimuth, gain) in BEHIND) {
            val (left, right) = source(azimuth, 1.0)
            val level = gain * depth
            lay(left, seconds, level, loose[0], 9000.0)
            lay(right, seconds, level, loose[1], 9000.0)
            lay(right, seconds * 1.05, level, loose[2], 9000.0)
            lay(left, seconds * 1.05, level, loose[3], 9000.0)
        }
        // Tiếng ở giữa đi thẳng vào hai tai như bản gốc, cùng lúc với hai bên.
        val front = shift(minimum { k -> contour(k.toDouble() * rate / n, depth) }, SAFE_SECONDS * rate)
        for (e in 0 until 2) {
            lay(front, 0.0, CENTER_GAIN, center[e])
            for (i in center[e].indices) center[e][i] -= paths[e][i] + paths[2 + e][i]
        }
    }

    private fun echo(paths: List<DoubleArray>, depth: Double, loudness: Double) {
        var seed = 20221222
        val noise = {
            seed = seed xor (seed shl 13)
            seed = seed xor (seed ushr 17)
            seed = seed xor (seed shl 5)
            seed / 2147483648.0
        }
        val length = paths[0].size
        val share = pole(450.0)
        val rumble = pole(170.0)
        val from = (0.013 * rate).roundToInt()
        val rise = 0.012 * rate
        val loud = loudness * depth * sqrt(48000.0 / rate)
        val x = DoubleArray(2)
        for (side in 0 until 2) {
            val low = DoubleArray(3)
            val cut = DoubleArray(2)
            val damp = DoubleArray(2)
            for (i in from until length) {
                val t = (i - from).toDouble() / rate
                x[0] = noise()
                x[1] = noise()
                low[0] += (x[0] - low[0]) * share
                low[1] += (x[1] - low[1]) * share
                low[2] += ((x[0] + x[1]) * sqrt(0.5) - low[2]) * share
                val soft = pole(2400 + 6000 * exp(-t / 0.07))
                val size = loud * exp(-6.91 * t / FALL_SECONDS) * min(1.0, (i - from) / rise) * min(1.0, (length - i) / (0.03 * rate))
                for (e in 0 until 2) {
                    val v = x[e] - low[e] + low[2]
                    cut[e] += (v - cut[e]) * rumble
                    damp[e] += (v - cut[e] - damp[e]) * soft
                    paths[side * 2 + e][i] = damp[e] * size
                }
            }
        }
    }

    private fun ring(near: List<Wave>, far: List<Wave>, amount: Double): Double {
        var power = 0.0
        val turns = 24
        val spread = (SPREAD / STEP).roundToInt()
        for (t in 0 until turns) {
            val (a, b) = listOf(-spread, spread).map { s ->
                val at = (t * (72 / turns) + s + 72) % 72
                val row = min(at, 72 - at)
                (if (at < 36) near else far)[row] to (if (at < 36) 0.0 else ears.lags[row] * amount)
            }
            for (k in bins(n)) {
                val turn = 2 * PI * k * rate * (a.second - b.second) / n
                val c = cos(turn)
                val s = sin(turn)
                val re = a.first.re[k] * c + a.first.im[k] * s
                val im = a.first.im[k] * c - a.first.re[k] * s
                val x = b.first.re[k]
                val y = b.first.im[k]
                power += (0.75 * (square(re + x) + square(im + y)) + 0.25 * (square(re - x) + square(im - y))) / k / turns
            }
        }
        return power
    }

    private fun bins(size: Int): IntRange {
        val from = ceil(100.0 * size / rate).toInt()
        return from until ceil(10000.0 * size / rate).toInt()
    }

    private fun build(mode: SpatialMode, depth: Double): Space {
        val short = if (mode == SpatialMode.WIDE) 1 else ceil(DIRECT_SECONDS * rate / block).toInt()
        val long = ceil(TAIL_SECONDS * rate / block).toInt()
        val length = (if (mode == SpatialMode.WIDE) short else long) * block
        val paths = List(4) { DoubleArray(length) }
        val center = List(2) { DoubleArray(length) }
        val loose = List(4) { DoubleArray(length) }
        val tails = List(4) { DoubleArray(length) }
        when (mode) {
            SpatialMode.WIDE -> widen(paths, center, depth)
            SpatialMode.PANORAMA -> {
                surround(paths, center, loose, depth)
                echo(tails, depth, 0.04)
            }
            else -> echo(tails, depth, 0.034)
        }
        val send = if (mode == SpatialMode.PANORAMA) doubleArrayOf(SIDE_ROOM, CENTER_ROOM - SIDE_ROOM, AIR_ROOM) else doubleArrayOf(1.0, 0.0, 0.0)
        val cut = { path: DoubleArray, parts: Int ->
            List(parts) { p ->
                val re = DoubleArray(n)
                path.copyInto(re, 0, p * block, (p + 1) * block)
                val im = DoubleArray(n)
                fft.run(re, im)
                Wave(FloatArray(half + 1) { re[it].toFloat() }, FloatArray(half + 1) { im[it].toFloat() })
            }
        }

        var near: List<Wave>? = null
        var far: List<Wave>? = null
        var power = 0.0
        val amount = 0.4 + 0.6 * depth
        if (mode == SpatialMode.ORBIT) {
            val all = { isFar: Boolean ->
                List(ANGLES) { row ->
                    val w = wave(ear(row, isFar, amount), 0.0)
                    Wave(FloatArray(half + 1) { w.re[it].toFloat() }, FloatArray(half + 1) { w.im[it].toFloat() })
                }
            }
            near = all(false)
            far = all(true)
            power += ring(near, far, amount)
        }
        val size = 2 * n
        val wide = Fft(size)
        for (e in 0 until 2) {
            val mid = Spectrum(DoubleArray(size), DoubleArray(size))
            val side = Spectrum(DoubleArray(size), DoubleArray(size))
            for (i in 0 until length) {
                mid.re[i % size] += paths[e][i] + paths[2 + e][i] + center[e][i] + (tails[e][i] + tails[2 + e][i]) * (send[0] + send[1])
                side.re[i % size] += paths[e][i] - paths[2 + e][i] + (tails[e][i] - tails[2 + e][i]) * send[0]
            }
            wide.run(mid.re, mid.im)
            wide.run(side.re, side.im)
            for (k in bins(size)) {
                power += (0.75 * (square(mid.re[k]) + square(mid.im[k])) + 0.25 * (square(side.re[k]) + square(side.im[k]))) / k / 2
            }
        }
        val weight = bins(size).sumOf { 1.0 / it }
        val direct = { all: List<DoubleArray> -> all.map { cut(it, short) } }
        val orbit = mode == SpatialMode.ORBIT
        return Space(
            room = if (orbit) null else direct(paths),
            center = if (orbit) null else direct(center),
            air = if (mode == SpatialMode.PANORAMA) direct(loose) else null,
            tail = if (mode == SpatialMode.WIDE) null else tails.map { cut(it, long) },
            send = send,
            near = near,
            far = far,
            lags = DoubleArray(ANGLES) { ears.lags[it] * amount },
            level = sqrt(weight / power).toFloat(),
        )
    }

    companion object {
        const val STEP = 5.0
        const val SPREAD = 28.0
        const val SAFE_SECONDS = 0.0007
        const val ANGLES = 37
        const val BINS = 129
        const val TOP = 22050.0
        const val TAIL_SECONDS = 0.32
        private const val DIRECT_SECONDS = 0.04
        private const val FALL_SECONDS = 0.36

        /** Phần tiếng dội thêm vào của mỗi phần trong bài. Giọng hát ít nhất để luôn rõ. */
        private const val CENTER_GAIN = 1.18
        private const val CENTER_NEAR = 0.35
        private const val CENTER_ROOM = 0.6
        private const val SIDE_ROOM = 0.8
        private const val AIR_ROOM = 1.4
        private val BEHIND = listOf(Triple(0.0052, -105.0, 0.9), Triple(0.0113, -150.0, 0.75), Triple(0.0171, 125.0, 0.45))
        private val AIR = listOf(0.0031 to 0.5, 0.0047 to -0.42, 0.0068 to 0.36, 0.0089 to -0.3)
        private val EARLY = listOf(
            Triple(0.0083, -66.0, 0.36),
            Triple(0.0121, 72.0, 0.3),
            Triple(0.0157, -148.0, 0.27),
            Triple(0.0194, 141.0, 0.25),
            Triple(0.0236, -98.0, 0.22),
            Triple(0.0279, 104.0, 0.2),
        )

        fun blockOf(rate: Int) = if (rate <= 50000) 512 else if (rate <= 100000) 1024 else 2048

        /** [body]: phần làm đầy tiếng trầm và tiếng cao, bớt đi khi tai nghe đã có AutoEQ. */
        fun build(ears: Ears, rate: Int, mode: SpatialMode, depth: Double, body: Double = 1.0) = SpaceDesign(ears, rate, body).build(mode, depth)

        private fun square(x: Double) = x * x
    }
}
