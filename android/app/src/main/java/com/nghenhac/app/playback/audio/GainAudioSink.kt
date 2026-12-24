package com.nghenhac.app.playback.audio

import android.os.SystemClock
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.nio.ByteBuffer
import kotlin.math.log10
import kotlin.math.min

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
    /** Smart EQ, Volume Leveler và AutoEQ đang muốn gì. */
    private val tune: () -> Tune,
    private val memory: SongMemory?,
    /** Đang giữ nút nghe tiếng gốc để so. */
    private val original: () -> Boolean,
    /** Bản gốc phải giữ nguyên từng bit nên không được đổi gì. */
    private val untouched: () -> Boolean,
    /** Độ rộng 0..1 khi để máy dựng âm vòm, null = không dùng. */
    private val surround: () -> Float? = { null },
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
    private var upmix: Surround? = null
    private var samples = FloatArray(0)
    private val dither = Dither()
    private var chain: Chain? = null
    private var song = ""
    private var unsaved = 0

    /** Dãy xử lý hai kênh, dựng lại khi đổi tần số mẫu. */
    private class Chain(val rate: Int) {
        val smart = SmartEngine(rate)
        val punch = Punch(rate)
        val limiter = Limiter(rate)
        val heard = Loudness(rate)
        var match: Double? = null
    }

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val format = config.format
        encoding = if (format.sampleMimeType == MimeTypes.AUDIO_RAW) format.pcmEncoding else 0
        channels = format.channelCount
        sampleRate = format.sampleRate
        meter()?.newTrack()
        learn()
        song = songOf(config)
        chain?.smart?.song(memory?.read(song))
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
        val split = channels <= 2 && Pcm.bytes(encoding) > 0 && !untouched() && surround() != null
        upmix = if (split) Surround(sampleRate) else null
        val sent = if (split) Surround.CHANNELS else if (doubled) 2 else channels
        super.configure(if (sent != channels) config.buildUpon(format.buildUpon().setChannelCount(sent).build()) else config)
    }

    private fun songOf(config: AudioSink.AudioSinkConfig): String {
        val timeline = config.timeline ?: return ""
        val index = config.mediaPeriodId?.let { timeline.getIndexOfPeriod(it.periodUid) } ?: return ""
        if (index < 0) return ""
        val window = timeline.getPeriod(index, Timeline.Period()).windowIndex
        return timeline.getWindow(window, Timeline.Window()).mediaItem.mediaId
    }

    private fun chainFor(rate: Int): Chain = chain?.takeIf { it.rate == rate } ?: Chain(rate).also {
        it.smart.song(memory?.read(song))
        chain = it
    }

    private fun learn() {
        unsaved = 0
        if (song.isNotEmpty()) chain?.smart?.learnt()?.let { memory?.save(song, it) }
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
        val stereo = outChannels == 2
        val wish = tune().let { if (mode() != ReplayGainMode.OFF && replayGain != null) it.copy(level = false) else it }
        val shaping = tone.active || stereo && (chain != null || spatial.active || wish.active)
        val upmix = upmix
        if (!shaping && !doubled && upmix == null) {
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
        val chain = if (stereo && shaping) chainFor(sampleRate) else null
        val plain = original()
        if (chain != null) {
            if (!plain) {
                chain.match = null
            } else if (chain.match == null) {
                val before = chain.smart.heard.power
                val after = chain.heard.power
                chain.match = if (before > 1e-9 && after > 1e-9) min(6.0, 10 * log10(after / before)) else 0.0
            }
            chain.heard.hold = plain
            chain.punch.use(wish.punch && !plain)
            chain.smart.use(wish.copy(original = chain.match))
            chain.smart.process(samples, frames)
        }
        if (gain != 1f && !(plain && stereo)) for (i in 0 until size) samples[i] *= gain
        tone.process(samples, frames, outChannels, sampleRate)
        if (chain != null) {
            spatial.process(samples, frames, sampleRate)
            for (i in 0 until frames) {
                chain.punch.step(samples, i * 2)
                chain.limiter.step(samples, i * 2)
                chain.heard.step(samples[i * 2].toDouble(), samples[i * 2 + 1].toDouble())
            }
            unsaved += frames
            if (unsaved > sampleRate * SAVE_SECONDS) learn()
        }
        val sent = if (upmix == null) size else frames * Surround.CHANNELS
        val ready = upmix?.process(samples, frames, surround() ?: 0f) ?: samples
        return scaled.cleared(sent * Pcm.bytes(encoding)).also {
            Pcm.putFloats(ready, sent, it, encoding, dither)
            it.flip()
        }
    }

    override fun flush() {
        forget()
        tone.reset()
        spatial.reset()
        chain?.let {
            it.punch.reset()
            it.limiter.reset()
            // Đã tắt hết thì thôi đi qua dãy này, trả lại đúng từng mẫu.
            if (!it.smart.busy && !tune().active && !spatial.active) {
                learn()
                chain = null
            }
        }
        super.flush()
    }

    override fun reset() {
        forget()
        learn()
        super.reset()
    }

    private fun forget() {
        source = null
        sending = null
    }

    private companion object {
        const val SAVE_SECONDS = 15
    }
}
