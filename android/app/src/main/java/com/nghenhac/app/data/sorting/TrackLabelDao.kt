package com.nghenhac.app.data.sorting

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackLabelDao {

    @Query("SELECT * FROM track_labels")
    fun observeAll(): Flow<List<TrackLabel>>

    @Query("SELECT * FROM track_labels WHERE track_id = :trackId")
    suspend fun get(trackId: Long): TrackLabel?

    /** Id các bài chưa đo nhịp và độ mạnh. */
    @Query(
        "SELECT t.id FROM tracks t LEFT JOIN track_labels l ON l.track_id = t.id " +
            "WHERE l.analyzed_at IS NULL"
    )
    suspend fun unanalyzedTrackIds(): List<Long>

    @Upsert
    suspend fun upsert(label: TrackLabel)

    @Upsert
    suspend fun upsertAll(labels: List<TrackLabel>)

    /**
     * Đọc, sửa rồi ghi nhãn của nhiều bài trong một giao dịch, để phần nghe thử, AI
     * và người dùng sửa cùng lúc không ghi đè mất của nhau.
     */
    @Transaction
    suspend fun editAll(trackIds: Collection<Long>, change: (TrackLabel) -> TrackLabel) {
        upsertAll(trackIds.map { id -> change(get(id) ?: TrackLabel(id)) })
    }
}
