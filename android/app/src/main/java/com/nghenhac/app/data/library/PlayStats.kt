package com.nghenhac.app.data.library

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Số lần nghe một bài, để sắp xếp "Nghe nhiều" và "Nghe gần đây". */
@Entity(tableName = "play_stats")
data class PlayStats(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "play_count") val playCount: Int,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long,
)

@Dao
interface PlayStatsDao {
    @Query("SELECT * FROM play_stats")
    fun observeAll(): Flow<List<PlayStats>>

    @Query("SELECT * FROM play_stats")
    suspend fun getAll(): List<PlayStats>

    @Query("SELECT * FROM play_stats WHERE track_id = :trackId")
    suspend fun get(trackId: Long): PlayStats?

    @Upsert
    suspend fun upsert(stats: PlayStats)

    /** Cộng thêm một lần nghe. */
    @Transaction
    suspend fun addPlay(trackId: Long, now: Long) {
        upsert(PlayStats(trackId, (get(trackId)?.playCount ?: 0) + 1, now))
    }
}
