package com.nghenhac.app.playback.audio

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executor

/** Bộ Spatial Audio có sẵn của máy (Android 13+). Android chỉ dựng âm vòm cho nhạc nhiều kênh, nên app phải gửi 5.1. */
class SystemSpatial(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val _ready = MutableStateFlow(false)

    /** Máy và tai nghe đang nối đều dùng được. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { watch(context.mainExecutor) }
    }

    fun refresh() {
        _ready.value = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runCatching { usable() }.getOrDefault(false)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun watch(executor: Executor) {
        val changed = object : android.media.Spatializer.OnSpatializerStateChangedListener {
            override fun onSpatializerEnabledChanged(spat: android.media.Spatializer, enabled: Boolean) = refresh()

            override fun onSpatializerAvailableChanged(spat: android.media.Spatializer, available: Boolean) = refresh()
        }
        audio?.spatializer?.addOnSpatializerStateChangedListener(executor, changed)
        refresh()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun usable(): Boolean {
        val spatializer = audio?.spatializer ?: return false
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(48000)
            .setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1)
            .build()
        return spatializer.immersiveAudioLevel != android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE &&
            spatializer.isAvailable && spatializer.isEnabled && spatializer.canBeSpatialized(AutoSpatial.MUSIC, format)
    }
}

/**
 * Tách nhạc hai kênh thành 5.1 (trái, phải, giữa, siêu trầm, sau trái, sau phải) cho máy tự dựng vòm.
 * Phần giống nhau ở hai kênh ra loa giữa, phần khác nhau ra phía sau, trễ một chút như tiếng dội trong phòng.
 */
internal class Surround(rate: Int) {
    private val back = FloatArray((rate * 0.017).toInt())
    private val near = (rate * 0.011).toInt()
    private val soft = Biquad().tune(-1, 7000.0, -9.0, 0.7071, rate)
    private var at = 0

    /** [data] có [frames] mẫu hai kênh ở đầu, trả ra sáu kênh cùng chỗ. [amount]: 0..1. */
    fun process(data: FloatArray, frames: Int, amount: Float): FloatArray {
        val out = if (made.size < frames * CHANNELS) FloatArray(frames * CHANNELS).also { made = it } else made
        val wide = 0.4f + 0.5f * amount
        for (i in 0 until frames) {
            val left = data[i * 2]
            val right = data[i * 2 + 1]
            val mid = (left + right) / 2
            val early = back[(at + back.size - near) % back.size]
            val late = back[at]
            back[at] = soft.run(0, ((left - right) / 2).toDouble()).toFloat()
            at = (at + 1) % back.size
            val o = i * CHANNELS
            // Trộn lại về hai kênh thì tiếng giữa vẫn to như cũ.
            out[o] = left - mid * CENTER * HALF
            out[o + 1] = right - mid * CENTER * HALF
            out[o + 2] = mid * CENTER
            out[o + 3] = 0f
            out[o + 4] = early * wide
            out[o + 5] = -late * wide
        }
        return out
    }

    private var made = FloatArray(0)

    companion object {
        const val CHANNELS = 6
        private const val CENTER = 0.6f
        private const val HALF = 0.70710677f
    }
}
