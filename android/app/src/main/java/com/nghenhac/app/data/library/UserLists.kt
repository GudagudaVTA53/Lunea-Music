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
import java.util.UUID

data class Playlist(
    val id: String,
    val name: String,
    /** Mã bài trong máy hoặc bài YouTube. */
    val songs: List<String> = emptyList(),
)

data class Lists(
    val favorites: List<String> = emptyList(),
    /** Tên và ảnh các bài YouTube có trong Yêu thích hoặc playlist. */
    val online: List<PlayedSong> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
)

class UserLists(private val file: File, private val scope: CoroutineScope) {
    private val lock = Mutex()
    private val _lists = MutableStateFlow(Lists())
    val lists: StateFlow<Lists> = _lists.asStateFlow()

    private val loading = scope.launch(Dispatchers.IO) { _lists.value = read() }

    fun toggleFavorite(trackId: Long) = change { it.copy(favorites = it.favorites.toggled(trackId.toString())) }

    fun toggleFavorite(song: PlayedSong) = change { it.copy(favorites = it.favorites.toggled(song.mediaId), online = it.online.with(song)) }

    fun create(name: String, songs: List<String> = emptyList(), online: PlayedSong? = null) = change {
        it.copy(playlists = it.playlists + Playlist(UUID.randomUUID().toString(), name, songs), online = it.online.with(online))
    }

    suspend fun current(): Lists {
        loading.join()
        return _lists.value
    }

    fun addAll(added: List<Pair<String, List<String>>>, online: List<PlayedSong> = emptyList()) = change {
        it.copy(playlists = it.playlists.merged(added), online = it.online + online)
    }

    fun restore(favorites: List<String>, online: Map<String, PlayedSong>, playlists: List<Pair<String, List<String>>>) = change { old ->
        val older = favorites.distinct().filter { it !in old.favorites }.asReversed()
        Lists(older + old.favorites, old.online + online.values, old.playlists.merged(playlists))
    }

    private fun List<PlayedSong>.with(song: PlayedSong?) = if (song == null) this else filter { it.mediaId != song.mediaId } + song

    private fun Lists.tidy(): Lists {
        val used = favorites.toHashSet()
        playlists.forEach { used += it.songs }
        return copy(online = online.filter { it.mediaId in used }.distinctBy { it.mediaId })
    }

    private fun List<Playlist>.merged(added: List<Pair<String, List<String>>>): List<Playlist> {
        val playlists = toMutableList()
        added.forEach { (name, ids) ->
            val at = playlists.indexOfFirst { it.name.equals(name, ignoreCase = true) }
            if (at < 0) playlists += Playlist(UUID.randomUUID().toString(), name, ids)
            else playlists[at] = playlists[at].copy(songs = (playlists[at].songs + ids).distinct())
        }
        return playlists
    }

    fun rename(id: String, name: String) = edit(id) { it.copy(name = name) }

    fun delete(id: String) = change { lists -> lists.copy(playlists = lists.playlists.filter { it.id != id }) }

    fun toggle(id: String, songs: List<String>, online: PlayedSong? = null) = edit(id, online) { list ->
        val all = list.songs.containsAll(songs)
        list.copy(songs = if (all) list.songs - songs.toSet() else (list.songs + songs).distinct())
    }

    private fun edit(id: String, online: PlayedSong? = null, change: (Playlist) -> Playlist) = change { lists ->
        lists.copy(playlists = lists.playlists.map { if (it.id == id) change(it) else it }, online = lists.online.with(online))
    }

    private fun <T> List<T>.toggled(id: T) = if (id in this) this - id else this + id

    private fun change(edit: (Lists) -> Lists) = scope.launch(Dispatchers.IO) {
        loading.join()
        lock.withLock {
            _lists.value = edit(_lists.value).tidy()
            write(_lists.value)
        }
    }

    private fun read(): Lists = try {
        val root = JSONObject(file.readText())
        Lists(
            favorites = root.getJSONArray("favorites").texts(),
            online = root.optJSONArray("online")?.let { list ->
                List(list.length()) { i ->
                    val song = list.getJSONObject(i)
                    PlayedSong(
                        mediaId = song.getString("id"),
                        title = song.optString("title"),
                        artist = song.optString("artist"),
                        artwork = song.optString("artwork").ifEmpty { null },
                        video = song.optBoolean("video"),
                        durationMs = song.optLong("duration"),
                    )
                }
            }.orEmpty(),
            playlists = root.getJSONArray("playlists").let { list ->
                List(list.length()) { i ->
                    val item = list.getJSONObject(i)
                    Playlist(item.getString("id"), item.getString("name"), item.getJSONArray("tracks").texts())
                }
            },
        )
    } catch (_: IOException) {
        Lists()
    } catch (_: JSONException) {
        file.renameTo(File(file.path + ".hong"))
        Lists()
    }

    private fun JSONArray.texts() = List(length()) { getString(it) }

    private fun write(lists: Lists) {
        val root = JSONObject()
            .put("favorites", JSONArray(lists.favorites))
            .put(
                "online",
                JSONArray(
                    lists.online.map {
                        JSONObject().put("id", it.mediaId).put("title", it.title).put("artist", it.artist)
                            .put("artwork", it.artwork).put("video", it.video).put("duration", it.durationMs)
                    },
                ),
            )
            .put(
                "playlists",
                JSONArray(
                    lists.playlists.map { JSONObject().put("id", it.id).put("name", it.name).put("tracks", JSONArray(it.songs)) },
                ),
            )
        try {
            val temp = File(file.path + ".tmp")
            temp.writeText(root.toString())
            temp.renameTo(file)
        } catch (_: IOException) {
        }
    }
}
