package com.nghenhac.app.ui.library

import com.nghenhac.app.data.library.Track

/**
 * Một nghệ sĩ và các bài của họ.
 * [isCombo] = trang chung của nhóm nghệ sĩ hát cùng nhau ("A, B & C"), chỉ có trong app.
 */
data class ArtistGroup(
    val name: String,
    val tracks: List<Track>,
    val isCombo: Boolean = false,
)

/** Mỗi người phải có từ ngần này bài trong máy thì bài hát chung mới có trang riêng. */
private const val MIN_SONGS_FOR_COMBO = 3

/** Các cách ghi nhiều nghệ sĩ: "A feat. B", "A (ft. B)", "A & B", "A x B", "A, B", "A / B", "A và B"... */
private val SEPARATORS = Regex(
    "\\s*[(\\[]\\s*(?:featuring|feat|ft)\\.?\\s+" +
        "|\\s+(?:featuring|feat\\.?|ft\\.?|with|và|x|×|&)\\s+" +
        "|\\s*[,、/;]\\s*",
    RegexOption.IGNORE_CASE,
)

/** Tên một nghệ sĩ nhưng có sẵn dấu ngăn bên trong. */
private val SINGLE_NAMES = setOf("ac/dc", "tyler, the creator", "earth, wind & fire")

internal fun splitArtists(raw: String): List<String> {
    if (raw.trim().lowercase() in SINGLE_NAMES) return listOf(raw.trim())
    val parts = raw.split(SEPARATORS)
        .map { part ->
            // "A (feat. B)" tách ra còn dư dấu đóng ngoặc ở cuối B.
            val text = part.trim()
            if (text.endsWith(')') && '(' !in text) text.dropLast(1).trim()
            else if (text.endsWith(']') && '[' !in text) text.dropLast(1).trim()
            else text
        }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
    return parts.ifEmpty { listOf(raw.trim()) }
}

/**
 * Gom bài theo nghệ sĩ. Bài có nhiều nghệ sĩ:
 * - Ai cũng có từ [MIN_SONGS_FOR_COMBO] bài: lập trang chung "A & B", bài vẫn nằm ở trang từng người.
 * - Có người ít bài hơn: bài chỉ nằm ở trang người nhiều bài nhất (bằng nhau thì lấy người ghi trước).
 */
fun List<Track>.toArtists(): List<ArtistGroup> {
    val byText = groupBy { it.artist }
    val names = byText.keys.associateWithTo(HashMap()) { splitArtists(it) }

    // Nhóm nhạc có dấu & trong tên (Simon & Garfunkel): cả cụm có đủ bài mà không ai hát riêng thì giữ nguyên.
    val solo = names.values.filter { it.size == 1 }.mapTo(HashSet()) { it.first().lowercase() }
    names.entries.forEach { entry ->
        val parts = entry.value
        if (parts.size > 1 && byText.getValue(entry.key).size >= MIN_SONGS_FOR_COMBO &&
            parts.none { it.lowercase() in solo }
        ) {
            entry.setValue(listOf(entry.key.trim()))
        }
    }

    val counts = HashMap<String, Int>()
    byText.forEach { (text, tracks) ->
        names.getValue(text).forEach { counts.merge(it.lowercase(), tracks.size, Int::plus) }
    }

    // Cùng một người viết hoa khác nhau: dùng cách viết gặp trước, ưu tiên bài hát riêng.
    val spelling = HashMap<String, String>()
    names.values.sortedBy { it.size }.flatten().forEach { spelling.putIfAbsent(it.lowercase(), it) }

    class Group(val name: String, val isCombo: Boolean) {
        val tracks = ArrayList<Track>()
    }
    val groups = LinkedHashMap<String, Group>()
    forEach { track ->
        val artists = names.getValue(track.artist)
        fun addTo(artist: String) =
            groups.getOrPut(artist.lowercase()) { Group(spelling.getValue(artist.lowercase()), isCombo = false) }.tracks.add(track)

        if (artists.size == 1) {
            addTo(artists.first())
        } else if (artists.all { counts.getValue(it.lowercase()) >= MIN_SONGS_FOR_COMBO }) {
            artists.forEach { addTo(it) }
            // "A & B" và "B & A" là cùng một nhóm.
            val key = "combo:" + artists.map { it.lowercase() }.sorted().joinToString("|")
            groups.getOrPut(key) { Group(comboName(artists.map { spelling.getValue(it.lowercase()) }), isCombo = true) }.tracks.add(track)
        } else {
            addTo(artists.maxBy { counts.getValue(it.lowercase()) })
        }
    }
    return groups.values
        .map { ArtistGroup(it.name, it.tracks, it.isCombo) }
        .sortedBy { it.name.lowercase() }
}

private fun comboName(artists: List<String>): String =
    artists.dropLast(1).joinToString(", ") + " & " + artists.last()
