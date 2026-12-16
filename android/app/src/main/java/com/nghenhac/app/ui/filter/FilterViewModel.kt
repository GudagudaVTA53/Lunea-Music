package com.nghenhac.app.ui.filter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.ai.AiProgress
import com.nghenhac.app.data.ai.AiRepository
import com.nghenhac.app.data.library.LibraryRepository
import com.nghenhac.app.data.library.SongSort
import com.nghenhac.app.data.library.sortedBySong
import com.nghenhac.app.data.settings.LibrarySettings
import com.nghenhac.app.data.settings.SortScreen
import com.nghenhac.app.data.settings.choice
import com.nghenhac.app.data.sorting.Language
import com.nghenhac.app.data.sorting.Mood
import com.nghenhac.app.data.sorting.Situation
import com.nghenhac.app.data.sorting.SortProgress
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.SortingRepository
import com.nghenhac.app.data.sorting.SourceType
import com.nghenhac.app.ui.common.SortState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Nhóm đang chọn để lọc. Trong cùng một mục là "hoặc", giữa các mục là "và". */
data class FilterSelection(
    val situation: Situation? = null,
    val moods: Set<Mood> = emptySet(),
    val languages: Set<Language> = emptySet(),
    val genres: Set<String> = emptySet(),
    val sources: Set<SourceType> = emptySet(),
    val vocaloid: Boolean = false,
) {
    val isEmpty: Boolean
        get() = situation == null && moods.isEmpty() && languages.isEmpty() && genres.isEmpty() && sources.isEmpty() &&
            !vocaloid

    fun matches(item: SortedTrack): Boolean {
        val g = item.groups
        if (situation != null && g.situation != situation) return false
        if (moods.isNotEmpty() && g.mood !in moods) return false
        if (languages.isNotEmpty() && g.language !in languages) return false
        if (genres.isNotEmpty() && g.genre !in genres) return false
        if (sources.isNotEmpty() || vocaloid) {
            if (g.source?.type !in sources && !(vocaloid && g.vocaloid != null)) return false
        }
        return true
    }
}

class FilterViewModel(
    private val repository: SortingRepository,
    private val ai: AiRepository,
    val hasAiKey: StateFlow<Boolean>,
    library: LibraryRepository,
    private val settings: LibrarySettings,
) : ViewModel() {

    /** null = đang tải. */
    val all: StateFlow<List<SortedTrack>?> = repository.sortedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _selection = MutableStateFlow(FilterSelection())
    val selection: StateFlow<FilterSelection> = _selection.asStateFlow()

    val sort: StateFlow<SortState> = settings.sorts.map { SortState(it, choose = settings::setSort) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SortState())

    val results: StateFlow<List<SortedTrack>> = combine(all, _selection, settings.sorts, library.playStats) { list, sel, sorts, stats ->
        list.orEmpty().filter(sel::matches)
            .sortedBySong(sorts.choice(SortScreen.FILTER, SongSort.NAME_ASC), stats) { it.track }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val collapsedGroups: StateFlow<Set<String>> = settings.collapsedGroups

    fun toggleGroup(name: String) = settings.toggleGroup(name)

    val progress: StateFlow<SortProgress> = repository.progress

    val aiProgress: StateFlow<AiProgress> = ai.progress

    fun classifyWithAi(again: Boolean) = ai.classify(all.value.orEmpty(), again)

    fun stopAi() = ai.stop()

    /** Đổi tên các bài đã chọn, bỏ gợi ý của các bài còn lại. */
    fun finishNameReview(accepted: Set<Long>) {
        val reviewed = all.value.orEmpty().filter { it.label?.pendingNames != null }.mapTo(HashSet()) { it.track.id }
        ai.finishReview(reviewed, accepted)
    }

    fun resetNames(trackId: Long) = repository.resetNames(trackId)

    fun autoSort() {
        repository.analyzeNew(all.value.orEmpty().map { it.track })
    }

    fun stopSorting() = repository.stop()

    fun toggleSituation(s: Situation) {
        _selection.value = _selection.value.let { it.copy(situation = if (it.situation == s) null else s) }
    }

    fun toggleMood(m: Mood) {
        _selection.value = _selection.value.let { it.copy(moods = it.moods.toggle(m)) }
    }

    fun toggleLanguage(l: Language) {
        _selection.value = _selection.value.let { it.copy(languages = it.languages.toggle(l)) }
    }

    fun toggleGenre(g: String) {
        _selection.value = _selection.value.let { it.copy(genres = it.genres.toggle(g)) }
    }

    fun toggleSource(s: SourceType) {
        _selection.value = _selection.value.let { it.copy(sources = it.sources.toggle(s)) }
    }

    fun toggleVocaloid() {
        _selection.value = _selection.value.let { it.copy(vocaloid = !it.vocaloid) }
    }

    fun clearSelection() {
        _selection.value = FilterSelection()
    }

    fun fixSituation(trackId: Long, s: Situation?) = repository.setSituation(trackId, s)
    fun fixMood(trackId: Long, m: Mood?) = repository.setMood(trackId, m)
    fun fixLanguage(trackId: Long, l: Language?) = repository.setLanguage(trackId, l)

    private fun <T> Set<T>.toggle(v: T): Set<T> = if (v in this) this - v else this + v

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val container = app.appContainer
                FilterViewModel(
                    container.sortingRepository, container.aiRepository, container.aiHub.ready,
                    container.libraryRepository, container.librarySettings,
                )
            }
        }
    }
}
