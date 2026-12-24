package com.nghenhac.app.playback.audio

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Yêu cầu cho [SmartEngine]. */
internal data class Tune(
    val smart: Boolean = false,
    val level: Boolean = false,
    /** Bật [Punch], bộ này nằm sau Panoramic Sound. */
    val punch: Boolean = false,
    val phones: List<Band> = emptyList(),
    /** Nút âm lượng đang thấp hơn mức nghe thường bao nhiêu dB. */
    val quiet: Double = 0.0,
    /** Mức (dB) để phát tiếng gốc khi đang giữ nút so, null = tiếng đã xử lý. */
    val original: Double? = null,
) {
    val active: Boolean get() = smart || level || punch || phones.isNotEmpty()
}

/** Những gì đã nghe được từ một bài: độ to, cân bằng các dải, số phần mười giây đã nghe. */
internal class Known(val loudness: Double, val bands: List<Double>, val count: Int) {
    fun write() = (listOf(loudness, count) + bands).joinToString(",")

    companion object {
        fun read(text: String?): Known? {
            val all = text?.split(',')?.map { it.toDoubleOrNull() ?: return null } ?: return null
            return if (all.size < 4) null else Known(all[0], all.drop(2), all[1].toInt())
        }
    }
}

/**
 * Smart EQ, Volume Leveler, AutoEQ tai nghe và bù trầm khi nghe nhỏ, gộp thành một dãy lọc.
 * Vừa phát vừa đo độ to (BS.1770) và cân bằng mười dải của bài, rồi chỉnh thật chậm.
 * Phải giống App/src/core/space/smart.ts của bản PC.
 */
internal class SmartEngine(private val rate: Int) {
    private class Voice(val band: Band, private val rate: Int) {
        val filter = Biquad()
        var want = 0.0
        private var gain = 0.0
        private var made = 0.0

        val live: Boolean get() = made != 0.0

        fun ease(part: Double) {
            gain += (want - gain) * part
            if (abs(want - gain) < 0.003) gain = want
            if (gain == made) return
            made = gain
            filter.tune(band.kind, band.hz, gain, band.q, rate)
            if (made == 0.0) filter.clear()
        }
    }

    val heard = Loudness(rate)
    private var tune = Tune()
    private val bands = HZ.filter { it < rate * 0.45 }
    private val smart = bands.mapIndexed { i, hz ->
        val edge = i == 0 || hz == TOP
        Voice(Band(if (i == 0) 1 else if (hz == TOP) -1 else 0, hz, 0.0, if (edge) FLAT_Q else 1.1), rate)
    }
    private val low = Voice(Band(1, 105.0, 0.0, FLAT_Q), rate)
    private val high = Voice(Band(-1, 9000.0, 0.0, FLAT_Q), rate)
    private var phones = emptyList<Voice>()
    private var coming: List<Band>? = null
    private var live = emptyArray<Voice>()
    private val ears = Array(bands.size) { Biquad().pass(bands[it], sqrt(2.0), rate) }
    private val expected = ears.map { ear ->
        dB((0..240).sumOf { i ->
            val hz = 20 * 2.0.pow(i / 24.0)
            if (hz < rate * 0.49) 10.0.pow(usual(hz) / 10) * hz * ear.power(hz, rate) else 0.0
        })
    }
    private val weights = weighting(rate).let { (head, cut) -> bands.map { head.power(it, rate) * cut.power(it, rate) } }
    private val sums = DoubleArray(bands.size)
    private val now = DoubleArray(bands.size)
    private val hop = (rate / 10.0).roundToInt()
    private val ease = 1 - exp(-BLOCK / (0.04 * rate))
    private val counts = DoubleArray(BINS)
    private val powers = DoubleArray(BINS)
    private val last = DoubleArray(4)
    private var at = 0
    private var tick = 0
    private var hops = 0
    private var sum = 0.0
    private var bandCount = 0
    private var known: Known? = null
    private var peak = 0.5
    private var slow = 0.0
    private var fresh = true
    private var gain = 1.0
    private var from = 1.0
    private var level = 0.0
    private var goal = 0.0

    init {
        plan()
    }

    /** Đang thật sự đổi tiếng, hoặc còn đang trả tiếng về như cũ. */
    val busy: Boolean get() = tune != Tune() || level != 0.0 || gain != 1.0 || from != 1.0 || live.isNotEmpty() || coming != null

    fun use(tune: Tune) {
        if (tune == this.tune) return
        if (tune.phones != this.tune.phones) coming = tune.phones
        this.tune = tune
        heard.hold = tune.original != null
        plan()
    }

    fun song(known: Known?) {
        counts.fill(0.0)
        powers.fill(0.0)
        last.fill(0.0)
        sums.fill(0.0)
        now.fill(0.0)
        hops = 0
        sum = 0.0
        tick = 0
        bandCount = 0
        this.known = known?.takeIf { it.bands.size == bands.size }
        peak = 0.5
        fresh = true
        plan()
    }

    /** null khi nghe chưa đủ lâu. */
    fun learnt(): Known? {
        if (bandCount < 200) return null
        val (loudness, count) = integrated(false)
        return Known((loudness * 10).roundToInt() / 10.0, balance(false).map { (it * 10).roundToInt() / 10.0 }, count.roundToInt())
    }

    fun process(data: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            val left = data[i * 2].toDouble()
            val right = data[i * 2 + 1].toDouble()
            listen(left, right)
            val gain = from + (gain - from) * at / BLOCK
            var l = left * gain
            var r = right * gain
            for (voice in live) {
                l = voice.filter.run(0, l)
                r = voice.filter.run(2, r)
            }
            data[i * 2] = l.toFloat()
            data[i * 2 + 1] = r.toFloat()
            if (++at == BLOCK) turn()
        }
    }

    private fun turn() {
        at = 0
        coming?.let { next ->
            phones.forEach { it.want = 0.0 }
            if (phones.none { it.live }) {
                phones = next.filter { it.hz < rate * 0.45 }.map { Voice(it, rate) }
                coming = null
                plan()
            }
        }
        var count = 0
        each {
            it.ease(ease)
            if (it.live) count++
        }
        if (count != live.size || live.any { !it.live }) {
            val new = ArrayList<Voice>(count)
            each { if (it.live) new += it }
            live = new.toTypedArray()
        }
        level += (goal - level) * ease
        if (abs(goal - level) < 0.003) level = goal
        from = gain
        gain = 10.0.pow(level / 20)
    }

    private inline fun each(run: (Voice) -> Unit) {
        for (v in smart) run(v)
        run(low)
        run(high)
        for (v in phones) run(v)
    }

    private fun listen(left: Double, right: Double) {
        sum += heard.step(left, right)
        peak = max(peak, max(abs(left), abs(right)))
        val mid = (left + right) / 2
        for (k in ears.indices) {
            val y = ears[k].run(0, mid)
            now[k] += y * y
        }
        if (++tick < hop) return
        last[hops++ % 4] = sum / hop
        sum = 0.0
        tick = 0
        val power = (last[0] + last[1] + last[2] + last[3]) / 4
        val loud = -0.691 + dB(power + 1e-12)
        if (hops >= 4 && loud > FLOOR) {
            val bin = floor((loud - FLOOR) * 2).toInt().coerceIn(0, BINS - 1)
            counts[bin]++
            powers[bin] += power
            if (loud > integrated(false).first - 10) {
                for (k in now.indices) sums[k] += now[k] / hop
                bandCount++
            }
        }
        now.fill(0.0)
        plan()
    }

    /** Độ to trung bình của bài, bỏ đoạn lặng. [guess]: tính cả lần nghe trước hoặc mức thường gặp. */
    private fun integrated(guess: Boolean): Pair<Double, Double> {
        var count = counts.sum()
        var sum = powers.sum()
        val gate = if (count > 0) floor((-0.691 + dB(sum / count) - 10 - FLOOR) * 2).toInt() else 0
        for (i in 0 until min(gate, BINS)) {
            count -= counts[i]
            sum -= powers[i]
        }
        if (guess) {
            val weight = known?.let { min(it.count, TRUST) } ?: 100
            count += weight
            sum += weight * 10.0.pow(((known?.loudness ?: GUESS) + 0.691) / 10)
        }
        return (if (count > 0) -0.691 + dB(sum / count) else GUESS) to count
    }

    /** Mỗi dải lệch bao nhiêu dB so với nhạc thường gặp, trung bình bằng 0. */
    private fun balance(guess: Boolean): List<Double> {
        val own = sums.mapIndexed { k, v -> dB(v / max(1, bandCount) + 1e-12) - expected[k] }
        val mean = own.subList(1, min(9, own.size)).average()
        val known = known
        val weight = if (guess) known?.let { min(it.count, TRUST) } ?: 120 else 0
        val part = if (bandCount > 0) bandCount.toDouble() / (bandCount + weight) else 0.0
        return own.mapIndexed { k, v -> (v - mean) * part + if (known != null && guess) known.bands[k] * (1 - part) else 0.0 }
    }

    private fun plan() {
        val plain = tune.original != null
        val shaping = tune.smart && !plain
        val off = balance(true)
        // Dải gần như không có tiếng thì không cố nâng, chỉ thêm ồn.
        val raw = off.map { (-it * 0.5).coerceIn(-4.0, 3.5) * if (it < -14) max(0.0, 1 + (it + 14) / 8) else 1.0 }
        smart.forEachIndexed { k, voice ->
            val edge = k == 0 || bands[k] == TOP
            val want = 0.25 * raw[max(0, k - 1)] + 0.5 * raw[k] + 0.25 * raw[min(raw.lastIndex, k + 1)]
            voice.want = if (shaping) want.coerceIn(if (edge) -2.0 else -4.0, if (edge) 1.5 else 3.5) else 0.0
        }
        low.want = if (shaping) min(6.0, tune.quiet * 0.3) else 0.0
        high.want = if (shaping) min(1.5, tune.quiet * 0.06) else 0.0
        if (coming == null) phones.forEach { it.want = if (plain) 0.0 else it.band.gain }

        val up = min(6.0, 1 - 20 * log10(peak))
        val want = (TARGET - integrated(true).first).coerceIn(-14.0, max(-14.0, up))
        slow = if (fresh) want else slow + (want - slow).coerceIn(-0.2, 0.05)
        fresh = false

        val probe = Biquad()
        val gains = DoubleArray(bands.size) { 1.0 }
        each { v ->
            if (v.want != 0.0) {
                probe.tune(v.band.kind, v.band.hz, v.want, v.band.q, rate)
                for (k in gains.indices) gains[k] *= probe.power(bands[k], rate)
            }
        }
        var flat = 0.0
        var shaped = 0.0
        var most = 0.0
        for (k in gains.indices) {
            val power = 10.0.pow((off[k] + expected[k]) / 10) * weights[k]
            flat += power
            shaped += power * gains[k]
            most = max(most, dB(gains[k]))
        }
        // Trừ phần các dải làm to thêm, để bật tắt không đổi âm lượng.
        goal = tune.original ?: ((if (tune.level) slow else -min(4.0, most / 2)) - dB(shaped / flat))
    }

    private companion object {
        val HZ = listOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
        const val TOP = 16000.0
        const val TARGET = -9.5
        const val BLOCK = 128
        const val FLOOR = -70.0
        const val BINS = 160
        const val GUESS = -10.0
        const val TRUST = 1800
        val FLAT_Q = sqrt(0.5)

        fun dB(power: Double) = 10 * log10(power)

        /** Cân bằng trung bình của nhạc đã phát hành: giảm chừng 5 dB mỗi quãng tám từ 100 Hz tới 4 kHz, trên đó dốc hơn. */
        fun usual(hz: Double): Double {
            fun octaves(a: Double, b: Double) = max(0.0, ln(min(hz, b) / a) / ln(2.0))
            return -8 * max(0.0, ln(50 / hz) / ln(2.0)) - 4.2 * octaves(100.0, 1000.0) - 5.6 * octaves(1000.0, 4000.0) -
                7.4 * octaves(4000.0, 10000.0) - 13 * octaves(10000.0, 1e6)
        }
    }
}
