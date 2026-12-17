package com.nghenhac.app.data.library

import com.nghenhac.app.data.sorting.TrackLabel

/** Tên hiện trên màn hình của một bài. File nhạc gốc không bị sửa. */
data class DisplayNames(
    val title: String,
    val artist: String,
    /** Tên trước khi phiên âm (chữ Nhật, Trung, Hàn...). Trùng [title] nếu không phiên âm. */
    val originalTitle: String,
    val originalArtist: String,
)

/**
 * Tính tên hiện ra từ tên trong file ([title], [artist]) và nhãn đã duyệt.
 * @param translate bật "phiên âm + tựa Việt": 打上花火 → "Uchiage Hanabi - Pháo hoa rực trời".
 */
fun displayNames(title: String, artist: String, label: TrackLabel?, translate: Boolean): DisplayNames {
    val originalTitle = label?.titleFixed ?: title
    val originalArtist = label?.artistFixed ?: artist
    val romanized = label?.titleRomanized.takeIf { translate }
    return DisplayNames(
        title = if (romanized == null) originalTitle else listOfNotNull(romanized, label?.titleVi).joinToString(" - "),
        artist = label?.artistRomanized.takeIf { translate } ?: originalArtist,
        originalTitle = originalTitle,
        originalArtist = originalArtist,
    )
}

/** Có chữ không thuộc bảng Latin (Nhật, Trung, Hàn, Nga, Thái...). Tiếng Việt có dấu vẫn là Latin. */
fun String.hasNonLatinLetters(): Boolean = codePoints().anyMatch { c ->
    Character.isLetter(c) && when (Character.UnicodeScript.of(c)) {
        Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> false
        else -> true
    }
}
