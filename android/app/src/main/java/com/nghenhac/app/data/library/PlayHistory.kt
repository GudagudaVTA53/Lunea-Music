package com.nghenhac.app.data.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Một bài đã nghe, trong máy hoặc YouTube. Giữ cả tên và ảnh vì bài YouTube không có trong thư viện. */
data class PlayedSong(
    val mediaId: String,
    val title: String,
    val artist: String,
    val artwork: String? = null,
    val video: Boolean = false,
    val durationMs: Long = 0,
)

/** Các bài nghe gần đây, mới nhất đứng trước, mỗi bài một dòng. Chỉ lưu trên máy. */
class PlayHistory(private val file: File, private val scope: CoroutineScope) {
    private val lock = Mutex()
    private val _songs = MutableStateFlow<List<PlayedSong>>(emptyList())
    val songs: StateFlow<List<PlayedSong>> = _songs.asStateFlow()

    private val loading = scope.launch(Dispatchers.IO) { _songs.value = read() }

    fun add(song: PlayedSong) = change { old -> (listOf(song) + old.filter { it.mediaId != song.mediaId }).take(MAX) }

    fun clear() = change { emptyList() }

    suspend fun current(): List<PlayedSong> {
        loading.join()
        return _songs.value
    }

    fun restore(songs: List<PlayedSong>) = change { old -> (old + songs).distinctBy { it.mediaId }.take(MAX) }

    private fun change(edit: (List<PlayedSong>) -> List<PlayedSong>) = scope.launch(Dispatchers.IO) {
        loading.join()
        lock.withLock {
            _songs.value = edit(_songs.value)
            write(_songs.value)
        }
    }

    private fun read(): List<PlayedSong> = try {
        val list = JSONArray(file.readText())
        List(list.length()) { i ->
            val song = list.getJSONObject(i)
            PlayedSong(
                mediaId = song.getString("id"),
                title = song.optString("title"),
                artist = song.optString("artist"),
                artwork = song.optString("artwork").ifEmpty { null },
                video = song.optBoolean("video"),
            )
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }

    private fun write(songs: List<PlayedSong>) {
        val list = JSONArray(
            songs.map {
                JSONObject().put("id", it.mediaId).put("title", it.title).put("artist", it.artist)
                    .put("artwork", it.artwork).put("video", it.video)
            },
        )
        try {
            val temp = File(file.path + ".tmp")
            temp.writeText(list.toString())
            temp.renameTo(file)
        } catch (_: IOException) {
            // Máy hết chỗ thì thôi, danh sách vẫn còn tới khi tắt app.
        }
    }

    private companion object {
        const val MAX = 200
    }
}
