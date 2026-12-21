package com.nghenhac.app.playback

import androidx.media3.exoplayer.ExoPlayer
import com.nghenhac.app.playback.audio.OrbitClock

internal class Deck(val player: ExoPlayer, val clock: OrbitClock, private val setLive: (Boolean) -> Unit) {
    fun live(on: Boolean) = setLive(on)
}
