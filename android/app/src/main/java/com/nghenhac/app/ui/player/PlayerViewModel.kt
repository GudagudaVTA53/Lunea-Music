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
import com.nghenhac.app.playback.toMediaItem
import com.nghenhac.app.playback.youTubeId
import com.nghenhac.app.appContainer
import com.metrolist.innertubex.pages.SongItem
import kotlinx.coroutines.CancellationException
import com.nghenhac.app.ui.theme.CharacterEvent
import com.nghenhac.app.ui.theme.CharacterEventOccurrence
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    /** Sự kiện cho nhân vật hoạt hình phản ứng (qua bài, lỗi, hết danh sách...). */
    private val _events = MutableStateFlow<CharacterEventOccurrence?>(
        CharacterEventOccurrence(CharacterEvent.APP_OPENED, System.currentTimeMillis()),
    )
    val events: StateFlow<CharacterEventOccurrence?> = _events.asStateFlow()
    private var lastEventId = 0L

    /** Lúc bấm lùi bài gần nhất. Lần chuyển bài ngay sau đó là do bấm lùi, đã báo rồi. */
    private var wentBackAt = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()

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
            },
            ContextCompat.getMainExecutor(application),
        )
    }

    // ------------------------------------------------------------------ lệnh

    /** Phát cả danh sách [tracks], bắt đầu từ bài thứ [startIndex]. */
    fun playTracks(tracks: List<Track>, startIndex: Int) = withController { c ->
        c.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, 0L)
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

    fun skipToNext() = withController { it.seekToNext() }

    fun skipToPrevious() = withController {
        wentBackAt = SystemClock.uptimeMillis()
        emit(CharacterEvent.PREVIOUS)
        it.seekToPrevious()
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
    fun shuffleAll(tracks: List<Track>) = withController { c ->
        if (tracks.isEmpty()) return@withController
        c.shuffleModeEnabled = true
        c.setMediaItems(tracks.map { it.toMediaItem() }, tracks.indices.random(), 0L)
        c.prepare()
        c.play()
    }

    // ------------------------------------------------------------- nội bộ

    private fun withController(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else pendingActions += action
    }

    private fun refresh() {
        val c = controller ?: return
        val item = c.currentMediaItem
        _state.value = PlayerUiState(
            hasMedia = item != null,
            currentMediaId = item?.mediaId,
            currentUri = item?.requestMetadata?.mediaUri?.toString(),
            artworkUri = (item?.mediaMetadata?.artworkUri?.takeIf { it.scheme == "https" } ?: item?.requestMetadata?.mediaUri)?.toString(),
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
