package com.nghenhac.app.playback.audio

import android.content.Context
import android.media.AudioTrack
import android.os.Build
import androidx.media3.common.C
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import java.nio.ByteBuffer

/**
 * Mở đường xuất âm thanh. Khi bật bit-perfect và có DAC USB hợp, mở đúng định dạng của DAC
 * rồi đổi kiểu mẫu cho khớp, vì Media3 chỉ tự xuất được 16-bit hoặc float.
 */
internal class AppAudioOutputProvider(
    context: Context,
    private val bitPerfect: () -> Boolean,
    private val onOpened: (track: AudioTrack?, config: AudioOutputProvider.OutputConfig, exact: Boolean) -> Unit,
) : ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {

    private val usb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) UsbBitPerfect(context) else null

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        openExact(config)?.let { return it }
        val output = super.getAudioOutput(config)
        onOpened((output as? AudioTrackAudioOutput)?.audioTrack, config, false)
        return output
    }

    private fun openExact(config: AudioOutputProvider.OutputConfig): AudioOutput? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || usb == null) return null
        val sourceBytes = Pcm.bytes(config.encoding)
        if (!bitPerfect() || sourceBytes == 0) {
            usb.clear()
            return null
        }
        val encoding = usb.request(config.sampleRate, config.channelMask, config.encoding) ?: return null
        val exact = config.buildUpon()
            .setEncoding(encoding)
            .setBufferSize(config.bufferSize / sourceBytes * Pcm.bytes(encoding))
            .build()
        val output = try {
            super.getAudioOutput(exact)
        } catch (_: AudioOutputProvider.InitializationException) {
            // DAC từ chối: quay về cách phát thường, còn hơn là im tiếng.
            usb.clear()
            return null
        }
        onOpened((output as? AudioTrackAudioOutput)?.audioTrack, exact, true)
        return if (encoding == config.encoding) output else ConvertingAudioOutput(output, config.encoding, encoding)
    }

    override fun release() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) usb?.clear()
        super.release()
    }
}

/** Đổi kiểu mẫu từ [from] sang [to] ngay trước khi gửi ra DAC. */
private class ConvertingAudioOutput(
    output: AudioOutput,
    private val from: Int,
    private val to: Int,
) : ForwardingAudioOutput(output) {

    private val buffer = PcmBuffer()

    /** Phần đã đổi mà DAC chưa nhận hết. */
    private var waiting: ByteBuffer? = null

    override fun write(source: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        val converted = waiting ?: buffer.cleared(source.remaining() / Pcm.bytes(from) * Pcm.bytes(to)).also {
            if (from == C.ENCODING_PCM_16BIT) Pcm.from16(source, it, to) else Pcm.fromFloat(source, it, to)
            it.flip()
            waiting = it
        }
        val before = converted.remaining()
        val done = super.write(converted, encodedAccessUnitCount, presentationTimeUs)
        // Media3 đếm số byte đã phát qua vị trí đọc của source.
        val samples = (before - converted.remaining()) / Pcm.bytes(to)
        source.position(minOf(source.limit(), source.position() + samples * Pcm.bytes(from)))
        if (done) {
            source.position(source.limit())
            waiting = null
        }
        return done
    }

    override fun flush() {
        waiting = null
        super.flush()
    }
}
