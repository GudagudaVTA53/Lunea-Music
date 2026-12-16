package com.nghenhac.app.ui.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.GroupSort
import com.nghenhac.app.data.library.sortedGroups
import com.nghenhac.app.data.settings.LibrarySettings
import com.nghenhac.app.data.settings.SortScreen
import com.nghenhac.app.data.settings.choice
import com.nghenhac.app.data.video.VideoAlbum
import com.nghenhac.app.data.video.VideoEntry
import com.nghenhac.app.data.video.VideoItem
import com.nghenhac.app.data.video.VideoRepository
import com.nghenhac.app.data.video.VideoSort
import com.nghenhac.app.data.video.toAlbums
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Album đang mở cùng danh sách đã sắp xếp. */
class OpenAlbum(val album: VideoAlbum, val videos: List<VideoEntry>, val sort: VideoSort)

class VideoViewModel(
    private val repository: VideoRepository,
    private val settings: LibrarySettings,
) : ViewModel() {

    /** null = chưa đọc xong. */
    private val _videos = MutableStateFlow<List<VideoItem>?>(null)

    val albumSort: StateFlow<GroupSort> = settings.sorts.map { it.choice(SortScreen.VIDEO_ALBUMS, GroupSort.NAME) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupSort.NAME)

    /** Video chia theo bộ phim hoặc thư mục. null = chưa đọc xong. */
    val albums: StateFlow<List<VideoAlbum>?> =
        combine(_videos, repository.albumNames, repository.progress, settings.sorts) { videos, names, progress, sorts ->
            videos?.toAlbums(names, progress)?.sortedGroups(
                sorts.choice(SortScreen.VIDEO_ALBUMS, GroupSort.NAME),
                name = { it.name }, count = { it.videos.size }, newest = { it.newest },
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val openKey = MutableStateFlow<String?>(null)

    val opened: StateFlow<OpenAlbum?> = combine(albums, openKey, settings.sorts) { albums, key, sorts ->
        val album = albums?.firstOrNull { it.key == key } ?: return@combine null
        val chosen = sorts.choice(SortScreen.VIDEO_PAGE, VideoSort.EPISODE)
        val sort = if (chosen == VideoSort.EPISODE && !album.hasEpisodes) VideoSort.NAME else chosen
        OpenAlbum(album, album.sorted(sort), sort)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun open(album: VideoAlbum?) {
        openKey.value = album?.key
    }

    fun sortAlbums(sort: GroupSort) = settings.setSort(SortScreen.VIDEO_ALBUMS, sort)

    fun sortVideos(sort: VideoSort) = settings.setSort(SortScreen.VIDEO_PAGE, sort)

    fun rename(album: VideoAlbum, name: String) {
        viewModelScope.launch { repository.renameAlbum(album.key, name) }
    }

    private var watching = false

    /** Gọi sau khi đã có quyền đọc video. */
    @OptIn(FlowPreview::class)
    fun start() {
        reload()
        if (watching) return
        watching = true
        repository.observeChanges()
            .debounce(2_000)
            .onEach { reload() }
            .launchIn(viewModelScope)
    }

    private fun reload() {
        viewModelScope.launch {
            _videos.value = try {
                repository.loadAll()
            } catch (_: SecurityException) {
                emptyList()
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = checkNotNull(this[APPLICATION_KEY]).appContainer
                VideoViewModel(container.videoRepository, container.librarySettings)
            }
        }
    }
}
