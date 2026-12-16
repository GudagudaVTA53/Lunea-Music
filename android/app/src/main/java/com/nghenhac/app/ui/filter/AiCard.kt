package com.nghenhac.app.ui.filter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.ai.AiProgress
import com.nghenhac.app.data.ai.withNames
import com.nghenhac.app.data.library.displayNames
import com.nghenhac.app.data.sorting.SortedTrack

/** Thẻ "Phân loại bằng AI" trong tab Lọc. */
@Composable
internal fun AiCard(
    hasKey: Boolean,
    progress: AiProgress,
    /** Số bài AI chưa xem. */
    remaining: Int,
    total: Int,
    /** Số bài có tên mới chờ duyệt. */
    pendingNames: Int,
    onStart: (again: Boolean) -> Unit,
    onStop: () -> Unit,
    onReview: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Psychology, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.size(10.dp))
                Text("Phân loại bằng AI", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                when {
                    progress.running -> TextButton(onClick = onStop) { Text("Dừng") }
                    total == 0 -> Unit
                    remaining > 0 -> Button(onClick = { onStart(false) }, enabled = hasKey) { Text("Bắt đầu") }
                    else -> TextButton(onClick = { onStart(true) }, enabled = hasKey) { Text("Phân loại lại") }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (progress.running) {
                Text("Đã xong ${progress.done}/${progress.total} bài", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress.done.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = when {
                        !hasKey -> "Chưa có khóa"
                        progress.note != null -> progress.note
                        remaining > 0 -> "$remaining bài chưa phân loại"
                        else -> "Đã phân loại hết"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasKey && progress.note != null) colors.error else colors.onSurfaceVariant,
                )
            }
            if (pendingNames > 0 && !progress.running) {
                TextButton(onClick = onReview) { Text("Xem $pendingNames tên mới") }
            }
        }
    }
}

/** Bảng duyệt tên AI gợi ý. Vuốt xuống để đóng mà chưa quyết định, mở lại được từ thẻ AI. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NameReviewSheet(
    items: List<SortedTrack>,
    onDismiss: () -> Unit,
    onFinish: (accepted: Set<Long>) -> Unit,
) {
    var unchecked by remember { mutableStateOf(emptySet<Long>()) }
    val accepted = items.map { it.track.id }.filterNot { it in unchecked }.toSet()
    val colors = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            Text(
                "Duyệt tên mới",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(items, key = { it.track.id }) { item ->
                    val id = item.track.id
                    val toggle = { unchecked = if (id in unchecked) unchecked - id else unchecked + id }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = toggle).padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = id !in unchecked, onCheckedChange = { toggle() })
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            val new = remember(item) { item.namesAfterReview() }
                            Text(
                                "${item.track.title} · ${item.track.artist}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text("→ $new", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { onFinish(emptySet()) }) { Text("Bỏ qua") }
                Spacer(Modifier.size(8.dp))
                Button(onClick = { onFinish(accepted) }, enabled = accepted.isNotEmpty()) {
                    Text("Áp dụng ${accepted.size} bài")
                }
            }
        }
    }
}

/** "Uchiage Hanabi - Pháo hoa rực trời · DAOKO" */
private fun SortedTrack.namesAfterReview(): String {
    val label = label ?: return track.title
    val names = label.pendingNames ?: return track.title
    val new = displayNames(
        title = track.originalTitle ?: track.title,
        artist = track.originalArtist ?: track.artist,
        label = label.withNames(names),
        translate = true,
    )
    return "${new.title} · ${new.artist}"
}
