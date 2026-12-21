package com.nghenhac.app.data.library

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "play_log")
data class PlayLog(
    @PrimaryKey val at: Long,
    @ColumnInfo(name = "media_id") val mediaId: String,
    val title: String,
    val artist: String,
    val artwork: String?,
    @ColumnInfo(name = "listened_ms") val listenedMs: Long,
)

@Dao
interface PlayLogDao {
    @Query("SELECT * FROM play_log ORDER BY at DESC")
    fun observeAll(): Flow<List<PlayLog>>

    @Query("SELECT * FROM play_log ORDER BY at")
    suspend fun getAll(): List<PlayLog>

    @Upsert
    suspend fun upsert(logs: List<PlayLog>)

    @Query("UPDATE play_log SET listened_ms = :listenedMs WHERE at = :at")
    suspend fun listened(at: Long, listenedMs: Long)
}
