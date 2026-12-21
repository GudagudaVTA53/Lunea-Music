package com.nghenhac.app.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal class Crossfade(
    private val scope: CoroutineScope,
    private val seconds: () -> Int,
    private val current: () -> Deck,
    private val create: () -> Deck,
    private val swap: (Deck) -> Unit,
    private val volumeChanged: () -> Unit,
) {
    private var watcher: Job? = null
    private var fading: Job? = null
    private var next: Deck? = null
    private var tail: Deck? = null
    private var givenUp = false

    var fadeIn = 1f
        private set
    var fadeOut = 0f
        private set

    val tailPlayer: Player? get() = tail?.player

    fun playingChanged() {
        val player = current().player
        tail?.player?.playWhenReady = player.playWhenReady
        watcher?.cancel()
        if (!player.isPlaying) return
        watcher = scope.launch {
            while (isActive) delay(step())
        }
    }

    fun queueChanged() {
        givenUp = false
        dropNext()
    }

    fun jumped() {
        givenUp = false
        endTail()
        dropNext()
    }

    fun release() {
        watcher?.cancel()
        endTail()
        dropNext()
    }

    private fun step(): Long {
        val player = current().player
        val length = player.duration
        if (seconds() == 0 || length == C.TIME_UNSET || length < SHORTEST_MS || tail != null || givenUp || !player.isPlaying ||
            player.repeatMode == Player.REPEAT_MODE_ONE || !player.hasNextMediaItem()
        ) {
            if (seconds() == 0) dropNext()
            return IDLE_MS
        }
        val speed = player.playbackParameters.speed
        val overlap = minOf((seconds() * 1000 * speed).toLong(), length / 4)
        val left = length - player.currentPosition
        if (left > overlap + PREPARE_MS * speed) {
            dropNext()
            return IDLE_MS
        }
        val ready = next ?: prepare()
        if (ready.player.playerError != null) {
            givenUp = true
            dropNext()
        } else if (left <= overlap && left > TOO_LATE_MS && ready.player.playbackState == Player.STATE_READY) {
            start(ready, (left / speed).toLong())
        }
        return FADE_STEP_MS
    }

    private fun prepare(): Deck {
        val from = current().player
        val deck = create()
        deck.live(false)
        with(deck.player) {
            volume = 0f
            repeatMode = from.repeatMode
            shuffleModeEnabled = from.shuffleModeEnabled
            setMediaItems(List(from.mediaItemCount) { from.getMediaItemAt(it) }, from.nextMediaItemIndex, C.TIME_UNSET)
            setShuffleOrder(from.shuffleOrder)
            prepare()
        }
        next = deck
        return deck
    }

    private fun start(new: Deck, lengthMs: Long) {
        val old = current()
        next = null
        tail = old
        fadeIn = 0f
        fadeOut = 1f
        old.live(false)
        new.clock.angle = old.clock.angle
        new.live(true)
        old.player.pauseAtEndOfMediaItems = true
        old.player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && tail === old) endTail()
            }
        })
        swap(new)
        fading = scope.launch {
            var done = 0L
            while (isActive && done < lengthMs) {
                delay(FADE_STEP_MS)
                if (!current().player.isPlaying) continue
                done += FADE_STEP_MS
                val angle = (done.toFloat() / lengthMs).coerceAtMost(1f) * PI.toFloat() / 2
                fadeIn = sin(angle)
                fadeOut = cos(angle).coerceAtLeast(0f)
                volumeChanged()
            }
            fading = null
            endTail()
        }
    }

    private fun endTail() {
        val old = tail ?: return
        tail = null
        fading?.cancel()
        fading = null
        fadeIn = 1f
        fadeOut = 0f
        old.player.pause()
        old.player.release()
        volumeChanged()
    }

    private fun dropNext() {
        next?.player?.release()
        next = null
    }

    private companion object {
        const val SHORTEST_MS = 20_000L
        const val PREPARE_MS = 8_000L
        const val TOO_LATE_MS = 700L
        const val IDLE_MS = 500L
        const val FADE_STEP_MS = 40L
    }
}
