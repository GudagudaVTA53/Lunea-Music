package com.nghenhac.app.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Báo khi một bài được tính là đã nghe: phát đủ [enoughMs] hoặc nửa bài.
 * Chỉ tính thời gian thật sự phát, tua không được tính.
 */
class PlayCounter(
    private val player: Player,
    private val scope: CoroutineScope,
    private val enoughMs: Long = ENOUGH_MS,
    private val onListened: (at: Long, listenedMs: Long) -> Unit = { _, _ -> },
    private val onPlayed: (mediaId: String) -> Unit,
) : Player.Listener {

    private var mediaId: String? = null
    private var listenedMs = 0L
    private var counted = false
    private var countedAt = 0L
    private var reportedMs = 0L
    private var ticker: Job? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // Đổi tên bài trong hàng chờ cũng báo sự kiện này, cùng bài thì đếm tiếp.
        if (mediaItem?.mediaId == mediaId && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
        report()
        mediaId = mediaItem?.mediaId
        listenedMs = 0
        reportedMs = 0
        counted = false
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        ticker?.cancel()
        if (!isPlaying) report()
        if (!isPlaying) return
        ticker = scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(TICK_MS)
                val now = SystemClock.elapsedRealtime()
                listenedMs += now - last
                last = now
                check()
            }
        }
    }

    private fun report() {
        if (!counted || listenedMs == reportedMs) return
        reportedMs = listenedMs
        onListened(countedAt, listenedMs)
    }

    private fun check() {
        if (counted && listenedMs - reportedMs >= REPORT_MS) report()
        val id = mediaId ?: return
        val half = player.duration.takeIf { it > 0 }?.div(2) ?: Long.MAX_VALUE
        if (counted || listenedMs < minOf(enoughMs, half)) return
        counted = true
        countedAt = System.currentTimeMillis()
        onPlayed(id)
        report()
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val REPORT_MS = 15_000L
        const val ENOUGH_MS = 30_000L
    }
}
