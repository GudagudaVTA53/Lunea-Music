package com.nghenhac.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.GroupSort
import com.nghenhac.app.data.library.LibraryRepository
import com.nghenhac.app.data.library.SongSort
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.sortedBySong
import com.nghenhac.app.data.library.sortedGroups
import com.nghenhac.app.data.settings.LibrarySettings
import com.nghenhac.app.data.settings.SortScreen
import com.nghenhac.app.data.settings.choice
import com.nghenhac.app.ui.common.SortState
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.SortingRepository
import com.nghenhac.app.data.sorting.SourceEdit
import com.nghenhac.app.ui.theme.CharacterEvent
import com.nghenhac.app.ui.theme.CharacterEventOccurrence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val sorting: SortingRepository,
    private val settings: LibrarySettings,
) : ViewModel() {

    /** null = đang đọc database lần đầu. */
    val tracks: StateFlow<List<Track>?> = repository.tracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Cách sắp xếp đã chọn và số lần nghe. */
    val sort: StateFlow<SortState> = combine(settings.sorts, repository.playStats) { choices, stats ->
        SortState(choices, stats, settings::setSort)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SortState())

    /** Danh sách ở mục Bài hát, theo cách sắp xếp đã chọn. null = đang đọc. */
    val songs: StateFlow<List<Track>?> =
        combine(repository.tracks, settings.sorts, repository.playStats) { tracks, sorts, stats ->
            tracks.sortedBySong(sorts.choice(SortScreen.SONGS, SongSort.NAME_ASC), stats) { it }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val albums: StateFlow<List<AlbumGroup>> = combine(repository.tracks, settings.sorts) { tracks, sorts ->
        tracks.toAlbums().sortedGroups(
            sorts.choice(SortScreen.ALBUMS, GroupSort.NAME),
            name = { it.title }, count = { it.tracks.size }, newest = { it.tracks.maxOf(Track::dateModified) },
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val artists: StateFlow<List<ArtistGroup>> = combine(repository.tracks, settings.sorts) { tracks, sorts ->
        tracks.toArtists().sortedGroups(
            sorts.choice(SortScreen.ARTISTS, GroupSort.NAME),
            name = { it.name }, count = { it.tracks.size }, newest = { it.tracks.maxOf(Track::dateModified) },
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Bài kèm nhóm, dùng cho bảng Bộ nhạc. */
    val sorted: StateFlow<List<SortedTrack>> = sorting.sortedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Nhạc anime, visual novel, game chia theo bộ; Vocaloid chia theo giọng và producer. */
    val sources: StateFlow<SourceLibrary> = sorted
        .map { it.toSources() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SourceLibrary())

    fun setSource(trackId: Long, change: SourceEdit) = sorting.setSource(trackId, change)

    fun resetSource(trackId: Long) = sorting.resetSource(trackId)

    /** Ẩn bài khỏi mọi danh sách. File vẫn còn trong máy. */
    fun hide(trackId: Long) {
        viewModelScope.launch {
            repository.setHidden(trackId, true)
            _message.value = "Đã ẩn"
        }
    }

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    /** Thông báo ngắn hiện ở đáy màn hình sau khi quét. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Báo khi quét xong, có hay không có bài mới (cho nhân vật hoạt hình phản ứng). */
    private val _libraryUpdated = MutableStateFlow<CharacterEventOccurrence?>(null)
    val libraryUpdated: StateFlow<CharacterEventOccurrence?> = _libraryUpdated.asStateFlow()

    init {
        // Mỗi lần mở app quét lại một lần để thấy bài mới chép vào máy.
        rescan(showResult = false)
        watchDeviceMusic()
        // Đổi thư mục nhạc trong Cài đặt thì quét lại ngay.
        settings.folders.drop(1).onEach { rescan() }.launchIn(viewModelScope)
    }

    /**
     * Tự quét lại khi nhạc trong máy thay đổi. Chờ 2 giây yên lặng rồi mới quét,
     * vì chép cả album sẽ báo thay đổi liên tục từng bài.
     */
    @OptIn(FlowPreview::class)
    private fun watchDeviceMusic() {
        repository.deviceMusicChanges
            .debounce(AUTO_RESCAN_DELAY_MS)
            .onEach { rescan(showResult = false) }
            .launchIn(viewModelScope)
    }

    /** Có yêu cầu quét trong lúc đang quét: quét thêm một lượt sau khi xong. */
    private var rescanAgain = false
    private var showNextResult = false

    fun rescan(showResult: Boolean = true) {
        if (_isScanning.value) {
            rescanAgain = true
            showNextResult = showNextResult || showResult
            return
        }
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val result = repository.rescan()
                val event = when {
                    result.added > 0 -> CharacterEvent.LIBRARY_UPDATED
                    // Tự quét ngầm mà không có gì thì thôi, chỉ báo khi tự tay làm mới.
                    showResult -> CharacterEvent.REFRESH_EMPTY
                    else -> null
                }
                if (event != null) _libraryUpdated.value = CharacterEventOccurrence(event, System.currentTimeMillis())
                if (showResult) _message.value = "Quét xong: ${result.total} bài"
            } catch (_: SecurityException) {
                _message.value = "Chưa có quyền đọc nhạc"
            } finally {
                _isScanning.value = false
                if (rescanAgain) {
                    rescanAgain = false
                    val show = showNextResult
                    showNextResult = false
                    rescan(showResult = show)
                }
            }
        }
    }

    fun say(text: String) {
        _message.value = text
    }

    fun messageShown() {
        _message.value = null
    }

    companion object {
        private const val AUTO_RESCAN_DELAY_MS = 2_000L

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                LibraryViewModel(app.appContainer.libraryRepository, app.appContainer.sortingRepository, app.appContainer.librarySettings)
            }
        }
    }
}
