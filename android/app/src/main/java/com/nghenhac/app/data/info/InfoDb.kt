package com.nghenhac.app.data.info

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

/** Lời đã lưu của một bài. [content] trống = đã tìm mà không có. */
@Entity(tableName = "lyrics")
data class SavedLyrics(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    /** "File", "LRCLIB", "Bạn sửa", "AI · Gemini · ..." */
    val source: String,
    /** LRC có giờ hoặc chữ thường. */
    val content: String,
    /** Bản dịch và phiên âm, dòng nào ứng với dòng đó của [Lrc.parse]. */
    val translated: String? = null,
    @ColumnInfo(name = "translated_by") val translatedBy: String? = null,
    val romanized: String? = null,
    @ColumnInfo(name = "romanized_by") val romanizedBy: String? = null,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long = System.currentTimeMillis(),
)

/** Thông tin tìm được và phần người dùng tự sửa. File nhạc không bị sửa. */
@Entity(tableName = "track_info")
data class TrackInfo(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    val found: List<Finding> = emptyList(),
    val covers: List<CoverFound> = emptyList(),
    val links: List<WebLink> = emptyList(),
    val edited: Map<InfoField, String> = emptyMap(),
    /** null = chưa tìm trên mạng. */
    @ColumnInfo(name = "searched_at") val searchedAt: Long? = null,
)

@Dao
interface InfoDao {
    @Query("SELECT * FROM lyrics WHERE track_id = :trackId")
    fun observeLyrics(trackId: Long): Flow<SavedLyrics?>

    @Query("SELECT * FROM lyrics WHERE track_id = :trackId")
    suspend fun lyrics(trackId: Long): SavedLyrics?

    @Upsert
    suspend fun saveLyrics(lyrics: SavedLyrics)

    @Query("SELECT * FROM track_info")
    fun observeInfo(): Flow<List<TrackInfo>>

    @Query("SELECT * FROM track_info WHERE track_id = :trackId")
    fun observeInfo(trackId: Long): Flow<TrackInfo?>

    @Query("SELECT * FROM track_info WHERE track_id = :trackId")
    suspend fun info(trackId: Long): TrackInfo?

    @Upsert
    suspend fun saveInfo(info: TrackInfo)

    /** Đọc, sửa rồi ghi trong một giao dịch, để phần tìm và phần người dùng sửa không đè mất nhau. */
    @Transaction
    suspend fun editInfo(trackId: Long, change: (TrackInfo) -> TrackInfo) = saveInfo(change(info(trackId) ?: TrackInfo(trackId)))
}

/** Lưu các danh sách dưới dạng JSON. Mục lạ (từ bản app khác) thì bỏ qua. */
class InfoConverters {
    @TypeConverter fun findingsToText(list: List<Finding>): String =
        JSONArray(list.map { JSONArray(listOf(it.field.name, it.value, it.source)) }).toString()

    @TypeConverter fun textToFindings(text: String): List<Finding> = rows(text).mapNotNull { row ->
        val field = InfoField.entries.firstOrNull { it.name == row.optString(0) } ?: return@mapNotNull null
        Finding(field, row.optString(1), row.optString(2))
    }

    @TypeConverter fun coversToText(list: List<CoverFound>): String =
        JSONArray(list.map { JSONArray(listOf(it.url, it.source, it.sure)) }).toString()

    @TypeConverter fun textToCovers(text: String): List<CoverFound> =
        rows(text).map { CoverFound(it.optString(0), it.optString(1), it.optBoolean(2)) }

    @TypeConverter fun linksToText(list: List<WebLink>): String =
        JSONArray(list.map { JSONArray(listOf(it.title, it.url)) }).toString()

    @TypeConverter fun textToLinks(text: String): List<WebLink> = rows(text).map { WebLink(it.optString(0), it.optString(1)) }

    @TypeConverter fun editsToText(edits: Map<InfoField, String>): String =
        JSONObject(edits.mapKeys { it.key.name }).toString()

    @TypeConverter fun textToEdits(text: String): Map<InfoField, String> {
        val json = JSONObject(text)
        return InfoField.entries.filter { json.has(it.name) }.associateWith { json.getString(it.name) }
    }

    private fun rows(text: String): List<JSONArray> {
        val list = JSONArray(text)
        return (0 until list.length()).mapNotNull { list.optJSONArray(it) }
    }
}
