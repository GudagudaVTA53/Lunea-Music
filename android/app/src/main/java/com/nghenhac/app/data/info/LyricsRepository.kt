package com.nghenhac.app.data.info

import com.nghenhac.app.data.ai.AiException
import com.nghenhac.app.data.ai.AiHub
import com.nghenhac.app.data.ai.AiPrompts
import com.nghenhac.app.data.ai.AiRequest
import com.nghenhac.app.data.ai.AiTurn
import com.nghenhac.app.data.ai.cleanText
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.sorting.SortedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import java.io.IOException

/**
 * Lời bài hát: bản đã lưu, lời trong file, rồi mới tới các trang trên mạng.
 * Chỉ lên mạng khi trang Lời đang mở hoặc khi người dùng bấm nút.
 */
class LyricsRepository(
    private val dao: InfoDao,
    private val reader: FileReader,
    private val info: InfoRepository,
    private val hub: AiHub,
    private val recorder: SongDecoder,
    private val settings: SourceSettings,
    private val lyricsReader: LyricsReader,
    net: Net,
) {
    private val lrcLib = LrcLib(net)
    private val netEase = NetEase(net)
    private val kugou = Kugou(net)

    fun observe(trackId: Long): Flow<SavedLyrics?> = dao.observeLyrics(trackId)

    /** Các bản lời đã tìm được của bài gần nhất, để bấm "Tìm lại" chuyển sang bản khác. */
    private var versions: Pair<Long, List<LyricsFound>>? = null

    /** Có lời rồi thì thôi, chưa có thì đọc trong file rồi tìm trên mạng. @return câu báo, null = đã có lời. */
    suspend fun load(item: SortedTrack): String? = withContext(Dispatchers.IO) {
        val saved = dao.lyrics(item.track.id)
        if (saved != null && saved.content.isNotEmpty()) return@withContext null
        val inFile = reader.read(item.track).lyrics
        if (inFile != null) {
            save(item.track, LyricsFound(inFile, FileReader.SOURCE))
            return@withContext null
        }
        // Vừa tìm mà không có thì không hỏi lại mỗi lần mở trang.
        if (saved != null && System.currentTimeMillis() - saved.fetchedAt < RETRY_MS) return@withContext NOT_FOUND
        findOnline(item)
    }

    /** Tìm lại: lấy bản khác với bản đang có. */
    suspend fun again(item: SortedTrack): String? = withContext(Dispatchers.IO) {
        val now = dao.lyrics(item.track.id)?.content.orEmpty()
        val known = versions?.takeIf { it.first == item.track.id }?.second
        if (known == null) {
            val (list, offline) = search(item)
            if (list.isEmpty()) return@withContext if (offline) OFFLINE else NOT_FOUND
            val all = (list + listOfNotNull(reader.read(item.track).lyrics?.let { LyricsFound(it, FileReader.SOURCE) })).distinctBy { it.text }
            versions = item.track.id to all
        }
        val all = versions!!.second
        val next = all[(all.indexOfFirst { it.text == now } + 1) % all.size]
        if (next.text == now) return@withContext "Không có bản khác"
        save(item.track, next)
        null
    }

    private suspend fun findOnline(item: SortedTrack): String? {
        val (list, offline) = search(item)
        val best = list.firstOrNull() ?: return if (offline) OFFLINE else {
            dao.saveLyrics(SavedLyrics(item.track.id, source = "", content = ""))
            NOT_FOUND
        }
        versions = item.track.id to list
        save(item.track, best)
        return null
    }

    /** Hỏi lần lượt các trang đang bật, có lời chạy theo nhạc thì dừng. @return kèm true nếu mọi trang đều không kết nối được. */
    private suspend fun search(item: SortedTrack): Pair<List<LyricsFound>, Boolean> {
        val query = info.lyricsQuery(item)
        val sources: List<suspend () -> List<LyricsFound>> = listOfNotNull(
            suspend { lrcLib.find(query) }.takeIf { settings.isOn(SourceId.LRCLIB) },
            suspend { netEase.lyrics(query) }.takeIf { settings.isOn(SourceId.NETEASE) },
            suspend { kugou.find(query) }.takeIf { settings.isOn(SourceId.KUGOU) },
        )
        val found = ArrayList<LyricsFound>()
        var offline = 0
        for (source in sources) {
            try {
                found += withTimeout(TIMEOUT_MS) { source() }
            } catch (_: TimeoutCancellationException) {
                offline++
            } catch (_: HttpFailure) {
                // Trang từ chối hoặc không có bài này.
            } catch (_: IOException) {
                offline++
            } catch (_: JSONException) {
                // Trang đổi cách trả lời.
            }
        }
        val usable = found.filter { Lrc.parse(it.text).isNotEmpty() }.distinctBy { it.text }.sortedByDescending { Lrc.isSynced(it.text) }
        return usable to (usable.isEmpty() && sources.isNotEmpty() && offline == sources.size)
    }

    private suspend fun save(track: Track, lyrics: LyricsFound) =
        dao.saveLyrics(SavedLyrics(track.id, lyrics.source, lyrics.text.trim()))

    /** Lời người dùng tự dán hoặc sửa. Để trống là xóa. */
    suspend fun edit(track: Track, text: String) = save(track, LyricsFound(text, if (text.isBlank()) "" else YOUR_EDIT))

    /** Phiên âm và dịch phần còn thiếu rồi lưu lại. @return câu báo, null = xong. */
    suspend fun addExtras(track: Track, wanted: Set<LyricsExtra>): String? {
        val saved = dao.lyrics(track.id)?.takeIf { it.content.isNotEmpty() } ?: return null
        return lyricsReader.fill(saved, songName(track), wanted) { filled ->
            // Trong lúc chờ mà lời đã đổi thì bỏ kết quả, vì không còn khớp dòng.
            if (dao.lyrics(track.id)?.content == saved.content) dao.saveLyrics(filled)
        }
    }

    private fun songName(track: Track) = "${track.title} - ${track.artist}"
    // -------------------------------------------------------------------------- AI

    /** Nhờ AI dịch hoặc phiên âm lại từng dòng, thay cho bản đang có. */
    suspend fun addByAi(track: Track, extra: LyricsExtra) {
        val saved = dao.lyrics(track.id) ?: return
        val lines = Lrc.parse(saved.content).map { it.text }
        if (extra !in usefulExtras(lines)) return
        val (result, by) = lyricsReader.byAi(lines, songName(track), extra, saved.translated.takeIf { extra == LyricsExtra.TRANSLATE })
        // Trong lúc chờ mà lời đã đổi thì bỏ kết quả, vì không còn khớp dòng.
        val now = dao.lyrics(track.id)?.takeIf { it.content == saved.content } ?: return
        dao.saveLyrics(
            if (extra == LyricsExtra.TRANSLATE) now.copy(translated = result, translatedBy = by)
            else now.copy(romanized = result, romanizedBy = by),
        )
    }

    /** Gửi tiếng của bài cho AI nghe và chép lời. Chỉ chạy sau khi người dùng xác nhận. */
    suspend fun transcribe(track: Track, onProgress: (Int) -> Unit) {
        val parts = recorder.decode(track)
        if (parts.isEmpty()) throw AiException("Không đọc được file này")
        val lines = ArrayList<LyricLine>()
        var by = ""
        parts.forEachIndexed { index, wav ->
            onProgress(index * 100 / parts.size)
            val start = index * SongDecoder.PART_SECONDS * 1000L
            val reply = hub.ask(
                AiRequest(AiPrompts.TRANSCRIBE, listOf(AiTurn(true, "Transcribe this part.", wav)), AiPrompts.transcriptSchema),
            )
            by = reply.by
            reply.json.optJSONArray("lines").objects().forEach { line ->
                val at = line.optDouble("s", -1.0)
                val text = line.cleanText("t", 300)
                if (text != null && at >= 0 && at <= SongDecoder.PART_SECONDS + 2) lines += LyricLine(start + (at * 1000).toLong(), text)
            }
        }
        if (lines.isEmpty()) throw AiException("Không nghe ra lời")
        save(track, LyricsFound(Lrc.write(lines.sortedBy { it.timeMs }), "$FROM_AI · $by"))
    }

    private companion object {
        const val NOT_FOUND = "Chưa có lời"
        const val OFFLINE = "Không có mạng"
        const val RETRY_MS = 24 * 3_600_000L
        const val TIMEOUT_MS = 40_000L
    }
}
