package com.nghenhac.app.ui.library

import com.nghenhac.app.data.library.Track
import java.text.Normalizer
import com.nghenhac.app.data.info.SongMatch
import android.util.LruCache

/** Một album, gom từ các bài cùng album trong máy. */
data class AlbumGroup(
    val id: Long,
    val title: String,
    val artist: String,
    val tracks: List<Track>,
)

fun List<Track>.toAlbums(): List<AlbumGroup> =
    groupBy { it.albumId }
        .map { (id, tracks) ->
            val artists = tracks.map { it.artist }.distinct()
            AlbumGroup(
                id = id,
                title = tracks.first().album,
                artist = if (artists.size == 1) artists.first() else "Nhiều nghệ sĩ",
                tracks = tracks,
            )
        }
        .sortedBy { it.title.lowercase() }

/** Bỏ dấu và viết thường để tìm "son tung" ra "Sơn Tùng". Chữ Hán phồn thể coi như giản thể. */
fun String.searchKey(): String = searchKeys.get(this) ?: Normalizer.normalize(SongMatch.foldHan(this).lowercase(), Normalizer.Form.NFKD)
    .replace(MARKS, "")
    .replace('đ', 'd')
    .also { searchKeys.put(this, it) }

/** Nhớ kết quả để mỗi lần gõ thêm chữ khỏi bỏ dấu lại cả thư viện. */
private val searchKeys = LruCache<String, String>(20_000)
private val MARKS = Regex("\\p{Mn}+")

fun List<Track>.search(query: String): List<Track> {
    val key = query.trim().searchKey()
    if (key.isEmpty()) return emptyList()
    return filter { track ->
        track.title.searchKey().contains(key) ||
            track.artist.searchKey().contains(key) ||
            track.album.searchKey().contains(key) ||
            track.otherNames.any { it.searchKey().contains(key) }
    }
}
