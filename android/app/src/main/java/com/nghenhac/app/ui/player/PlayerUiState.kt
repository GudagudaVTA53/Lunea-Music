package com.nghenhac.app.ui.player

import androidx.media3.common.Player

/** Những gì giao diện cần biết về trình phát. */
data class PlayerUiState(
    val hasMedia: Boolean = false,
    val currentMediaId: String? = null,
    /** Địa chỉ file đang phát, dùng để lấy ảnh bìa. */
    val currentUri: String? = null,
    /** Ảnh bìa trên mạng của bài YouTube, hoặc địa chỉ bài để đọc ảnh trong file. */
    val artworkUri: String? = null,
    /** Mã bài YouTube, null nếu là bài trong máy. */
    val youTubeId: String? = null,
    /** Bài YouTube có hình thật, không phải ảnh bìa đứng yên. */
    val hasVideo: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    /** Đang phát, hoặc đang tải bài để phát tiếp. Không chớp tắt lúc chuyển bài như [isPlaying]. */
    val isActive: Boolean = false,
    /** Dừng vì bấm dừng, không phải vì hết bài hay lỗi. */
    val pausedByUser: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)
