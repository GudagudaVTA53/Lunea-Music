package com.nghenhac.app.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/** Một bài trong danh sách Đang chờ hoặc Đã nghe. */
data class QueueSong(
    /** Phân biệt từng dòng, kể cả khi một bài có mặt hai lần trong hàng chờ. */
    val key: String,
    val mediaId: String,
    val title: String,
    val artist: String,
    val artwork: String?,
    /** Vị trí trong trình phát, -1 nếu không nằm trong hàng chờ. */
    val index: Int = -1,
)

/** Ảnh bìa trên mạng của bài YouTube, hoặc địa chỉ file để đọc ảnh trong đó. */
val MediaItem.artworkSource: String?
    get() = (mediaMetadata.artworkUri?.takeIf { it.scheme == "https" } ?: requestMetadata.mediaUri)?.toString()

/** Các bài sẽ phát sau bài này, đúng thứ tự sẽ phát (tính cả ngẫu nhiên và lặp cả danh sách). */
fun Player.upcoming(): List<QueueSong> {
    val timeline = currentTimeline
    if (timeline.isEmpty) return emptyList()
    val seen = HashMap<String, Int>()
    val keys = List(mediaItemCount) { i ->
        val id = getMediaItemAt(i).mediaId
        val n = seen.merge(id, 1, Int::plus)
        "$id#$n"
    }
    // Lặp một bài thì hết bài vẫn phát lại bài đó, nhưng bấm qua bài thì đi tiếp như thường.
    val repeat = if (repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    val out = ArrayList<QueueSong>()
    var index = timeline.getNextWindowIndex(currentMediaItemIndex, repeat, shuffleModeEnabled)
    while (index != C.INDEX_UNSET && index != currentMediaItemIndex && out.size < mediaItemCount) {
        val item = getMediaItemAt(index)
        out += QueueSong(
            key = keys[index],
            mediaId = item.mediaId,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            artwork = item.artworkSource,
            index = index,
        )
        index = timeline.getNextWindowIndex(index, repeat, shuffleModeEnabled)
    }
    return out
}

/** Dời bài [key] tới ngay sau bài [after], null = ngay sau bài đang phát. */
fun Player.moveAfter(key: String, after: String?) {
    val songs = upcoming()
    val from = songs.firstOrNull { it.key == key }?.index ?: return
    val previous = songs.firstOrNull { it.key == after }?.index ?: currentMediaItemIndex
    val to = if (previous < from) previous + 1 else previous
    if (to != from) moveMediaItem(from, to)
}
