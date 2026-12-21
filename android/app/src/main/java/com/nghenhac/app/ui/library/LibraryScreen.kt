package com.nghenhac.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.remember
import com.nghenhac.app.ui.search.SearchBox
import com.nghenhac.app.ui.search.SearchResults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.GroupSort
import com.nghenhac.app.data.library.SongSort
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.Lists
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.playback.toMediaItem
import com.nghenhac.app.playback.youTubeId
import com.nghenhac.app.playback.youTubeMediaItem
import androidx.media3.common.MediaItem
import com.nghenhac.app.data.library.UserLists
import com.nghenhac.app.ui.common.rememberSorted
import com.nghenhac.app.data.settings.SortScreen
import com.nghenhac.app.data.settings.choice
import com.nghenhac.app.ui.common.SongSortButton
import com.nghenhac.app.ui.common.SortButton
import com.nghenhac.app.ui.common.SortState
import com.nghenhac.app.ui.theme.AnimatedCharacter
import androidx.compose.foundation.layout.fillMaxHeight
import com.nghenhac.app.ui.theme.LocalStyle
import com.nghenhac.app.ui.common.rememberArtwork
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow

enum class LibraryTab(val label: String) {
    ALBUMS("Album"),
    ARTISTS("Nghệ sĩ"),
    PLAYLISTS("Playlist"),
    FAVORITES("Yêu thích"),
    FOLDERS("Thư mục"),
    FILTER("Lọc"),
    SOURCES("Bộ sưu tập"),
}

/** Tab Thư viện: bài hát, album, nghệ sĩ, bộ sưu tập (anime, visual novel, Vocaloid). Kéo danh sách xuống để quét lại nhạc trong máy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    tracks: List<Track>?,
    /** [tracks] theo cách sắp xếp đã chọn. */
    songs: List<Track>?,
    sort: SortState,
    albums: List<AlbumGroup>,
    artists: List<ArtistGroup>,
    sources: SourceLibrary,
    isScanning: Boolean,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    onRescan: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    /** Giữ lâu một bài. */
    onTrackMenu: (Track) -> Unit,
    songsOnly: Boolean,
    tab: LibraryTab,
    onTab: (LibraryTab) -> Unit,
    openAlbumId: Long?,
    onOpenAlbum: (Long?) -> Unit,
    lists: Lists,
    userLists: UserLists,
    onPlayItems: (List<MediaItem>, Int) -> Unit,
    onShuffleItems: (List<MediaItem>) -> Unit,
    onPlaylist: (PlayedSong) -> Unit,
    onOrganize: () -> Unit,
    onMessage: (String) -> Unit,
    filter: @Composable () -> Unit,
) {
    val byId = remember(tracks) { tracks.orEmpty().associateBy { it.id } }
    val online = remember(lists.online) { lists.online.associateBy { onlineKey(it.mediaId) } }
    val row = { id: String -> id.toLongOrNull()?.let(byId::get) ?: online[onlineKey(id)]?.toRow() }
    val favorites = remember(byId, lists.favorites, online) { lists.favorites.asReversed().mapNotNull(row) }
    val mixedId = currentMediaId?.let { id -> if (youTubeId(id) != null) onlineKey(id).toString() else id }
    val items = { list: List<Track> -> list.map { online[it.id]?.toMediaItem() ?: it.toMediaItem() } }
    val playMixed = { list: List<Track>, index: Int -> onPlayItems(items(list), index) }
    val shuffleMixed = { list: List<Track> -> onShuffleItems(items(list)) }
    var onlineMenu by remember { mutableStateOf<PlayedSong?>(null) }
    val mixedMenu = { track: Track -> online[track.id]?.let { onlineMenu = it } ?: onTrackMenu(track) }
    val playlists = remember(byId, lists.playlists, online) { lists.playlists.map { OpenList(it, it.songs.mapNotNull(row)) } }
    var openListId by rememberSaveable { mutableStateOf<String?>(null) }
    val openedList = openListId?.let { id -> playlists.firstOrNull { it.playlist.id == id } }
    var folder by rememberSaveable { mutableStateOf(listOf<String>()) }
    BackHandler(enabled = !songsOnly && tab == LibraryTab.FOLDERS && folder.isNotEmpty()) { folder = folder.dropLast(1) }
    BackHandler(enabled = openedList != null) { openListId = null }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val closeSearch = {
        query = ""
        searchOpen = false
    }
    // Album hoặc nghệ sĩ đang mở (lưu bằng khóa để giữ được khi xoay màn hình).
    var openArtist by rememberSaveable { mutableStateOf<String?>(null) }

    val openedAlbum = openAlbumId?.let { id -> albums.firstOrNull { it.id == id } }
    val openedArtist = openArtist?.let { name -> artists.firstOrNull { it.name == name } }

    // Đường đi trong Bộ sưu tập: nhóm mẹ, rồi bộ đang mở (bộ không còn nữa thì bỏ qua).
    var sourcePath by rememberSaveable { mutableStateOf(listOf<String>()) }
    val openPath = sourcePath.filterIndexed { i, id -> i == 0 || sources.find(id) != null }
    val openedParent = openPath.firstOrNull()?.let { name -> SourceParent.entries.firstOrNull { it.name == name } }
    val openedSeries = openPath.drop(1).lastOrNull()?.let(sources::find)
    val closeSource = { sourcePath = openPath.dropLast(1) }
    BackHandler(enabled = openedParent != null) { closeSource() }

    BackHandler(enabled = openedAlbum != null || openedArtist != null) {
        onOpenAlbum(null)
        openArtist = null
    }
    BackHandler(enabled = searchOpen && openedAlbum == null && openedArtist == null && openedParent == null) { closeSearch() }

    onlineMenu?.let { song ->
        ModalBottomSheet(onDismissRequest = { onlineMenu = null }) {
            Text(song.title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.padding(start = 12.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
                TextButton(onClick = {
                    userLists.toggleFavorite(song)
                    onlineMenu = null
                }) { Text(if (song.mediaId in lists.favorites) "Bỏ yêu thích" else "Yêu thích") }
                TextButton(onClick = {
                    onlineMenu = null
                    onPlaylist(song)
                }) { Text("Thêm vào playlist") }
                openedList?.let { opened ->
                    TextButton(onClick = {
                        userLists.toggle(opened.playlist.id, listOf(song.mediaId))
                        onlineMenu = null
                    }) { Text("Bỏ khỏi playlist này") }
                }
            }
        }
    }

    when {
        openedAlbum != null -> CollectionDetail(
            title = openedAlbum.title,
            subtitle = openedAlbum.artist,
            tracks = openedAlbum.tracks,
            roundArtwork = false,
            currentMediaId = currentMediaId,
            contentPadding = contentPadding,
            onBack = { onOpenAlbum(null) },
            onPlay = onPlay,
            onShuffle = onShuffle,
            onTrackMenu = onTrackMenu,
            sortScreen = SortScreen.ALBUM_PAGE,
            sort = sort,
        )

        openedArtist != null -> CollectionDetail(
            title = openedArtist.name,
            subtitle = if (openedArtist.isCombo) "Kết hợp" else "Nghệ sĩ",
            tracks = openedArtist.tracks,
            roundArtwork = true,
            currentMediaId = currentMediaId,
            contentPadding = contentPadding,
            onBack = { openArtist = null },
            onPlay = onPlay,
            onShuffle = onShuffle,
            onTrackMenu = onTrackMenu,
            sortScreen = SortScreen.ARTIST_PAGE,
            sort = sort,
        )

        openedList != null -> CollectionDetail(
            title = openedList.playlist.name,
            subtitle = "Playlist",
            tracks = openedList.tracks,
            roundArtwork = false,
            currentMediaId = mixedId,
            contentPadding = contentPadding,
            onBack = { openListId = null },
            onPlay = playMixed,
            onShuffle = shuffleMixed,
            onTrackMenu = mixedMenu,
            showTrackArtwork = true,
            sortScreen = SortScreen.PLAYLIST_PAGE,
            sort = sort,
            defaultSort = SongSort.DEFAULT,
            action = {
                PlaylistActions(
                    openedList.playlist,
                    openedList.tracks,
                    online,
                    onMessage = onMessage,
                    onRename = { userLists.rename(openedList.playlist.id, it) },
                    onDelete = {
                        userLists.delete(openedList.playlist.id)
                        openListId = null
                    },
                )
            },
        )

        openedSeries != null -> CollectionDetail(
            title = openedSeries.name,
            subtitle = openedSeries.subtitle,
            tracks = openedSeries.tracks,
            roundArtwork = false,
            currentMediaId = currentMediaId,
            contentPadding = contentPadding,
            onBack = closeSource,
            onPlay = onPlay,
            onShuffle = onShuffle,
            onTrackMenu = onTrackMenu,
            showTrackArtwork = true,
            trackSubtitle = openedSeries::describe,
            sortScreen = SortScreen.SOURCE_PAGE,
            sort = sort,
            defaultSort = SongSort.DEFAULT,
            action = openedSeries.combinedId?.let { id ->
                { TextButton(onClick = { sourcePath = openPath + id }) { Text("Cả bộ") } }
            },
        )

        openedParent != null -> SourceSeriesList(
            parent = openedParent,
            library = sources,
            contentPadding = contentPadding,
            onBack = closeSource,
            onOpen = { sourcePath = openPath + it.id },
        )

        else -> Column(Modifier.fillMaxSize().padding(contentPadding)) {
            val nowPlaying = remember(tracks, currentMediaId) {
                tracks?.firstOrNull { it.id.toString() == currentMediaId }
            }
            Header(
                query = query,
                onQueryChange = { query = it },
                searchOpen = searchOpen,
                onOpenSearch = { searchOpen = true },
                onCloseSearch = closeSearch,
                nowPlaying = nowPlaying,
                title = if (songsOnly) "Bài hát" else "Thư viện",
                banner = songsOnly,
            )
            if (query.isNotBlank()) {
                Box(Modifier.weight(1f)) {
                    SearchResults(query, tracks.orEmpty(), currentMediaId, onPlay, onTrackMenu)
                }
            } else {
                if (!songsOnly) Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LibraryTab.entries.forEach { item ->
                        FilterChip(
                            selected = tab == item,
                            onClick = { onTab(item) },
                            label = { Text(item.label, style = MaterialTheme.typography.labelLarge) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            border = null,
                        )
                    }
                }
                PullToRefreshBox(
                    isRefreshing = isScanning,
                    onRefresh = onRescan,
                    modifier = Modifier.weight(1f),
                ) {
                    when {
                        tracks == null || songs == null -> Centered { CircularProgressIndicator() }
                        !songsOnly && tab == LibraryTab.FAVORITES -> if (favorites.isEmpty()) {
                            Centered { Text("Chưa có bài nào") }
                        } else {
                            Favorites(
                                tracks = favorites,
                                sort = sort,
                                currentMediaId = mixedId,
                                onPlay = playMixed,
                                onShuffle = shuffleMixed,
                                onTrackMenu = mixedMenu,
                            )
                        }
                        tracks.isEmpty() -> Centered { EmptyLibrary(isScanning, onRescan) }
                        songsOnly -> SongList(songs, sort, currentMediaId, onPlay, onShuffle, onTrackMenu)
                        tab == LibraryTab.FILTER -> filter()
                        tab == LibraryTab.PLAYLISTS -> PlaylistGrid(playlists, { userLists.create(it) }, onOrganize, onMessage) { openListId = it.playlist.id }
                        tab == LibraryTab.FOLDERS -> key(folder) {
                            FolderPage(tracks, folder, { folder = it }, currentMediaId, onPlay, onShuffle, onTrackMenu)
                        }
                        tab == LibraryTab.ALBUMS -> SongGrid { cells ->
                            wide { GroupHeader("${albums.size} album", SortScreen.ALBUMS, sort) }
                            groups(
                                groups = albums,
                                cells = cells,
                                key = { it.id },
                                title = { it.title },
                                count = { "${it.tracks.size} bài" },
                                detail = { "${it.artist} · ${it.tracks.size} bài" },
                                cover = { it.tracks.first().contentUri },
                                onOpen = { onOpenAlbum(it.id) },
                            )
                        }
                        tab == LibraryTab.SOURCES -> SourceParents(sources) { sourcePath = listOf(it.name) }
                        else -> SongGrid { cells ->
                            wide { GroupHeader("${artists.size} nghệ sĩ", SortScreen.ARTISTS, sort) }
                            groups(
                                groups = artists,
                                cells = cells,
                                key = { "${it.isCombo}-${it.name}" },
                                title = { it.name },
                                count = { "${it.tracks.size} bài" },
                                detail = { (if (it.isCombo) "Kết hợp · " else "") + "${it.tracks.size} bài" },
                                cover = { it.tracks.first().contentUri },
                                onOpen = { openArtist = it.name },
                                round = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Đầu trang: tên trang bên trái, kính lúp bên phải. Bấm kính lúp thì ô tìm kiếm hiện thay tên trang.
 * Kiểu vui nhộn có thêm thẻ ảnh và nhân vật bên dưới.
 */
@Composable
private fun Header(
    query: String,
    onQueryChange: (String) -> Unit,
    searchOpen: Boolean,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    nowPlaying: Track?,
    title: String,
    banner: Boolean,
) {
    val style = LocalStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(48.dp)
            .padding(start = 16.dp, end = if (searchOpen) 16.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searchOpen) {
            SearchBox(
                query = query,
                onQueryChange = onQueryChange,
                onClose = onCloseSearch,
                modifier = Modifier.weight(1f),
            )
        } else {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onOpenSearch) {
                Icon(Icons.Rounded.Search, contentDescription = "Tìm kiếm")
            }
        }
    }

    if (!banner) return
    val image = style.spec.banner
    if (image != null && query.isBlank()) {
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .fillMaxWidth()
                .height(150.dp)
                .clip(MaterialTheme.shapes.large),
        ) {
            // Đang có bài: ảnh bìa bài đó. Bài không có ảnh hoặc chưa phát: ảnh của kiểu giao diện.
            val cover = rememberArtwork(nowPlaying?.contentUri, BANNER_ART_PX)
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Image(
                    painter = painterResource(image),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (nowPlaying != null) {
                // Lớp tối bên trái cho chữ dễ đọc.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.7f),
                            0.75f to Color.Transparent,
                        ),
                    ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.5f)
                        .padding(14.dp),
                ) {
                    Text(
                        text = "Đang nghe",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                    Text(
                        text = nowPlaying.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = nowPlaying.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (style.dances) {
                // Nhân vật hoạt hình đứng ở góc phải thẻ ảnh.
                AnimatedCharacter(
                    animate = style.effectsEnabled,
                    modifier = Modifier.align(Alignment.BottomEnd).fillMaxHeight().padding(top = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    } else if (style.spec.isPlayful && query.isBlank()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = style.spec.greeting,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f).padding(bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun SongList(
    tracks: List<Track>,
    sort: SortState,
    currentMediaId: String?,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onTrackMenu: (Track) -> Unit,
) {
    val byDate = remember(tracks) { tracks.sortedByDescending { it.dateModified }.take(NEWEST_MAX) }
    SongGrid { cells ->
        // Bài mới chép vào máy gần nhất: ba dòng, hoặc một hàng ô.
        val newest = byDate.take(if (cells.grid) cells.columns else NEWEST_COUNT)
        if (tracks.size > newest.size * 2) {
            wide { SectionHeader("Mới thêm") }
            songs(newest, cells, currentMediaId, { onPlay(newest, it) }, onTrackMenu, keyPrefix = "new-")
        }
        wide {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tất cả bài hát", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    ListLookButton()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${tracks.size} bài",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    SongSortButton(SortScreen.SONGS, sort)
                    Spacer(Modifier.size(4.dp))
                    Button(onClick = { onShuffle(tracks) }) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Phát ngẫu nhiên")
                    }
                }
            }
        }
        songs(tracks, cells, currentMediaId, { onPlay(tracks, it) }, onTrackMenu)
    }
}

@Composable
private fun Favorites(
    tracks: List<Track>,
    sort: SortState,
    currentMediaId: String?,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onTrackMenu: (Track) -> Unit,
) {
    val songs = rememberSorted(tracks, sort.choices.choice(SortScreen.FAVORITES, SongSort.DEFAULT), sort.stats)
    SongGrid { cells ->
        wide {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${songs.size} bài", Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                SongSortButton(SortScreen.FAVORITES, sort, SongSort.DEFAULT)
                ListLookButton()
                Button(onClick = { onShuffle(songs) }) { Icon(Icons.Rounded.Shuffle, contentDescription = "Phát ngẫu nhiên", modifier = Modifier.size(18.dp)) }
            }
        }
        songs(songs, cells, currentMediaId, { onPlay(songs, it) }, onTrackMenu)
    }
}

/** Số album hoặc nghệ sĩ và nút sắp xếp, ở đầu danh sách. */
@Composable
private fun GroupHeader(count: String, screen: SortScreen, sort: SortState) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            count,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        SortButton(
            options = GroupSort.entries,
            selected = sort.choices.choice(screen, GroupSort.NAME),
            label = { it.label },
            onSelect = { sort.choose(screen, it) },
        )
        ListLookButton()
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

private fun onlineKey(mediaId: String) = -1L - (mediaId.hashCode().toLong() and 0xffffffffL)

private fun PlayedSong.toMediaItem() = youTubeMediaItem(checkNotNull(youTubeId(mediaId)), title, artist, artwork, video)

private fun PlayedSong.toRow() = Track(
    id = onlineKey(mediaId),
    contentUri = artwork.orEmpty(),
    title = title,
    artist = artist,
    album = "",
    albumId = 0,
    durationMs = durationMs,
    folder = "",
    fileName = "",
    mimeType = "",
    sizeBytes = 0,
    dateModified = 0,
)

private const val NEWEST_COUNT = 3
private const val NEWEST_MAX = 20

// Ảnh bìa ở khung đầu Thư viện rộng gần hết màn hình.
private const val BANNER_ART_PX = 720

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun EmptyLibrary(isScanning: Boolean, onRescan: () -> Unit) {
    Column(
        modifier = Modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (isScanning) "Đang tìm nhạc..." else "Chưa có bài nào",
            style = MaterialTheme.typography.titleMedium,
        )
        if (!isScanning) {
            TextButton(onClick = onRescan) { Text("Quét lại") }
        }
    }
}
