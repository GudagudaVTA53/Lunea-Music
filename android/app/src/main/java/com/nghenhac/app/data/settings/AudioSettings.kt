package com.nghenhac.app.data.settings

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.nghenhac.app.playback.audio.Eq
import com.nghenhac.app.playback.audio.ReplayGainMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

enum class SpatialMode(val label: String) {
    OFF("Tắt"), AUTO("Auto"), WIDE("Wide"), PANORAMA("Panorama"), ORBIT("8D Audio")
}

data class AudioPrefs(
    /** Gửi thẳng tín hiệu tới DAC USB, hệ thống không trộn, không đổi mẫu (Android 14+). */
    val bitPerfect: Boolean = false,
    /** Giải mã và xuất dạng float để giữ trọn file 24-bit. Tắt thì mọi bài xuống 16-bit. */
    val floatOutput: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
    val replayGain: ReplayGainMode = ReplayGainMode.OFF,
    val eqOn: Boolean = false,

    /** Mức từng dải, đơn vị mB (100 = 1 dB). Trống = chưa chỉnh. */
    val eqLevels: List<Int> = emptyList(),
    /** 0..1000, 1000 = 10 dB */
    val bass: Int = 0,
    val speed: Float = 1f,
    val semitones: Int = 0,
    val spatial: SpatialMode = SpatialMode.AUTO,
    val spatialDepth: Int = 60,
    /** Để bộ Spatial Audio của máy dựng âm vòm, thay cho [spatial]. */
    val systemSpatial: Boolean = false,
    /** Tự cân lại trầm, giữa, cao theo từng bài và bù trầm khi nghe nhỏ. */
    val smartEq: Boolean = true,
    /** Các bài to đều nhau. */
    val leveler: Boolean = true,
    /** Trầm và nhịp mạnh hơn, giọng hát rõ hơn, to hơn. */
    val punch: Boolean = true,
    /** Chỉnh theo số đo của đúng tai nghe đang nối. */
    val autoEq: Boolean = true,
    /** Tên thiết bị → tai nghe chọn tay, "" = không dùng cho thiết bị đó. */
    val phones: Map<String, String> = emptyMap(),
    val crossfadeSeconds: Int = 0,
) {
    val speedActive: Float get() = if (bitPerfect) 1f else speed
    val pitchActive: Float get() = if (bitPerfect) 1f else 2.0.pow(semitones / 12.0).toFloat()
    val spatialActive: SpatialMode get() = if (bitPerfect || systemSpatial) SpatialMode.OFF else spatial
    val systemSpatialActive: Boolean get() = systemSpatial && !bitPerfect
    val smartActive: Boolean get() = smartEq && !bitPerfect
    val levelerActive: Boolean get() = leveler && !bitPerfect
    val punchActive: Boolean get() = punch && !bitPerfect
    val autoEqActive: Boolean get() = autoEq && !bitPerfect
    val crossfadeActive: Int get() = if (bitPerfect) 0 else crossfadeSeconds

    /** Bit-perfect là không đụng vào tín hiệu, nên EQ và ReplayGain phải nghỉ. */
    val eqActive: Boolean get() = eqOn && !bitPerfect
    val replayGainActive: ReplayGainMode get() = if (bitPerfect) ReplayGainMode.OFF else replayGain
    val floatActive: Boolean get() = floatOutput || bitPerfect
}

/** Cài đặt âm thanh. Trình phát và các màn hình cùng đọc qua [prefs]. */
class AudioSettings(context: Context) {

    private val store = context.getSharedPreferences("audio_settings", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(load())
    val prefs: StateFlow<AudioPrefs> = _prefs.asStateFlow()

    fun reload() {
        _prefs.value = load()
    }

    fun update(change: (AudioPrefs) -> AudioPrefs) {
        val new = change(_prefs.value)
        _prefs.value = new
        store.edit {
            putBoolean("bit_perfect", new.bitPerfect)
            putBoolean("float_output", new.floatOutput)
            putString("replay_gain", new.replayGain.name)
            putBoolean("eq_on", new.eqOn)

            putString("eq_levels", new.eqLevels.joinToString(","))
            putInt("bass", new.bass)
            putFloat("speed", new.speed)
            putInt("semitones", new.semitones)
            putString("spatial", new.spatial.name)
            putInt("spatial_depth", new.spatialDepth)
            putBoolean("system_spatial", new.systemSpatial)
            putBoolean("smart_eq", new.smartEq)
            putBoolean("leveler", new.leveler)
            putBoolean("punch", new.punch)
            putBoolean("auto_eq", new.autoEq)
            putString("phones", JSONObject(new.phones).toString())
            putInt("crossfade", new.crossfadeSeconds)
        }
    }

    /** Bản cũ dùng bộ chỉnh âm của máy, thường có 5 dải. Đổi sang 10 dải bằng cách nối thẳng giữa các dải cũ. */
    private fun tenBands(saved: List<Int>): List<Int> {
        if (saved.size != OLD_BANDS.size) return if (saved.size == Eq.BANDS.size) saved else emptyList()
        return Eq.BANDS.map { hz ->
            val above = OLD_BANDS.indexOfFirst { it >= hz }
            val level = when {
                above < 0 -> saved.last().toDouble()
                above == 0 -> saved.first().toDouble()
                else -> {
                    val part = ln(hz.toDouble() / OLD_BANDS[above - 1]) / ln(OLD_BANDS[above].toDouble() / OLD_BANDS[above - 1])
                    saved[above - 1] + (saved[above] - saved[above - 1]) * part
                }
            }
            ((level / 100).roundToInt() * 100).coerceIn(-Eq.LIMIT * 100, Eq.LIMIT * 100)
        }
    }

    private companion object {
        val OLD_BANDS = listOf(60, 230, 910, 3600, 14000)
    }

    private fun load(): AudioPrefs {
        val default = AudioPrefs()
        return AudioPrefs(
            bitPerfect = store.getBoolean("bit_perfect", default.bitPerfect),
            floatOutput = store.getBoolean("float_output", default.floatOutput),
            replayGain = ReplayGainMode.entries.firstOrNull { it.name == store.getString("replay_gain", null) }
                ?: default.replayGain,
            eqOn = store.getBoolean("eq_on", default.eqOn),
            eqLevels = tenBands(store.getString("eq_levels", null).orEmpty().split(',').mapNotNull { it.toIntOrNull() }),
            bass = store.getInt("bass", default.bass),
            speed = store.getFloat("speed", default.speed).coerceIn(0.5f, 2f),
            semitones = store.getInt("semitones", default.semitones).coerceIn(-12, 12),
            spatial = SpatialMode.entries.firstOrNull { it.name == store.getString("spatial", null) } ?: default.spatial,
            spatialDepth = store.getInt("spatial_depth", default.spatialDepth).coerceIn(10, 100),
            systemSpatial = store.getBoolean("system_spatial", default.systemSpatial),
            smartEq = store.getBoolean("smart_eq", default.smartEq),
            leveler = store.getBoolean("leveler", default.leveler),
            punch = store.getBoolean("punch", default.punch),
            autoEq = store.getBoolean("auto_eq", default.autoEq),
            phones = runCatching {
                val all = JSONObject(store.getString("phones", null) ?: "{}")
                all.keys().asSequence().associateWith { all.getString(it) }
            }.getOrDefault(emptyMap()),
            crossfadeSeconds = store.getInt("crossfade", default.crossfadeSeconds).coerceIn(0, 12),
        )
    }
}
