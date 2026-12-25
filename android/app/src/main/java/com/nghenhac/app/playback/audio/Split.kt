package com.nghenhac.app.playback.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tách bài hát theo việc mỗi tần số giống hay khác nhau ở hai kênh: giọng hát và những gì ở giữa,
 * tiếng vang và những tiếng hai bên không liên quan nhau. Phần còn lại là nhạc cụ hai bên,
 * nên các phần cộng lại luôn đúng bằng bài gốc. Phải giống App/src/core/space/split.ts của bản PC.
 */
internal class Split(rate: Int, private val block: Int) {
    val center = FloatArray(block)
    val air = List(2) { FloatArray(block) }
    private val n = block * OVERLAP
    private val half = n / 2
    private val fft = Fft(n)
    private val window = DoubleArray(n) { sin(PI * (it + 0.5) / n) }
    private val past = List(2) { FloatArray(n) }
    private val sums = List(3) { FloatArray(n) }
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val cr = FloatArray(n)
    private val ci = FloatArray(n)
    private val pll = FloatArray(half + 1)
    private val prr = FloatArray(half + 1)
    private val plr = FloatArray(half + 1)
    private val pli = FloatArray(half + 1)
    private val hits = FloatArray(half + 1)
    private val ta = DoubleArray(half + 2)
    private val tb = DoubleArray(half + 2)
    private val tc = DoubleArray(half + 2)
    private val td = DoubleArray(half + 2)
    private val fresh = 1 - exp(-block / (MEMORY_SECONDS * rate))

    fun reset() {
        (past + sums + listOf(pll, prr, plr, pli, center) + air).forEach { it.fill(0f) }
    }

    /** Nhận một khối của mỗi kênh, bắt đầu từ mẫu [from]. */
    fun turn(left: FloatArray, right: FloatArray, from: Int) {
        for (c in 0 until 2) {
            past[c].copyInto(past[c], 0, block, n)
            (if (c == 0) left else right).copyInto(past[c], n - block, from, from + block)
        }
        for (i in 0 until n) {
            re[i] = (past[0][i] * window[i]).toFloat()
            im[i] = (past[1][i] * window[i]).toFloat()
        }
        fft.run(re, im)
        listen()
        part()
        fft.run(re, im, true)
        fft.run(cr, ci, true)
        gather(cr, sums[0], center)
        gather(re, sums[1], air[0])
        gather(im, sums[2], air[1])
    }

    private fun listen() {
        for (k in 0..half) {
            val j = (n - k) and (n - 1)
            val lr = (re[k].toDouble() + re[j]) / 2
            val li = (im[k].toDouble() - im[j]) / 2
            val rr = (im[k].toDouble() + im[j]) / 2
            val ri = (re[j].toDouble() - re[k]) / 2
            val l = lr * lr + li * li
            val r = rr * rr + ri * ri
            // Có tiếng gõ thì quên phần cũ, để trống được đặt theo chính nó chứ không theo tiếng trước đó.
            val hit = l + r > (pll[k].toDouble() + prr[k]) * HIT
            val part = if (hit) 0.6 else fresh
            hits[k] = if (hit) 0.3f else 1f
            pll[k] = (pll[k] + (l - pll[k]) * part).toFloat()
            prr[k] = (prr[k] + (r - prr[k]) * part).toFloat()
            plr[k] = (plr[k] + (lr * rr + li * ri - plr[k]) * part).toFloat()
            pli[k] = (pli[k] + (li * rr - lr * ri - pli[k]) * part).toFloat()
            ta[k + 1] = ta[k] + pll[k]
            tb[k + 1] = tb[k] + prr[k]
            tc[k + 1] = tc[k] + plr[k]
            td[k + 1] = td[k] + pli[k]
        }
    }

    private fun part() {
        for (k in 0..half) {
            val j = (n - k) and (n - 1)
            val lr = (re[k].toDouble() + re[j]) / 2
            val li = (im[k].toDouble() - im[j]) / 2
            val rr = (im[k].toDouble() + im[j]) / 2
            val ri = (re[j].toDouble() - re[k]) / 2
            val all = pll[k].toDouble() + prr[k] + TINY
            val same = max(0.0, (all - 2.0 * plr[k]) / (all + 2.0 * plr[k] + TINY))
            val middle = if (same < 1) 1 - sqrt(same) else 0.0
            // Tính chung với các tần số cạnh bên, chỉ vài khoảnh khắc thì tiếng vang trông giống nhau hơn thực tế.
            val low = max(0, k - REACH)
            val top = min(half, k + REACH) + 1
            val a = ta[top] - ta[low]
            val b = tb[top] - tb[low]
            val c = tc[top] - tc[low]
            val d = td[top] - td[low]
            val loose = 1 - sqrt((a - b) * (a - b) + 4 * (c * c + d * d)) / (a + b + TINY)
            val airy = AIR * (loose * 1.6 - 0.15).coerceIn(0.0, 1.0) * hits[k]
            val mr = middle * (lr + rr) / 2
            val mi = middle * (li + ri) / 2
            val al = (lr - mr) * airy
            val am = (li - mi) * airy
            val ar = (rr - mr) * airy
            val an = (ri - mi) * airy
            cr[k] = mr.toFloat()
            ci[k] = mi.toFloat()
            // Hai kênh vang đi chung một phép biến đổi: trái ở phần thực, phải ở phần ảo.
            re[k] = (al - an).toFloat()
            im[k] = (am + ar).toFloat()
            if (k in 1 until half) {
                cr[j] = mr.toFloat()
                ci[j] = (-mi).toFloat()
                re[j] = (al + an).toFloat()
                im[j] = (ar - am).toFloat()
            }
        }
    }

    private fun gather(from: FloatArray, sum: FloatArray, out: FloatArray) {
        for (i in 0 until n) sum[i] = (sum[i] + from[i] * window[i] * 2 / OVERLAP).toFloat()
        sum.copyInto(out, 0, 0, block)
        sum.copyInto(sum, 0, block, n)
        sum.fill(0f, n - block)
    }

    companion object {
        private const val OVERLAP = 4

        /** Các phần ra trễ bấy nhiêu khối. */
        const val LATE = OVERLAP - 1
        private const val MEMORY_SECONDS = 0.07
        private const val AIR = 0.9
        private const val HIT = 4
        private const val REACH = 3
        private const val TINY = 1e-12
    }
}
