package com.nghenhac.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.Lists
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.data.library.Playlist
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.theme.corner

internal class OpenList(val playlist: Playlist, val tracks: List<Track>)

@Composable
internal fun PlaylistGrid(
    playlists: List<OpenList>,
    onCreate: (String) -> Unit,
    onOrganize: () -> Unit,
    onMessage: (String) -> Unit,
    onOpen: (OpenList) -> Unit,
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    val import = rememberPlaylistImport(onMessage)
    SongGrid { cells ->
        wide {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                FlowRow(Modifier.weight(1f)) {
                    ListAction("Tạo playlist", Icons.Rounded.Add) { naming = true }
                    ListAction("Xếp bằng AI", Icons.Rounded.AutoAwesome, onOrganize)
                    ListAction("Nhập M3U", Icons.Rounded.FileOpen, import)
                }
                ListLookButton()
            }
        }
        groups(
            groups = playlists,
            cells = cells,
            key = { it.playlist.id },
            title = { it.playlist.name },
            count = { "${it.tracks.size} bài" },
            cover = { it.tracks.firstOrNull()?.contentUri },
            onOpen = onOpen,
        )
    }
    if (naming) NameDialog("Tạo playlist", "", { naming = false }, onCreate)
}

@Composable
private fun ListAction(text: String, icon: ImageVector, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text, Modifier.padding(start = 6.dp))
    }
}

@Composable
internal fun PlaylistActions(
    playlist: Playlist,
    tracks: List<Track>,
    online: Map<Long, PlayedSong>,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var menu by rememberSaveable { mutableStateOf(false) }
    val export = rememberPlaylistExport(playlist.name, tracks, online, onMessage)
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Thêm lựa chọn") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            @Composable
            fun item(text: String, icon: ImageVector, onClick: () -> Unit) = DropdownMenuItem(
                text = { Text(text) },
                leadingIcon = { Icon(icon, contentDescription = null) },
                onClick = {
                    menu = false
                    onClick()
                },
            )
            item("Đổi tên", Icons.Rounded.Edit) { naming = true }
            if (tracks.isNotEmpty()) item("Xuất ra file M3U", Icons.Rounded.SaveAlt, export)
            item("Xóa playlist", Icons.Rounded.Delete) { deleting = true }
        }
    }
    if (naming) NameDialog("Đổi tên", playlist.name, { naming = false }, onRename)
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Xóa \"${playlist.name}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    onDelete()
                }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Thôi") } },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Tên") }, singleLine = true) },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(name.trim())
                    onDismiss()
                },
            ) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Thôi") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistSheet(
    songs: List<String>,
    lists: Lists,
    tracks: List<Track>,
    onDismiss: () -> Unit,
    onToggle: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Thêm vào playlist", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            Row(
                Modifier.fillMaxWidth().clickable { naming = true }.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Tạo playlist", Modifier.padding(start = 14.dp), color = MaterialTheme.colorScheme.primary)
            }
            lists.playlists.forEach { list ->
                Row(
                    Modifier.fillMaxWidth().clickable { onToggle(list) }.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val first = list.songs.firstOrNull()
                    val cover = tracks.firstOrNull { it.id.toString() == first }?.contentUri ?: lists.online.firstOrNull { it.mediaId == first }?.artwork
                    Artwork(cover, list.name, 44.dp, cornerRadius = corner(4.dp, 12.dp))
                    Text(list.name, Modifier.weight(1f).padding(horizontal = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (list.songs.containsAll(songs)) Icon(Icons.Rounded.Check, contentDescription = "Đã có", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (naming) NameDialog("Tạo playlist", "", { naming = false }, onCreate)
}
