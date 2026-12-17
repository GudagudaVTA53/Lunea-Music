package com.nghenhac.app.data.sorting

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Thông tin thêm cho một bài, tách khỏi bảng tracks để quét lại nhạc không làm mất.
 *
 * - [bpm], [energy]: app tự đo bằng cách nghe thử một đoạn giữa bài.
 * - Các cột *Fixed: người dùng tự chọn hoặc đã duyệt từ kết quả nhận diện.
 *   Có giá trị thì luôn thắng phần app tự đoán.
 */
@Entity(tableName = "track_labels")
data class TrackLabel(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    /** Nhịp mỗi phút, null nếu chưa đo hoặc đo không ra. */
    val bpm: Float? = null,
    /** Độ mạnh 0..1 (to, dày, dồn dập thì cao). */
    val energy: Float? = null,
    /** Thời điểm đo, null = chưa đo. */
    @ColumnInfo(name = "analyzed_at") val analyzedAt: Long? = null,
    @ColumnInfo(name = "situation_fixed") val situationFixed: Situation? = null,
    @ColumnInfo(name = "mood_fixed") val moodFixed: Mood? = null,
    @ColumnInfo(name = "language_fixed") val languageFixed: Language? = null,
    /** Tên bài, nghệ sĩ, album đúng (từ nút Nhận diện bài, đã duyệt). */
    @ColumnInfo(name = "title_fixed") val titleFixed: String? = null,
    @ColumnInfo(name = "artist_fixed") val artistFixed: String? = null,
    @ColumnInfo(name = "album_fixed") val albumFixed: String? = null,
    /** Nhóm do AI chọn. Thua lựa chọn của người dùng, thắng phần app tự đoán. */
    @ColumnInfo(name = "ai_language") val aiLanguage: Language? = null,
    @ColumnInfo(name = "ai_mood") val aiMood: Mood? = null,
    @ColumnInfo(name = "ai_situation") val aiSituation: Situation? = null,
    @ColumnInfo(name = "ai_genre") val aiGenre: String? = null,
    /** Thời điểm AI phân loại, null = chưa. */
    @ColumnInfo(name = "ai_at") val aiAt: Long? = null,
    /** Nhà AI và model đã phân loại. */
    @ColumnInfo(name = "ai_by") val aiBy: String? = null,
    /** Phiên âm Latin và tựa Việt của bài nước ngoài (đã duyệt). */
    @ColumnInfo(name = "title_romanized") val titleRomanized: String? = null,
    @ColumnInfo(name = "title_vi") val titleVi: String? = null,
    @ColumnInfo(name = "artist_romanized") val artistRomanized: String? = null,
    /** Tên AI gợi ý, đang chờ duyệt. */
    @ColumnInfo(name = "ai_names") val pendingNames: PendingNames? = null,
    /** Bộ anime, visual novel, game do AI tìm. [franchise] = tên chung của anime và VN cùng bộ. */
    @ColumnInfo(name = "source_type") val sourceType: SourceType? = null,
    @ColumnInfo(name = "source_title") val sourceTitle: String? = null,
    @ColumnInfo(name = "source_role") val sourceRole: SourceRole? = null,
    @ColumnInfo(name = "franchise") val franchise: String? = null,
    /** Phần người dùng tự sửa. Chuỗi trống = đã xóa tên AI đưa ra. */
    @ColumnInfo(name = "source_type_fixed") val sourceTypeFixed: SourceType? = null,
    @ColumnInfo(name = "source_title_fixed") val sourceTitleFixed: String? = null,
    @ColumnInfo(name = "franchise_fixed") val franchiseFixed: String? = null,
    /** Bài hát bằng giọng ảo (Vocaloid, UTAU...) do AI nhận ra, và phần người dùng tự sửa. */
    @ColumnInfo(name = "is_vocaloid") val isVocaloid: Boolean? = null,
    @ColumnInfo(name = "voicebanks") val voicebanks: List<String>? = null,
    @ColumnInfo(name = "producer") val producer: String? = null,
    @ColumnInfo(name = "vocaloid_fixed") val vocaloidFixed: Boolean? = null,
    @ColumnInfo(name = "voicebanks_fixed") val voicebanksFixed: List<String>? = null,
    @ColumnInfo(name = "producer_fixed") val producerFixed: String? = null,
    /** Người dùng đã ẩn bài này khỏi mọi danh sách. */
    @ColumnInfo(name = "hidden", defaultValue = "0") val hidden: Boolean = false,
) {
    val hasOwnNames: Boolean
        get() = titleFixed != null || artistFixed != null || albumFixed != null ||
            titleRomanized != null || artistRomanized != null

    /** Người dùng đã tự sửa bộ nhạc hoặc phần Vocaloid. */
    val hasOwnSource: Boolean
        get() = sourceTypeFixed != null || sourceTitleFixed != null || franchiseFixed != null ||
            vocaloidFixed != null || voicebanksFixed != null || producerFixed != null
}

/** Tên AI gợi ý cho một bài. Mục null là giữ nguyên. */
data class PendingNames(
    val title: String? = null,
    val artist: String? = null,
    val titleRomanized: String? = null,
    val titleVi: String? = null,
    val artistRomanized: String? = null,
)
