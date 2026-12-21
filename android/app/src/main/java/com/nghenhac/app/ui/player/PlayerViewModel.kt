package com.nghenhac.app.ui.player

import android.app.Application
import android.content.ComponentName
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.playback.PlaybackService
import com.nghenhac.app.playback.QueueSong
import com.nghenhac.app.playback.artworkSource
import com.nghenhac.app.playback.moveAfter
import com.nghenhac.app.playback.toMediaItem
import com.nghenhac.app.playback.upcoming
import com.nghenhac.app.playback.youTubeId
import com.nghenhac.app.playback.youTubeMediaItem
import com.nghenhac.app.appContainer
import com.metrolist.innertubex.pages.SongItem
import kotlinx.coroutines.CancellationException
import com.nghenhac.app.ui.theme.CharacterEvent
import com.nghenhac.app.ui.theme.CharacterEventOccurrence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Cầu nối giữa giao diện và [PlaybackService].
 * Giao diện không giữ trình phát; nó chỉ gửi lệnh qua MediaController,
 * nên đóng app thì nhạc vẫn chạy trong service.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private val pendingActions = ArrayList<(MediaController) -> Unit>()
    private var progressJob: Job? = null

    private val _queue = MutableStateFlow<List<QueueSong>>(emptyList())

    /** Các bài sẽ phát sau bài này. */
    val queue: StateFlow<List<QueueSong>> = _queue.asStateFlow()

    private val app = application.appContainer

    /** Các bài nghe gần đây, trừ bài đang phát. Bài trong máy đã xóa hoặc ẩn thì không hiện. */
    val history: StateFlow<List<QueueSong>> = combine(
        app.playHistory.songs,
        app.libraryRepository.tracks,
        state.map { it.currentMediaId }.distinctUntilChanged(),
    ) { songs, tracks, current ->
        val byId = tracks.associateBy { it.id.toString() }
        songs.filter { it.mediaId != current }.mapNotNull { song ->
            if (youTubeId(song.mediaId) != null) return@mapNotNull QueueSong(song.mediaId, song.mediaId, song.title, song.artist, song.artwork)
            byId[song.mediaId]?.let { QueueSong(song.mediaId, song.mediaId, it.title, it.artist, it.contentUri) }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Sự kiện cho nhân vật hoạt hình phản ứng (qua bài, lỗi, hết danh sách...). */
    private val _events = MutableStateFlow<CharacterEventOccurrence?>(
        CharacterEventOccurrence(CharacterEvent.APP_OPENED, System.currentTimeMillis()),
    )
    val events: StateFlow<CharacterEventOccurrence?> = _events.asStateFlow()
    private var lastEventId = 0L

    /** Lúc bấm lùi bài gần nhất. Lần chuyển bài ngay sau đó là do bấm lùi, đã báo rồi. */
    private var wentBackAt = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                refreshQueue()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem == null) return
            when (reason) {
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
                -> emit(CharacterEvent.TRACK_ENDED)
                Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ->
                    if (SystemClock.uptimeMillis() - wentBackAt > GO_BACK_MS) emit(CharacterEvent.NEXT)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) emit(CharacterEvent.QUEUE_ENDED)
        }

        override fun onPlayerError(error: PlaybackException) = emit(CharacterEvent.ERROR)
    }

    private fun emit(event: CharacterEvent) {
        // Dùng giờ làm số thứ tự để so được với sự kiện của thư viện.
        lastEventId = maxOf(lastEventId + 1, System.currentTimeMillis())
        _events.value = CharacterEventOccurrence(event, lastEventId)
    }

    private val controllerFuture: ListenableFuture<MediaController> =
        MediaController.Builder(
            application,
            SessionToken(application, ComponentName(application, PlaybackService::class.java)),
        ).buildAsync()

    init {
        controllerFuture.addListener(
            {
                val connected = runCatching { controllerFuture.get() }.getOrNull()
                    ?: return@addListener
                controller = connected
                connected.addListener(listener)
                pendingActions.forEach { it(connected) }
                pendingActions.clear()
                refresh()
                refreshQueue()
            },
            ContextCompat.getMainExecutor(application),
        )
    }

    // ------------------------------------------------------------------ lệnh

    /** Phát cả danh sách [tracks], bắt đầu từ bài thứ [startIndex]. */
    fun playTracks(tracks: List<Track>, startIndex: Int) = playItems(tracks.map { it.toMediaItem() }, startIndex)

    fun playItems(items: List<MediaItem>, startIndex: Int) = withController { c ->
        c.setMediaItems(items, startIndex, 0L)
        c.prepare()
        c.play()
    }

    /** Phát danh sách bài YouTube. */
    fun playYouTube(songs: List<SongItem>, startIndex: Int) = withController { c ->
        c.setMediaItems(songs.map { it.toMediaItem() }, startIndex, 0L)
        c.prepare()
        c.play()
    }

    /** Phát một bài YouTube rồi tự nối các bài hợp gu phía sau. */
    fun playYouTubeRadio(song: SongItem) {
        playYouTube(listOf(song), 0)
        viewModelScope.launch {
            val more = try {
                getApplication<Application>().appContainer.youTubeRepository.radio(song.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch // không có radio thì vẫn nghe được bài này
            }
            withController { c ->
                val stillAlone = c.mediaItemCount == 1 && youTubeId(c.getMediaItemAt(0).mediaId) == song.id
                if (stillAlone) c.addMediaItems(more.map { it.toMediaItem() })
            }
        }
    }

    /** [next]: ngay sau bài đang phát, không thì cuối hàng chờ. */
    fun queueYouTube(song: SongItem, next: Boolean) = withController { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItem(song.toMediaItem())
            c.prepare()
            c.play()
        } else {
            c.addMediaItem(if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount, song.toMediaItem())
        }
    }

    /** Nhảy tới bài trong hàng chờ. */
    fun playFromQueue(song: QueueSong) = withController { c ->
        val now = c.upcoming().firstOrNull { it.key == song.key } ?: return@withController
        c.jumpTo(now.index)
    }

    fun removeFromQueue(song: QueueSong) = withController { c ->
        c.upcoming().firstOrNull { it.key == song.key }?.let { c.removeMediaItem(it.index) }
        refreshQueue()
    }

    fun moveInQueue(key: String, after: String?) = withController { c ->
        c.moveAfter(key, after)
        refreshQueue()
    }

    /** Nghe lại một bài đã nghe. Không còn trong hàng chờ thì chen vào ngay sau bài đang phát, các bài đang chờ giữ nguyên. */
    fun playAgain(song: QueueSong) {
        viewModelScope.launch {
            val item = if (youTubeId(song.mediaId) != null) {
                val saved = app.playHistory.songs.value.firstOrNull { it.mediaId == song.mediaId }
                youTubeMediaItem(checkNotNull(youTubeId(song.mediaId)), song.title, song.artist, song.artwork, saved?.video == true)
            } else {
                app.libraryRepository.tracks.first().firstOrNull { it.id.toString() == song.mediaId }?.toMediaItem() ?: return@launch
            }
            withController { c ->
                val there = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == song.mediaId }
                val index = there ?: minOf(c.currentMediaItemIndex + 1, c.mediaItemCount)
                if (there == null) c.addMediaItem(index, item)
                c.jumpTo(index)
            }
        }
    }

    fun clearHistory() = app.playHistory.clear()

    private fun Player.jumpTo(index: Int) {
        seekToDefaultPosition(index)
        if (playbackState == Player.STATE_IDLE) prepare()
        play()
    }

    fun togglePlayPause() = withController { c ->
        if (c.isPlaying) {
            c.pause()
        } else {
            when (c.playbackState) {
                Player.STATE_IDLE -> c.prepare()
                Player.STATE_ENDED -> c.seekToDefaultPosition()
            }
            c.play()
        }
    }

    fun skipToNext() = withController {
        it.seekToNext()
        if (it.playbackState == Player.STATE_IDLE) it.prepare()
    }

    fun skipToPrevious() = withController {
        wentBackAt = SystemClock.uptimeMillis()
        emit(CharacterEvent.PREVIOUS)
        it.seekToPrevious()
    }

    suspend fun <T> whileReleased(trackIds: Collection<Long>, block: suspend () -> T): T {
        val c = controller
        if (c == null || c.playbackState == Player.STATE_IDLE || c.currentMediaItem?.mediaId?.toLongOrNull() !in trackIds) return block()
        val play = c.playWhenReady
        c.pause()
        c.stop()
        try {
            return block()
        } finally {
            c.prepare()
            if (play) c.play()
        }
    }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun toggleShuffle() = withController {
        it.shuffleModeEnabled = !it.shuffleModeEnabled
        if (it.shuffleModeEnabled) emit(CharacterEvent.SHUFFLE_ON)
    }

    /** Tắt lặp → lặp cả danh sách → lặp một bài → tắt lặp. */
    fun cycleRepeatMode() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        if (c.repeatMode == Player.REPEAT_MODE_ALL) emit(CharacterEvent.REPEAT_ON)
    }

    /** Phát ngẫu nhiên cả danh sách. */
    fun shuffleAll(tracks: List<Track>) = shuffleItems(tracks.map { it.toMediaItem() })

    fun shuffleItems(items: List<MediaItem>) = withController { c ->
        if (items.isEmpty()) return@withController
        c.shuffleModeEnabled = true
        c.setMediaItems(items, items.indices.random(), 0L)
        c.prepare()
        c.play()
    }

    // ------------------------------------------------------------- nội bộ

    private fun withController(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else pendingActions += action
    }

    private fun refreshQueue() {
        _queue.value = controller?.upcoming().orEmpty()
    }

    private fun refresh() {
        val c = controller ?: return
        val item = c.currentMediaItem
        _state.value = PlayerUiState(
            hasMedia = item != null,
            currentMediaId = item?.mediaId,
            currentUri = item?.requestMetadata?.mediaUri?.toString(),
            artworkUri = item?.artworkSource,
            youTubeId = youTubeId(item?.mediaId),
            hasVideo = item?.mediaMetadata?.mediaType == MediaMetadata.MEDIA_TYPE_VIDEO,
            title = item?.mediaMetadata?.title?.toString().orEmpty(),
            artist = item?.mediaMetadata?.artist?.toString().orEmpty(),
            isPlaying = c.isPlaying,
            isActive = c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING),
            pausedByUser = !c.playWhenReady,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = c.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
        )
        if (c.isPlaying) startProgressTicker() else stopProgressTicker()
    }

    /** Cập nhật thanh tua mỗi nửa giây trong lúc đang phát. */
    private fun startProgressTicker() {
        if (progressJob?.isActive == true) return
        progressJob = viewModelScope.launch {
            while (isActive) {
                delay(PROGRESS_INTERVAL_MS)
                _state.subscriptionCount.first { it > 0 }
                val c = controller ?: break
                _state.update { it.copy(positionMs = c.currentPosition.coerceAtLeast(0L)) }
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }

    private companion object {
        const val PROGRESS_INTERVAL_MS = 500L
        const val GO_BACK_MS = 1_000L
    }
}
