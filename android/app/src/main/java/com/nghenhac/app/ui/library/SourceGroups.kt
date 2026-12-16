package com.nghenhac.app.ui.library

import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.sorting.KNOWN_VOICES
import com.nghenhac.app.data.sorting.SongSource
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.SourceType
import com.nghenhac.app.data.sorting.VocaloidInfo

class SourceSong(val track: Track, val source: SongSource?, val vocaloid: VocaloidInfo?)

/** Một bộ (Clannad, Steins;Gate...), một giọng hát ảo hoặc một producer, cùng các bài của nó. */
class SourceSeries(
    val id: String,
    val name: String,
    /** Dòng chữ nhỏ dưới tên khi mở trang này. */
    val subtitle: String,
    val parent: SourceParent,
    val songs: List<SourceSong>,
    /** Trang gộp cả anime và visual novel của bộ này, null nếu không có. */
    val combinedId: String? = null,
    /** false = nhóm "Chưa rõ...". */
    val known: Boolean = true,
) {
    val tracks: List<Track> = songs.map { it.track }
    private val byId = songs.associateBy { it.track.id }

    /** "OP · Lia", trang gộp có thêm "Anime" hoặc "VN" ở đầu. Vocaloid: "Hatsune Miku · DECO*27". */
    fun describe(track: Track): String {
        val song = byId[track.id]
        if (parent == SourceParent.VOCALOID) {
            return listOfNotNull(song?.vocaloid?.voices?.joinToString()?.ifEmpty { null }, song?.vocaloid?.producer)
                .joinToString(" · ").ifEmpty { track.artist }
        }
        val source = song?.source
        val type = when (source?.type.takeIf { parent == SourceParent.COMBINED }) {
            null -> null
            SourceType.VISUAL_NOVEL -> "VN"
            else -> source?.type?.label
        }
        return listOfNotNull(type, source?.role?.label, track.artist).joinToString(" · ")
    }
}

/** Các nhóm mẹ trong mục Bộ sưu tập. */
enum class SourceParent(val label: String, val type: SourceType?) {
    ANIME("Nhạc Anime", SourceType.ANIME),
    VISUAL_NOVEL("Nhạc Visual Novel", SourceType.VISUAL_NOVEL),
    VOCALOID("Nhạc Vocaloid", null),
    COMBINED("Bộ có cả anime và VN", null),
    GAME("Nhạc Game", SourceType.GAME),
}

class SourceLibrary(
    private val groups: Map<SourceParent, List<SourceSeries>> = emptyMap(),
    /** Nhạc Vocaloid chia theo producer (chia theo giọng nằm trong [groups]). */
    val producers: List<SourceSeries> = emptyList(),
) {
    private val byId = (groups.values.flatten() + producers).associateBy { it.id }

    /** Tên bộ và tên chung đã có, để chọn nhanh khi sửa tay. */
    val titles: List<String> =
        groups.filterKeys { it.type != null }.values.flatten()
            .filter { it.known }.map { it.name }.distinctBy { it.nameKey() }.sortedBy { it.lowercase() }
    val franchises: List<String> =
        byId.values.flatMap { it.songs }.mapNotNull { it.source?.franchise }
            .distinctBy { it.nameKey() }.sortedBy { it.lowercase() }

    val voices: List<String> =
        (of(SourceParent.VOCALOID).filter { it.known }.map { it.name } + KNOWN_VOICES).distinctBy { it.lowercase() }
    val producerNames: List<String> = producers.filter { it.known }.map { it.name }

    fun of(parent: SourceParent): List<SourceSeries> = groups[parent].orEmpty()

    fun find(id: String): SourceSeries? = byId[id]
}

/** Chỉ giữ chữ và số, bỏ dấu: "Steins;Gate", "STEINS GATE" là một. */
internal fun String.nameKey(): String {
    val text = trim()
    return text.searchKey().filter { it.isLetterOrDigit() }.ifEmpty { text.lowercase() }
}

private val SongSource.seriesName: String? get() = title ?: franchise
private val SongSource.franchiseKey: String? get() = (franchise ?: title)?.nameKey()

/** Chia bài theo nhóm mẹ rồi theo bộ. Không đụng tới file nhạc. */
fun List<SortedTrack>.toSources(): SourceLibrary {
    val songs = map { SourceSong(it.track, it.groups.source, it.groups.vocaloid) }
    val groups = HashMap<SourceParent, List<SourceSeries>>()

    // Bộ có ít nhất một bài anime và một bài visual novel thì có thêm trang gộp.
    val combined = songs
        .filter { it.source?.type == SourceType.ANIME || it.source?.type == SourceType.VISUAL_NOVEL }
        .groupBy { it.source?.franchiseKey }
        .filter { (key, list) -> key != null && list.distinctBy { it.source?.type }.size == 2 }
    groups[SourceParent.COMBINED] = combined.map { (key, list) ->
        SourceSeries(
            id = "COMBINED:$key",
            name = commonName(list.mapNotNull { it.source?.run { franchise ?: title } }),
            subtitle = "Anime và VN",
            parent = SourceParent.COMBINED,
            songs = list.inOrder(),
        )
    }.sortedBy { it.name.lowercase() }

    SourceParent.entries.filter { it.type != null }.forEach { parent ->
        groups[parent] = songs.filter { it.source?.type == parent.type }
            .groupBy { it.source?.seriesName?.nameKey() }
            .map { (key, list) ->
                val link = if (parent == SourceParent.GAME) null
                else list.firstNotNullOfOrNull { song -> song.source?.franchiseKey?.takeIf { it in combined } }
                SourceSeries(
                    id = "${parent.name}:${key.orEmpty()}",
                    name = if (key == null) "Chưa rõ bộ" else commonName(list.mapNotNull { it.source?.seriesName }),
                    subtitle = parent.label,
                    parent = parent,
                    songs = list.inOrder(),
                    combinedId = link?.let { "COMBINED:$it" },
                    known = key != null,
                )
            }
            .unknownLast()
    }

    val vocaloid = songs.filter { it.vocaloid != null }.sortedBy { it.track.title.lowercase() }
    groups[SourceParent.VOCALOID] = vocaloid.byName("VOICE", "Giọng hát ảo", "Chưa rõ giọng") { it.voices }
    val producers = vocaloid.byName("PRODUCER", "Producer", "Chưa rõ producer") { listOfNotNull(it.producer) }
    return SourceLibrary(groups, producers)
}

/** Chia bài Vocaloid theo tên. Bài có nhiều tên thì nằm ở mọi trang của nó. */
private fun List<SourceSong>.byName(
    idPrefix: String,
    subtitle: String,
    unknown: String,
    names: (VocaloidInfo) -> List<String>,
): List<SourceSeries> {
    val spelling = HashMap<String, MutableList<String>>()
    val songs = LinkedHashMap<String, MutableList<SourceSong>>()
    forEach { song ->
        val own = song.vocaloid?.let(names).orEmpty().distinctBy { it.nameKey() }
        own.forEach { name ->
            spelling.getOrPut(name.nameKey()) { ArrayList() } += name
            songs.getOrPut(name.nameKey()) { ArrayList() } += song
        }
        if (own.isEmpty()) songs.getOrPut("") { ArrayList() } += song
    }
    return songs.map { (key, list) ->
        SourceSeries(
            id = "$idPrefix:$key",
            name = spelling[key]?.let(::commonName) ?: unknown,
            subtitle = subtitle,
            parent = SourceParent.VOCALOID,
            songs = list,
            known = key.isNotEmpty(),
        )
    }.unknownLast()
}

private fun List<SourceSeries>.unknownLast() =
    sortedWith(compareBy<SourceSeries> { !it.known }.thenBy { it.name.lowercase() })

/** Cùng một bộ mà viết nhiều kiểu thì lấy kiểu gặp nhiều nhất. */
private fun commonName(names: List<String>): String =
    names.groupingBy { it }.eachCount().maxBy { it.value }.key

/** OP, ED, Insert, OST rồi tới các bài khác. */
private fun List<SourceSong>.inOrder(): List<SourceSong> = sortedWith(
    compareBy<SourceSong> { it.source?.type }
        .thenBy { it.source?.role?.ordinal ?: Int.MAX_VALUE }
        .thenBy { it.track.title.lowercase() },
)
