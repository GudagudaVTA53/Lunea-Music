package com.nghenhac.app.playback.audio

import kotlin.math.pow

/** Cân âm lượng theo tag ReplayGain có sẵn trong file. */
enum class ReplayGainMode(val label: String) {
    OFF("Tắt"),
    TRACK("Theo bài"),
    ALBUM("Theo album"),
}

/** Mức cần tăng giảm (dB) và đỉnh âm thanh (1 = kịch trần) đọc từ tag. */
class ReplayGain(
    private val trackGain: Float?,
    private val trackPeak: Float?,
    private val albumGain: Float?,
    private val albumPeak: Float?,
) {
    /** Hệ số nhân vào âm thanh. File không có tag thì giữ nguyên. */
    fun scale(mode: ReplayGainMode): Float {
        val byAlbum = when (mode) {
            ReplayGainMode.OFF -> return 1f
            ReplayGainMode.TRACK -> trackGain == null
            ReplayGainMode.ALBUM -> albumGain != null
        }
        val gain = (if (byAlbum) albumGain else trackGain) ?: return 1f
        val peak = if (byAlbum) albumPeak else trackPeak
        val wanted = 10f.pow(gain / 20f)
        // Không tăng quá đỉnh để khỏi vỡ tiếng. Không rõ đỉnh thì chỉ giảm chứ không tăng.
        return if (peak != null && peak > 0f) minOf(wanted, maxOf(1f / peak, 0f)) else minOf(wanted, 1f)
    }

    companion object {
        private val NUMBER = Regex("[-+]?\\d+(?:\\.\\d+)?")

        /** @param tags tên tag và giá trị, như "REPLAYGAIN_TRACK_GAIN" → "-7.35 dB". */
        fun fromTags(tags: List<Pair<String, String>>): ReplayGain? {
            val byName = tags.associate { (name, value) -> name.trim().uppercase() to value }
            fun number(name: String) = byName[name]?.replace(',', '.')?.let { NUMBER.find(it) }?.value?.toFloatOrNull()
            // File Opus ghi theo chuẩn R128: 1/256 dB, mốc thấp hơn ReplayGain 5 dB.
            fun r128(name: String) = number(name)?.let { it / 256f + 5f }
            val track = number("REPLAYGAIN_TRACK_GAIN") ?: r128("R128_TRACK_GAIN")
            val album = number("REPLAYGAIN_ALBUM_GAIN") ?: r128("R128_ALBUM_GAIN")
            if (track == null && album == null) return null
            return ReplayGain(track, number("REPLAYGAIN_TRACK_PEAK"), album, number("REPLAYGAIN_ALBUM_PEAK"))
        }
    }
}
