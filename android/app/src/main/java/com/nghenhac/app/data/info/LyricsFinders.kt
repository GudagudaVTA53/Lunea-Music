package com.nghenhac.app.data.info

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** Lời tìm được. [text] là LRC (có giờ) hoặc chữ thường. */
class LyricsFound(val text: String, val source: String)

/** LRCLIB: kho lời mở, không cần khóa. */
internal class LrcLib(private val net: Net) {
    /** Các bản lời khớp với bài, bản có giờ đứng trước. */
    suspend fun find(query: SongQuery): List<LyricsFound> {
        val exact = query.artist?.let { artist ->
            orNull {
                val album = query.album?.let { "&album_name=${enc(it)}" }.orEmpty()
                val time = if (query.durationMs > 0) "&duration=${(query.durationMs + 500) / 1000}" else ""
                JSONObject(net.text("https://lrclib.net/api/get?track_name=${enc(query.title)}&artist_name=${enc(artist)}$album$time"))
            }
        }
        val list = listOfNotNull(exact).toMutableList()
        if (exact?.str("syncedLyrics") == null) {
            for (title in query.titles.take(3)) {
                val artist = query.artist?.let { "&artist_name=${enc(it)}" }.orEmpty()
                list += JSONArray(net.text("https://lrclib.net/api/search?track_name=${enc(title)}$artist")).objects()
                if (list.any { fits(query, it) }) break
                list += JSONArray(net.text("https://lrclib.net/api/search?q=${query.words(title)}")).objects()
                if (list.any { fits(query, it) }) break
            }
        }
        val good = list.filter { it === exact || fits(query, it) }.sortedByDescending { SongMatch.score(query, hit(it)) }
        return (good.mapNotNull { it.str("syncedLyrics") } + good.mapNotNull { it.str("plainLyrics") })
            .distinct().take(6).map { LyricsFound(it, "LRCLIB") }
    }

    private fun hit(r: JSONObject) = SongHit(
        listOfNotNull(r.str("trackName")), listOfNotNull(r.str("artistName")), r.str("albumName"),
        (r.optDouble("duration", 0.0) * 1000).toLong().takeIf { it > 0 },
    )

    private fun fits(query: SongQuery, r: JSONObject) = SongMatch.score(query, hit(r)) >= SongMatch.ENOUGH
}

/** Kugou (không chính thức, tắt sẵn). */
internal class Kugou(private val net: Net) {
    suspend fun find(query: SongQuery): List<LyricsFound> {
        val item = query.tryTitles { title ->
            val name = enc(listOfNotNull(query.artist, title).joinToString(" - "))
            JSONObject(net.text("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&hash=&duration=${query.durationMs}&keyword=$name"))
                .optJSONArray("candidates").objects().bestFor(query) {
                    SongHit(listOfNotNull(it.str("song")), listOfNotNull(it.str("singer")), durationMs = it.optLong("duration"))
                }
        } ?: return emptyList()
        val reply = JSONObject(
            net.text(
                "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8" +
                    "&id=${enc(item.optString("id"))}&accesskey=${enc(item.optString("accesskey"))}",
            ),
        )
        val text = reply.str("content")?.let { runCatching { String(Base64.getDecoder().decode(it)) }.getOrNull() }
        return if (text.isNullOrBlank()) emptyList() else listOf(LyricsFound(text, "Kugou"))
    }
}
