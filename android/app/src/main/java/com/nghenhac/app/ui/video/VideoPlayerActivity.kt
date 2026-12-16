package com.nghenhac.app.ui.video

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.video.VideoItem
import com.nghenhac.app.data.youtube.download.DownloadRequest
import com.nghenhac.app.ui.theme.LuneaTheme
import com.nghenhac.app.ui.youtube.DownloadButton
import com.nghenhac.app.playback.AppDataSourceFactory
import com.nghenhac.app.playback.PlaybackService
import com.nghenhac.app.playback.youTubeMediaId
import com.nghenhac.app.playback.youTubeVideoUri
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Xem một video toàn màn hình. Dùng trình phát riêng, không đụng tới hàng chờ nhạc.
 * Mở video thì nhạc đang phát sẽ tạm dừng.
 */
class VideoPlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null
    private var videoId = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val youTubeId = intent.getStringExtra(EXTRA_YOUTUBE)
        val uri = intent.getStringExtra(EXTRA_URI)
        if (uri == null && youTubeId == null) { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        videoId = intent.getLongExtra(EXTRA_ID, 0)

        hideSystemBars()
        pauseMusic()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = exoPlayer

        val view = PlayerView(this).apply {
            this.player = exoPlayer
            keepScreenOn = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
        }
        if (youTubeId == null) {
            setContentView(view)
        } else {
            val request = DownloadRequest(
                youTubeId, title, intent.getStringExtra(EXTRA_ARTIST).orEmpty(), intent.getStringExtra(EXTRA_THUMBNAIL),
            )
            var controlsShown by mutableStateOf(true)
            view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { controlsShown = it == View.VISIBLE })
            setContent {
                LuneaTheme(darkTheme = true) {
                    Box(Modifier.fillMaxSize()) {
                        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                        // Nút tải ẩn hiện cùng các nút điều khiển video.
                        if (controlsShown) {
                            Box(Modifier.align(Alignment.TopEnd).padding(16.dp)) { DownloadButton(request, tint = Color.White) }
                        }
                    }
                }
            }
        }

        if (youTubeId != null) {
            exoPlayer.setMediaSource(youTubeSource(youTubeId))
        } else {
            exoPlayer.setMediaItem(
                MediaItem.Builder()
                    .setUri(uri)
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
                    .build(),
            )
        }
        exoPlayer.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isPlaying) savePosition()
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (youTubeId == null) return
                    Toast.makeText(this@VideoPlayerActivity, "Không mở được video này", Toast.LENGTH_SHORT).show()
                    finish()
                }
            },
        )
        lifecycleScope.launch {
            val startAt = savedInstanceState?.getLong(STATE_POSITION)
                ?: intent.getLongExtra(EXTRA_START, -1L).takeIf { it >= 0 }
                ?: appContainer.videoRepository.resumePosition(videoId)
            exoPlayer.seekTo(startAt)
            exoPlayer.prepare()
            lifecycle.withStarted { exoPlayer.play() }
            // Ghi đều đặn phòng khi app bị tắt ngang.
            while (isActive) {
                delay(SAVE_EVERY_MS)
                if (exoPlayer.isPlaying) savePosition()
            }
        }
    }

    /** YouTube để hình và tiếng ở hai địa chỉ riêng, ghép lại khi phát. */
    private fun youTubeSource(id: String): MediaSource {
        val factory = ProgressiveMediaSource.Factory(AppDataSourceFactory(this) { appContainer.youTubeStreams })
        return MergingMediaSource(
            factory.createMediaSource(MediaItem.fromUri(youTubeVideoUri(id))),
            factory.createMediaSource(MediaItem.fromUri(youTubeMediaId(id))),
        )
    }

    /** Nhớ chỗ đang xem. Xem quá 95% thì coi như xem xong. Video YouTube không cần nhớ. */
    private fun savePosition() {
        if (videoId == 0L) return
        val p = player ?: return
        val duration = p.duration
        if (duration <= 0) return // chưa mở xong file
        val position = p.currentPosition
        val finished = p.playbackState == Player.STATE_ENDED || position >= duration * 95 / 100
        appContainer.videoRepository.savePosition(videoId, if (position < MIN_POSITION_MS) 0 else position, finished)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
        savePosition()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        player?.let { outState.putLong(STATE_POSITION, it.currentPosition) }
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /** Nhạc nền đang phát thì dừng lại để không bị chồng tiếng với video. */
    private fun pauseMusic() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener(
            {
                runCatching { future.get().pause() }
                MediaController.releaseFuture(future)
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_URI = "uri"
        private const val EXTRA_YOUTUBE = "youtube"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_THUMBNAIL = "thumbnail"
        private const val EXTRA_START = "start"
        private const val EXTRA_TITLE = "title"
        private const val STATE_POSITION = "position"
        private const val SAVE_EVERY_MS = 5_000L

        /** Mới xem vài giây thì coi như chưa xem. */
        private const val MIN_POSITION_MS = 5_000L

        /** [startMs]: xem tiếp từ chỗ đang nghe. */
        fun startYouTube(context: Context, video: DownloadRequest, startMs: Long = 0L) {
            context.startActivity(
                Intent(context, VideoPlayerActivity::class.java)
                    .putExtra(EXTRA_YOUTUBE, video.videoId)
                    .putExtra(EXTRA_TITLE, video.title)
                    .putExtra(EXTRA_ARTIST, video.artist)
                    .putExtra(EXTRA_THUMBNAIL, video.thumbnail)
                    .putExtra(EXTRA_START, startMs),
            )
        }

        fun start(context: Context, video: VideoItem) {
            context.startActivity(
                Intent(context, VideoPlayerActivity::class.java)
                    .putExtra(EXTRA_ID, video.id)
                    .putExtra(EXTRA_URI, video.contentUri)
                    .putExtra(EXTRA_TITLE, video.title),
            )
        }
    }
}
