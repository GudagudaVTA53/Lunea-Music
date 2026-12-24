package com.nghenhac.app.playback.audio

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Tính toán trên mẫu âm thanh thô. Android luôn lưu mẫu theo little-endian. */
internal object Pcm {

    /** Số byte một mẫu, 0 = định dạng không xử lý. */
    fun bytes(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    /** Nhân mọi mẫu của [source] với [gain], ghi vào [target]. Không đổi vị trí đọc của [source]. */
    fun scale(source: ByteBuffer, target: ByteBuffer, encoding: Int, gain: Float) {
        val input = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        while (input.remaining() >= bytes(encoding)) {
            when (encoding) {
                C.ENCODING_PCM_16BIT -> target.putShort((input.short * gain).roundToInt().coerceIn(-0x8000, 0x7FFF).toShort())
                C.ENCODING_PCM_24BIT -> target.put24((input.get24() * gain).roundToInt().coerceIn(-0x800000, 0x7FFFFF))
                C.ENCODING_PCM_32BIT -> target.putInt(
                    (input.int * gain.toDouble()).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
                )
                else -> target.putFloat(input.float * gain)
            }
        }
    }

    /**
     * Đổi mẫu float sang số nguyên đúng định dạng của DAC. File 16 và 24-bit đi qua float rồi quay lại
     * vẫn đúng từng bit, vì float giữ được trọn 24 bit.
     */
    fun fromFloat(source: ByteBuffer, target: ByteBuffer, encoding: Int) {
        val input = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        while (input.remaining() >= 4) {
            val sample = input.float
            when (encoding) {
                C.ENCODING_PCM_16BIT -> target.putShort((sample * 0x8000).roundToInt().coerceIn(-0x8000, 0x7FFF).toShort())
                C.ENCODING_PCM_24BIT -> target.put24((sample * 0x800000).roundToInt().coerceIn(-0x800000, 0x7FFFFF))
                else -> target.putInt((sample * 2147483648.0).toInt())
            }
        }
    }

    fun from16(source: ByteBuffer, target: ByteBuffer, encoding: Int) {
        val input = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        while (input.remaining() >= 2) {
            val sample = input.short.toInt()
            if (encoding == C.ENCODING_PCM_24BIT) target.put24(sample shl 8) else target.putInt(sample shl 16)
        }
    }

    fun toFloats(source: ByteBuffer, target: FloatArray, encoding: Int): Int {
        val input = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val count = input.remaining() / bytes(encoding)
        for (i in 0 until count) {
            target[i] = when (encoding) {
                C.ENCODING_PCM_16BIT -> input.short / 32768f
                C.ENCODING_PCM_24BIT -> input.get24() / 8388608f
                C.ENCODING_PCM_32BIT -> input.int / 2147483648f
                else -> input.float
            }
        }
        return count
    }

    /** Xuống 16-bit thì thêm dither, nhờ vậy chỗ thật êm không bị rè theo nhạc. */
    fun putFloats(source: FloatArray, count: Int, target: ByteBuffer, encoding: Int, dither: Dither) {
        for (i in 0 until count) {
            val sample = source[i]
            when (encoding) {
                C.ENCODING_PCM_16BIT ->
                    target.putShort((sample * 0x8000 + dither.next()).roundToInt().coerceIn(-0x8000, 0x7FFF).toShort())
                C.ENCODING_PCM_24BIT -> target.put24((sample * 0x800000).roundToInt().coerceIn(-0x800000, 0x7FFFFF))
                C.ENCODING_PCM_32BIT -> target.putInt((sample * 2147483648.0).toInt())
                else -> target.putFloat(sample)
            }
        }
    }

    private fun ByteBuffer.get24(): Int =
        (get().toInt() and 0xFF) or ((get().toInt() and 0xFF) shl 8) or (get().toInt() shl 16)

    private fun ByteBuffer.put24(value: Int) {
        put(value.toByte())
        put((value shr 8).toByte())
        put((value shr 16).toByte())
    }
}

/** Nhiễu tam giác rất nhỏ, tối đa một nấc 16-bit. */
internal class Dither {
    private var seed = 0x1F123BB5

    fun next(): Float = (random() - random()) * STEP

    private fun random(): Int {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return seed ushr 8
    }

    private companion object {
        const val STEP = 1f / (1 shl 24)
    }
}

/** Vùng nhớ dùng lại giữa các lần, chỉ xin thêm khi thiếu. */
internal class PcmBuffer {
    private var buffer: ByteBuffer = ByteBuffer.allocateDirect(0)

    fun cleared(size: Int): ByteBuffer {
        if (buffer.capacity() < size) buffer = ByteBuffer.allocateDirect(size)
        buffer.clear()
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        return buffer
    }
}
