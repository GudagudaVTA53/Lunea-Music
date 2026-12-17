package com.nghenhac.app.widget

import android.content.Context
import androidx.core.content.edit

/** Thông tin widget cần hiển thị. Lưu lại để vẽ lại widget khi app không chạy. */
data class WidgetState(
    val hasMedia: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
) {
    fun save(context: Context) {
        prefs(context).edit {
            putBoolean(KEY_HAS_MEDIA, hasMedia)
            putString(KEY_TITLE, title)
            putString(KEY_ARTIST, artist)
            putBoolean(KEY_PLAYING, isPlaying)
        }
    }

    companion object {
        private const val FILE = "widget_state"
        private const val KEY_HAS_MEDIA = "has_media"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_PLAYING = "playing"

        fun load(context: Context): WidgetState {
            val p = prefs(context)
            return WidgetState(
                hasMedia = p.getBoolean(KEY_HAS_MEDIA, false),
                title = p.getString(KEY_TITLE, "").orEmpty(),
                artist = p.getString(KEY_ARTIST, "").orEmpty(),
                isPlaying = p.getBoolean(KEY_PLAYING, false),
            )
        }

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }
}
