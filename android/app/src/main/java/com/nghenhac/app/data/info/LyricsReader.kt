package com.nghenhac.app.data.info

import com.nghenhac.app.data.ai.AiException
import com.nghenhac.app.data.ai.AiHub
import com.nghenhac.app.data.ai.AiPrompts
import com.nghenhac.app.data.ai.AiRequest
import com.nghenhac.app.data.ai.AiTurn
import com.nghenhac.app.data.ai.cleanText
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.lang.Character.UnicodeScript
import java.text.Normalizer

/** Cách hiện lời cho người không đọc được tiếng gốc. */
enum class LyricsExtra { TRANSLATE, ROMANIZE }

/** Những cách hiện có ích với lời này: lời chữ Latin thì khỏi phiên âm, lời Việt thì khỏi dịch. */
fun usefulExtras(lines: List<String>): Set<LyricsExtra> = buildSet {
    if (lines.any { !isLatin(it) }) add(LyricsExtra.ROMANIZE)
    if (lines.any { it.isNotBlank() } && (LyricsExtra.ROMANIZE in this || !isVietnamese(lines))) add(LyricsExtra.TRANSLATE)
}

/**
 * Điền Vietsub và phiên âm Latin cho lời.
 * Vietsub: hiện ngay bản của Google Dịch để khỏi chờ, AI dịch cả bài một lượt song song rồi thay vào vì Google dịch sát chữ.
 * Phiên âm: Google Dịch, không được thì máy tự đọc.
 */
class LyricsReader(private val net: Net, private val hub: AiHub) {

    /**
     * Làm những phần trong [wanted] còn thiếu. Mỗi phần xong thì gọi [onStep].
     * @param song tên bài và ca sĩ, để AI hiểu đúng ý bài. @return câu báo, null = ổn.
     */
    suspend fun fill(saved: SavedLyrics, song: String, wanted: Set<LyricsExtra>, onStep: suspend (SavedLyrics) -> Unit): String? = coroutineScope {
        val lines = Lrc.parse(saved.content).map { it.text }
        val bare = saved.translated?.let { lacksMarks(lines, it.split('\n')) } == true
        val lyrics = if (bare) saved.copy(translated = null, translatedBy = null) else saved
        val todo = wanted intersect usefulExtras(lines)
        val romanize = LyricsExtra.ROMANIZE in todo && lyrics.romanized == null
        val translate = LyricsExtra.TRANSLATE in todo && lyrics.translated == null
        // Bản của Google lưu từ trước thì nhờ AI dịch lại cho hay hơn.
        val better = LyricsExtra.TRANSLATE in todo && hub.ready.value && (translate || lyrics.translatedBy == GOOGLE)
        val ai = if (!better) null else async {
            try {
                Result.success(byAi(lines, song, LyricsExtra.TRANSLATE))
            } catch (e: AiException) {
                Result.failure(e)
            }
        }
        var now = lyrics
        var message: String? = null
        if (romanize || translate) {
            val google = try {
                withTimeoutOrNull(GOOGLE_MS) { byGoogle(lines) }
            } catch (e: IOException) {
                message = if (e is HttpFailure) "Chưa dịch được" else "Không có mạng"
                null
            }
            if (google == null && message == null) message = "Google Dịch trả lời quá lâu"
            if (romanize) now = now.copy(romanized = google?.second ?: byDevice(lines), romanizedBy = if (google != null) GOOGLE else DEVICE)
            if (translate && google != null) now = now.copy(translated = google.first, translatedBy = GOOGLE)
            if (now != lyrics) onStep(now)
        }
        if (ai == null) return@coroutineScope message.takeIf { translate }
        ai.await().fold(
            onSuccess = { (text, by) ->
                onStep(now.copy(translated = text, translatedBy = by))
                null
            },
            onFailure = { if (now.translated != null) "${it.message}. Đang dùng $GOOGLE" else it.message },
        )
    }

    /** Bản dịch hoặc phiên âm, kèm tên AI đã làm. */
    suspend fun byAi(lines: List<String>, song: String, extra: LyricsExtra, old: String? = null): Pair<String, String> {
        val translate = extra == LyricsExtra.TRANSLATE
        val before = old?.split('\n')?.takeUnless { lacksMarks(lines, it) }?.let { lines.zip(it).toMap() }.orEmpty()
        val done = HashMap<String, String>()
        var by = ""
        // Điệp khúc lặp lại thì chỉ gửi một lần.
        val unique = lines.filter { it.isNotBlank() }.distinct()
        for (part in unique.chunked(LINES_PER_REQUEST)) {
            val list = JSONArray(part.mapIndexed { i, text -> JSONObject().put("i", i).put("t", text).put("old", before[text]?.ifBlank { null }) })
            val input = JSONObject().put("song", song).put("lines", list)
            suspend fun ask(system: String): List<String> {
                val schema = if (translate) AiPrompts.subtitleSchema else AiPrompts.linesSchema
                val reply = hub.ask(AiRequest(system, listOf(AiTurn(true, input.toString())), schema, quick = !translate))
                by = reply.by
                val out = MutableList(part.size) { "" }
                reply.json.optJSONArray("lines").objects().forEach { line ->
                    val i = line.optInt("i", -1)
                    if (i in part.indices) line.cleanText("t", 400)?.let { out[i] = it }
                }
                return out
            }
            var out = ask(if (translate) AiPrompts.TRANSLATE else AiPrompts.ROMANIZE)
            if (translate && lacksMarks(part, out)) {
                out = ask("${AiPrompts.TRANSLATE}\n${AiPrompts.MARKS_AGAIN}")
                if (lacksMarks(part, out)) throw AiException("AI dịch thiếu dấu")
            }
            out.forEachIndexed { i, text -> if (text.isNotEmpty()) done[part[i]] = text }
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
        private const val GOOGLE_MS = 15_000L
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

private val MARKS = Regex("[\\u0300-\\u036f\\u0111]", RegexOption.IGNORE_CASE)

internal fun lacksMarks(lines: List<String>, texts: List<String>): Boolean {
    val real = texts.filterIndexed { i, text -> text.isNotBlank() && text != lines.getOrNull(i) && text.trim().split(' ').size > 2 }
    return real.size > 2 && real.count { MARKS.containsMatchIn(Normalizer.normalize(it, Normalizer.Form.NFD)) } * 2 < real.size
}

private fun isVietnamese(lines: List<String>): Boolean {
    val latin = lines.filter { it.isNotBlank() && isLatin(it) }
    return latin.isNotEmpty() && latin.count(VIETNAMESE::containsMatchIn) * 3 >= latin.size
}
