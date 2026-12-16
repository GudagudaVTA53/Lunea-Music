package com.nghenhac.app.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import com.nghenhac.app.data.library.FolderKey
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.settings.FolderChoice
import com.nghenhac.app.ui.audio.SwitchRow

/** Mục "Thư mục nhạc": chọn thư mục để quét, thư mục để bỏ qua, và các bài đã ẩn. */
@Composable
internal fun MusicFolderSettings(
    folders: FolderChoice,
    hidden: List<Track>,
    onChange: (FolderChoice) -> Unit,
    onUnhide: (Track) -> Unit,
) {
    Section("Thư mục nhạc")
    folders.include.sorted().forEach { key ->
        FolderRow(key) { onChange(folders.copy(include = folders.include - key)) }
    }
    AddFolderButton("Thêm thư mục") { key ->
        onChange(folders.copy(include = folders.include + key, exclude = folders.exclude - key))
    }

    if (folders.exclude.isNotEmpty()) Text("Bỏ qua", modifier = Modifier.padding(top = 12.dp))
    folders.exclude.sorted().forEach { key ->
        FolderRow(key) { onChange(folders.copy(exclude = folders.exclude - key)) }
    }
    AddFolderButton("Bỏ qua thư mục") { key ->
        onChange(folders.copy(include = folders.include - key, exclude = folders.exclude + key))
    }

    SwitchRow("Bỏ qua nhạc trong game", folders.skipGames) { onChange(folders.copy(skipGames = it)) }

    if (hidden.isNotEmpty()) HiddenSongsRow(hidden, onUnhide)
}

@Composable
private fun FolderRow(key: String, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(FolderKey.label(key), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, contentDescription = "Bỏ ${FolderKey.label(key)}") }
    }
}

@Composable
private fun AddFolderButton(text: String, onPicked: (String) -> Unit) {
    var failed by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val key = folderKey(uri)
        failed = key == null
        if (key != null) onPicked(key)
    }
    OutlinedButton(
        onClick = {
            try {
                picker.launch(null)
            } catch (_: ActivityNotFoundException) {
                failed = true
            }
        },
        modifier = Modifier.padding(top = 4.dp),
    ) { Text(text) }
    if (failed) {
        Text(
            "Không dùng được thư mục này",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

private fun folderKey(uri: Uri): String? =
    runCatching { FolderKey.fromPicker(uri.authority, DocumentsContract.getTreeDocumentId(uri)) }.getOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HiddenSongsRow(hidden: List<Track>, onUnhide: (Track) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Bài đã ẩn (${hidden.size})", modifier = Modifier.weight(1f))
        TextButton(onClick = { open = true }) { Text("Xem") }
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }) {
        LazyColumn(Modifier.navigationBarsPadding()) {
            item {
                Text("Bài đã ẩn", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
            }
            items(hidden, key = { it.id }) { track ->
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Hint(track.artist)
                    }
                    TextButton(onClick = { onUnhide(track) }) { Text("Hiện lại") }
                }
            }
        }
    }
}
