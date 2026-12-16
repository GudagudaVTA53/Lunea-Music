package com.nghenhac.app.data.sorting

import androidx.core.net.toUri
import com.nghenhac.app.data.library.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import com.nghenhac.app.data.library.shareLatest

/** Một bài kèm nhóm đã chia. */
data class SortedTrack(
    val track: Track,
    val label: TrackLabel?,
    val groups: Classification,
)

/** Phần người dùng vừa sửa trong bảng Bộ nhạc. null = giữ như đang có, chuỗi trống = xóa tên. */
data class SourceEdit(
    val type: SourceType? = null,
    val title: String? = null,
    val franchise: String? = null,
    val vocaloid: Boolean? = null,
    val voices: List<String>? = null,
    val producer: String? = null,
)

/** Tiến độ nghe thử. [done]/[total] bài; total = 0 là đang không chạy. */
data class SortProgress(val done: Int = 0, val total: Int = 0) {
    val running: Boolean get() = total > 0
}

/**
 * Lo phần "Tự sắp xếp": đo nhịp, độ mạnh từng bài rồi chia nhóm.
 * Chỉ ghi vào database của app, không đụng tới file nhạc.
 */
class SortingRepository(
    /** Danh sách bài từ LibraryRepository (đã thay tên đúng nếu có). */
    tracks: Flow<List<Track>>,
    private val labelDao: TrackLabelDao,
    private val analyzer: AudioAnalyzer,
    /** Scope sống cùng app, để rời màn hình Lọc vẫn chạy tiếp. */
    private val appScope: CoroutineScope,
) {
    val sortedTracks: Flow<List<SortedTrack>> =
        combine(tracks, labelDao.observeAll()) { tracks, labels ->
            val byId = labels.associateBy { it.trackId }
            tracks.map { track ->
                val label = byId[track.id]
                SortedTrack(track, label, SongClassifier.classify(track, label))
            }
        }.flowOn(Dispatchers.Default).shareLatest(appScope)

    private val _progress = MutableStateFlow(SortProgress())
    val progress: StateFlow<SortProgress> = _progress.asStateFlow()

    private var job: Job? = null

    /**
     * Nghe thử các bài chưa đo. Bài đã đo rồi thì bỏ qua, nên bấm lại chỉ làm bài mới.
     * @param tracks danh sách bài hiện có, để lấy đường dẫn và thời lượng.
     */
    fun analyzeNew(tracks: List<Track>) {
        if (job?.isActive == true) return
        job = appScope.launch(Dispatchers.IO) {
            val pending = labelDao.unanalyzedTrackIds().toHashSet()
            val todo = tracks.filter { it.id in pending }
            _progress.value = SortProgress(0, todo.size)
            try {
                analyzeParallel(todo)
            } finally {
                _progress.value = SortProgress()
            }
        }
    }

    /** Nghe thử vài bài cùng lúc, gom kết quả ghi một lần cho đỡ ghi database liên tục. */
    private suspend fun analyzeParallel(todo: List<Track>) = coroutineScope {
        val results = Channel<Measured>(Channel.BUFFERED)
        val next = AtomicInteger()
        val workers = List(WORKERS) {
            launch {
                while (true) {
                    ensureActive()
                    val track = todo.getOrNull(next.getAndIncrement()) ?: break
                    results.send(Measured(track.id, measure(track)))
                }
            }
        }
        launch {
            workers.joinAll()
            results.close()
        }

        val waiting = ArrayList<Measured>(SAVE_EVERY)
        try {
            for (result in results) {
                waiting += result
                if (waiting.size >= SAVE_EVERY) {
                    save(waiting)
                    waiting.clear()
                }
                _progress.update { it.copy(done = it.done + 1) }
            }
        } finally {
            // Bấm Dừng thì vẫn giữ các bài đã nghe xong.
            withContext(NonCancellable) { save(waiting) }
        }
    }

    private class Measured(val trackId: Long, val result: AudioAnalyzer.Result?)

    private val retryLock = Mutex()

    /** Đo không được có thể do máy hết bộ giải mã khi chạy song song, nên thử lại một lần, từng bài một. */
    private suspend fun measure(track: Track): AudioAnalyzer.Result? =
        analyzer.analyze(track.contentUri.toUri(), track.durationMs)
            ?: retryLock.withLock { analyzer.analyze(track.contentUri.toUri(), track.durationMs) }

    private suspend fun save(measured: List<Measured>) {
        if (measured.isEmpty()) return
        val byId = measured.associateBy { it.trackId }
        val now = System.currentTimeMillis()
        labelDao.editAll(byId.keys) { old ->
            val result = byId.getValue(old.trackId).result
            // Đo không được vẫn ghi analyzedAt để lần sau không thử lại mãi.
            old.copy(bpm = result?.bpm, energy = result?.energy, analyzedAt = now)
        }
    }

    fun stop() {
        job?.cancel()
    }

    /** Người dùng tự chọn hoàn cảnh cho một bài (null = để app tự đoán lại). */
    fun setSituation(trackId: Long, situation: Situation?) = edit(trackId) { it.copy(situationFixed = situation) }

    fun setMood(trackId: Long, mood: Mood?) = edit(trackId) { it.copy(moodFixed = mood) }

    fun setLanguage(trackId: Long, language: Language?) = edit(trackId) { it.copy(languageFixed = language) }

    fun setGenre(trackId: Long, genre: String?) = edit(trackId) { it.copy(aiGenre = genre) }

    /** Bỏ tên đã duyệt, hiện lại tên trong file. */
    fun resetNames(trackId: Long) = edit(trackId) {
        it.copy(titleFixed = null, artistFixed = null, titleRomanized = null, titleVi = null, artistRomanized = null)
    }

    /** Người dùng tự sửa bộ nhạc và phần Vocaloid của bài. */
    fun setSource(trackId: Long, change: SourceEdit) = edit(trackId) {
        it.copy(
            sourceTypeFixed = change.type ?: it.sourceTypeFixed,
            sourceTitleFixed = change.title ?: it.sourceTitleFixed,
            franchiseFixed = change.franchise ?: it.franchiseFixed,
            vocaloidFixed = change.vocaloid ?: it.vocaloidFixed,
            voicebanksFixed = change.voices ?: it.voicebanksFixed,
            producerFixed = change.producer ?: it.producerFixed,
        )
    }

    fun resetSource(trackId: Long) = edit(trackId) {
        it.copy(
            sourceTypeFixed = null, sourceTitleFixed = null, franchiseFixed = null,
            vocaloidFixed = null, voicebanksFixed = null, producerFixed = null,
        )
    }

    private fun edit(trackId: Long, change: (TrackLabel) -> TrackLabel) {
        appScope.launch(Dispatchers.IO) { labelDao.editAll(listOf(trackId), change) }
    }

    private companion object {
        /** Nửa số nhân CPU, từ 2 đến 4 bài cùng lúc, để nhạc đang phát không bị giật. */
        val WORKERS = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        const val SAVE_EVERY = 20
    }
}
