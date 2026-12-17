package com.nghenhac.app.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Cách xử lý khi app khác (game, video...) phát tiếng. */
enum class OtherAppAudioMode {
    /** Mặc định: hai bên cùng kêu, nhạc không dừng. */
    PLAY_ALONGSIDE,

    /** Nhạc nhỏ lại trong lúc app khác phát tiếng. */
    LOWER_VOLUME,

    /** Nhạc tạm dừng (dùng audio focus chuẩn của Android). */
    PAUSE,
}

/**
 * Cài đặt phát nhạc, lưu bằng SharedPreferences.
 * Service phát nhạc và màn hình cài đặt cùng đọc ghi qua lớp này.
 */
class PlaybackSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var otherAppAudioMode: OtherAppAudioMode
        get() = prefs.getString(KEY_OTHER_APP_MODE, null)
            ?.let { name -> OtherAppAudioMode.entries.firstOrNull { it.name == name } }
            ?: OtherAppAudioMode.PLAY_ALONGSIDE
        set(value) = prefs.edit { putString(KEY_OTHER_APP_MODE, value.name) }

    /** Dừng cả khi gọi qua app (Zalo, Messenger...), không chỉ cuộc gọi SIM. */
    var pauseForAppCalls: Boolean
        get() = prefs.getBoolean(KEY_PAUSE_FOR_APP_CALLS, true)
        set(value) = prefs.edit { putBoolean(KEY_PAUSE_FOR_APP_CALLS, value) }

    /** Phát ra mỗi khi một cài đặt thay đổi (giá trị là tên khóa). */
    fun changes(): Flow<String> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != null) trySend(key)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    companion object {
        private const val FILE_NAME = "playback_settings"
        const val KEY_OTHER_APP_MODE = "other_app_audio_mode"
        const val KEY_PAUSE_FOR_APP_CALLS = "pause_for_app_calls"
    }
}
