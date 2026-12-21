package com.nghenhac.app.playback.audio

import android.os.SystemClock
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.nio.ByteBuffer

/**
 * Áp ReplayGain ngay trước khi âm thanh vào bộ phát.
 * Không dùng AudioProcessor của Media3 vì khi xuất float nó bỏ qua các bộ xử lý tự thêm.
 * Mỗi bài có mức riêng và đổi đúng ở mẫu đầu tiên của bài, nên phát liền mạch không bị khựng.
 */
internal class GainAudioSink(
    sink: AudioSink,
    /** Chỉ nghe, không sửa mẫu âm thanh. */
    private val meter: () -> MusicMeter?,
    private val mode: () -> ReplayGainMode,
    private val tone: ToneEffect,
    private val spatial: SpatialEffect,
    /** Bản gốc phải giữ nguyên từng bit nên không được đổi gì. */
    private val untouched: () -> Boolean,
) : ForwardingAudioSink(sink) {

    private var replayGain: ReplayGain? = null
    private var encoding = 0
    private var channels = 0
    private var sampleRate = 0

    /** Mẩu âm thanh đang gửi dở, và bản đã chỉnh âm lượng của nó. Phải gửi lại đúng bản cũ tới khi xong. */
    private var source: ByteBuffer? = null
    private var sending: ByteBuffer? = null
    private val scaled = PcmBuffer()
    private var doubled = false
    private var samples = FloatArray(0)

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val format = config.format
        encoding = if (format.sampleMimeType == MimeTypes.AUDIO_RAW) format.pcmEncoding else 0
        channels = format.channelCount
        sampleRate = format.sampleRate
        meter()?.newTrack()
        val tags = ArrayList<Pair<String, String>>()
        format.metadata?.let { metadata ->
            for (i in 0 until metadata.length()) {
                when (val entry = metadata[i]) {
                    is VorbisComment -> tags += entry.key to entry.value
                    is TextInformationFrame ->
                        entry.description?.let { name -> tags += name to entry.values.firstOrNull().orEmpty() }
                    is InternalFrame -> tags += entry.description to entry.text
                }
            }
        }
        replayGain = ReplayGain.fromTags(tags)
        // Bài một kênh thì tách thành hai để âm thanh không gian có chỗ làm việc.
        doubled = channels == 1 && Pcm.bytes(encoding) > 0 && !untouched()
        super.configure(if (doubled) config.buildUpon(format.buildUpon().setChannelCount(2).build()) else config)
    }

    private fun AudioSink.AudioSinkConfig.buildUpon(format: Format) = AudioSink.AudioSinkConfig.Builder(format)
        .setPreferredBufferSizeOverride(preferredBufferSizeOverride)
        .setTimeline(timeline)
        .setMediaPeriodId(mediaPeriodId)
        .build()

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (source !== buffer) {
            source = buffer
            meter()?.feed(buffer, encoding, channels, sampleRate, SystemClock.uptimeMillis())
            sending = withGain(buffer)
        }
        val done = super.handleBuffer(checkNotNull(sending), presentationTimeUs, encodedAccessUnitCount)
        if (done) {
            buffer.position(buffer.limit())
            forget()
        }
        return done
    }

    private fun withGain(buffer: ByteBuffer): ByteBuffer {
        val gain = replayGain?.scale(mode()) ?: 1f
        if (Pcm.bytes(encoding) == 0 || untouched()) return buffer
        val outChannels = if (doubled) 2 else channels
        val shaping = tone.active || outChannels == 2 && spatial.active
        if (!shaping && !doubled) {
            if (gain == 1f) return buffer
            return scaled.cleared(buffer.remaining()).also {
                Pcm.scale(buffer, it, encoding, gain)
                it.flip()
            }
        }
        val frames = buffer.remaining() / Pcm.bytes(encoding) / channels
        val size = frames * outChannels
        if (samples.size < size) samples = FloatArray(size)
        Pcm.toFloats(buffer, samples, encoding)
        if (doubled) for (i in frames - 1 downTo 0) {
            samples[i * 2 + 1] = samples[i]
            samples[i * 2] = samples[i]
        }
        if (gain != 1f) for (i in 0 until size) samples[i] *= gain
        tone.process(samples, frames, outChannels, sampleRate)
        if (outChannels == 2) spatial.process(samples, frames, sampleRate)
        return scaled.cleared(size * Pcm.bytes(encoding)).also {
            Pcm.putFloats(samples, size, it, encoding)
            it.flip()
        }
    }

    override fun flush() {
        forget()
        tone.reset()
        spatial.reset()
        super.flush()
    }

    override fun reset() {
        forget()
        super.reset()
    }

    private fun forget() {
        source = null
        sending = null
    }
}
