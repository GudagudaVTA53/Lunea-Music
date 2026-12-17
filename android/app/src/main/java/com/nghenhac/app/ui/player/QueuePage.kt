package com.nghenhac.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.playback.QueueSong
import com.nghenhac.app.ui.common.Artwork
import kotlinx.coroutines.launch

/** Danh sách Đang chờ và Đã nghe, chung cho nhạc trong máy và YouTube. */
@Composable
internal fun QueuePage(state: PlayerUiState, viewModel: PlayerViewModel) {
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var clearing by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showHistory, onClick = { showHistory = false }, label = { Text("Đang chờ") })
            FilterChip(selected = showHistory, onClick = { showHistory = true }, label = { Text("Đã nghe") })
            Spacer(Modifier.weight(1f))
            if (!showHistory) {
                Hint("${queue.size} bài")
            } else if (history.isNotEmpty()) {
                TextButton(onClick = { clearing = true }) { Text("Xóa hết") }
            }
        }
        if (showHistory) HistoryList(history, viewModel::playAgain) else QueueList(state, queue, viewModel)
    }

    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Xóa danh sách đã nghe?") },
            confirmButton = {
                TextButton(onClick = {
                    clearing = false
                    viewModel.clearHistory()
                }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun HistoryList(songs: List<QueueSong>, onPlay: (QueueSong) -> Unit) {
    if (songs.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Hint("Chưa có bài nào") }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(songs, key = { it.key }) { song -> SongRow(song, Modifier.clickable { onPlay(song) }) }
    }
}

@Composable
private fun QueueList(state: PlayerUiState, queue: List<QueueSong>, viewModel: PlayerViewModel) {
    val list = rememberLazyListState()
    val drag = remember { QueueDrag(list, viewModel::moveInQueue) }
    val latest by rememberUpdatedState(queue)
    val songs = drag.songs ?: queue

    // Kéo tới mép thì danh sách tự cuộn.
    LaunchedEffect(drag.key) { while (drag.key != null) withFrameNanos { }.also { drag.scrollAtEdge() } }

    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item(key = NOW) {
            SongRow(
                QueueSong(NOW, state.currentMediaId.orEmpty(), state.title, state.artist, state.artworkUri),
                Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), ROW_SHAPE),
                playing = true,
            )
        }
        items(songs, key = { it.key }) { song ->
            val dragged = drag.key == song.key
            Box(
                if (dragged) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offset } else Modifier.animateItem(),
            ) {
                SwipeToRemove(enabled = drag.key == null, onRemove = { viewModel.removeFromQueue(song) }) {
                    SongRow(
                        song,
                        Modifier
                            .background(if (dragged) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface.copy(alpha = 0f), ROW_SHAPE)
                            .clickable { viewModel.playFromQueue(song) }
                            .semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction("Bỏ khỏi hàng chờ") {
                                        viewModel.removeFromQueue(song)
                                        true
                                    },
                                )
                            },
                    ) {
                        // Đang ngẫu nhiên thì thứ tự do máy xáo, kéo cũng không giữ được.
                        if (!state.shuffle) {
                            Icon(
                                Icons.Rounded.DragHandle,
                                contentDescription = "Kéo để đổi thứ tự",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .pointerInput(song.key) {
                                        detectDragGestures(
                                            onDragStart = { drag.start(song.key, latest) },
                                            onDragEnd = drag::drop,
                                            onDragCancel = drag::cancel,
                                        ) { change, amount ->
                                            change.consume()
                                            drag.by(amount.y)
                                        }
                                    }
                                    .padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
        item(key = "hint") {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                Hint(
                    when {
                        queue.isEmpty() -> "Hết hàng chờ"
                        state.shuffle -> "Vuốt bài sang phải để bỏ. Tắt ngẫu nhiên thì kéo đổi thứ tự được."
                        else -> "Vuốt bài sang phải để bỏ."
                    },
                )
            }
        }
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun SongRow(song: QueueSong, modifier: Modifier, playing: Boolean = false, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(song.artwork, song.title, size = 48.dp, cornerRadius = 6.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (playing) "Đang phát · ${song.artist}" else song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/** Vuốt sang phải để bỏ. Vuốt sang trái thì nhường cho việc chuyển trang. */
@Composable
private fun SwipeToRemove(enabled: Boolean, onRemove: () -> Unit, content: @Composable () -> Unit) {
    val shift = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val remove by rememberUpdatedState(onRemove)
    Box(
        Modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var x = 0f
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                    if (over > 0) {
                        change.consume()
                        x = over
                    }
                } ?: return@awaitEachGesture
                val finished = horizontalDrag(start.id) { change ->
                    x = (x + change.position.x - change.previousPosition.x).coerceAtLeast(0f)
                    change.consume()
                    scope.launch { shift.snapTo(x) }
                }
                val away = finished && x > size.width * REMOVE_AT
                scope.launch {
                    shift.animateTo(if (away) size.width.toFloat() else 0f)
                    if (away) {
                        remove()
                        // Trình phát không bỏ được thì hiện lại dòng này.
                        shift.snapTo(0f)
                    }
                }
            }
        },
    ) {
        if (shift.value > 0f) {
            Icon(
                Icons.Rounded.Delete,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(24.dp),
            )
        }
        Box(Modifier.graphicsLayer { translationX = shift.value }) { content() }
    }
}

/** Việc kéo một bài tới chỗ mới. Trong lúc kéo chỉ đổi trên màn hình, thả tay mới đổi trong trình phát. */
private class QueueDrag(private val list: LazyListState, private val onMove: (key: String, after: String?) -> Unit) {
    var key by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var songs by mutableStateOf<List<QueueSong>?>(null)
        private set

    fun start(key: String, queue: List<QueueSong>) {
        songs = queue
        offset = 0f
        this.key = key
    }

    fun by(y: Float) {
        offset += y
        swap()
    }

    fun drop() {
        val key = key
        val now = songs
        if (key != null && now != null) onMove(key, now.getOrNull(now.indexOfFirst { it.key == key } - 1)?.key)
        cancel()
    }

    fun cancel() {
        key = null
        songs = null
        offset = 0f
    }

    private fun swap() {
        val now = songs ?: return
        val from = now.indexOfFirst { it.key == key }
        val visible = list.layoutInfo.visibleItemsInfo
        val me = visible.firstOrNull { it.key == key } ?: return
        // Màn hình chưa vẽ lại theo lần đổi chỗ trước thì chờ.
        if (me.index != from + 1) return
        val middle = me.offset + offset + me.size / 2f
        val target = visible.firstOrNull { it.key != key && middle >= it.offset && middle < it.offset + it.size } ?: return
        val to = target.index - 1
        if (to !in now.indices) return
        // Dòng trên cùng đổi chỗ thì giữ nguyên chỗ cuộn, không thì danh sách chạy theo nó.
        if (minOf(me.index, target.index) <= list.firstVisibleItemIndex) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        songs = now.toMutableList().apply { add(to, removeAt(from)) }
        offset -= if (to > from) (target.offset + target.size - me.size - me.offset).toFloat() else (target.offset - me.offset).toFloat()
    }

    suspend fun scrollAtEdge() {
        val info = list.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        val top = me.offset + offset - info.viewportStartOffset
        val bottom = me.offset + offset + me.size - info.viewportEndOffset
        val step = if (top < 0) top else if (bottom > 0) bottom else return
        offset += list.scrollBy((step / 4).coerceIn(-MAX_SCROLL, MAX_SCROLL))
        swap()
    }
}

private const val NOW = "now"
private const val REMOVE_AT = 0.35f
private const val MAX_SCROLL = 24f
private val ROW_SHAPE = RoundedCornerShape(10.dp)
