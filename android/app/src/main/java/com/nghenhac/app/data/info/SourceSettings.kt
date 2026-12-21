package com.nghenhac.app.data.info

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.nghenhac.app.data.ai.ApiKeyStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SourceGroup(val label: String) {
    LYRICS("Lời bài hát"),
    INFO("Thông tin và ảnh bìa"),
    SPECIAL("Anime, game, phim"),
    WITH_KEY("Cần khóa riêng"),
    UNOFFICIAL("Không chính thức"),
}

/** Khóa của các trang. [fileName] là nơi cất riêng của từng khóa. */
enum class SourceKey(val label: String, val fileName: String) {
    SPOTIFY_ID("Client ID", "key_spotify_id"),
    SPOTIFY_SECRET("Client Secret", "key_spotify_secret"),
    LASTFM("API key", "key_lastfm"),
    DISCOGS("Token", "key_discogs"),
    GENIUS("Access token", "key_genius"),
}

/** Các trang app biết hỏi. */
enum class SourceId(val label: String, val group: SourceGroup, val defaultOn: Boolean = true, val keys: List<SourceKey> = emptyList()) {
    LRCLIB("LRCLIB", SourceGroup.LYRICS),
    MUSICBRAINZ("MusicBrainz", SourceGroup.INFO),
    ITUNES("iTunes", SourceGroup.INFO),
    DEEZER("Deezer", SourceGroup.INFO),
    AI("AI", SourceGroup.INFO),
    ANIMETHEMES("AnimeThemes", SourceGroup.SPECIAL),
    ANILIST("AniList", SourceGroup.SPECIAL),
    VOCADB("VocaDB", SourceGroup.SPECIAL),
    VNDB("VNDB", SourceGroup.SPECIAL),
    BANGUMI("Bangumi", SourceGroup.SPECIAL),
    WIKIDATA("Wikidata", SourceGroup.SPECIAL),
    SPOTIFY("Spotify", SourceGroup.WITH_KEY, keys = listOf(SourceKey.SPOTIFY_ID, SourceKey.SPOTIFY_SECRET)),
    LASTFM("Last.fm", SourceGroup.WITH_KEY, keys = listOf(SourceKey.LASTFM)),
    DISCOGS("Discogs", SourceGroup.WITH_KEY, keys = listOf(SourceKey.DISCOGS)),
    GENIUS("Genius", SourceGroup.WITH_KEY, keys = listOf(SourceKey.GENIUS)),
    NETEASE("NetEase", SourceGroup.UNOFFICIAL, defaultOn = false),
    QQ("QQ Music", SourceGroup.UNOFFICIAL, defaultOn = false),
    KUGOU("Kugou", SourceGroup.UNOFFICIAL, defaultOn = false),
}

data class SourcePrefs(
    /** Trang người dùng đang bật. Trang cần khóa vẫn phải có khóa mới chạy. */
    val on: Set<SourceId>,
    /** Mở trang Thông tin là tự tìm luôn. */
    val autoSearch: Boolean,
)

/** Bật tắt từng nguồn và cất khóa của các nguồn cần khóa. */
class SourceSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("info_sources", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<SourcePrefs> = _state.asStateFlow()

    val keys: Map<SourceKey, ApiKeyStore> = SourceKey.entries.associateWith { ApiKeyStore(context, it.fileName) }

    fun isOn(id: SourceId): Boolean = id in _state.value.on && hasKeys(id)

    fun hasKeys(id: SourceId): Boolean = id.keys.all { keys.getValue(it).hasKey.value }

    /** Khóa đã giải mã, chỉ dùng ngay lúc gửi yêu cầu. */
    suspend fun key(key: SourceKey): String? = keys.getValue(key).load()

    fun set(id: SourceId, on: Boolean) {
        prefs.edit { putBoolean(id.name, on) }
        _state.value = read()
    }

    fun setAutoSearch(on: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO, on) }
        _state.value = read()
    }

    fun reload() {
        _state.value = read()
    }

    private fun read() = SourcePrefs(
        on = SourceId.entries.filterTo(LinkedHashSet()) { prefs.getBoolean(it.name, it.defaultOn) },
        autoSearch = prefs.getBoolean(KEY_AUTO, false),
    )

    private companion object {
        const val KEY_AUTO = "auto_search"
    }
}
