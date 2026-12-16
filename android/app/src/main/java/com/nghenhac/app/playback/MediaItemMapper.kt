package com.nghenhac.app.playback

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.nghenhac.app.data.library.Track

/**
 * Chuyển bài trong thư viện thành MediaItem để phát.
 * Ảnh bìa nhúng trong file được ExoPlayer tự đọc và hiện ở thông báo, màn hình khóa.
 */
fun Track.toMediaItem(): MediaItem {
    val uri = contentUri.toUri()
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setMediaUri(uri).build(),
        )
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()
}
