package com.nghenhac.app.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import com.nghenhac.app.ui.home.HomeScreen
import com.nghenhac.app.ui.youtube.EmbedPlayer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.runtime.key
import androidx.lifecycle.compose.LifecycleStartEffect
import com.nghenhac.app.ui.library.LibraryTab
import com.nghenhac.app.ui.library.PlaylistSheet
import com.nghenhac.app.ui.player.PlayerActions
import com.nghenhac.app.ui.player.StageScreen
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.ui.library.LibraryScreen
import com.nghenhac.app.ui.library.LibraryViewModel
import com.nghenhac.app.ui.library.SourceSheet
import com.nghenhac.app.ui.library.TrackMenuSheet
import com.nghenhac.app.ui.ai.AskAiScreen
import com.nghenhac.app.ui.ai.OrganizeScreen
import com.nghenhac.app.ui.audio.EqualizerScreen
import com.nghenhac.app.ui.audio.SoundSheet
import com.nghenhac.app.ui.player.MiniPlayer
import com.nghenhac.app.ui.player.NowPlayingScreen
import com.nghenhac.app.ui.player.PlayerUiState
import com.nghenhac.app.ui.player.LocalPlayerLook
import com.nghenhac.app.ui.player.PlayerViewModel
import com.nghenhac.app.ui.player.QueuePage
import com.nghenhac.app.ui.filter.FilterScreen
import com.nghenhac.app.ui.settings.FemmeAnimationsScreen
import com.nghenhac.app.ui.settings.SettingsScreen
import com.nghenhac.app.ui.stats.StatsScreen
import com.nghenhac.app.ui.theme.StyledBackground
import com.nghenhac.app.ui.theme.CharacterCue
import com.nghenhac.app.ui.theme.LocalCharacterCue
import com.nghenhac.app.ui.theme.LocalCharacterVisible
import androidx.compose.runtime.CompositionLocalProvider
import com.nghenhac.app.data.youtube.download.DownloadRequest
import com.nghenhac.app.ui.update.UpdateNotice
import com.nghenhac.app.ui.video.VideoPlayerActivity
import com.nghenhac.app.ui.video.VideoScreen
import com.nghenhac.app.ui.youtube.YouTubeScreen
import com.nghenhac.app.ui.settings.AiScreen
import com.nghenhac.app.ui.settings.SourcesScreen
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalContext
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.ui.library.ListLook
import com.nghenhac.app.ui.library.LocalListLook
import com.nghenhac.app.data.tags.canEditTags
import com.nghenhac.app.ui.library.LocalEditTags
import com.nghenhac.app.ui.library.LocalSelection
import com.nghenhac.app.ui.library.Selection
import com.nghenhac.app.ui.library.SelectionBar
import com.nghenhac.app.ui.library.TagSheet
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class Destination(val label: String, val icon: ImageVector) {
    HOME("Trang chủ", Icons.Rounded.Home),
    YOUTUBE("YTB", Icons.Rounded.SmartDisplay),
    SONGS("Bài hát", Icons.Rounded.MusicNote),
    LIBRARY("Thư viện", Icons.Rounded.LibraryMusic),
    VIDEO("Video", Icons.Rounded.VideoLibrary),
}

/** Khung chính: nội dung từng tab, thanh phát nhỏ, thanh điều hướng dưới, trình phát lớn. */
@Composable
fun AppRoot(
    libraryViewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
    playerViewModel: PlayerViewModel = viewModel(),
) {
    val tracks by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val songs by libraryViewModel.songs.collectAsStateWithLifecycle()
    val sort by libraryViewModel.sort.collectAsStateWithLifecycle()
    val albums by libraryViewModel.albums.collectAsStateWithLifecycle()
    val artists by libraryViewModel.artists.collectAsStateWithLifecycle()
    val sources by libraryViewModel.sources.collectAsStateWithLifecycle()
    val sorted by libraryViewModel.sorted.collectAsStateWithLifecycle()
    val isScanning by libraryViewModel.isScanning.collectAsStateWithLifecycle()
    val message by libraryViewModel.message.collectAsStateWithLifecycle()
    val live = playerViewModel.state.collectAsStateWithLifecycle()
    // Vị trí phát đổi nửa giây một lần, chỉ thanh phát nhỏ và trình phát lớn đọc [live], phần còn lại khỏi vẽ lại theo.
    val player by remember { derivedStateOf { live.value.copy(positionMs = 0L) } }
    val playerEvent by playerViewModel.events.collectAsStateWithLifecycle()
    val libraryEvent by libraryViewModel.libraryUpdated.collectAsStateWithLifecycle()

    var destination by rememberSaveable { mutableStateOf(Destination.HOME) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var shelf by rememberSaveable { mutableStateOf(LibraryTab.ALBUMS) }
    var openAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var playlistFor by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var playlistOnline by remember { mutableStateOf<PlayedSong?>(null) }
    val pickPlaylist = { song: PlayedSong ->
        playlistOnline = song
        playlistFor = listOf(song.mediaId)
    }
    var editing by rememberSaveable { mutableStateOf<List<Long>>(emptyList()) }
    val selection = remember { Selection() }
    var organizeOpen by rememberSaveable { mutableStateOf(false) }
    var statsOpen by rememberSaveable { mutableStateOf(false) }
    var stageOpen by rememberSaveable { mutableStateOf(false) }
    val userLists = LocalContext.current.appContainer.userLists
    val lists by userLists.lists.collectAsStateWithLifecycle()
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    // Bài đang giữ lâu ở Thư viện, bài đang sửa bộ nhạc, bài đang hỏi AI.
    var menuTrackId by rememberSaveable { mutableStateOf<Long?>(null) }
    var sourceTrackId by rememberSaveable { mutableStateOf<Long?>(null) }
    var equalizerOpen by rememberSaveable { mutableStateOf(false) }
    var soundOpen by rememberSaveable { mutableStateOf(false) }
    var femmeOpen by rememberSaveable { mutableStateOf(false) }
    var aiOpen by rememberSaveable { mutableStateOf(false) }
    var sourcesOpen by rememberSaveable { mutableStateOf(false) }
    var askTrackId by rememberSaveable { mutableStateOf<Long?>(null) }
    val playingTrack = remember(tracks, player.currentMediaId) {
        tracks?.firstOrNull { it.id.toString() == player.currentMediaId }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val openVideo = { playing: PlayerUiState ->
        val id = playing.youTubeId
        if (id != null) {
            scope.launch {
                // Bài chỉ có tiếng thì mở video gần giống nhất, từ đầu vì hai bản lệch nhau.
                val other = if (playing.hasVideo) null else runCatching {
                    context.appContainer.youTubeRepository.findVideo(playing.title, playing.artist)
                }.getOrNull()
                VideoPlayerActivity.startYouTube(
                    context,
                    DownloadRequest(other ?: id, playing.title, playing.artist, playing.artworkUri),
                    if (other == null) playing.positionMs else 0L,
                )
            }
        }
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            libraryViewModel.messageShown()
        }
    }

    BackHandler(enabled = !settingsOpen && destination != Destination.HOME && destination != Destination.YOUTUBE) { destination = Destination.HOME }
    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    // Cho nhân vật hoạt hình biết đang phát hay dừng và sự kiện mới nhất (qua bài, lỗi, quét xong...).
    val phase = when {
        !player.hasMedia -> CharacterCue.Phase.IDLE
        player.isActive -> CharacterCue.Phase.PLAYING
        else -> CharacterCue.Phase.PAUSED
    }
    val cue = CharacterCue(
        phase = phase,
        phaseId = remember(phase) { SystemClock.elapsedRealtimeNanos() },
        pausedByUser = player.pausedByUser,
        mediaId = player.currentMediaId,
        latest = listOfNotNull(playerEvent, libraryEvent).maxByOrNull { it.id },
    )

    // Bị màn hình khác che thì Femme nghỉ.
    val coveredByTool = statsOpen || equalizerOpen || femmeOpen || aiOpen || organizeOpen || sourcesOpen || askTrackId != null
    val playerShown = nowPlayingOpen && player.hasMedia
    val stageShown = stageOpen && player.hasMedia

    val appearance = LocalContext.current.appContainer.appearanceSettings
    val setGrid = remember { { grid: Boolean -> appearance.songGrid = grid } }
    val look by remember {
        appearance.stateFlow()
            .map { state -> ListLook(state.songGrid, state.gridSize, setGrid) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(ListLook(appearance.songGrid, appearance.gridSize, setGrid))

    val playerLook by remember { appearance.stateFlow().map { it.player }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(appearance.player)
    val mascot by remember { appearance.stateFlow().map { it.mascot }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(appearance.mascot)
    val favoriteNow = player.currentMediaId in lists.favorites
    val playingId = player.currentMediaId
    val toggleFavorite: (() -> Unit)? = when {
        playingTrack != null -> ({ userLists.toggleFavorite(playingTrack.id) })
        player.youTubeId != null && playingId != null -> ({
            userLists.toggleFavorite(PlayedSong(playingId, player.title, player.artist, player.artworkUri, player.hasVideo, player.durationMs))
        })
        else -> null
    }

    CompositionLocalProvider(
        LocalListLook provides look,
        LocalPlayerLook provides playerLook,
        LocalCharacterCue provides cue,
        LocalCharacterVisible provides !coveredByTool,
        LocalSelection provides selection,
        LocalEditTags provides { editing = it },
    ) {
        Box(Modifier.fillMaxSize()) {
            StyledBackground(
                running = !playerShown && !stageShown && !coveredByTool,
                moon = destination != Destination.HOME || settingsOpen,
            )
            Scaffold(
                // Mỗi màn hình tự chừa chỗ cho thanh trạng thái, Scaffold chỉ lo phần dưới.
                contentWindowInsets = WindowInsets(0),
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    Column {
                        UpdateNotice()
                        if (selection.on) {
                            SelectionBar(
                                selection = selection,
                                onAlbum = {
                                    val chosen = tracks.orEmpty().filter { it.id in selection.ids }.mapTo(HashSet()) { it.albumId }
                                    selection.add(tracks.orEmpty().filter { it.albumId in chosen })
                                },
                                onEdit = { editing = selection.ids.toList() },
                                onPlaylist = { playlistFor = selection.ids.map { it.toString() } },
                            )
                        }
                        if (player.hasMedia) {
                            MiniPlayer(
                                state = live.value,
                                onOpen = { nowPlayingOpen = true },
                                onPlayPause = playerViewModel::togglePlayPause,
                                onNext = playerViewModel::skipToNext,
                                favorite = favoriteNow,
                                onFavorite = toggleFavorite,
                            )
                        }
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f)) {
                            Destination.entries.forEach { item ->
                                NavigationBarItem(
                                    selected = destination == item && !settingsOpen,
                                    onClick = {
                                        destination = item
                                        settingsOpen = false
                                    },
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                if (settingsOpen) {
                    SettingsScreen(
                        contentPadding = padding,
                        onOpenEqualizer = { equalizerOpen = true },
                        onOpenFemmeAnimations = { femmeOpen = true },
                        onOpenAi = { aiOpen = true },
                        onOpenSources = { sourcesOpen = true },
                        onOpenOrganize = { organizeOpen = true },
                        onBack = { settingsOpen = false },
                    )
                } else when (destination) {
                    Destination.HOME -> {
                        val recent by playerViewModel.history.collectAsStateWithLifecycle()
                        HomeScreen(
                            tracks = tracks.orEmpty(),
                            sorted = sorted,
                            stats = sort.stats,
                            albums = albums,
                            recent = recent,
                            player = player,
                            mascot = mascot,
                            contentPadding = padding,
                            onSettings = { settingsOpen = true },
                            onPlay = playerViewModel::playTracks,
                            onShuffle = playerViewModel::shuffleAll,
                            onContinue = playerViewModel::togglePlayPause,
                            onRecent = playerViewModel::playAgain,
                            onAlbum = {
                                openAlbumId = it.id
                                destination = Destination.LIBRARY
                            },
                            onAllSongs = { destination = Destination.SONGS },
                            onAllAlbums = {
                                openAlbumId = null
                                shelf = LibraryTab.ALBUMS
                                destination = Destination.LIBRARY
                            },
                            onTrackMenu = { menuTrackId = it.id },
                            onHistory = { statsOpen = true },
                        )
                    }

                    Destination.SONGS, Destination.LIBRARY -> CompositionLocalProvider(
                        LocalCharacterVisible provides (!coveredByTool && !playerShown && !stageShown),
                    ) {
                        val songsOnly = destination == Destination.SONGS
                        LibraryScreen(
                            tracks = tracks,
                            songs = songs,
                            sort = sort,
                            albums = albums,
                            artists = artists,
                            sources = sources,
                            isScanning = isScanning,
                            currentMediaId = player.currentMediaId,
                            contentPadding = padding,
                            onRescan = { libraryViewModel.rescan() },
                            onPlay = playerViewModel::playTracks,
                            onShuffle = playerViewModel::shuffleAll,
                            onTrackMenu = { menuTrackId = it.id },
                            songsOnly = songsOnly,
                            tab = shelf,
                            onTab = { shelf = it },
                            openAlbumId = openAlbumId.takeIf { !songsOnly },
                            onOpenAlbum = { openAlbumId = it },
                            lists = lists,
                            userLists = userLists,
                            onPlayItems = playerViewModel::playItems,
                            onShuffleItems = playerViewModel::shuffleItems,
                            onPlaylist = pickPlaylist,
                            onOrganize = { organizeOpen = true },
                            onMessage = libraryViewModel::say,
                            filter = {
                                FilterScreen(
                                    currentMediaId = player.currentMediaId,
                                    contentPadding = PaddingValues(0.dp),
                                    onPlay = playerViewModel::playTracks,
                                    onAskAi = { askTrackId = it },
                                    onEditSource = { sourceTrackId = it },
                                    onHide = libraryViewModel::hide,
                                )
                            },
                        )
                    }

                    Destination.VIDEO -> VideoScreen(contentPadding = padding)

                    Destination.YOUTUBE -> YouTubeScreen(
                        currentId = player.youTubeId,
                        contentPadding = padding,
                        backEnabled = !playerShown && !coveredByTool,
                        onMessage = { scope.launch { snackbarHostState.showSnackbar(it) } },
                        onPlay = playerViewModel::playYouTube,
                        onPlayRadio = playerViewModel::playYouTubeRadio,
                        onQueue = playerViewModel::queueYouTube,
                        onPlaylist = pickPlaylist,
                    )
                }
            }

            AnimatedVisibility(
                visible = playerShown,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                BackHandler(enabled = nowPlayingOpen) { nowPlayingOpen = false }
                CompositionLocalProvider(LocalCharacterVisible provides (!coveredByTool && !stageShown)) { NowPlayingScreen(
                    state = live.value,
                    onClose = { nowPlayingOpen = false },
                    onPlayPause = playerViewModel::togglePlayPause,
                    onNext = playerViewModel::skipToNext,
                    onPrevious = playerViewModel::skipToPrevious,
                    onSeek = playerViewModel::seekTo,
                    onToggleShuffle = playerViewModel::toggleShuffle,
                    onCycleRepeat = playerViewModel::cycleRepeatMode,
                    onVideo = { openVideo(live.value) },
                    originalTitle = playingTrack?.originalTitle,
                    onEqualizer = { soundOpen = true },
                    queue = { QueuePage(live.value, playerViewModel) },
                    onAskAi = playingTrack?.let { track -> { askTrackId = track.id } },
                    favorite = favoriteNow,
                    onFavorite = toggleFavorite,
                    onStage = { stageOpen = true },
                ) }
            }

            val blockedSongs = LocalContext.current.appContainer.blockedSongs
            val blocked by blockedSongs.current.collectAsStateWithLifecycle()
            LifecycleStartEffect(blockedSongs) {
                blockedSongs.screenReady = true
                onStopOrDispose { blockedSongs.screenReady = false }
            }
            LaunchedEffect(blocked, player.currentMediaId, player.isPlaying) {
                if (blocked != null && (player.isPlaying || player.currentMediaId != blocked?.mediaId)) blockedSongs.clear()
            }

            if (stageShown) {
                StageScreen(
                    state = live.value,
                    actions = PlayerActions(
                        playPause = playerViewModel::togglePlayPause,
                        next = playerViewModel::skipToNext,
                        previous = playerViewModel::skipToPrevious,
                        seek = playerViewModel::seekTo,
                        shuffle = playerViewModel::toggleShuffle,
                        repeat = playerViewModel::cycleRepeatMode,
                        favorite = toggleFavorite,
                    ),
                    favorite = favoriteNow,
                    onClose = { stageOpen = false },
                )
            }

            val menuTrack = menuTrackId?.let { id -> tracks?.firstOrNull { it.id == id } }
            if (menuTrack != null) {
                TrackMenuSheet(
                    track = menuTrack,
                    onDismiss = { menuTrackId = null },
                    onAskAi = {
                        menuTrackId = null
                        askTrackId = menuTrack.id
                    },
                    onEditSource = {
                        menuTrackId = null
                        sourceTrackId = menuTrack.id
                    },
                    onHide = {
                        menuTrackId = null
                        libraryViewModel.hide(menuTrack.id)
                    },
                    favorite = menuTrack.id.toString() in lists.favorites,
                    onFavorite = {
                        menuTrackId = null
                        userLists.toggleFavorite(menuTrack.id)
                    },
                    onPlaylist = {
                        menuTrackId = null
                        playlistFor = listOf(menuTrack.id.toString())
                    },
                    onEditTags = {
                        menuTrackId = null
                        editing = listOf(menuTrack.id)
                    },
                    onSelect = {
                        menuTrackId = null
                        selection.start(menuTrack)
                    },
                )
            }

            blocked?.let { song ->
                key(song) {
                    EmbedPlayer(
                        song = song,
                        onNext = {
                            blockedSongs.clear()
                            playerViewModel.skipToNext()
                        },
                        onClose = blockedSongs::clear,
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).widthIn(max = 480.dp),
                    )
                }
            }

            BackHandler(enabled = selection.on && !playerShown && !stageShown && !coveredByTool) { selection.clear() }

            val editedTracks = remember(editing) { tracks.orEmpty().filter { it.id in editing && it.canEditTags } }
            if (editedTracks.isNotEmpty()) {
                TagSheet(
                    tracks = editedTracks,
                    editor = context.appContainer.tagEditor,
                    whileReleased = { ids, block -> playerViewModel.whileReleased(ids, block) },
                    onDismiss = { editing = emptyList() },
                    onDone = {
                        editing = emptyList()
                        selection.clear()
                        libraryViewModel.say(it)
                    },
                )
            }

            if (playlistFor.isNotEmpty()) {
                PlaylistSheet(
                    songs = playlistFor,
                    lists = lists,
                    tracks = tracks.orEmpty(),
                    onDismiss = {
                        playlistFor = emptyList()
                        playlistOnline = null
                    },
                    onToggle = { userLists.toggle(it.id, playlistFor, playlistOnline) },
                    onCreate = { userLists.create(it, playlistFor, playlistOnline) },
                )
            }

            val sourceItem = sourceTrackId?.let { id -> sorted.firstOrNull { it.track.id == id } }
            if (sourceItem != null) {
                SourceSheet(
                    item = sourceItem,
                    library = sources,
                    onDismiss = { sourceTrackId = null },
                    onSave = { libraryViewModel.setSource(sourceItem.track.id, it) },
                    onReset = { libraryViewModel.resetSource(sourceItem.track.id) },
                )
            }

            if (femmeOpen) {
                // Các ô xem trước trong màn hình này vẫn phải chạy.
                CompositionLocalProvider(LocalCharacterVisible provides true) {
                    FemmeAnimationsScreen(onClose = { femmeOpen = false })
                }
            }

            if (statsOpen) StatsScreen(tracks.orEmpty(), sort.stats, playerViewModel::playAgain) { statsOpen = false }

            if (organizeOpen) OrganizeScreen(sorted, onClose = { organizeOpen = false }, onOpenKeys = { aiOpen = true })

            if (aiOpen) AiScreen(onClose = { aiOpen = false })

            if (sourcesOpen) SourcesScreen(onClose = { sourcesOpen = false })

            if (soundOpen) {
                SoundSheet(
                    onDismiss = { soundOpen = false },
                    onEqualizer = {
                        soundOpen = false
                        equalizerOpen = true
                    },
                )
            }

            if (equalizerOpen) EqualizerScreen(onClose = { equalizerOpen = false })

            askTrackId?.let { id -> AskAiScreen(trackId = id, onClose = { askTrackId = null }) }
        }
    }
}
