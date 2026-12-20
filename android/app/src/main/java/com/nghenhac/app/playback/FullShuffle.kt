package com.nghenhac.app.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.random.Random

/** Phát ngẫu nhiên đủ mọi bài: bài chưa phát không bao giờ nằm trước bài đang phát. */
class FullShuffle(private val player: ExoPlayer) : Player.Listener {

    private var known = emptySet<Any>()

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
        val before = known
        known = uids().toSet()
        if (player.shuffleModeEnabled) arrange(before)
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled) arrange(emptySet())
    }

    private fun uids(): List<Any> {
        val window = Timeline.Window()
        return List(player.currentTimeline.windowCount) { player.currentTimeline.getWindow(it, window).uid }
    }

    private fun arrange(before: Set<Any>) {
        val timeline = player.currentTimeline
        if (timeline.windowCount < 2) return
        val uids = uids()
        val order = ArrayList<Int>()
        var index = timeline.getFirstWindowIndex(true)
        while (index != C.INDEX_UNSET) {
            order += index
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }
        val current = player.currentMediaItemIndex
        val skipped = order.take(order.indexOf(current).coerceAtLeast(0)).filter { uids[it] !in before }
        if (skipped.isEmpty()) return
        order.removeAll(skipped.toSet())
        val start = order.indexOf(current) + 1
        skipped.forEach { order.add(Random.nextInt(start, order.size + 1), it) }
        player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
    }
}
