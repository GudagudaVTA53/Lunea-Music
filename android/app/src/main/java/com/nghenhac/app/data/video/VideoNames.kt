package com.nghenhac.app.data.video

import java.text.Normalizer

/** Tập phim đọc được từ tên file. [series] null = biết số tập nhưng không biết tên phim. */
data class Episode(val series: String?, val season: Int?, val number: Int) {
    /** "Tập 3", "S1 · Tập 3" */
    val label: String get() = listOfNotNull(season?.let { "S$it" }, "Tập $number").joinToString(" · ")
}

/** Đọc tên phim và số tập từ tên file, như "[Nhóm] Frieren - 03 [1080p].mkv". */
object VideoNames {

    fun parse(fileName: String): Episode? {
        val text = plain(fileName)
        for (pattern in PATTERNS) {
            val match = pattern.find(text) ?: continue
            val groups = match.groupValues.drop(1)
            val number = groups.last().toIntOrNull() ?: continue
            // Tên phim thường đứng trước số tập, không có thì lấy phần sau ("Tập 3 - Doraemon").
            val before = text.substring(0, match.range.first)
            val named = if (clean(before).isNotEmpty()) before else text.substring(match.range.last + 1)
            val seasonInName = SEASON.find(named)
            val season = if (groups.size == 2) groups[0].toIntOrNull()
            else seasonInName?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull()
            val series = clean(if (seasonInName != null) named.removeRange(seasonInName.range) else named)
            return Episode(series.ifEmpty { null }, season, number)
        }
        return null
    }

    /**
     * "Doraemon 12" → (Doraemon, 12). Dễ nhầm với phim lẻ ("Iron Man 3"),
     * nên chỉ dùng khi cả thư mục có nhiều file cùng kiểu.
     */
    fun trailingNumber(fileName: String): Pair<String, Int>? {
        val (name, number) = TRAILING.find(clean(plain(fileName)))?.destructured ?: return null
        return name to number.toInt()
    }

    /** Gộp "Attack.on.Titan" và "Attack on Titan" làm một. */
    fun key(series: String): String = series.lowercase().filter { it.isLetterOrDigit() }

    private fun plain(fileName: String): String =
        Normalizer.normalize(fileName.substringBeforeLast('.'), Normalizer.Form.NFC)
            .replace('_', ' ')
            // Dấu chấm thay cho khoảng trắng; giữ dấu chấm giữa hai số (5.1).
            .replace(Regex("(?<!\\d)\\.|\\.(?!\\d)"), " ")

    /** Bỏ tên nhóm dịch, độ phân giải, kiểu nén... */
    private fun clean(text: String): String {
        val noTags = text.replace(BRACKETS, " ")
        val end = QUALITY.find(noTags)?.range?.first ?: noTags.length
        return noTags.substring(0, end).replace(Regex("\\s+"), " ").trim { it in " -–—:|.,~[](【】" }
    }

    private val PATTERNS = listOf(
        "\\bS(\\d{1,2})\\s*E(\\d{1,4})(?!\\d)",
        "\\b(\\d{1,2})x(\\d{2,3})(?!\\d)",
        "(?:\\bE|\\b(?:EP|Episode|Tập|Tap)\\s*[.#-]?\\s*)(\\d{1,4})(?!\\d)",
        "第\\s*(\\d{1,4})\\s*[話话集回]",
        "\\s-\\s(\\d{1,3})(?:v\\d)?(?=\\s|\\[|\\(|$)",
        "\\[(\\d{1,3})(?:v\\d)?]",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    private val SEASON = Regex(
        "(?:\\b(?:Season|Phần|Phan|Mùa)\\s*|\\bS)(\\d{1,2})(?!\\d)|\\b(\\d)(?:st|nd|rd|th) Season",
        RegexOption.IGNORE_CASE,
    )
    private val BRACKETS = Regex("\\[[^\\]]*]|\\([^)]*\\)|【[^】]*】")
    private val QUALITY = Regex(
        "\\b(?:\\d{3,4}p|4k|x26[45]|h\\.?26[45]|hevc|web-?dl|web-?rip|blu-?ray|bd-?rip|hdtv|dvdrip|10bit|aac|vietsub|thuyết minh)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING = Regex("^(.*\\p{L}.*?)\\s*(?:-\\s*)?(?<!\\d)(\\d{1,3})$")
}
