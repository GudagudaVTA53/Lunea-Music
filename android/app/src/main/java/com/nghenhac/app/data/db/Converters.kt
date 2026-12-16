package com.nghenhac.app.data.db

import androidx.room.TypeConverter
import com.nghenhac.app.data.sorting.Language
import com.nghenhac.app.data.sorting.Mood
import com.nghenhac.app.data.sorting.PendingNames
import com.nghenhac.app.data.sorting.Situation
import com.nghenhac.app.data.sorting.SourceRole
import com.nghenhac.app.data.sorting.SourceType
import org.json.JSONObject

/** Lưu enum bằng tên (không dùng thứ tự) để thêm giá trị mới không làm sai dữ liệu cũ. */
class Converters {
    @TypeConverter fun situationToText(v: Situation?): String? = v?.name
    @TypeConverter fun textToSituation(v: String?): Situation? = v?.let { runCatching { Situation.valueOf(it) }.getOrNull() }

    @TypeConverter fun moodToText(v: Mood?): String? = v?.name
    @TypeConverter fun textToMood(v: String?): Mood? = v?.let { runCatching { Mood.valueOf(it) }.getOrNull() }

    @TypeConverter fun namesToText(v: PendingNames?): String? = v?.let {
        JSONObject()
            .put("title", it.title)
            .put("artist", it.artist)
            .put("titleRomanized", it.titleRomanized)
            .put("titleVi", it.titleVi)
            .put("artistRomanized", it.artistRomanized)
            .toString()
    }

    @TypeConverter fun textToNames(v: String?): PendingNames? = v?.let { text ->
        runCatching {
            val json = JSONObject(text)
            fun read(name: String) = if (json.has(name)) json.getString(name) else null
            PendingNames(
                title = read("title"),
                artist = read("artist"),
                titleRomanized = read("titleRomanized"),
                titleVi = read("titleVi"),
                artistRomanized = read("artistRomanized"),
            )
        }.getOrNull()
    }

    /** Danh sách tên, mỗi tên một dòng. */
    @TypeConverter fun listToText(v: List<String>?): String? = v?.joinToString("\n")
    @TypeConverter fun textToList(v: String?): List<String>? = v?.split('\n')?.filter { it.isNotBlank() }

    @TypeConverter fun sourceTypeToText(v: SourceType?): String? = v?.name
    @TypeConverter fun textToSourceType(v: String?): SourceType? = SourceType.entries.firstOrNull { it.name == v }

    @TypeConverter fun sourceRoleToText(v: SourceRole?): String? = v?.name
    @TypeConverter fun textToSourceRole(v: String?): SourceRole? = SourceRole.entries.firstOrNull { it.name == v }

    @TypeConverter fun languageToText(v: Language?): String? = v?.name
    @TypeConverter fun textToLanguage(v: String?): Language? = v?.let { runCatching { Language.valueOf(it) }.getOrNull() }
}
