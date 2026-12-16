package com.nghenhac.app.data.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.fetchCaptionText
import com.metrolist.innertubex.models.YouTubeClient
import com.nghenhac.app.data.info.Lrc
import com.nghenhac.app.data.info.LyricLine
import io.ktor.client.statement.bodyAsText
import org.json.JSONArray
import org.json.JSONObject

/** [content] là LRC hoặc chữ thường, [translated] là Vietsub có sẵn, dòng nào ứng với dòng đó của [Lrc.parse]. */
class YouTubeLyrics(val content: String, val translated: String?)

/** Phụ đề do người đăng làm, không lấy phụ đề YouTube tự nghe vì với bài hát thường sai. */
class CaptionSet(val original: List<LyricLine>?, val vietnamese: List<LyricLine>?)

internal class YouTubeCaptions(private val tube: InnerTube) {

    suspend fun read(videoId: String): CaptionSet {
        val player = JSONObject(tube.player(YouTubeClient.IOS, videoId, null, null, null, null, null).bodyAsText())
        val list = player.optJSONObject("captions")?.optJSONObject("playerCaptionsTracklistRenderer")?.optJSONArray("captionTracks")
        val (heard, written) = list.items().partition { it.optString("kind") == "asr" }
        // Phụ đề tự nghe cho biết bài hát bằng tiếng gì.
        val sung = heard.firstOrNull()?.language()
        val foreign = written.filter { it.language() != "vi" }
        val original = foreign.firstOrNull { it.language() == sung } ?: foreign.singleOrNull().takeIf { sung == null }
        return CaptionSet(original?.let { lines(it) }, written.firstOrNull { it.language() == "vi" }?.let { lines(it) })
    }

    private suspend fun lines(track: JSONObject): List<LyricLine> {
        val url = track.getString("baseUrl").replace(FORMAT, "") + "&fmt=json3"
        return JSONObject(tube.fetchCaptionText(url)).optJSONArray("events").items().mapNotNull { event ->
            val text = event.optJSONArray("segs").items().joinToString("") { it.optString("utf8") }
                .replace(SPACES, " ").trim(' ', '♪', '♫')
            if (text.isEmpty()) null else LyricLine(event.optLong("tStartMs"), text)
        }
    }

    private fun JSONObject.language() = optString("languageCode").substringBefore('-')

    private fun JSONArray?.items(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

    private companion object {
        val FORMAT = Regex("&fmt=[^&]*")
        val SPACES = Regex("\\s+")
    }
}

/** Ghép lời của YouTube Music với phụ đề. Có đủ phụ đề gốc và Việt thì dùng cả cặp vì hai bên khớp giờ nhau. */
internal fun combineLyrics(text: String?, captions: CaptionSet?): YouTubeLyrics? {
    val original = captions?.original?.takeIf { it.isNotEmpty() }
    val vietnamese = captions?.vietnamese?.takeIf { it.isNotEmpty() }
    if (original != null && vietnamese != null) {
        val content = Lrc.write(original)
        match(Lrc.parse(content), vietnamese)?.let { return YouTubeLyrics(content, it) }
    }
    if (!text.isNullOrBlank()) return YouTubeLyrics(text, vietnamese?.let { match(Lrc.parse(text), it) })
    return (original ?: vietnamese)?.let { YouTubeLyrics(Lrc.write(it), null) }
}

/** Xếp phụ đề vào đúng dòng theo giờ. null = lời không có giờ, hoặc lệch nhau quá nhiều. */
private fun match(lines: List<LyricLine>, subtitles: List<LyricLine>): String? {
    if (lines.firstOrNull()?.timeMs == null) return null
    val out = arrayOfNulls<String>(lines.size)
    for (subtitle in subtitles) {
        val index = Lrc.current(lines, (subtitle.timeMs ?: continue) + EARLY_MS)
        if (index >= 0) out[index] = listOfNotNull(out[index], subtitle.text).joinToString(" ")
    }
    return if (out.count { it != null } * 10 < lines.size * 7) null else out.joinToString("\n") { it.orEmpty() }
}

/** Phụ đề được phép hiện sớm hơn lời chừng này. */
private const val EARLY_MS = 500L
