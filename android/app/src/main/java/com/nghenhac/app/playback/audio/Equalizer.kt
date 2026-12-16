package com.nghenhac.app.playback.audio

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import com.nghenhac.app.data.settings.AudioPrefs

class EqPreset(val name: String, val levels: List<Int>)

/** Bộ chỉnh âm có sẵn của máy: mỗi máy có số dải và kiểu chỉnh khác nhau. */
class EqCaps(
    /** Tần số giữa của từng dải, Hz. */
    val bands: List<Int>,
    /** Mức thấp nhất và cao nhất, mB. */
    val range: IntRange,
    val presets: List<EqPreset>,
    val hasBass: Boolean,
)

/** Đọc khả năng của bộ chỉnh âm bằng một phiên âm thanh trống. null = máy không có. */
fun readEqCaps(context: Context): EqCaps? = runCatching {
    val session = checkNotNull(context.getSystemService(AudioManager::class.java)).generateAudioSessionId()
    val eq = Equalizer(0, session)
    try {
        val bands = 0 until eq.numberOfBands
        EqCaps(
            bands = bands.map { eq.getCenterFreq(it.toShort()) / 1000 },
            range = eq.bandLevelRange.let { it[0]..it[1] },
            presets = (0 until eq.numberOfPresets).map { preset ->
                eq.usePreset(preset.toShort())
                EqPreset(eq.getPresetName(preset.toShort()), bands.map { eq.getBandLevel(it.toShort()).toInt() })
            },
            hasBass = runCatching { BassBoost(0, session).run { strengthSupported.also { release() } } }.getOrDefault(false),
        )
    } finally {
        eq.release()
    }
}.getOrNull()

/** Gắn bộ chỉnh âm vào trình phát. Có máy làm lỗi phần này nên mọi lệnh đều bọc lại, hỏng thì nhạc vẫn phát. */
internal class EqEngine {
    private var session = 0
    private var equalizer: Equalizer? = null
    private var bass: BassBoost? = null

    fun apply(audioSession: Int, prefs: AudioPrefs) {
        if (audioSession != session || !prefs.eqActive) release()
        if (!prefs.eqActive || audioSession <= 0) return
        session = audioSession
        runCatching {
            val eq = equalizer ?: Equalizer(0, audioSession).also { equalizer = it }
            val (min, max) = eq.bandLevelRange.map { it.toInt() }
            prefs.eqLevels.take(eq.numberOfBands.toInt()).forEachIndexed { band, level ->
                eq.setBandLevel(band.toShort(), level.coerceIn(min, max).toShort())
            }
            eq.enabled = true
        }
        runCatching {
            if (prefs.bass > 0 || bass != null) {
                val boost = bass ?: BassBoost(0, audioSession).also { bass = it }
                if (boost.strengthSupported) boost.setStrength(prefs.bass.coerceIn(0, 1000).toShort())
                boost.enabled = prefs.bass > 0
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bass?.release() }
        equalizer = null
        bass = null
        session = 0
    }
}
