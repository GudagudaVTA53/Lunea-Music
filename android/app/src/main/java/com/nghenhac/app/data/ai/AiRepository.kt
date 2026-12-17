package com.nghenhac.app.data.ai

import com.nghenhac.app.data.library.hasNonLatinLetters
import com.nghenhac.app.data.sorting.PendingNames
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.TrackLabel
import com.nghenhac.app.data.sorting.TrackLabelDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

/** Tiến độ phân loại bằng AI. [note] là câu báo lỗi hoặc kết quả của lần chạy gần nhất. */
data class AiProgress(val done: Int = 0, val total: Int = 0, val note: String? = null) {
    val running: Boolean get() = total > 0
}

data class AiAnswer(val text: String, val groups: AiGroups)

/**
 * Phân loại bài bằng AI và hỏi đáp về từng bài.
 * Chỉ ghi vào database của app. Tên bài AI gợi ý phải được người dùng duyệt mới đổi.
 */
class AiRepository(
    private val hub: AiHub,
    private val labelDao: TrackLabelDao,
    /** Scope sống cùng app, để rời màn hình Lọc vẫn chạy tiếp. */
    private val appScope: CoroutineScope,
) {
    private val _progress = MutableStateFlow(AiProgress())
    val progress: StateFlow<AiProgress> = _progress.asStateFlow()

    private var job: Job? = null

    /** @param again true: làm lại cả bài đã phân loại. */
    fun classify(items: List<SortedTrack>, again: Boolean) {
        if (job?.isActive == true) return
        val todo = if (again) items else items.filter { it.label?.aiAt == null }
        if (todo.isEmpty()) return
        _progress.value = AiProgress(0, todo.size)
        job = appScope.launch(Dispatchers.Default) {
            var note: String? = null
            try {
                val missed = classifyAll(todo)
                if (missed > 0) note = "Còn $missed bài chưa xong. Bấm lại để làm tiếp."
            } catch (e: AiException) {
                note = e.message
            } finally {
                _progress.value = AiProgress(note = note)
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    /** Gửi từng nhóm bài, tối đa [PARALLEL] nhóm cùng lúc. @return số bài AI bỏ sót. */
    private suspend fun classifyAll(todo: List<SortedTrack>): Int {
        val saved = MutableStateFlow(0)
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            todo.chunked(BATCH).forEach { batch ->
                launch {
                    gate.withPermit {
                        try {
                            val count = classifyBatch(batch)
                            saved.update { it + count }
                        } catch (e: AiException) {
                            // Lỗi khóa, mạng, hết lượt thì dừng hẳn; câu trả lời hỏng thì bỏ qua nhóm này.
                            if (!e.onlyThisRequest) throw e
                        }
                        _progress.update { it.copy(done = it.done + batch.size) }
                    }
                }
            }
        }
        return todo.size - saved.value
    }

    private suspend fun classifyBatch(batch: List<SortedTrack>): Int {
        val input = JSONArray()
        batch.forEachIndexed { i, item -> input.put(AiPrompts.songJson(item).put("i", i)) }
        val reply = hub.ask(
            AiRequest(AiPrompts.CLASSIFY, listOf(AiTurn(fromUser = true, text = input.toString())), AiPrompts.classifySchema),
        )
        val songs = reply.json.optJSONArray("songs") ?: return 0
        val byTrack = HashMap<Long, Pair<SortedTrack, JSONObject>>()
        for (n in 0 until songs.length()) {
            val song = songs.optJSONObject(n) ?: continue
            val item = batch.getOrNull(song.optInt("i", -1)) ?: continue
            byTrack[item.track.id] = item to song
        }
        val now = System.currentTimeMillis()
        labelDao.editAll(byTrack.keys) { old ->
            val (item, song) = byTrack.getValue(old.trackId)
            val groups = song.readGroups()
            val source = song.readSource()
            val vocaloid = if (song.isNull("vocaloid")) null else song.optBoolean("vocaloid")
            old.copy(
                aiLanguage = groups.language,
                aiMood = groups.mood,
                aiSituation = groups.situation,
                aiGenre = groups.genre,
                aiAt = now,
                aiBy = reply.by,
                pendingNames = suggestedNames(item, song, old),
                sourceType = source?.type,
                sourceTitle = source?.title,
                sourceRole = source?.role,
                franchise = source?.franchise,
                isVocaloid = vocaloid,
                voicebanks = if (vocaloid == true) song.readNames("voicebanks") else null,
                producer = if (vocaloid == true) song.cleanText("producer", 100) else null,
            )
        }
        return byTrack.size
    }

    /** Chỉ giữ phần thật sự khác với tên đang có. */
    private fun suggestedNames(item: SortedTrack, song: JSONObject, old: TrackLabel): PendingNames? {
        val title = item.track.originalTitle ?: item.track.title
        val artist = item.track.originalArtist ?: item.track.artist
        val newTitle = song.cleanText("title")?.takeIf { it != title }
        val newArtist = song.cleanText("artist")?.takeIf { it != artist }

        var latin = song.cleanText("titleLatin")
            ?.takeIf { (newTitle ?: title).hasNonLatinLetters() && !it.hasNonLatinLetters() }
        var vi = song.cleanText("titleVi")?.takeIf { latin != null }
        if (latin == old.titleRomanized && vi == old.titleVi) {
            latin = null
            vi = null
        }
        val artistLatin = song.cleanText("artistLatin")?.takeIf {
            (newArtist ?: artist).hasNonLatinLetters() && !it.hasNonLatinLetters() && it != old.artistRomanized
        }
        return PendingNames(newTitle, newArtist, latin, vi, artistLatin).takeIf { it != PendingNames() }
    }

    /** Dùng tên AI gợi ý cho các bài trong [accepted]; các bài còn lại trong [reviewed] thì bỏ gợi ý. */
    fun finishReview(reviewed: Set<Long>, accepted: Set<Long>) {
        appScope.launch(Dispatchers.IO) {
            labelDao.editAll(reviewed) { old ->
                val names = old.pendingNames
                if (names == null || old.trackId !in accepted) old.copy(pendingNames = null) else old.withNames(names)
            }
        }
    }

    /** Hỏi về một bài. [turns] là cả cuộc trò chuyện, câu cuối là câu hỏi mới. */
    suspend fun ask(item: SortedTrack, turns: List<AiTurn>): AiAnswer {
        val reply = hub.ask(AiRequest(AiPrompts.ask(item), turns, AiPrompts.askSchema)).json
        val text = reply.optString("answer").trim()
        if (text.isEmpty()) throw AiException("AI không trả lời. Thử hỏi lại.")
        return AiAnswer(text, reply.readGroups())
    }

    private companion object {
        const val BATCH = 40
        const val PARALLEL = 2
    }
}

/** Nhãn sau khi nhận tên gợi ý. Dùng cả để xem trước trong bảng duyệt. */
fun TrackLabel.withNames(names: PendingNames): TrackLabel = copy(
    titleFixed = names.title ?: titleFixed,
    artistFixed = names.artist ?: artistFixed,
    titleRomanized = names.titleRomanized ?: titleRomanized,
    titleVi = if (names.titleRomanized != null) names.titleVi else titleVi,
    artistRomanized = names.artistRomanized ?: artistRomanized,
    pendingNames = null,
)
