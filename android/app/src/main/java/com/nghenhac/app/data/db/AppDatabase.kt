package com.nghenhac.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nghenhac.app.data.library.PlayStats
import com.nghenhac.app.data.library.PlayStatsDao
import com.nghenhac.app.data.library.PlayLog
import com.nghenhac.app.data.library.PlayLogDao
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.TrackDao
import com.nghenhac.app.data.sorting.TrackLabel
import com.nghenhac.app.data.sorting.TrackLabelDao
import com.nghenhac.app.data.video.VideoAlbumName
import com.nghenhac.app.data.video.VideoDao
import com.nghenhac.app.data.video.VideoProgress
import com.nghenhac.app.data.artwork.ArtworkDao
import com.nghenhac.app.data.artwork.ArtworkOverride
import com.nghenhac.app.data.info.InfoConverters
import com.nghenhac.app.data.info.InfoDao
import com.nghenhac.app.data.info.SavedLyrics
import com.nghenhac.app.data.info.TrackInfo

/**
 * Database duy nhất của app. Khi đổi cấu trúc bảng: tăng [version] và viết Migration,
 * KHÔNG dùng fallbackToDestructiveMigration vì sẽ xóa nhãn người dùng đã sửa.
 */
@Database(
    entities = [
        Track::class, TrackLabel::class, PlayStats::class, VideoProgress::class, VideoAlbumName::class,
        SavedLyrics::class, TrackInfo::class, ArtworkOverride::class, PlayLog::class,
    ],
    version = 7,
    exportSchema = true,
)
@TypeConverters(Converters::class, InfoConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun trackLabelDao(): TrackLabelDao
    abstract fun playStatsDao(): PlayStatsDao
    abstract fun playLogDao(): PlayLogDao
    abstract fun videoDao(): VideoDao
    abstract fun infoDao(): InfoDao
    abstract fun artworkDao(): ArtworkDao

    companion object {
        private const val NAME = "nghe_nhac.db"

        /** Bản 2: thêm bảng track_labels cho Tự sắp xếp và Nhận diện bài. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `track_labels` (" +
                        "`track_id` INTEGER NOT NULL, `bpm` REAL, `energy` REAL, `analyzed_at` INTEGER, " +
                        "`situation_fixed` TEXT, `mood_fixed` TEXT, `language_fixed` TEXT, " +
                        "`title_fixed` TEXT, `artist_fixed` TEXT, `album_fixed` TEXT, " +
                        "PRIMARY KEY(`track_id`))"
                )
            }
        }

        /** Bản 3: nhóm do AI chọn, tên phiên âm, tựa Việt, bộ anime / visual novel. Chỉ thêm cột, nhãn cũ giữ nguyên. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "`ai_language` TEXT", "`ai_mood` TEXT", "`ai_situation` TEXT", "`ai_genre` TEXT",
                    "`ai_at` INTEGER", "`title_romanized` TEXT", "`title_vi` TEXT",
                    "`artist_romanized` TEXT", "`ai_names` TEXT",
                    "`source_type` TEXT", "`source_title` TEXT", "`source_role` TEXT", "`franchise` TEXT",
                    "`source_type_fixed` TEXT", "`source_title_fixed` TEXT", "`franchise_fixed` TEXT",
                ).forEach { db.execSQL("ALTER TABLE `track_labels` ADD COLUMN $it") }
            }
        }

        /** Bản 4: nhạc Vocaloid (giọng hát, producer). */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "`is_vocaloid` INTEGER", "`voicebanks` TEXT", "`producer` TEXT",
                    "`vocaloid_fixed` INTEGER", "`voicebanks_fixed` TEXT", "`producer_fixed` TEXT",
                ).forEach { db.execSQL("ALTER TABLE `track_labels` ADD COLUMN $it") }
            }
        }

        /** Bản 5: ẩn bài, số lần nghe, chỗ xem dở và tên album của video. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `track_labels` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `play_stats` (`track_id` INTEGER NOT NULL, " +
                        "`play_count` INTEGER NOT NULL, `last_played_at` INTEGER NOT NULL, PRIMARY KEY(`track_id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `video_progress` (`video_id` INTEGER NOT NULL, " +
                        "`position_ms` INTEGER NOT NULL, `watched` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`video_id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `video_album_names` (`album_key` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, PRIMARY KEY(`album_key`))"
                )
            }
        }

        /** Bản 6: lời bài hát, thông tin tìm trên mạng, ảnh bìa app tự lưu, tên model AI đã phân loại. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `track_labels` ADD COLUMN `ai_by` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lyrics` (`track_id` INTEGER NOT NULL, `source` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, `translated` TEXT, `translated_by` TEXT, `romanized` TEXT, " +
                        "`romanized_by` TEXT, `fetched_at` INTEGER NOT NULL, PRIMARY KEY(`track_id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `track_info` (`track_id` INTEGER NOT NULL, `found` TEXT NOT NULL, " +
                        "`covers` TEXT NOT NULL, `links` TEXT NOT NULL, `edited` TEXT NOT NULL, `searched_at` INTEGER, " +
                        "PRIMARY KEY(`track_id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `artwork_override` (`uri` TEXT NOT NULL, `path` TEXT, `source` TEXT, " +
                        "`picked` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`uri`))"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `play_log` (`at` INTEGER NOT NULL, `media_id` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `artwork` TEXT, `listened_ms` INTEGER NOT NULL, PRIMARY KEY(`at`))"
                )
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .build()
    }
}
