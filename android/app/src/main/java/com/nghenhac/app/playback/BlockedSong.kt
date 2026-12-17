package com.nghenhac.app.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class BlockedSong(val mediaId: String, val videoId: String, val title: String, val positionMs: Long)

class BlockedSongs {
    private val _current = MutableStateFlow<BlockedSong?>(null)
    val current: StateFlow<BlockedSong?> = _current

    @Volatile
    var screenReady = false

    fun offer(song: BlockedSong): Boolean {
        if (!screenReady) return false
        _current.value = song
        return true
    }

    fun clear() {
        _current.value = null
    }
}
