package com.nghenhac.app.ui.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.innertubex.pages.AlbumItem
import com.metrolist.innertubex.pages.ArtistItem
import com.metrolist.innertubex.pages.BrowseLink
import com.metrolist.innertubex.pages.Section
import com.metrolist.innertubex.pages.SongItem
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.data.youtube.isVideo
import com.nghenhac.app.data.youtube.names
import com.nghenhac.app.data.youtube.thumbnailAt
import com.nghenhac.app.playback.youTubeMediaId
import com.metrolist.innertubex.pages.YTItem
import com.nghenhac.app.data.youtube.YouTubeFilter
import com.nghenhac.app.data.youtube.YouTubeLibrary
import com.nghenhac.app.data.youtube.YouTubePage
import com.nghenhac.app.data.youtube.YouTubePlace
import com.nghenhac.app.data.youtube.caption
import com.nghenhac.app.data.youtube.download.DownloadRequest
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.search.SearchBox
import com.nghenhac.app.ui.video.VideoPlayerActivity

/** Tab YTB: nghe và xem YouTube Music. Màu lấy theo kiểu giao diện đang dùng. */
@Composable
fun YouTubeScreen(
    currentId: String?,
    contentPadding: PaddingValues,
    /** false khi có màn hình khác đang che. */
    backEnabled: Boolean,
    onMessage: (String) -> Unit,
    onPlay: (List<SongItem>, Int) -> Unit,
    onPlayRadio: (SongItem) -> Unit,
    onQueue: (SongItem, Boolean) -> Unit,
    onPlaylist: (PlayedSong) -> Unit,
    viewModel: YouTubeViewModel = viewModel(factory = YouTubeViewModel.Factory),
) {
    val stack by viewModel.stack.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    var loginOpen by rememberSaveable { mutableStateOf(false) }
    var signOutOpen by rememberSaveable { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<SongItem?>(null) }
    var downloading by remember { mutableStateOf<SongItem?>(null) }
    val context = LocalContext.current
    val entry = stack.last()
    val place = entry.place
    val states = rememberSaveableStateHolder()

    BackHandler(enabled = backEnabled && (stack.size > 1 || query != null)) {
        if (suggestions.isNotEmpty() || (query != null && place !is YouTubePlace.Search)) viewModel.closeSearch() else viewModel.back()
    }

    val openItem = { item: YTItem, page: YouTubePage ->
        if (item !is SongItem) {
            viewModel.open(YouTubePlace.Item(item))
        } else if (place is YouTubePlace.Item && page.vertical || place is YouTubePlace.Library) {
            // Trong album, playlist thì phát cả danh sách.
            onPlay(page.songs, page.songs.indexOf(item).coerceAtLeast(0))
        } else {
            onPlayRadio(item)
        }
    }

    Column(Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding()) {
        TopRow(
            showBack = stack.size > 1 && query == null,
            query = query,
            signedIn = signedIn,
            onBack = viewModel::back,
            onType = viewModel::type,
            onSearch = { viewModel.search(query.orEmpty()) },
            onOpenSearch = viewModel::openSearch,
            onCloseSearch = viewModel::closeSearch,
            onAccount = { if (signedIn) signOutOpen = true else loginOpen = true },
        )
        if (query != null && suggestions.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(suggestions) { text ->
                    Text(
                        text,
                        Modifier.fillMaxWidth().clickable { viewModel.search(text) }.padding(horizontal = 24.dp, vertical = 14.dp),
                    )
                }
            }
            return@Column
        }
        PlaceChips(entry, signedIn, onOpen = viewModel::open, onReplace = viewModel::replace)
        val page = entry.page
        when {
            entry.failed -> Centered {
                Text("Không tải được", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = viewModel::retry, modifier = Modifier.padding(top = 12.dp)) { Text("Thử lại") }
            }
            page == null -> Centered { CircularProgressIndicator() }
            page.sections.isEmpty() && page.title == null -> Centered {
                Text("Không có gì ở đây", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Mỗi trang nhớ chỗ cuộn riêng, quay lại là đúng chỗ cũ.
            else -> states.SaveableStateProvider(entry.id) {
                PageContent(
                    page = page,
                    currentId = currentId,
                    loadingMore = entry.loadingMore,
                    onMore = viewModel::more,
                    onOpen = { openItem(it, page) },
                    onMenu = { menuSong = it },
                    onPlay = onPlay,
                )
            }
        }
    }

    val userLists = context.appContainer.userLists
    val lists by userLists.lists.collectAsStateWithLifecycle()
    menuSong?.let { song ->
        val saved = PlayedSong(youTubeMediaId(song.id), song.title, song.artists.names(), song.thumbnail?.thumbnailAt(544), song.isVideo, (song.durationSeconds ?: 0) * 1_000L)
        SongMenuSheet(
            song = song,
            onDismiss = { menuSong = null },
            actions = SongActions(
                favorite = youTubeMediaId(song.id) in lists.favorites,
                onFavorite = { userLists.toggleFavorite(saved) },
                onPlaylist = { onPlaylist(saved) },
                onRadio = { onPlayRadio(song) },
                onNext = { onQueue(song, true) },
                onQueue = { onQueue(song, false) },
                onVideo = { VideoPlayerActivity.startYouTube(context, DownloadRequest(song.id, song.title, song.caption, song.thumbnail)) },
                onDownload = { downloading = song },
                onArtist = song.artists.firstOrNull { it.id != null }?.let { artist ->
                    { viewModel.open(YouTubePlace.Item(ArtistItem(artist.id.orEmpty(), artist.name, null))) }
                },
                onAlbum = song.album?.let { album ->
                    { viewModel.open(YouTubePlace.Item(AlbumItem(album.id, album.name, null, song.artists))) }
                },
                onLike = if (signedIn) ({ viewModel.setLiked(song.id, true, onMessage) }) else null,
                onUnlike = if (signedIn) ({ viewModel.setLiked(song.id, false, onMessage) }) else null,
            ),
        )
    }

    downloading?.let { song ->
        DownloadSheet(DownloadRequest(song.id, song.title, song.caption, song.thumbnail), onDismiss = { downloading = null })
    }

    if (loginOpen) {
        Dialog(
            onDismissRequest = { loginOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            YouTubeLogin(viewModel, onClose = { loginOpen = false })
        }
    }

    if (signOutOpen) {
        AlertDialog(
            onDismissRequest = { signOutOpen = false },
            title = { Text("Đăng xuất YouTube?") },
            confirmButton = {
                TextButton(onClick = {
                    signOutOpen = false
                    viewModel.signOut()
                }) { Text("Đăng xuất") }
            },
            dismissButton = { TextButton(onClick = { signOutOpen = false }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun TopRow(
    showBack: Boolean,
    query: String?,
    signedIn: Boolean,
    onBack: () -> Unit,
    onType: (String) -> Unit,
    onSearch: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onAccount: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = if (showBack) 4.dp else 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") }
        }
        if (query != null) {
            SearchBox(
                query = query,
                onQueryChange = onType,
                onClose = onCloseSearch,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                placeholder = "Tìm trên YouTube",
                onSearch = onSearch,
            )
        } else {
            Text("YTB", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onOpenSearch) { Icon(Icons.Rounded.Search, contentDescription = "Tìm kiếm") }
            IconButton(onClick = onAccount) {
                Icon(
                    Icons.Rounded.AccountCircle,
                    contentDescription = if (signedIn) "Đăng xuất" else "Đăng nhập",
                    tint = if (signedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Hàng lựa chọn dưới tiêu đề: chủ đề ở Trang chủ, bộ lọc khi tìm, loại trong thư viện. */
@Composable
private fun PlaceChips(
    entry: OpenedPlace,
    signedIn: Boolean,
    onOpen: (YouTubePlace) -> Unit,
    onReplace: (YouTubePlace) -> Unit,
) {
    val place = entry.place
    if (place is YouTubePlace.Item) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (place) {
            is YouTubePlace.Home -> {
                if (signedIn) {
                    SuggestionChip({ onOpen(YouTubePlace.Library(YouTubeLibrary.PLAYLISTS)) }, { Text("Thư viện") })
                }
                SuggestionChip({ onOpen(YouTubePlace.Item(CHARTS)) }, { Text(CHARTS.title) })
                SuggestionChip({ onOpen(YouTubePlace.Item(MOODS)) }, { Text(MOODS.title) })
                entry.page?.chips?.forEach { chip ->
                    val selected = chip.params == place.chip?.params
                    FilterChip(selected, { onReplace(YouTubePlace.Home(chip.takeUnless { selected })) }, { Text(chip.title) })
                }
            }
            is YouTubePlace.Search -> YouTubeFilter.entries.forEach { filter ->
                FilterChip(filter == place.filter, { onReplace(place.copy(filter = filter)) }, { Text(filter.label) })
            }
            is YouTubePlace.Library -> YouTubeLibrary.entries.forEach { kind ->
                FilterChip(kind == place.kind, { onReplace(YouTubePlace.Library(kind)) }, { Text(kind.label) })
            }
            is YouTubePlace.Item -> Unit
        }
    }
}

@Composable
private fun PageContent(
    page: YouTubePage,
    currentId: String?,
    loadingMore: Boolean,
    onMore: () -> Unit,
    onOpen: (YTItem) -> Unit,
    onMenu: (SongItem) -> Unit,
    onPlay: (List<SongItem>, Int) -> Unit,
) {
    val state = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = state.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - LOAD_AHEAD
        }
    }
    LaunchedEffect(nearEnd, page.next) { if (nearEnd && page.next != null) onMore() }

    LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (page.title != null) item { PageHeader(page, onPlay) }
        page.sections.forEach { section ->
            if (section.title != null && section.title != page.title) item { SectionTitle(section, onOpen) }
            section(section, page.vertical, currentId, onOpen, onMenu)
        }
        if (loadingMore) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.section(
    section: Section,
    vertical: Boolean,
    currentId: String?,
    onOpen: (YTItem) -> Unit,
    onMenu: (SongItem) -> Unit,
) {
    val items = section.items
    when {
        items.all { it is BrowseLink } -> item {
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { link -> SuggestionChip({ onOpen(link) }, { Text(link.title) }) }
            }
        }
        vertical || (items.size <= SONG_ROWS && items.all { it is SongItem }) -> items(items) { item ->
            YouTubeRow(item, isCurrent = item is SongItem && item.id == currentId, { onOpen(item) }, onMenu)
        }
        items.all { it is SongItem } -> item {
            LazyHorizontalGrid(
                rows = GridCells.Fixed(SONG_ROWS),
                modifier = Modifier.fillMaxWidth().height(68.dp * SONG_ROWS),
            ) {
                items(items) { item ->
                    YouTubeRow(item, isCurrent = item.id == currentId, { onOpen(item) }, onMenu, Modifier.width(320.dp))
                }
            }
        }
        else -> item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items) { item -> YouTubeCard(item) { onOpen(item) } }
            }
        }
    }
}

@Composable
private fun SectionTitle(section: Section, onOpen: (YTItem) -> Unit) {
    val more = section.more
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (more != null) Modifier.clickable { onOpen(more) } else Modifier)
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(section.title.orEmpty(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (more != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Xem thêm")
    }
}

/** Ảnh lớn, tên, nút phát của album, nghệ sĩ, playlist. */
@Composable
private fun PageHeader(page: YouTubePage, onPlay: (List<SongItem>, Int) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (page.thumbnail != null) {
            Artwork(
                page.thumbnail,
                page.title.orEmpty(),
                size = 200.dp,
                cornerRadius = if (page.roundThumbnail) 100.dp else 8.dp,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
        Text(
            page.title.orEmpty(),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!page.subtitle.isNullOrBlank()) {
            Text(
                page.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        val songs = page.songs
        if (songs.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = { onPlay(songs.shuffled(), 0) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Phát ngẫu nhiên")
                }
                FilledIconButton(onClick = { onPlay(songs, 0) }, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Phát")
                }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

private val CHARTS = BrowseLink("FEmusic_charts", "Bảng xếp hạng")
private val MOODS = BrowseLink("FEmusic_moods_and_genres", "Thể loại")
private const val SONG_ROWS = 4
private const val LOAD_AHEAD = 5
