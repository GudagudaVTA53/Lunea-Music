package com.nghenhac.app.widget

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.nghenhac.app.playback.PlaybackService

/**
 * Nhận lệnh từ nút trên widget và chuyển sang service phát nhạc.
 * Kết nối tới service bằng MediaController, gửi lệnh, rồi ngắt kết nối.
 */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        val appContext = context.applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()

        future.addListener(
            {
                try {
                    val controller = future.get()
                    when (action) {
                        ACTION_PLAY_PAUSE -> {
                            if (controller.isPlaying) {
                                controller.pause()
                            } else if (controller.mediaItemCount > 0) {
                                if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                                controller.play()
                            }
                        }
                        ACTION_NEXT -> controller.seekToNext()
                        ACTION_PREVIOUS -> controller.seekToPrevious()
                    }
                } catch (_: Exception) {
                    // Không kết nối được service: bỏ qua lần bấm này.
                } finally {
                    // Chờ một chút cho lệnh tới service rồi mới ngắt kết nối.
                    Handler(Looper.getMainLooper()).postDelayed({
                        MediaController.releaseFuture(future)
                        pending.finish()
                    }, RELEASE_DELAY_MS)
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.nghenhac.app.widget.PLAY_PAUSE"
        const val ACTION_NEXT = "com.nghenhac.app.widget.NEXT"
        const val ACTION_PREVIOUS = "com.nghenhac.app.widget.PREVIOUS"
        private const val RELEASE_DELAY_MS = 1_000L
    }
}
