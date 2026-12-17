package com.nghenhac.app.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.metrolist.innertubex.pages.SongItem
import com.nghenhac.app.data.youtube.isVideo
import com.nghenhac.app.data.youtube.names
import com.nghenhac.app.data.youtube.thumbnailAt

/** Bài YouTube có địa chỉ dạng "ytb:mã". Địa chỉ thật chỉ lấy lúc phát, vì nó hết hạn sau vài giờ. */
internal const val YOUTUBE_SCHEME = "ytb"
internal const val YOUTUBE_VIDEO_SCHEME = "ytb-video"

/** Mã bài YouTube từ mediaId, null nếu là bài trong máy. */
fun youTubeId(mediaId: String?): String? = mediaId?.removePrefix("$YOUTUBE_SCHEME:")?.takeIf { it != mediaId }

fun youTubeMediaId(videoId: String) = "$YOUTUBE_SCHEME:$videoId"

internal fun youTubeVideoUri(videoId: String): Uri = "$YOUTUBE_VIDEO_SCHEME:$videoId".toUri()

fun SongItem.toMediaItem(): MediaItem =
    youTubeMediaItem(id, title, artists.names(), thumbnail?.thumbnailAt(ART_PX), isVideo, album?.name)

fun youTubeMediaItem(id: String, title: String, artist: String, artwork: String?, video: Boolean, album: String? = null): MediaItem {
    val uri = youTubeMediaId(id).toUri()
    return MediaItem.Builder()
        .setMediaId(youTubeMediaId(id))
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artwork?.toUri())
                .setMediaType(if (video) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()
}

private const val ART_PX = 544
