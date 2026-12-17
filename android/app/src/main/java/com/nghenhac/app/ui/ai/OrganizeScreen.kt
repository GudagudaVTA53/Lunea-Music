package com.nghenhac.app.ui.ai

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.ai.OrganizeMessage
import com.nghenhac.app.data.ai.SongFolder
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.sorting.SortedTrack

private val IDEAS = listOf("Chia theo ngôn ngữ", "Chia theo tâm trạng", "Gom nhạc chill để ngủ", "Gom nhạc quẩy", "Chia theo ca sĩ")

@Composable
fun OrganizeScreen(songs: List<SortedTrack>, onClose: () -> Unit, onOpenKeys: () -> Unit) {
    val organizer = LocalContext.current.appContainer.aiOrganizer
    val state by organizer.state.collectAsStateWithLifecycle()
    val hasKey by organizer.ready.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val canSend = hasKey && songs.isNotEmpty() && !state.running
    val byId = androidx.compose.runtime.remember(songs) { songs.associate { it.track.id to it.track } }

    BackHandler(onBack = onClose)
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) list.animateScrollToItem(state.messages.lastIndex)
    }
    LaunchedEffect(state.failed) { state.failed?.let { if (input.isEmpty()) input = it } }

    fun send(text: String) {
        if (!canSend || text.isBlank()) return
        organizer.send(text, songs)
        input = ""
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") }
                Text("Sắp xếp bằng AI", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (state.messages.isNotEmpty()) {
                    IconButton(onClick = organizer::clear) { Icon(Icons.Rounded.Refresh, contentDescription = "Làm lại từ đầu") }
                }
            }
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!hasKey) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Chưa có khóa AI", Modifier.weight(1f))
                        Button(onClick = onOpenKeys) { Text("Thêm khóa") }
                    }
                }
                items(state.messages) { Message(it) }
                items(state.folders, key = { "folder-${it.name}" }) { folder ->
                    FolderCard(folder, byId, opened == folder.name) { opened = if (opened == folder.name) null else folder.name }
                }
                state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            }
            if (state.running) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Đang xếp ${state.done}/${state.total} bài", style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(progress = { state.done.toFloat() / state.total }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                    TextButton(onClick = organizer::stop) { Text("Dừng") }
                }
            } else if (state.folders.isNotEmpty()) {
                Button(
                    onClick = organizer::save,
                    enabled = !state.saved,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) { Text(if (state.saved) "Đã lưu vào Playlist" else "Lưu ${state.folders.size} playlist") }
            } else {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { IDEAS.forEach { idea -> AssistChip(onClick = { send(idea) }, enabled = canSend, label = { Text(idea) }) } }
            }
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Muốn xếp nhạc thế nào?") },
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send(input) }),
                )
                IconButton(onClick = { send(input) }, enabled = canSend && input.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Gửi")
                }
            }
        }
    }
}

@Composable
private fun Message(message: OrganizeMessage) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start) {
        Surface(
            color = if (message.fromUser) colors.primary else colors.surfaceContainerHigh,
            contentColor = if (message.fromUser) colors.onPrimary else colors.onSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) { Text(message.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
    }
}

@Composable
private fun FolderCard(folder: SongFolder, tracks: Map<Long, Track>, open: Boolean, onToggle: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    folder.name, Modifier.weight(1f).padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text("${folder.trackIds.size} bài", style = MaterialTheme.typography.bodyMedium)
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (open) "Thu gọn" else "Xem bài")
            }
            if (open) {
                folder.trackIds.take(SHOWN).mapNotNull(tracks::get).forEach { track ->
                    Text(
                        "${track.title} · ${track.artist}", Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (folder.trackIds.size > SHOWN) Text("và ${folder.trackIds.size - SHOWN} bài nữa", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private const val SHOWN = 40
