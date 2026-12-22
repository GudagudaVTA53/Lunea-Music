package com.nghenhac.app.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.AppContainer
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.ai.AiException
import com.nghenhac.app.data.info.CoverFound
import com.nghenhac.app.data.info.FileFacts
import com.nghenhac.app.data.info.FileReader
import com.nghenhac.app.data.info.InfoField
import com.nghenhac.app.data.info.InfoLine
import com.nghenhac.app.data.info.InfoSearch
import com.nghenhac.app.data.info.LyricsExtra
import com.nghenhac.app.data.info.SavedLyrics
import com.nghenhac.app.data.info.TrackInfo
import com.nghenhac.app.data.info.infoLines
import com.nghenhac.app.data.info.knownFindings
import com.nghenhac.app.data.sorting.SortedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** Việc đang làm với lời của một bài. */
data class LyricsWork(
    /** "Đang tìm", "Đang dịch"... null = đang rảnh. */
    val busy: String? = null,
    val message: String? = null,
)

/** Trang Lời và trang Thông tin của bài đang phát. */
@OptIn(ExperimentalCoroutinesApi::class)
class SongViewModel(private val app: AppContainer) : ViewModel() {

    private val trackId = MutableStateFlow<Long?>(null)

    fun show(id: Long?) {
        trackId.value = id
    }

    val item: StateFlow<SortedTrack?> =
        combine(trackId, app.sortingRepository.sortedTracks) { id, list -> list.firstOrNull { it.track.id == id } }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Chờ danh sách tải xong rồi lấy đúng bài đang mở. */
    private suspend fun current(): SortedTrack {
        val id = trackId.filterNotNull().first()
        return item.filterNotNull().first { it.track.id == id }
    }

    private fun <T> perTrack(empty: T, source: (Long) -> Flow<T>): StateFlow<T> =
        trackId.flatMapLatest { id -> if (id == null) flowOf(empty) else source(id).onStart { emit(empty) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), empty)

    // ------------------------------------------------------------------------- lời

    val lyrics: StateFlow<SavedLyrics?> = perTrack(null) { app.lyricsRepository.observe(it) }

    private val works = MutableStateFlow<Map<Long, LyricsWork>>(emptyMap())
    val work: StateFlow<LyricsWork> = combine(trackId, works) { id, all -> all[id] ?: LyricsWork() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsWork())

    /** Đang bật Vietsub, phiên âm. Giữ nguyên khi sang bài khác. */
    val extras: StateFlow<Set<LyricsExtra>> = app.lyricsSettings.extras

    private val jobs = HashMap<Long, Job>()

    /** Mỗi bài chỉ làm một việc một lúc, xong thì phiên âm và dịch nếu đang bật. [block] trả về câu báo, null = xong. */
    private fun run(label: String, block: suspend (SortedTrack) -> String?) {
        val id = trackId.value ?: return
        if (jobs[id]?.isActive == true) return
        jobs[id] = viewModelScope.launch {
            var message: String? = null
            works.update { it + (id to LyricsWork(busy = label)) }
            try {
                // Bài vừa bị ẩn thì không còn trong danh sách, chờ một lúc rồi thôi.
                val song = withTimeoutOrNull(WAIT_ITEM_MS) { item.filterNotNull().first { it.track.id == id } }
                if (song != null) message = withContext(Dispatchers.IO) {
                    block(song) ?: if (extras.value.isEmpty()) null else {
                        works.update { it + (id to LyricsWork(busy = "Đang dịch")) }
                        app.lyricsRepository.addExtras(song.track, extras.value)
                    }
                }
            } catch (e: AiException) {
                message = e.message
            } finally {
                works.update { it + (id to LyricsWork(message = message)) }
            }
        }
    }

    /** Gọi khi trang Lời đang mở: chưa có lời thì tìm. */
    fun openLyrics() = run("Đang tìm lời") { app.lyricsRepository.load(it) }

    fun searchLyricsAgain() = run("Đang tìm lời") { app.lyricsRepository.again(it) }

    fun toggleExtra(extra: LyricsExtra) {
        app.lyricsSettings.toggle(extra)
        val saved = lyrics.value ?: return
        val ready = (if (extra == LyricsExtra.TRANSLATE) saved.translated else saved.romanized) != null
        if (extra in extras.value && !ready) run("Đang dịch") { null }
    }

    fun readByAi() = run("AI đang phiên âm") { item ->
        app.lyricsRepository.addByAi(item.track, LyricsExtra.ROMANIZE)
        null
    }

    fun translateAgain() {
        if (LyricsExtra.TRANSLATE !in extras.value) app.lyricsSettings.toggle(LyricsExtra.TRANSLATE)
        run("Đang dịch lại") { item ->
            app.lyricsRepository.addByAi(item.track, LyricsExtra.TRANSLATE)
            null
        }
    }

    fun saveLyrics(text: String) = run("Đang lưu") {
        app.lyricsRepository.edit(it.track, text)
        null
    }

    fun openLyricsFile(context: Context, uri: Uri) = run("Đang mở") { item ->
        val text = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(MAX_LYRICS_BYTES) }?.let(FileReader::decodeText)
            }.getOrNull()
        }
        // Chọn nhầm file nhạc hay ảnh thì trong đó có ký tự 0.
        if (text.isNullOrBlank() || '\u0000' in text) return@run "Không đọc được file này"
        app.lyricsRepository.edit(item.track, text)
        null
    }

    val canTranscribe: Boolean get() = app.aiHub.canHear

    fun transcribe() = run("Đang chép lời") { item ->
        app.lyricsRepository.transcribe(item.track) { percent ->
            works.update { it + (item.track.id to LyricsWork(busy = "Đang chép lời $percent%")) }
        }
        null
    }

    // --------------------------------------------------------------------- thông tin

    private val info: StateFlow<TrackInfo?> = perTrack(null) { app.infoRepository.observe(it) }

    /** Đọc lại file khi sang bài khác, không đọc lại khi chỉ đổi tên hay nhãn. */
    val file: StateFlow<FileFacts?> = item.distinctUntilChangedBy { it?.track?.run { contentUri to dateModified } }
        .mapLatest { it?.let { item -> app.fileReader.read(item.track) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val lines: StateFlow<List<InfoLine>> = combine(item, file, info) { item, file, info ->
        if (item == null) emptyList() else infoLines(file?.tags.orEmpty(), knownFindings(item), info)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val links = info.map { it?.links.orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val covers = info.map { it?.covers.orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val search: StateFlow<InfoSearch> = combine(trackId, app.infoRepository.searches) { id, all -> all[id] ?: InfoSearch() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InfoSearch())

    fun searchInfo() {
        viewModelScope.launch { app.infoRepository.search(current()) }
    }

    /** Mở trang Thông tin: chỉ tự tìm khi người dùng đã bật trong Cài đặt và bài này chưa tìm lần nào. */
    fun openInfo() {
        if (!app.sourceSettings.state.value.autoSearch) return
        viewModelScope.launch {
            val item = current()
            if (app.infoRepository.observe(item.track.id).first()?.searchedAt == null) app.infoRepository.search(item)
        }
    }

    fun edit(field: InfoField, value: String?) {
        trackId.value?.let { app.infoRepository.edit(it, field, value) }
    }

    // ----------------------------------------------------------------------- ảnh bìa

    private val _coverMessage = MutableStateFlow<String?>(null)
    val coverMessage: StateFlow<String?> = _coverMessage.asStateFlow()

    suspend fun preview(url: String): Bitmap? = app.artworkStore.preview(url)

    private fun cover(block: suspend (uri: String) -> Unit) {
        val uri = item.value?.track?.contentUri ?: return
        viewModelScope.launch {
            _coverMessage.value = null
            try {
                block(uri)
            } catch (_: IOException) {
                _coverMessage.value = "Không lấy được ảnh"
            } catch (_: SecurityException) {
                _coverMessage.value = "Không lấy được ảnh"
            }
        }
    }

    fun useCover(found: CoverFound) = cover { app.artworkStore.useUrl(listOf(it), found.url, found.source, picked = true) }

    fun useDeviceCover(image: Uri) = cover { app.artworkStore.useDevice(it, image) }

    fun removeCover() = cover { app.artworkStore.remove(it) }

    fun restoreCover() = cover { app.artworkStore.restore(it) }

    companion object {
        private const val WAIT_ITEM_MS = 5_000L
        private const val MAX_LYRICS_BYTES = 1024 * 1024

        val Factory = viewModelFactory {
            initializer { SongViewModel(checkNotNull(this[APPLICATION_KEY]).appContainer) }
        }
    }
}

/** Đọc tối đa [limit] byte, để lỡ chọn file rất lớn thì không đầy bộ nhớ. */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
