package com.nghenhac.app.data.backup

import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import kotlin.math.roundToLong

object M3u {
    class Line(val path: String, val title: String, val artist: String, val seconds: Double, val video: String? = null)

    class Parsed(val name: String, val songs: List<Line>)

    private val INFO = Regex("^#EXTINF:\\s*(-?[\\d.]+)[^,]*,(.*)$")
    private val VIDEO = Regex("(?:youtube\\.com/watch\\?(?:.*&)?v=|youtu\\.be/)([\\w-]{11})")
    const val WATCH = "https://www.youtube.com/watch?v="

    fun decode(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1252"))
    }

    fun write(name: String, songs: List<Line>, folder: String?): String = buildString {
        append("#EXTM3U\r\n#PLAYLIST:").append(oneLine(name)).append("\r\n")
        songs.forEach { song ->
            val label = listOf(oneLine(song.artist), oneLine(song.title)).filter { it.isNotEmpty() }.joinToString(" - ")
            append("#EXTINF:").append(song.seconds.roundToLong().takeIf { it > 0 } ?: -1).append(',').append(label).append("\r\n")
            append(if (folder != null) song.path.removePrefix("$folder/") else song.path).append("\r\n")
        }
    }

    fun parse(text: String): Parsed {
        var name = ""
        var info: MatchResult? = null
        val songs = ArrayList<Line>()
        text.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            if (line.startsWith("#PLAYLIST:")) name = line.removePrefix("#PLAYLIST:").trim()
            INFO.find(line)?.let { info = it }
            if (line.startsWith("#")) return@forEach
            val label = info?.groupValues?.get(2).orEmpty()
            val path = if (line.startsWith("file:", ignoreCase = true)) fileOf(line) else line
            songs += Line(
                path = path,
                title = label.substringAfter(" - ").trim().ifEmpty { path.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.') },
                artist = label.substringBefore(" - ", "").trim(),
                seconds = info?.groupValues?.get(1)?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                video = VIDEO.find(line)?.groupValues?.get(1),
            )
            info = null
        }
        return Parsed(name, songs)
    }

    private fun fileOf(line: String): String = try {
        URLDecoder.decode(line.drop("file:".length).replace("+", "%2B"), "UTF-8")
    } catch (_: IllegalArgumentException) {
        line
    }

    private fun oneLine(text: String) = text.replace(Regex("\\s+"), " ").trim()
}
