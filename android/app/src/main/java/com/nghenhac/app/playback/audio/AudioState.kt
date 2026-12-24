package com.nghenhac.app.playback.audio

import android.media.AudioDeviceInfo
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.nghenhac.app.data.settings.SpatialMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Định dạng của bài đang phát, đọc từ file. */
data class SourceInfo(
    val codec: String,
    /** Nén không mất tiếng (FLAC, ALAC, WAV...). */
    val lossless: Boolean,
    /** null = file không cho biết. */
    val bits: Int?,
    val sampleRate: Int?,
    val bitrateKbps: Int?,
) {
    /** "FLAC · 24-bit · 96 kHz", "MP3 · 320 kbps · 44,1 kHz" */
    val label: String
        get() = listOfNotNull(
            codec,
            if (lossless) bits?.let { "$it-bit" } else bitrateKbps?.let { "$it kbps" },
            sampleRate?.let(::formatRate),
        ).joinToString(" · ")
}

/** Đường xuất âm thanh đang mở. */
data class OutputInfo(
    val bits: Int,
    val sampleRate: Int,
    /** Đang gửi thẳng tới DAC, hệ thống không trộn. */
    val exact: Boolean,
    val device: AudioDeviceInfo?,
)

fun formatRate(hz: Int): String =
    (if (hz % 1000 == 0) "${hz / 1000}" else "%.1f".format(hz / 1000f).replace('.', ',')) + " kHz"

internal fun Format.toSourceInfo(): SourceInfo {
    val (codec, lossless) = when (sampleMimeType) {
        MimeTypes.AUDIO_FLAC -> "FLAC" to true
        MimeTypes.AUDIO_ALAC -> "ALAC" to true
        MimeTypes.AUDIO_RAW -> "WAV" to true
        MimeTypes.AUDIO_MPEG -> "MP3" to false
        MimeTypes.AUDIO_AAC -> "AAC" to false
        MimeTypes.AUDIO_OPUS -> "Opus" to false
        MimeTypes.AUDIO_VORBIS -> "Ogg Vorbis" to false
        else -> sampleMimeType.orEmpty().substringAfter('/').uppercase() to false
    }
    val rate = listOf(averageBitrate, bitrate, peakBitrate).firstOrNull { it > 0 }
    return SourceInfo(
        codec = codec,
        lossless = lossless,
        bits = (Pcm.bytes(pcmEncoding) * 8).takeIf { it > 0 },
        sampleRate = sampleRate.takeIf { it != Format.NO_VALUE },
        bitrateKbps = rate?.let { (it + 500) / 1000 },
    )
}

/** Trình phát ghi vào đây, màn hình Đang phát đọc ra. Service và giao diện chung một tiến trình. */
class AudioState {
    private val _source = MutableStateFlow<SourceInfo?>(null)
    val source: StateFlow<SourceInfo?> = _source.asStateFlow()

    private val _output = MutableStateFlow<OutputInfo?>(null)
    val output: StateFlow<OutputInfo?> = _output.asStateFlow()

    /** Chế độ Panoramic Sound đang thật sự áp lên nhạc, do luồng phát báo ra. */
    val spatial = MutableStateFlow(SpatialMode.OFF)

    /** Đang giữ nút nghe tiếng gốc để so. */
    val original = MutableStateFlow(false)

    /** Số phiên âm thanh, để mở đúng bảng hiệu ứng của máy. */
    @Volatile var session = 0

    private val mainHandler = Handler(Looper.getMainLooper())
    private var current: AudioTrack? = null

    internal fun setSource(info: SourceInfo?) {
        _source.value = info
        if (info == null) mainHandler.post { current = null; _output.value = null }
    }

    /** Gọi từ luồng phát nhạc mỗi khi mở đường xuất mới. */
    internal fun setOutput(track: AudioTrack?, encoding: Int, sampleRate: Int, exact: Boolean) {
        val bits = when (encoding) {
            C.ENCODING_PCM_FLOAT -> 32
            else -> Pcm.bytes(encoding) * 8
        }
        mainHandler.post {
            current = track
            _output.value = OutputInfo(bits, sampleRate, exact, deviceOf(track))
        }
        // Đổi loa, tai nghe giữa chừng thì cập nhật theo.
        runCatching {
            track?.addOnRoutingChangedListener(
                AudioRouting.OnRoutingChangedListener {
                    if (track === current) _output.value = _output.value?.copy(device = deviceOf(track))
                },
                mainHandler,
            )
        }
    }

    private fun deviceOf(track: AudioTrack?): AudioDeviceInfo? = runCatching { track?.routedDevice }.getOrNull()
}
