package com.nghenhac.app.data.info

import com.nghenhac.app.data.ai.AiException
import com.nghenhac.app.data.ai.AiHub
import com.nghenhac.app.data.ai.AiPrompts
import com.nghenhac.app.data.ai.AiRequest
import com.nghenhac.app.data.ai.AiTurn
import com.nghenhac.app.data.ai.cleanText
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.lang.Character.UnicodeScript

/** Cách hiện lời cho người không đọc được tiếng gốc. */
enum class LyricsExtra { TRANSLATE, ROMANIZE }

/** Những cách hiện có ích với lời này: lời chữ Latin thì khỏi phiên âm, lời Việt thì khỏi dịch. */
fun usefulExtras(lines: List<String>): Set<LyricsExtra> = buildSet {
    if (lines.any { !isLatin(it) }) add(LyricsExtra.ROMANIZE)
    if (lines.any { it.isNotBlank() } && (LyricsExtra.ROMANIZE in this || !isVietnamese(lines))) add(LyricsExtra.TRANSLATE)
}

/**
 * Điền Vietsub và phiên âm Latin cho lời.
 * Vietsub: AI dịch cả bài một lượt theo thứ tự nhà trong Cài đặt, không được mới dùng Google Dịch vì Google dịch sát chữ.
 * Phiên âm: Google Dịch, không được thì máy tự đọc.
 */
class LyricsReader(private val net: Net, private val hub: AiHub) {

    /**
     * Làm những phần trong [wanted] còn thiếu. Mỗi phần xong thì gọi [onStep], phiên âm trước vì nhanh hơn.
     * @param song tên bài và ca sĩ, để AI hiểu đúng ý bài. @return câu báo, null = ổn.
     */
    suspend fun fill(lyrics: SavedLyrics, song: String, wanted: Set<LyricsExtra>, onStep: suspend (SavedLyrics) -> Unit): String? {
        val lines = Lrc.parse(lyrics.content).map { it.text }
        val todo = wanted intersect usefulExtras(lines)
        var now = lyrics
        var message: String? = null
        if (LyricsExtra.ROMANIZE in todo && now.romanized == null) {
            val google = try {
                byGoogle(lines).second
            } catch (_: IOException) {
                null
            }
            now = now.copy(romanized = google ?: byDevice(lines), romanizedBy = if (google != null) GOOGLE else DEVICE)
            onStep(now)
        }
        if (LyricsExtra.TRANSLATE !in todo) return null
        // Bản của Google lưu từ trước thì nhờ AI dịch lại cho hay hơn.
        if (hub.ready.value && (now.translated == null || now.translatedBy == GOOGLE)) {
            try {
                val (text, by) = byAi(lines, song, LyricsExtra.TRANSLATE)
                onStep(now.copy(translated = text, translatedBy = by))
                return null
            } catch (e: AiException) {
                message = e.message
            }
        }
        if (now.translated != null) return message
        return try {
            onStep(now.copy(translated = byGoogle(lines).first, translatedBy = GOOGLE))
            message
        } catch (e: IOException) {
            message ?: if (e is HttpFailure) "Chưa dịch được" else "Không có mạng"
        }
    }
    /** Bản dịch hoặc phiên âm, kèm tên AI đã làm. */
    suspend fun byAi(lines: List<String>, song: String, extra: LyricsExtra): Pair<String, String> {
        val done = HashMap<String, String>()
        var by = ""
        // Điệp khúc lặp lại thì chỉ gửi một lần.
        val unique = lines.filter { it.isNotBlank() }.distinct()
        for (part in unique.chunked(LINES_PER_REQUEST)) {
            val list = JSONArray(part.mapIndexed { i, text -> JSONObject().put("i", i).put("t", text) })
            val input = JSONObject().put("song", song).put("lines", list)
            val system = if (extra == LyricsExtra.TRANSLATE) AiPrompts.TRANSLATE else AiPrompts.ROMANIZE
            val reply = hub.ask(AiRequest(system, listOf(AiTurn(true, input.toString())), AiPrompts.linesSchema))
            by = reply.by
            reply.json.optJSONArray("lines").objects().forEach { line ->
                val text = part.getOrNull(line.optInt("i", -1)) ?: return@forEach
                line.cleanText("t", 400)?.let { done[text] = it }
            }
        }
        if (done.size * 10 < unique.size * 8) throw AiException("AI dịch thiếu. Thử lại.")
        return lines.joinToString("\n") { done[it].orEmpty() } to by
    }

    /** Đọc chữ bằng bộ đổi chữ của máy, chữ Hán trong bài Nhật thì tra từ điển trong app. */
    private fun byDevice(lines: List<String>): String? {
        val latin = deviceLatin ?: return null
        val japanese = if (lines.any(::hasKana)) JapaneseReading() else null
        return lines.joinToString("\n") { line ->
            if (isLatin(line)) "" else latin(japanese?.kana(line) ?: line).replaceFirstChar(Char::uppercase)
        }
    }

    /** Bản dịch và phiên âm. */
    private suspend fun byGoogle(lines: List<String>): Pair<String, String> {
        val japanese = lines.any(::hasKana)
        val vietnamese = isVietnamese(lines)
        val translated = HashMap<String, String>()
        val romanized = HashMap<String, String>()
        // Điệp khúc lặp lại thì chỉ gửi một lần. Gửi theo từng tiếng để chữ Hán trong bài Nhật không bị đọc kiểu Trung.
        val unique = lines.filter { it.isNotBlank() && !(vietnamese && isLatin(it)) }.distinct()
        unique.groupBy { language(it, japanese) }.forEach { (language, group) ->
            for (part in parts(group)) {
                ask(language, part).forEachIndexed { i, (vi, latin) ->
                    translated[part[i]] = vi
                    if (!isLatin(part[i])) romanized[part[i]] = latin.replaceFirstChar(Char::uppercase)
                }
            }
        }
        return lines.joinToString("\n") { translated[it].orEmpty() } to lines.joinToString("\n") { romanized[it].orEmpty() }
    }

    /** Bản dịch và phiên âm của từng dòng. Số dòng trả về không khớp thì chia đôi rồi hỏi lại. */
    private suspend fun ask(language: String, part: List<String>): List<Pair<String, String>> {
        val text = part.joinToString("\n|\n") { it.replace('|', ' ') }
        val reply = try {
            JSONArray(
                net.text(
                    "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$language&tl=vi&dt=t&dt=rm",
                    body = "q=${enc(text)}",
                    type = "application/x-www-form-urlencoded;charset=utf-8",
                ),
            ).getJSONArray(0)
        } catch (e: JSONException) {
            throw IOException(e.message)
        }
        val pieces = (0 until reply.length()).mapNotNull(reply::optJSONArray)
        val vi = pieces.joinToString("") { if (it.isNull(0)) "" else it.optString(0) }.split('|').map(::oneLine)
        // Phiên âm của cả đoạn nằm ở phần cuối. Tiếng dùng chữ Latin thì không có.
        val latin = pieces.joinToString("") { if (it.isNull(3)) "" else it.optString(3) }.split('|').map(::oneLine)
        return when {
            part.size == 1 -> listOf(vi.joinToString(" ") to latin.joinToString(" "))
            vi.size == part.size && latin.size == part.size -> vi.zip(latin)
            vi.size == part.size && part.all(::isLatin) -> vi.map { it to "" }
            else -> part.chunked((part.size + 1) / 2).flatMap { ask(language, it) }
        }
    }

    private fun parts(lines: List<String>): List<List<String>> {
        val out = ArrayList<MutableList<String>>()
        var length = 0
        for (line in lines) {
            if (out.isEmpty() || length + line.length > MAX_CHARS) {
                out += ArrayList<String>()
                length = 0
            }
            out.last() += line
            length += line.length + 3
        }
        return out
    }

    private fun oneLine(text: String) = text.replace(SPACES, " ").trim()

    companion object {
        private const val GOOGLE = "Google Dịch"
        private const val DEVICE = "Máy"
        private const val MAX_CHARS = 1_200
        private const val LINES_PER_REQUEST = 150
        private val SPACES = Regex("\\s+")

        /** Bộ đổi sang chữ Latin có sẵn trong máy, null = máy không có. */
        var deviceLatin: ((String) -> String)? = null
    }
}

private fun script(char: Char): UnicodeScript = UnicodeScript.of(char.code)

private fun hasKana(line: String) = line.any { script(it) == UnicodeScript.HIRAGANA || script(it) == UnicodeScript.KATAKANA }

private fun isLatin(line: String) = line.none {
    it.isLetter() && script(it) != UnicodeScript.LATIN && script(it) != UnicodeScript.COMMON
}

private fun language(line: String, japanese: Boolean): String = when {
    hasKana(line) -> "ja"
    line.any { script(it) == UnicodeScript.HANGUL } -> "ko"
    line.any { script(it) == UnicodeScript.HAN } -> if (japanese) "ja" else "zh-CN"
    else -> "auto"
}

/** Những chữ chỉ tiếng Việt mới có. */
private val VIETNAMESE = Regex("[ăđơưạảấầẩẫậắằẳẵặẹẻẽếềểễệịỉọỏốồổỗộớờởỡợụủứừửữựỵỷỹ]", RegexOption.IGNORE_CASE)

private fun isVietnamese(lines: List<String>): Boolean {
    val latin = lines.filter { it.isNotBlank() && isLatin(it) }
    return latin.isNotEmpty() && latin.count(VIETNAMESE::containsMatchIn) * 3 >= latin.size
}
