package com.nghenhac.app.data.library

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Một bài nhạc tìm thấy trong máy.
 * [id] trùng với _ID của MediaStore nên quét lại không bị nhân đôi bài.
 * Nhãn (ngôn ngữ, thể loại...) nằm ở bảng riêng, không để ở đây.
 */
@Entity(
    tableName = "tracks",
    indices = [Index("title"), Index("artist")],
)
data class Track(
    @PrimaryKey val id: Long,
    @ColumnInfo(name = "content_uri") val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    @ColumnInfo(name = "album_id") val albumId: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    /** Thư mục tương đối, ví dụ "Music/Album A/". Dùng để hiển thị, không dùng để mở file. */
    @ColumnInfo(name = "folder") val folder: String,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
) {
    /*
     * Phần dưới do LibraryRepository điền lúc đọc ra, không lưu vào bảng tracks.
     * copy() không mang theo, nên chỉ điền ở bước cuối cùng.
     */

    /** Tên gốc (chữ Nhật, Trung, Hàn...) khi [title] đang là tên phiên âm. null = [title] là tên gốc. */
    @Ignore var originalTitle: String? = null

    @Ignore var originalArtist: String? = null

    /** Các tên khác của bài để tìm kiếm: tên gốc, phiên âm, tựa Việt, tên anime, phim, game. */
    @Ignore var otherNames: List<String> = emptyList()

    /** So cả phần điền thêm, để đổi tên gốc hay tên tìm kiếm thì danh sách được cập nhật. */
    override fun equals(other: Any?): Boolean = this === other || other is Track &&
        id == other.id && contentUri == other.contentUri && title == other.title && artist == other.artist &&
        album == other.album && albumId == other.albumId && durationMs == other.durationMs && folder == other.folder &&
        fileName == other.fileName && mimeType == other.mimeType && sizeBytes == other.sizeBytes &&
        dateModified == other.dateModified && originalTitle == other.originalTitle &&
        originalArtist == other.originalArtist && otherNames == other.otherNames

    override fun hashCode(): Int = id.hashCode()
}
