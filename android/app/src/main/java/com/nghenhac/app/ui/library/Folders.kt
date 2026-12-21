package com.nghenhac.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.sortedByText
import com.nghenhac.app.ui.theme.corner

class FolderGroup(val name: String, val tracks: List<Track>)

class FolderContent(val folders: List<FolderGroup>, val songs: List<Track>) {
    val all: List<Track> get() = folders.flatMap { it.tracks } + songs
}

fun List<Track>.inFolder(path: List<String>): FolderContent {
    val songs = ArrayList<Track>()
    val folders = LinkedHashMap<String, MutableList<Track>>()
    sortedByText({ it.folder }, { it.fileName }).forEach { track ->
        val at = track.folder.split('/').filter { it.isNotEmpty() }
        when {
            at.size < path.size || at.subList(0, path.size) != path -> Unit
            at.size == path.size -> songs += track
            else -> folders.getOrPut(at[path.size]) { ArrayList() } += track
        }
    }
    return FolderContent(folders.map { FolderGroup(it.key, it.value) }.sortedByText({ it.name }), songs)
}

@Composable
internal fun FolderPage(
    tracks: List<Track>,
    path: List<String>,
    onOpen: (List<String>) -> Unit,
    currentMediaId: String?,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onTrackMenu: (Track) -> Unit,
) {
    val content = remember(tracks, path) { tracks.inFolder(path) }
    val gone = path.isNotEmpty() && content.folders.isEmpty() && content.songs.isEmpty()
    LaunchedEffect(gone) { if (gone) onOpen(emptyList()) }
    SongGrid { cells ->
        wide {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Crumbs(path, onOpen, Modifier.weight(1f))
                ListLookButton()
                IconButton(onClick = { onShuffle(content.all) }) { Icon(Icons.Rounded.Shuffle, contentDescription = "Phát ngẫu nhiên") }
                IconButton(onClick = { onPlay(content.all, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Phát", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        content.folders.forEach { folder ->
            wide { FolderRow(folder, onOpen = { onOpen(path + folder.name) }, onPlay = { onPlay(folder.tracks, 0) }) }
        }
        songs(content.songs, cells, currentMediaId, { onPlay(content.songs, it) }, onTrackMenu)
    }
}

@Composable
private fun Crumbs(path: List<String>, onOpen: (List<String>) -> Unit, modifier: Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
        (listOf("Thư mục") + path).forEachIndexed { i, name ->
            if (i > 0) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = if (i == path.size) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = i < path.size) { onOpen(path.take(i)) }
                    .padding(horizontal = 8.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun FolderRow(folder: FolderGroup, onOpen: () -> Unit, onPlay: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).background(colors.secondaryContainer, RoundedCornerShape(corner(6.dp, 14.dp))), Alignment.Center) {
            Icon(Icons.Rounded.Folder, contentDescription = null, tint = colors.primary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(folder.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${folder.tracks.size} bài", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        IconButton(onClick = onPlay) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Phát ${folder.name}") }
    }
}
