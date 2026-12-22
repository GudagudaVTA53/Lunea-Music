package com.nghenhac.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.AppContainer
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.ai.AiException
import com.nghenhac.app.data.info.Lrc
import com.nghenhac.app.data.info.LyricsExtra
import com.nghenhac.app.data.info.SavedLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn

/** [lyrics] null = đang tìm hoặc không có, xem [work]. */
data class YouTubeLyricsState(val lyrics: SavedLyrics? = null, val work: LyricsWork = LyricsWork(busy = "Đang tìm lời"))

/** Lời của bài YouTube đang phát. */
@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeLyricsViewModel(private val app: AppContainer) : ViewModel() {

    private data class Song(val id: String, val name: String)

    private val song = MutableStateFlow<Song?>(null)

    val extras: StateFlow<Set<LyricsExtra>> = app.lyricsSettings.extras

    /** Nút nào từng bật thì cứ làm cho xong, tắt đi chỉ là không hiện. */
    private val wanted = extras.runningFold(emptySet<LyricsExtra>()) { all, now -> all + now }.drop(1)

    private val asked = MutableStateFlow(0)
    private var answered = 0

    val state: StateFlow<YouTubeLyricsState> =
        combine(song.filterNotNull(), wanted, asked) { song, wanted, turn -> Triple(song, wanted, turn) }
            .distinctUntilChanged()
            .flatMapLatest { (song, wanted, turn) ->
                val again = turn != answered
                answered = turn
                load(song, wanted, again)
            }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouTubeLyricsState())

    /** Gọi khi trang Lời đang mở. [name] là tên bài và ca sĩ. */
    fun open(id: String, name: String) {
        if (song.value?.id != id) song.value = Song(id, name)
    }

    fun toggle(extra: LyricsExtra) = app.lyricsSettings.toggle(extra)

    fun translateAgain() {
        if (LyricsExtra.TRANSLATE !in extras.value) app.lyricsSettings.toggle(LyricsExtra.TRANSLATE)
        asked.value++
    }

    private suspend fun redo(song: Song, lyrics: SavedLyrics): Pair<SavedLyrics, String?> = try {
        val lines = Lrc.parse(lyrics.content).map { it.text }
        val (text, by) = app.lyricsReader.byAi(lines, song.name, LyricsExtra.TRANSLATE, lyrics.translated)
        val done = lyrics.copy(translated = text, translatedBy = by)
        app.youTubeLyricsStore.save(song.id, done)
        done to null
    } catch (e: AiException) {
        lyrics to e.message
    }

    private fun load(song: Song, wanted: Set<LyricsExtra>, again: Boolean): Flow<YouTubeLyricsState> = flow {
        var lyrics = app.youTubeLyricsStore.load(song.id)
        if (lyrics == null) {
            emit(YouTubeLyricsState())
            lyrics = find(song.id)
        }
        if (lyrics == null) {
            emit(YouTubeLyricsState(work = LyricsWork(message = "Chưa có lời")))
            return@flow
        }
        if (again) {
            emit(YouTubeLyricsState(lyrics, LyricsWork(busy = "Đang dịch lại")))
            val (done, problem) = redo(song, lyrics)
            lyrics = done
            if (problem != null) {
                emit(YouTubeLyricsState(lyrics, LyricsWork(message = problem)))
                return@flow
            }
        }
        if (wanted.isNotEmpty()) emit(YouTubeLyricsState(lyrics, LyricsWork(busy = "Đang dịch")))
        val message = app.lyricsReader.fill(lyrics, song.name, wanted) {
            lyrics = it
            app.youTubeLyricsStore.save(song.id, it)
            emit(YouTubeLyricsState(it, LyricsWork(busy = if (it.translated != null) "AI đang dịch" else "Đang dịch")))
        }
        emit(YouTubeLyricsState(lyrics, LyricsWork(message = message)))
    }

    private suspend fun find(id: String): SavedLyrics? = try {
        app.youTubeRepository.lyrics(id)?.let {
            SavedLyrics(0, if (it.translated != null) "Vietsub của YouTube" else "YouTube", it.content, it.translated)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    companion object {
        val Factory = viewModelFactory {
            initializer { YouTubeLyricsViewModel(checkNotNull(this[APPLICATION_KEY]).appContainer) }
        }
    }
}
