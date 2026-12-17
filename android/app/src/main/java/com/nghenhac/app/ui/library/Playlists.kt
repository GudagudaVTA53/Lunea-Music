package com.nghenhac.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.Playlist
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.theme.corner

internal class OpenList(val playlist: Playlist, val tracks: List<Track>)

@Composable
internal fun PlaylistGrid(playlists: List<OpenList>, onCreate: (String) -> Unit, onOrganize: () -> Unit, onOpen: (OpenList) -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    SongGrid { cells ->
        wide {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { naming = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Tạo playlist", Modifier.padding(start = 6.dp))
                }
                TextButton(onClick = onOrganize) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Xếp bằng AI", Modifier.padding(start = 6.dp))
                }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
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
internal fun PlaylistActions(playlist: Playlist, onRename: (String) -> Unit, onDelete: () -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { naming = true }) { Icon(Icons.Rounded.Edit, contentDescription = "Đổi tên") }
    IconButton(onClick = { deleting = true }) { Icon(Icons.Rounded.Delete, contentDescription = "Xóa playlist") }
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
    track: Track,
    playlists: List<Playlist>,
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
            playlists.forEach { list ->
                Row(
                    Modifier.fillMaxWidth().clickable { onToggle(list) }.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val cover = tracks.firstOrNull { it.id == list.trackIds.firstOrNull() }?.contentUri
                    Artwork(cover, list.name, 44.dp, cornerRadius = corner(4.dp, 12.dp))
                    Text(list.name, Modifier.weight(1f).padding(horizontal = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (track.id in list.trackIds) Icon(Icons.Rounded.Check, contentDescription = "Đã có", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (naming) NameDialog("Tạo playlist", "", { naming = false }, onCreate)
}
