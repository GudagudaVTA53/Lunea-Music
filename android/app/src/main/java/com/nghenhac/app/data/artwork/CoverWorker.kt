package com.nghenhac.app.data.artwork

import android.content.Context
import android.os.SystemClock
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.sorting.SortedTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Tiến độ tìm ảnh bìa hàng loạt. */
data class CoverProgress(
    val running: Boolean = false,
    /** Đang đợi Wi-Fi. */
    val waiting: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    /** Số bài vừa có ảnh mới. */
    val found: Int = 0,
    val finished: Boolean = false,
)

/**
 * Tìm ảnh cho các bài chưa có. Chỉ chạy khi người dùng bấm, chỉ dùng Wi-Fi, bấm Dừng là ngừng.
 * Chỉ gán ảnh khi khớp đúng album, và cả album dùng chung một ảnh.
 */
class CoverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        val store = container.artworkStore
        val loader = container.artworkLoader
        val started = SystemClock.elapsedRealtime()
        val now = System.currentTimeMillis()
        // Đọc thẳng từ database, vì app vừa mở thì danh sách trong bộ nhớ có thể còn trống.
        val known = container.database.artworkDao().observeAll().first().associateBy { it.uri }
        val missing = container.sortingRepository.sortedTracks.first().filter { item ->
            val row = known[item.track.contentUri]
            row == null || (!row.picked && row.path == null && now - row.updatedAt > ASK_AGAIN_MS)
        }.filter { loader.load(it.track.contentUri, CHECK_PX) == null }

        val albums = missing.groupBy { albumKey(it.track) }.values.toList()
        var done = 0
        var found = 0
        for (songs in albums) {
            report(done, missing.size, found)
            // Android cho mỗi lượt khoảng 10 phút. Sắp hết thì nghỉ rồi tự chạy tiếp phần còn lại.
            if (SystemClock.elapsedRealtime() - started > MAX_RUN_MS) return Result.retry()
            try {
                if (findFor(songs)) found += songs.size else songs.forEach { store.markMissing(it.track.contentUri) }
            } catch (_: IOException) {
                return if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else finish(done, missing.size, found)
            }
            done += songs.size
        }
        return finish(done, missing.size, found)
    }

    /** Thử vài bài trong album tới khi thấy ảnh đúng. */
    private suspend fun findFor(songs: List<SortedTrack>): Boolean {
        val container = applicationContext.appContainer
        for (song in songs.take(SONGS_PER_ALBUM)) {
            val cover = container.infoRepository.sureCover(song) ?: continue
            try {
                container.artworkStore.useUrl(songs.map { it.track.contentUri }, cover.url, cover.source, picked = false)
                return true
            } catch (_: IOException) {
                // Ảnh hỏng thì thử bài kế tiếp.
            }
        }
        return false
    }

    /** Bài không ghi album thì đứng riêng một mình. */
    private fun albumKey(track: Track): Any =
        if (track.album == MediaStoreScanner.UNKNOWN_ALBUM || track.album.isBlank()) track.id else track.albumId to track.album

    private suspend fun report(done: Int, total: Int, found: Int) =
        setProgress(workDataOf(DONE to done, TOTAL to total, FOUND to found))

    private fun finish(done: Int, total: Int, found: Int) =
        Result.success(workDataOf(DONE to done, TOTAL to total, FOUND to found))

    companion object {
        private const val NAME = "find_covers"
        private const val DONE = "done"
        private const val TOTAL = "total"
        private const val FOUND = "found"
        private const val CHECK_PX = 128
        private const val SONGS_PER_ALBUM = 2
        private const val MAX_RUN_MS = 8 * 60_000L
        private const val MAX_ATTEMPTS = 20
        private const val ASK_AGAIN_MS = 7 * 24 * 3_600_000L

        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<CoverWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        fun progress(context: Context): Flow<CoverProgress> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NAME).map { list ->
                val info = list.firstOrNull() ?: return@map CoverProgress()
                val data = if (info.state == WorkInfo.State.SUCCEEDED) info.outputData else info.progress
                CoverProgress(
                    running = !info.state.isFinished,
                    waiting = info.state == WorkInfo.State.ENQUEUED,
                    done = data.getInt(DONE, 0),
                    total = data.getInt(TOTAL, 0),
                    found = data.getInt(FOUND, 0),
                    finished = info.state == WorkInfo.State.SUCCEEDED,
                )
            }
    }
}
