package com.nghenhac.app.data.settings

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.nghenhac.app.playback.audio.ReplayGainMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AudioPrefs(
    /** Gửi thẳng tín hiệu tới DAC USB, hệ thống không trộn, không đổi mẫu (Android 14+). */
    val bitPerfect: Boolean = false,
    /** Giải mã và xuất dạng float để giữ trọn file 24-bit. Tắt thì mọi bài xuống 16-bit. */
    val floatOutput: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
    val replayGain: ReplayGainMode = ReplayGainMode.OFF,
    val eqOn: Boolean = false,
    /** Kiểu chỉnh có sẵn của máy, [CUSTOM] = tự chỉnh. */
    val eqPreset: Int = CUSTOM,
    /** Mức từng dải, đơn vị mB (100 = 1 dB). Trống = chưa chỉnh. */
    val eqLevels: List<Int> = emptyList(),
    /** 0..1000 */
    val bass: Int = 0,
) {
    /** Bit-perfect là không đụng vào tín hiệu, nên EQ và ReplayGain phải nghỉ. */
    val eqActive: Boolean get() = eqOn && !bitPerfect
    val replayGainActive: ReplayGainMode get() = if (bitPerfect) ReplayGainMode.OFF else replayGain
    val floatActive: Boolean get() = floatOutput || bitPerfect

    companion object {
        const val CUSTOM = -1
    }
}

/** Cài đặt âm thanh. Trình phát và các màn hình cùng đọc qua [prefs]. */
class AudioSettings(context: Context) {

    private val store = context.getSharedPreferences("audio_settings", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(load())
    val prefs: StateFlow<AudioPrefs> = _prefs.asStateFlow()

    fun update(change: (AudioPrefs) -> AudioPrefs) {
        val new = change(_prefs.value)
        _prefs.value = new
        store.edit {
            putBoolean("bit_perfect", new.bitPerfect)
            putBoolean("float_output", new.floatOutput)
            putString("replay_gain", new.replayGain.name)
            putBoolean("eq_on", new.eqOn)
            putInt("eq_preset", new.eqPreset)
            putString("eq_levels", new.eqLevels.joinToString(","))
            putInt("bass", new.bass)
        }
    }

    private fun load(): AudioPrefs {
        val default = AudioPrefs()
        return AudioPrefs(
            bitPerfect = store.getBoolean("bit_perfect", default.bitPerfect),
            floatOutput = store.getBoolean("float_output", default.floatOutput),
            replayGain = ReplayGainMode.entries.firstOrNull { it.name == store.getString("replay_gain", null) }
                ?: default.replayGain,
            eqOn = store.getBoolean("eq_on", default.eqOn),
            eqPreset = store.getInt("eq_preset", default.eqPreset),
            eqLevels = store.getString("eq_levels", null).orEmpty().split(',').mapNotNull { it.toIntOrNull() },
            bass = store.getInt("bass", default.bass),
        )
    }
}
