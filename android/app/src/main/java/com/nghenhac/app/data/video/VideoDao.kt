package com.nghenhac.app.data.video

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Chỗ đang xem dở của một video. [positionMs] = 0 là không xem dở. */
@Entity(tableName = "video_progress")
data class VideoProgress(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: Long,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    val watched: Boolean,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** Tên album video người dùng tự đặt. Thư mục và file giữ nguyên tên. */
@Entity(tableName = "video_album_names")
data class VideoAlbumName(
    @PrimaryKey @ColumnInfo(name = "album_key") val albumKey: String,
    val name: String,
)

@Dao
interface VideoDao {
    @Query("SELECT * FROM video_progress")
    fun observeProgress(): Flow<List<VideoProgress>>

    @Query("SELECT * FROM video_progress WHERE video_id = :videoId")
    suspend fun getProgress(videoId: Long): VideoProgress?

    @Upsert
    suspend fun upsertProgress(progress: VideoProgress)

    /** Xem gần hết thì đánh dấu đã xem, lần sau phát từ đầu. */
    @Transaction
    suspend fun savePosition(videoId: Long, positionMs: Long, finished: Boolean, now: Long) {
        val watched = finished || getProgress(videoId)?.watched == true
        upsertProgress(VideoProgress(videoId, if (finished) 0 else positionMs, watched, now))
    }

    @Query("SELECT * FROM video_album_names")
    fun observeAlbumNames(): Flow<List<VideoAlbumName>>

    @Upsert
    suspend fun upsertAlbumName(name: VideoAlbumName)

    @Query("DELETE FROM video_album_names WHERE album_key = :key")
    suspend fun deleteAlbumName(key: String)
}
