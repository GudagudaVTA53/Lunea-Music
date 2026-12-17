package com.nghenhac.app.data.info

import com.nghenhac.app.data.sorting.Language
import java.text.Normalizer
import kotlin.math.abs

/** Bài đang cần tra. Tên gốc đứng trước, rồi tới phiên âm, tựa Việt. Chỉ có chữ và thời lượng, không có đường dẫn file. */
data class SongQuery(
    val titles: List<String>,
    /** Rỗng = chưa biết ai hát. */
    val artists: List<String>,
    val album: String?,
    val durationMs: Long,
    val language: Language? = null,
    val kind: SongKind? = null,
    /** Tên anime, game, phim. */
    val work: String? = null,
    val isrc: String? = null,
) {
    val title: String get() = titles.first()
    val artist: String? get() = artists.firstOrNull()
}

/** Một bài mà nguồn trả về. */
class SongHit(
    val titles: List<String>,
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long? = null,
)

/** So bài trả về với bài trong máy, để không lấy nhầm bài trùng tên. */
object SongMatch {
    /** Từ mức này trở lên mới coi là cùng một bài. */
    const val ENOUGH = 0.6

    /** Đổi chữ Hán phồn thể sang giản thể cho dễ so. Trên máy Android 10+ mới có. */
    var foldHan: (String) -> String = { it }

    private val JUNK = Regex(
        "[(\\[【「『][^()\\[\\]【】「」『』]*(?:official|lyrics?|video|audio|m/?v|hd|4k|vietsub|engsub|kara|lời|full|visuali[sz]er|歌詞|中文字幕|动态歌词|無損|无损)[^()\\[\\]【】「」『』]*[)\\]】」』]",
        RegexOption.IGNORE_CASE,
    )
    private val TAIL = Regex("\\s*[|｜].*$|\\s+(?:official\\s+(?:music\\s+)?(?:video|mv|audio)|lyrics? video|vietsub|engsub)\\b.*$", RegexOption.IGNORE_CASE)
    private val FEAT = Regex("\\s*[(\\[]?\\b(?:feat|ft|featuring)\\b\\.?.*$", RegexOption.IGNORE_CASE)
    private val ARTIST_SPLIT = Regex("\\s*(?:,|;|/|&|、|，|×|\\bx\\b|\\bfeat\\b\\.?|\\bft\\b\\.?|\\bfeaturing\\b|\\bvs\\b\\.?)\\s*", RegexOption.IGNORE_CASE)
    /** iTunes ghi thêm "- Single", "- EP" sau tên đĩa. */
    private val SINGLE = Regex("\\s+-\\s+(?:Single|EP)$", RegexOption.IGNORE_CASE)
    private val TRACK_NUMBER = Regex("^\\d{1,3}\\s*[.\\-_)]\\s*(?=\\D)")

    /** Bỏ phần thừa kiểu "(Official MV)", số thứ tự ở đầu. */
    fun cleanTitle(raw: String): String {
        val text = raw.replace('_', ' ').replace(JUNK, " ").replace(TAIL, "").replace(TRACK_NUMBER, "")
            .replace(Regex("\\s+"), " ").trim()
        return text.ifEmpty { raw.trim() }
    }

    fun splitArtists(raw: String): List<String> =
        raw.split(ARTIST_SPLIT).map { it.trim(' ', '(', ')', '[', ']') }.filter { it.isNotEmpty() }

    /** Chữ thường, không dấu, không dấu câu. */
    fun key(text: String): String =
        Normalizer.normalize(foldHan(text).lowercase(), Normalizer.Form.NFKD)
            .replace(Regex("\\p{Mn}+"), "").replace('đ', 'd')
            .replace(Regex("[^\\p{L}\\p{N}]+"), "")

    /** 0 = khác hẳn, 1 = như nhau. */
    fun similarity(a: String, b: String): Double {
        val x = key(a)
        val y = key(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        val short = minOf(x.length, y.length)
        val long = maxOf(x.length, y.length)
        val wide = !isLatin(x)
        if ((short >= 4 || wide && short >= 2) && (x in y || y in x)) return 0.7 + 0.3 * short / long
        if (short < 2) return 0.0
        val left = x.windowed(2)
        val right = y.windowed(2).toMutableList()
        val same = left.count { right.remove(it) }
        return 2.0 * same / (x.length + y.length - 2)
    }

    /** Mức chắc chắn [hit] đúng là bài cần tìm, 0..1. */
    fun score(query: SongQuery, hit: SongHit): Double {
        val wanted = query.titles.map { it.replace(FEAT, "").ifBlank { it } }
        val found = hit.titles.map { cleanTitle(it).replace(FEAT, "").ifBlank { it } }
        val title = best(wanted, found)
        val artist = if (query.artists.isEmpty() || hit.artists.isEmpty()) null
        else best(query.artists, hit.artists + hit.artists.flatMap(::splitArtists))
        val gap = if (query.durationMs > 0 && hit.durationMs != null && hit.durationMs > 0) abs(query.durationMs - hit.durationMs) else null
        if (gap != null && gap > 15_000) return 0.0
        val close = gap != null && gap <= 3_000
        return when {
            title >= 0.85 && artist != null && artist >= 0.7 -> if (close) 1.0 else if (gap == null) 0.85 else 0.75
            title >= 0.85 && artist == null -> if (close) 0.75 else 0.0
            // Nguồn ghi tên nghệ sĩ hay tên bài bằng chữ khác (Latin và chữ Nhật, Trung).
            title >= 0.85 && close && otherScript(query.artists, hit.artists) -> 0.7
            artist != null && artist >= 0.7 && gap != null && gap <= 2_000 && otherScript(wanted, found) -> 0.65
            title >= 0.6 && artist != null && artist >= 0.7 && close -> 0.7
            else -> 0.0
        }
    }

    /** Ảnh bìa tự gán được: đúng bài và đúng album (bài không ghi album thì thời lượng phải khớp). */
    fun coverIsSure(query: SongQuery, hit: SongHit): Boolean {
        if (query.artists.isEmpty() || score(query, hit) < 0.75) return false
        val album = query.album
        if (album == null) return score(query, hit) >= 1.0
        return hit.album != null && similarity(album.replace(SINGLE, ""), hit.album.replace(SINGLE, "")) >= 0.85
    }

    private fun best(a: List<String>, b: List<String>): Double = a.maxOfOrNull { x -> b.maxOfOrNull { similarity(x, it) } ?: 0.0 } ?: 0.0

    private fun otherScript(a: List<String>, b: List<String>): Boolean =
        a.isNotEmpty() && b.isNotEmpty() && (a.all { isLatin(key(it)) } != b.all { isLatin(key(it)) })

    private fun isLatin(key: String) = key.none { it.code >= 0x370 }
}
