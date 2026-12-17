package com.nghenhac.app.data.info

import com.nghenhac.app.data.library.hasNonLatinLetters
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.SourceType

const val YOUR_EDIT = "Bạn sửa"
const val FROM_AI = "AI"

/** Một dòng ở trang Thông tin. [others] là giá trị khác mà nguồn khác đưa ra, để người dùng chọn. */
data class InfoLine(val field: InfoField, val value: String, val source: String, val others: List<Finding>, val edited: Boolean)

/** Các mục gom tên từ mọi nguồn lại, không coi là trái nhau. */
private val COLLECTED = setOf(InfoField.OTHER_TITLES, InfoField.WORK_NAMES)

/** Thứ tự tin: người dùng sửa, tag trong file, các trang chuyên, cuối cùng là AI. */
private fun rank(source: String) = when {
    source == YOUR_EDIT -> 0
    source == FileReader.SOURCE -> 1
    source.startsWith(FROM_AI) -> 3
    else -> 2
}

fun infoLines(file: List<Finding>, known: List<Finding>, info: TrackInfo?): List<InfoLine> {
    val all = (known + file + info?.found.orEmpty()).sortedBy { rank(it.source) }.groupBy { it.field }
    return InfoField.entries.mapNotNull { field ->
        val found = all[field].orEmpty().let { list ->
            // Tên gốc thì bản chữ Nhật, Trung, Hàn đứng trước bản Latin.
            if (field == InfoField.ORIGINAL_TITLE) list.sortedByDescending { it.value.hasNonLatinLetters() } else list
        }
        val edit = info?.edited?.get(field)
        when {
            edit != null -> InfoLine(field, edit, YOUR_EDIT, different(edit, found), edited = true)
            found.isEmpty() -> null
            field in COLLECTED -> {
                val names = found.flatMap { it.value.split(", ") }.distinctBy(SongMatch::key)
                InfoLine(field, names.joinToString(", "), found.map { it.source }.distinct().joinToString(", "), emptyList(), false)
            }
            else -> InfoLine(field, found.first().value, found.first().source, different(found.first().value, found), false)
        }
    }
}

private fun different(value: String, found: List<Finding>): List<Finding> =
    found.filter { SongMatch.key(it.value) != SongMatch.key(value) }.distinctBy { SongMatch.key(it.value) }.take(4)

/** Phần app đã biết từ lần phân loại: ngôn ngữ, bộ anime/game, tên phiên âm, Vocaloid. */
fun knownFindings(item: SortedTrack): List<Finding> {
    val label = item.label
    val groups = item.groups
    val ai = listOfNotNull(FROM_AI, label?.aiBy).joinToString(" · ")
    fun by(fixed: Boolean) = if (fixed) YOUR_EDIT else ai
    val source = groups.source
    val vocaloid = groups.vocaloid
    return buildList {
        fun put(field: InfoField, value: String?, from: String = ai) {
            if (!value.isNullOrBlank()) add(Finding(field, value, from))
        }
        put(InfoField.ORIGINAL_TITLE, item.track.originalTitle, if (label?.titleFixed != null) ai else FileReader.SOURCE)
        put(InfoField.LATIN_TITLE, label?.titleRomanized)
        put(InfoField.VIETNAMESE_TITLE, label?.titleVi)
        if (label?.languageFixed != null || label?.aiLanguage != null) {
            put(InfoField.LANGUAGE, groups.language?.spoken, by(label.languageFixed != null))
        }
        if (source != null) {
            put(InfoField.KIND, kindOf(source.type)?.label, by(label?.sourceTypeFixed != null))
            put(InfoField.WORK, source.title, by(label?.sourceTitleFixed != null))
            put(InfoField.ROLE, source.role?.label)
        } else if (vocaloid != null) {
            put(InfoField.KIND, SongKind.VOCALOID.label, by(label?.vocaloidFixed != null))
        }
        if (vocaloid != null) {
            put(InfoField.SINGER, vocaloid.voices.joinToString(", "), by(label?.voicebanksFixed != null))
            put(InfoField.COMPOSER, vocaloid.producer, by(label?.producerFixed != null))
        }
        put(InfoField.GENRE, label?.aiGenre)
    }
}

fun kindOf(type: SourceType?): SongKind? = when (type) {
    SourceType.ANIME -> SongKind.ANIME
    SourceType.VISUAL_NOVEL -> SongKind.VISUAL_NOVEL
    SourceType.GAME -> SongKind.GAME
    else -> null
}

/** Mọi tên của bài trong phần đã tìm và đã sửa, để tìm kiếm trong app. */
fun TrackInfo.searchNames(): List<String> =
    (found.filter { it.field in SEARCHABLE_FIELDS }.map { it.value } + edited.filterKeys { it in SEARCHABLE_FIELDS }.values).distinct()
