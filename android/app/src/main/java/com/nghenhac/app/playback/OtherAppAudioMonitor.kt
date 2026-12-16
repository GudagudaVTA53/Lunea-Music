package com.nghenhac.app.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper

/**
 * Phát hiện app khác đang phát tiếng (game, video, nhạc...) để giảm âm lượng nhạc
 * khi người dùng chọn chế độ "Giảm âm lượng".
 *
 * Android không cho biết luồng âm thanh nào là của app nào, nên lớp này đếm số luồng
 * âm thanh dạng media/game đang chạy rồi trừ đi luồng của chính app.
 * Đây là cách ước lượng: tiếng thông báo và nhạc chuông không bị tính.
 *
 * @param isOwnPlayerActive hỏi xem trình phát của app có đang phát hay không.
 * @param onOthersPlayingChanged gọi khi trạng thái "app khác đang phát" thay đổi.
 */
class OtherAppAudioMonitor(
    context: Context,
    private val isOwnPlayerActive: () -> Boolean,
    private val onOthersPlayingChanged: (Boolean) -> Unit,
) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false
    private var othersPlaying = false

    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            evaluate(configs)
        }
    }

    fun start() {
        if (registered) return
        audioManager.registerAudioPlaybackCallback(callback, handler)
        registered = true
        evaluate(audioManager.activePlaybackConfigurations)
    }

    fun stop() {
        if (!registered) return
        audioManager.unregisterAudioPlaybackCallback(callback)
        registered = false
        setOthersPlaying(false)
    }

    /** Gọi lại khi trình phát của app vừa phát hoặc dừng, để tính lại cho đúng. */
    fun refresh() {
        if (registered) evaluate(audioManager.activePlaybackConfigurations)
    }

    private fun evaluate(configs: List<AudioPlaybackConfiguration>) {
        val mediaLike = configs.count { it.audioAttributes.usage in COUNTED_USAGES }
        val own = if (isOwnPlayerActive()) 1 else 0
        setOthersPlaying(mediaLike - own > 0)
    }

    private fun setOthersPlaying(value: Boolean) {
        if (value == othersPlaying) return
        othersPlaying = value
        onOthersPlayingChanged(value)
    }

    private companion object {
        val COUNTED_USAGES = setOf(
            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_GAME,
            AudioAttributes.USAGE_UNKNOWN,
        )
    }
}
