package com.nghenhac.app.ui.player

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.data.info.Lrc
import com.nghenhac.app.data.info.LyricsExtra
import com.nghenhac.app.data.info.SavedLyrics
import com.nghenhac.app.data.info.usefulExtras
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Trang lời bài hát, bên trái đĩa. [active] = trang đang hiện hẳn ra, lúc đó mới tìm lời. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricsPage(state: PlayerUiState, viewModel: SongViewModel, active: Boolean, onSeek: (Long) -> Unit) {
    val saved by viewModel.lyrics.collectAsStateWithLifecycle()
    val work by viewModel.work.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()
    var editing by rememberSaveable(state.currentMediaId) { mutableStateOf(false) }
    var confirming by rememberSaveable(state.currentMediaId) { mutableStateOf(false) }
    val context = LocalContext.current
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.openLyricsFile(context, uri)
    }

    LaunchedEffect(active, state.currentMediaId) { if (active && state.currentMediaId != null) viewModel.openLyrics() }

    val lyrics = saved?.takeIf { it.content.isNotEmpty() }
    val idle = work.busy == null
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (lyrics != null) {
                LyricsText(state, lyrics, extras, onSeek)
            } else if (idle) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(work.message ?: "Chưa có lời", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        OutlinedButton(onClick = viewModel::searchLyricsAgain) { Text("Tìm lại") }
                        OutlinedButton(onClick = { editing = true }) { Text("Dán lời") }
                        OutlinedButton(onClick = { openFile.launch(ANY_FILE) }) { Text("Mở file .lrc") }
                        OutlinedButton(onClick = { confirming = true }) { Text("Chép lời bằng AI") }
                    }
                }
            }
        }
        LyricsBar(lyrics, work, extras, viewModel::toggleExtra, viewModel::translateAgain) {
            if (lyrics != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }, enabled = idle) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Thêm")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        @Composable
                        fun entry(label: String, action: () -> Unit) = DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                menu = false
                                action()
                            },
                        )
                        entry("Tìm lại", viewModel::searchLyricsAgain)
                        entry("Sửa, dán lời") { editing = true }
                        entry("Mở file .lrc") { openFile.launch(ANY_FILE) }
                        if (LyricsExtra.ROMANIZE in usefulExtras(Lrc.parse(lyrics.content).map { it.text })) entry("Phiên âm lại bằng AI", viewModel::readByAi)
                        entry("Chép lời bằng AI") { confirming = true }
                    }
                }
            }
        }
    }

    if (editing) {
        LyricsEditor(
            initial = lyrics?.content.orEmpty(),
            onDismiss = { editing = false },
            onSave = {
                editing = false
                viewModel.saveLyrics(it)
            },
        )
    }
    if (confirming) {
        val possible = viewModel.canTranscribe
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(if (possible) "Gửi tiếng của bài này cho Gemini?" else "Chép lời cần khóa Gemini") },
            text = if (possible && lyrics != null) ({ Text("Lời đang có sẽ được thay.") }) else null,
            confirmButton = {
                if (possible) {
                    TextButton(onClick = {
                        confirming = false
                        viewModel.transcribe()
                    }) { Text("Gửi") }
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(if (possible) "Hủy" else "Đóng") } },
        )
    }
}

/** Lời của bài YouTube, chỉ xem. */
@Composable
internal fun YouTubeLyricsPage(state: PlayerUiState, active: Boolean, onSeek: (Long) -> Unit) {
    val id = state.youTubeId ?: return
    val viewModel: YouTubeLyricsViewModel = viewModel(factory = YouTubeLyricsViewModel.Factory)
    val page by viewModel.state.collectAsStateWithLifecycle()
    val extras by viewModel.extras.collectAsStateWithLifecycle()
    LaunchedEffect(id, active) { if (active) viewModel.open(id, "${state.title} - ${state.artist}") }
    val lyrics = page.lyrics
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                lyrics != null -> LyricsText(state, lyrics, extras, onSeek)
                page.work.busy == null -> Text(page.work.message.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LyricsBar(lyrics, page.work, extras, viewModel::toggle, viewModel::translateAgain)
    }
}

/** Hai nút Phiên âm, Vietsub và việc đang làm. */
@Composable
private fun LyricsBar(
    lyrics: SavedLyrics?,
    work: LyricsWork,
    extras: Set<LyricsExtra>,
    onToggle: (LyricsExtra) -> Unit,
    onAgain: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val useful = remember(lyrics?.content) { usefulExtras(Lrc.parse(lyrics?.content.orEmpty()).map { it.text }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        @Composable
        fun chip(extra: LyricsExtra, label: String) {
            if (extra in useful) FilterChip(
                selected = extra in extras,
                onClick = { onToggle(extra) },
                label = { Text(label) },
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        chip(LyricsExtra.ROMANIZE, "Phiên âm")
        chip(LyricsExtra.TRANSLATE, "Vietsub")
        if (LyricsExtra.TRANSLATE in useful) IconButton(onClick = onAgain, enabled = work.busy == null) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Dịch lại")
        }
        Text(
            text = work.busy ?: work.message.takeIf { lyrics != null } ?: listOfNotNull(lyrics?.source, lyrics?.translatedBy?.substringBefore(" · ")).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        if (work.busy != null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        trailing()
    }
}
@Composable
private fun LyricsText(state: PlayerUiState, lyrics: SavedLyrics, extras: Set<LyricsExtra>, onSeek: (Long) -> Unit) {
    val lines = remember(lyrics.content) { Lrc.parse(lyrics.content) }
    val translated = remember(lyrics.translated) { lyrics.translated?.split('\n') }.takeIf { LyricsExtra.TRANSLATE in extras }
    val romanized = remember(lyrics.romanized) { lyrics.romanized?.split('\n') }.takeIf { LyricsExtra.ROMANIZE in extras }
    val synced = lines.firstOrNull()?.timeMs != null
    val listState = rememberLazyListState()

    // Vị trí phát chỉ cập nhật nửa giây một lần, ở giữa thì tự cộng thêm cho lời chạy đúng nhịp.
    var position by remember { mutableLongStateOf(state.positionMs) }
    LaunchedEffect(state.positionMs, state.isPlaying) {
        val start = SystemClock.elapsedRealtime()
        position = state.positionMs
        while (synced && state.isPlaying) {
            delay(60)
            position = state.positionMs + SystemClock.elapsedRealtime() - start
        }
    }
    val current by remember(lines) { derivedStateOf { if (synced) Lrc.current(lines, position) else -1 } }

    // Đang tự kéo xem thì không cuộn theo nhạc, thả tay vài giây mới cuộn lại.
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collectLatest {
            if (it is DragInteraction.Start) held = true
            else if (it is DragInteraction.Stop || it is DragInteraction.Cancel) {
                delay(FOLLOW_AGAIN_MS)
                held = false
            }
        }
    }
    LaunchedEffect(lyrics.content) { listState.scrollToItem(0) }
    LaunchedEffect(current, held) {
        if (synced && !held && current >= 0) {
            listState.animateScrollToItem(current, -listState.layoutInfo.viewportSize.height / 3)
        }
    }

    val colors = MaterialTheme.colorScheme
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 16.dp),
    ) {
        itemsIndexed(lines) { index, line ->
            val time = line.timeMs
            val main = if (!synced || index == current) colors.onBackground else colors.onSurfaceVariant.copy(alpha = 0.55f)
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (time != null) Modifier.clickable { onSeek(time) } else Modifier)
                    .padding(vertical = if (synced) 8.dp else 3.dp),
            ) {
                Text(
                    romanized?.getOrNull(index)?.ifBlank { null } ?: line.text,
                    color = main,
                    style = if (synced) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                    fontWeight = if (synced) FontWeight.Bold else null,
                )
                translated?.getOrNull(index)?.takeIf { it.isNotBlank() && !it.equals(line.text, ignoreCase = true) }?.let {
                    Text(it, color = main.copy(alpha = main.alpha * 0.8f), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun LyricsEditor(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.systemBarsPadding().imePadding().padding(16.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Lời bài hát") },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Hủy") }
                    TextButton(onClick = { onSave(text) }) { Text("Lưu") }
                }
            }
        }
    }
}

private const val FOLLOW_AGAIN_MS = 3_000L
private val ANY_FILE = arrayOf("*/*")
