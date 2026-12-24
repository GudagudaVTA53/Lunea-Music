package com.nghenhac.app.playback.audio

import android.content.Context
import android.database.ContentObserver
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.nghenhac.app.data.audio.AutoEq
import com.nghenhac.app.data.audio.PhoneCurve
import com.nghenhac.app.data.settings.AudioSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.log10

/** Đường AutoEQ của tai nghe đang nối, và nút âm lượng đang thấp cỡ nào. */
class PhoneTuner(
    context: Context,
    private val settings: AudioSettings,
    private val spatial: AutoSpatial,
    private val autoEq: AutoEq,
    scope: CoroutineScope,
) {
    data class State(
        /** Tên tai nghe đang nối, trống = đang phát ra loa. */
        val device: String = "",
        val curve: PhoneCurve? = null,
        val failed: Boolean = false,
    )

    private data class Wish(val device: String, val on: Boolean, val picked: String?)

    private val audio = context.getSystemService(AudioManager::class.java)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Thấp hơn mức nghe thường bao nhiêu dB. */
    @Volatile internal var quiet = 0.0
        private set

    init {
        scope.launch(Dispatchers.Default) {
            combine(spatial.headphone, settings.prefs) { device, prefs -> Wish(device, prefs.autoEqActive, prefs.phones[device]) }
                .distinctUntilChanged()
                .collectLatest(::look)
        }
        scope.launch(Dispatchers.Main) { spatial.device.collect { readVolume() } }
        context.contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI,
            true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = readVolume()
            },
        )
    }

    private suspend fun look(wish: Wish) {
        _state.value = State(wish.device)
        if (!wish.on || wish.device.isEmpty() || wish.picked == "") return
        // Mất mạng thì thử lại thưa dần.
        for (wait in RETRIES) {
            try {
                _state.value = State(wish.device, autoEq.find(wish.device, wish.picked))
                return
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = State(wish.device, failed = true)
                delay(wait)
            }
        }
    }

    private fun readVolume() {
        val audio = audio ?: return
        quiet = runCatching {
            val index = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val type = spatial.device.value?.type ?: AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            val dB = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                audio.getStreamVolumeDb(AudioManager.STREAM_MUSIC, index, type).toDouble()
            } else {
                40 * log10(index.coerceAtLeast(1).toDouble() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            }
            below(dB)
        }.getOrDefault(0.0)
    }

    internal companion object {
        private val RETRIES = listOf(15_000L, 60_000L, 300_000L, 900_000L)

        /** Bớt 12 dB so với mức to nhất coi như nghe vừa, không bù. */
        fun below(dB: Double): Double = if (dB.isNaN()) 0.0 else (-dB - 12).coerceIn(0.0, 25.0)
    }
}

/** Nhớ độ to và cân bằng của từng bài đã nghe, lần sau chỉnh đúng ngay từ đầu bài. */
internal class SongMemory(context: Context) {
    private val store = context.getSharedPreferences("learnt", Context.MODE_PRIVATE)

    fun read(id: String): Known? = Known.read(store.getString(id, null))

    fun save(id: String, known: Known) {
        if (id.isEmpty() || (read(id)?.count ?: 0) >= known.count) return
        val edit = store.edit()
        val all = store.all.keys
        if (all.size >= MAX) all.take(MAX / 4).forEach(edit::remove)
        edit.putString(id, known.write()).apply()
    }

    private companion object {
        const val MAX = 4000
    }
}
