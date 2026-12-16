package com.nghenhac.app.data.info

import java.nio.charset.Charset
import java.util.Locale

/** Một dòng lời. [timeMs] null = lời không có giờ. */
data class LyricLine(val timeMs: Long?, val text: String)

/** Đọc lời dạng LRC ("[01:23.45]chữ") hoặc chữ thường. */
object Lrc {
    private val STAMP = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]")
    private val WORD_STAMP = Regex("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>")
    private val TAG = Regex("^\\[[a-zA-Z#]+:.*\\]$")
    private val OFFSET = Regex("^\\s*\\[offset:\\s*([+-]?\\d+)\\s*\\]", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

    fun isSynced(content: String): Boolean = content.lineSequence().count { STAMP.matchesAt(it.trim(), 0) } >= 2

    fun parse(content: String): List<LyricLine> {
        val raw = content.removePrefix("\uFEFF").lines().map { it.trim() }
            // NetEase để mấy dòng ghi công dạng JSON ở đầu.
            .filter { !it.startsWith("{\"") && !TAG.matches(it) }
        if (!isSynced(content)) {
            return raw.map { LyricLine(null, it.replace(STAMP, "").trim()) }
                .dropWhile { it.text.isEmpty() }.dropLastWhile { it.text.isEmpty() }
        }
        // Số dương là lời hiện sớm hơn.
        val offset = OFFSET.find(content)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return raw.flatMap { line ->
            val times = ArrayList<Long>()
            var rest = line
            while (true) {
                val m = STAMP.matchAt(rest, 0) ?: break
                times += time(m)
                rest = rest.substring(m.range.last + 1).trimStart()
            }
            val text = rest.replace(WORD_STAMP, "").replace(Regex("\\s+"), " ").trim()
            if (text.isEmpty()) emptyList() else times.map { LyricLine((it - offset).coerceAtLeast(0), text) }
        }.sortedBy { it.timeMs }
    }

    private fun time(m: MatchResult): Long {
        val (minutes, seconds, part) = m.destructured
        val ms = if (part.isEmpty()) 0L else part.padEnd(3, '0').take(3).toLong()
        return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + ms
    }

    fun write(lines: List<LyricLine>): String = lines.joinToString("\n") { line ->
        val t = line.timeMs
        if (t == null) line.text
        else "[%02d:%02d.%02d]%s".format(Locale.ROOT, t / 60_000, t / 1_000 % 60, t / 10 % 100, line.text)
    }

    /** Dòng đang hát ở [positionMs], -1 = chưa tới dòng đầu. */
    fun current(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) / 2
            if ((lines[mid].timeMs ?: Long.MAX_VALUE) <= positionMs) low = mid + 1 else high = mid
        }
        return low - 1
    }
}

/** Lời nằm trong tag ID3 của file MP3. */
object Id3Lyrics {
    /** USLT: lời thường. */
    fun uslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val charset = charset(data[0])
        val start = afterText(data, 4, charset)
        return String(data, start, data.size - start, charset).replace("\r\n", "\n").replace('\r', '\n')
            .trim('\u0000', ' ', '\n', '\uFEFF').ifBlank { null }
    }

    /** SYLT: lời có giờ, đổi ra LRC. Chỉ đọc loại tính giờ bằng mili giây. */
    fun sylt(data: ByteArray): String? {
        if (data.size < 8 || data[4].toInt() != 2) return null
        val charset = charset(data[0])
        var at = afterText(data, 6, charset)
        val pieces = ArrayList<Pair<Long, String>>()
        while (at < data.size) {
            val end = afterText(data, at, charset)
            if (end + 4 > data.size) break
            val text = String(data, at, end - at, charset).trim('\u0000', '\uFEFF')
            val time = (0 until 4).fold(0L) { t, i -> t shl 8 or (data[end + i].toLong() and 0xFF) }
            pieces += time to text
            at = end + 4
        }
        // Có file ghi từng chữ một, có dấu xuống dòng mới là sang câu khác.
        val lines = if (pieces.none { it.second.startsWith("\n") }) pieces.map { LyricLine(it.first, it.second.trim()) } else {
            val out = ArrayList<LyricLine>()
            pieces.forEach { (time, text) ->
                val last = out.lastOrNull()
                if (last == null || text.startsWith("\n")) out += LyricLine(time, text.trimStart('\n'))
                else out[out.lastIndex] = last.copy(text = last.text + text)
            }
            out.map { it.copy(text = it.text.trim()) }
        }
        return lines.filter { it.text.isNotEmpty() }.ifEmpty { null }?.let(Lrc::write)
    }

    private fun charset(code: Byte): Charset = when (code.toInt()) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    /** Vị trí ngay sau ký tự kết thúc của đoạn chữ bắt đầu ở [from]. */
    private fun afterText(data: ByteArray, from: Int, charset: Charset): Int {
        val wide = charset == Charsets.UTF_16 || charset == Charsets.UTF_16BE
        val step = if (wide) 2 else 1
        var i = from
        while (i + step <= data.size) {
            if (data[i].toInt() == 0 && (!wide || data[i + 1].toInt() == 0)) return i + step
            i += step
        }
        return data.size
    }
}
