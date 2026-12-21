package com.nghenhac.app.playback.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal class Fft(val size: Int) {
    private val cos = DoubleArray(size / 2) { cos(2 * PI * it / size) }
    private val sin = DoubleArray(size / 2) { sin(2 * PI * it / size) }
    private val fastCos = FloatArray(size / 2) { cos[it].toFloat() }
    private val fastSin = FloatArray(size / 2) { sin[it].toFloat() }
    private val order = IntArray(size).also {
        for (i in 1 until size) it[i] = (it[i shr 1] shr 1) or (if (i and 1 == 1) size shr 1 else 0)
    }

    fun run(re: DoubleArray, im: DoubleArray, back: Boolean = false) {
        for (i in 0 until size) {
            val j = order[i]
            if (j <= i) continue
            re[i] = re[j].also { re[j] = re[i] }
            im[i] = im[j].also { im[j] = im[i] }
        }
        val way = if (back) 1 else -1
        var half = 1
        while (half < size) {
            val step = size / (2 * half)
            var from = 0
            while (from < size) {
                for (k in 0 until half) {
                    val c = cos[k * step]
                    val s = way * sin[k * step]
                    val p = from + k
                    val q = p + half
                    val x = re[q] * c - im[q] * s
                    val y = re[q] * s + im[q] * c
                    re[q] = re[p] - x
                    im[q] = im[p] - y
                    re[p] += x
                    im[p] += y
                }
                from += 2 * half
            }
            half *= 2
        }
        if (back) for (i in 0 until size) {
            re[i] /= size
            im[i] /= size
        }
    }

    fun run(re: FloatArray, im: FloatArray, back: Boolean = false) {
        for (i in 0 until size) {
            val j = order[i]
            if (j <= i) continue
            re[i] = re[j].also { re[j] = re[i] }
            im[i] = im[j].also { im[j] = im[i] }
        }
        val way = if (back) 1f else -1f
        var half = 1
        while (half < size) {
            val step = size / (2 * half)
            var from = 0
            while (from < size) {
                for (k in 0 until half) {
                    val c = fastCos[k * step]
                    val s = way * fastSin[k * step]
                    val p = from + k
                    val q = p + half
                    val x = re[q] * c - im[q] * s
                    val y = re[q] * s + im[q] * c
                    re[q] = re[p] - x
                    im[q] = im[p] - y
                    re[p] += x
                    im[p] += y
                }
                from += 2 * half
            }
            half *= 2
        }
        if (back) for (i in 0 until size) {
            re[i] /= size
            im[i] /= size
        }
    }
}
