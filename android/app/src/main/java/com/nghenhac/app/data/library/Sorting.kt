package com.nghenhac.app.data.library

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/** Cách sắp xếp bài hát. */
enum class SongSort(val label: String) {
    /** Thứ tự sẵn có của trang, ví dụ OP, ED trước trong trang một bộ. */
    DEFAULT("Mặc định"),
    NAME_ASC("Tên A-Z"),
    NAME_DESC("Tên Z-A"),
    ARTIST("Nghệ sĩ"),
    ALBUM("Album"),
    NEWEST("Mới thêm"),
    OLDEST("Cũ nhất"),
    DURATION("Thời lượng"),
    MOST_PLAYED("Nghe nhiều"),
    RECENT("Nghe gần đây"),
}

/** Cách sắp xếp danh sách album, nghệ sĩ, album video. */
enum class GroupSort(val label: String) {
    NAME("Tên"),
    COUNT("Số bài"),
    NEWEST("Mới thêm"),
}

/**
 * Xếp theo chữ: đúng thứ tự tiếng Việt (a, ă, â...), và số theo giá trị nên "Tập 2" đứng trước "Tập 10".
 * Trùng ở [by] thứ nhất thì so tiếp các [by] sau.
 */
fun <T> List<T>.sortedByText(vararg by: (T) -> String): List<T> {
    if (size < 2) return this
    val collator = Collator.getInstance(Locale.forLanguageTag("vi"))
    fun key(text: String): CollationKey =
        collator.getCollationKey(text.replace(DIGITS) { it.value.trimStart('0').padStart(DIGIT_WIDTH, '0') })

    class Row(val item: T, val keys: List<CollationKey>)
    return map { item -> Row(item, by.map { key(it(item)) }) }
        .sortedWith { a, b ->
            a.keys.indices.firstNotNullOfOrNull { i -> a.keys[i].compareTo(b.keys[i]).takeIf { it != 0 } } ?: 0
        }
        .map { it.item }
}

/** Sắp xếp danh sách có chứa bài hát. [track] lấy bài từ một phần tử. */
fun <T> List<T>.sortedBySong(sort: SongSort, stats: Map<Long, PlayStats>, track: (T) -> Track): List<T> {
    fun byName() = sortedByText({ track(it).title }, { track(it).artist })
    return when (sort) {
        SongSort.DEFAULT -> this
        SongSort.NAME_ASC -> byName()
        SongSort.NAME_DESC -> byName().reversed()
        SongSort.ARTIST -> sortedByText({ track(it).artist }, { track(it).title })
        SongSort.ALBUM -> sortedByText({ track(it).album }, { track(it).title })
        SongSort.NEWEST -> sortedByDescending { track(it).dateModified }
        SongSort.OLDEST -> sortedBy { track(it).dateModified }
        SongSort.DURATION -> sortedByDescending { track(it).durationMs }
        SongSort.MOST_PLAYED -> byName().sortedByDescending { stats[track(it).id]?.playCount ?: 0 }
        SongSort.RECENT -> byName().sortedByDescending { stats[track(it).id]?.lastPlayedAt ?: 0 }
    }
}

/** Sắp xếp danh sách nhóm (album, nghệ sĩ...). */
fun <T> List<T>.sortedGroups(
    sort: GroupSort,
    name: (T) -> String,
    count: (T) -> Int,
    newest: (T) -> Long,
): List<T> = when (sort) {
    GroupSort.NAME -> sortedByText(name)
    GroupSort.COUNT -> sortedByText(name).sortedByDescending(count)
    GroupSort.NEWEST -> sortedByDescending(newest)
}

private val DIGITS = Regex("\\d+")
private const val DIGIT_WIDTH = 12
