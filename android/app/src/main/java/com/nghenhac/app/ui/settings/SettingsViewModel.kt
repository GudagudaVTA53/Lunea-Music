package com.nghenhac.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.LibraryRepository
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.data.settings.AppearanceSettings
import com.nghenhac.app.data.settings.FolderChoice
import com.nghenhac.app.data.settings.LibrarySettings
import com.nghenhac.app.data.settings.OtherAppAudioMode
import com.nghenhac.app.data.settings.PlaybackSettings
import com.nghenhac.app.data.settings.ThemeColor
import com.nghenhac.app.data.settings.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.nghenhac.app.widget.PlayerWidget
import com.nghenhac.app.widget.WidgetState
import com.nghenhac.app.data.settings.GridSize
import com.nghenhac.app.data.settings.PlayerLook

data class SettingsUiState(
    val themeMode: ThemeMode,
    val style: AppStyle,
    val color: ThemeColor,
    val pureBlack: Boolean,
    val effectsEnabled: Boolean,
    val otherAppAudioMode: OtherAppAudioMode,
    val pauseForAppCalls: Boolean,
    val translateTitles: Boolean,
    val songGrid: Boolean,
    val gridSize: GridSize,
    val player: PlayerLook,
    val mascot: Boolean,
)

class SettingsViewModel(
    private val playback: PlaybackSettings,
    private val appearance: AppearanceSettings,
    private val library: LibraryRepository,
    private val librarySettings: LibrarySettings,
    /** Vẽ lại widget (đổi kiểu giao diện thì widget đổi theo, ví dụ có Femme). */
    private val refreshWidget: () -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        playback.changes().onEach { _state.value = read() }.launchIn(viewModelScope)
        appearance.stateFlow().onEach {
            _state.value = read()
            refreshWidget()
        }.launchIn(viewModelScope)
    }

    fun setThemeMode(mode: ThemeMode) {
        appearance.themeMode = mode
    }

    fun setStyle(style: AppStyle) {
        appearance.style = style
    }

    fun setColor(color: ThemeColor) {
        appearance.color = color
    }

    fun setPureBlack(enabled: Boolean) {
        appearance.pureBlack = enabled
    }

    fun setEffectsEnabled(enabled: Boolean) {
        appearance.effectsEnabled = enabled
    }

    fun setOtherAppAudioMode(mode: OtherAppAudioMode) {
        playback.otherAppAudioMode = mode
    }

    fun setPauseForAppCalls(enabled: Boolean) {
        playback.pauseForAppCalls = enabled
    }

    /** Đổi thư mục là Thư viện tự quét lại. */
    val folders: StateFlow<FolderChoice> = librarySettings.folders

    fun setFolders(choice: FolderChoice) = librarySettings.setFolders(choice)

    val hiddenTracks: StateFlow<List<Track>> = library.hiddenTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun unhide(track: Track) {
        viewModelScope.launch { library.setHidden(track.id, false) }
    }

    fun setTranslateTitles(enabled: Boolean) {
        appearance.translateTitles = enabled
    }

    fun setSongGrid(enabled: Boolean) {
        appearance.songGrid = enabled
    }

    fun setGridSize(size: GridSize) {
        appearance.gridSize = size
    }

    fun setMascot(enabled: Boolean) {
        appearance.mascot = enabled
    }

    fun setPlayerLook(look: PlayerLook) {
        appearance.player = look
    }

    private fun read() = SettingsUiState(
        themeMode = appearance.themeMode,
        style = appearance.style,
        color = appearance.color,
        pureBlack = appearance.pureBlack,
        effectsEnabled = appearance.effectsEnabled,
        otherAppAudioMode = playback.otherAppAudioMode,
        pauseForAppCalls = playback.pauseForAppCalls,
        translateTitles = appearance.translateTitles,
        songGrid = appearance.songGrid,
        gridSize = appearance.gridSize,
        player = appearance.player,
        mascot = appearance.mascot,
    )

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val container = app.appContainer
                SettingsViewModel(
                    playback = container.playbackSettings,
                    appearance = container.appearanceSettings,
                    library = container.libraryRepository,
                    librarySettings = container.librarySettings,
                    refreshWidget = { PlayerWidget.update(app, WidgetState.load(app), artwork = null) },
                )
            }
        }
    }
}
