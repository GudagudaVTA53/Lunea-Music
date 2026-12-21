package com.nghenhac.app.ui.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.tags.canEditTags

@Stable
class Selection {
    val ids = mutableStateListOf<Long>()
    var on by mutableStateOf(false)
        private set

    fun start(track: Track) {
        clear()
        on = true
        toggle(track)
    }

    fun toggle(track: Track) {
        if (track.canEditTags && !ids.remove(track.id)) ids += track.id
    }

    fun add(tracks: List<Track>) {
        ids += tracks.filter { it.canEditTags && it.id !in ids }.map { it.id }
    }

    fun clear() {
        ids.clear()
        on = false
    }
}

val LocalSelection = staticCompositionLocalOf { Selection() }

val LocalEditTags = staticCompositionLocalOf<(List<Long>) -> Unit> { {} }

@Composable
internal fun SelectionBar(selection: Selection, onAlbum: () -> Unit, onEdit: () -> Unit, onPlaylist: () -> Unit) {
    val some = selection.ids.isNotEmpty()
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = selection::clear) { Icon(Icons.Rounded.Close, contentDescription = "Thôi chọn") }
            Text("${selection.ids.size} bài", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onAlbum, enabled = some) { Text("Cả album") }
            IconButton(onClick = onEdit, enabled = some) { Icon(Icons.Rounded.Edit, contentDescription = "Sửa thông tin") }
            IconButton(onClick = onPlaylist, enabled = some) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Thêm vào playlist")
            }
        }
    }
}
