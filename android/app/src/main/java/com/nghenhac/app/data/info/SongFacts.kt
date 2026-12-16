package com.nghenhac.app.data.info

import com.nghenhac.app.data.sorting.Language

/** Bài thuộc loại nào. Dùng để chọn trang cần tra. */
enum class SongKind(val label: String) {
    ANIME("Anime"),
    GAME("Game"),
    VISUAL_NOVEL("Visual novel"),
    XIANXIA("Tiên hiệp"),
    WUXIA("Kiếm hiệp"),
    COSTUME("Cổ trang"),
    FILM("Phim"),
    VOCALOID("Vocaloid"),
    OTHER("Bài thường"),
}

/** Các mục trong trang Thông tin, theo thứ tự hiện ra. */
enum class InfoField(val label: String) {
    ORIGINAL_TITLE("Tên gốc"),
    LATIN_TITLE("Phiên âm"),
    VIETNAMESE_TITLE("Tựa Việt"),
    OTHER_TITLES("Tên khác"),
    SINGER("Ca sĩ"),
    COMPOSER("Nhạc"),
    LYRICIST("Lời"),
    ARRANGER("Hòa âm"),
    LANGUAGE("Ngôn ngữ"),
    KIND("Thuộc"),
    WORK("Tên bộ"),
    WORK_NAMES("Tên khác của bộ"),
    ROLE("Dùng làm"),
    ALBUM("Album"),
    TRACK_NUMBER("Số bài"),
    YEAR("Năm"),
    GENRE("Thể loại"),
    LABEL("Hãng"),
    ISRC("ISRC"),
}

/** Các tên dùng để tìm bài trong app. */
val SEARCHABLE_FIELDS = setOf(
    InfoField.ORIGINAL_TITLE, InfoField.LATIN_TITLE, InfoField.VIETNAMESE_TITLE, InfoField.OTHER_TITLES,
    InfoField.SINGER, InfoField.WORK, InfoField.WORK_NAMES,
)

/** Một thông tin và nơi lấy được. */
data class Finding(val field: InfoField, val value: String, val source: String)

/** Ảnh tìm được. [sure] = khớp cả album nên tự gán được. */
data class CoverFound(val url: String, val source: String, val sure: Boolean)

data class WebLink(val title: String, val url: String)

/** Kết quả của một nguồn. */
class SourceFind(
    val findings: List<Finding> = emptyList(),
    val covers: List<CoverFound> = emptyList(),
    val links: List<WebLink> = emptyList(),
) {
    val isEmpty: Boolean get() = findings.isEmpty() && covers.isEmpty()
}

/** Gom kết quả của một nguồn, bỏ mục trống và trùng. */
internal class FindBuilder(private val source: String) {
    private val findings = LinkedHashSet<Finding>()
    private val covers = ArrayList<CoverFound>()
    private val links = ArrayList<WebLink>()

    fun add(field: InfoField, value: String?) {
        val text = value?.replace(WHITE, " ")?.trim()?.take(300)
        if (!text.isNullOrEmpty() && text != "null") findings += Finding(field, text, source)
    }

    fun addAll(field: InfoField, values: Iterable<String?>) =
        add(field, values.mapNotNull { it?.trim()?.takeIf { v -> v.isNotEmpty() } }.distinct().take(12).joinToString(", "))

    fun cover(url: String?, sure: Boolean) {
        if (!url.isNullOrBlank() && url != "null") covers += CoverFound(url.replaceFirst("http://", "https://"), source, sure)
    }

    fun link(title: String, url: String?) {
        if (url != null && url.startsWith("http")) links += WebLink(title, url)
    }

    fun build() = SourceFind(findings.toList(), covers.distinctBy { it.url }, links.distinctBy { it.url })

    private companion object {
        val WHITE = Regex("\\s+")
    }
}

/** Tên ngôn ngữ đọc lên cho người nghe, khác nhãn nhóm "Nhạc Nhật". */
val Language.spoken: String
    get() = when (this) {
        Language.VIETNAMESE -> "Tiếng Việt"
        Language.JAPANESE -> "Tiếng Nhật"
        Language.CHINESE -> "Tiếng Trung"
        Language.KOREAN -> "Tiếng Hàn"
        Language.ENGLISH -> "Tiếng Anh / Âu Mỹ"
        Language.INSTRUMENTAL -> "Không lời"
    }

/** Mã ngôn ngữ của các trang (jpn, zho...) sang tên tiếng Việt. */
internal fun languageName(code: String?): String? = when (code?.lowercase()) {
    "jpn", "ja", "japanese" -> "Tiếng Nhật"
    "zho", "cmn", "yue", "zh", "chinese" -> "Tiếng Trung"
    "kor", "ko" -> "Tiếng Hàn"
    "vie", "vi" -> "Tiếng Việt"
    "eng", "en", "english" -> "Tiếng Anh"
    "zxx" -> "Không lời"
    "fra" -> "Tiếng Pháp"
    "spa" -> "Tiếng Tây Ban Nha"
    "lat" -> "Tiếng Latinh"
    else -> null
}
