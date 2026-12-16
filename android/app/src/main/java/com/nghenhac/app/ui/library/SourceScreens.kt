package com.nghenhac.app.ui.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.SourceEdit
import com.nghenhac.app.data.sorting.SourceType

/** Mục "Bộ sưu tập" trong Thư viện: các nhóm mẹ. */
@Composable
internal fun SourceParents(library: SourceLibrary, onOpen: (SourceParent) -> Unit) {
    val parents = SourceParent.entries.filter {
        library.of(it).isNotEmpty() || it != SourceParent.COMBINED && it != SourceParent.GAME
    }
    // Bài có nhiều giọng nằm ở nhiều trang, chỉ đếm một lần.
    fun songCount(parent: SourceParent) = library.of(parent).flatMap { it.tracks }.distinctBy { it.id }.size
    SongGrid { cells ->
        groups(
            groups = parents,
            cells = cells,
            key = { it.name },
            title = { it.label },
            count = { "${songCount(it)} bài" },
            detail = { parent ->
                val unit = if (parent == SourceParent.VOCALOID) "giọng" else "bộ"
                "${library.of(parent).count { it.known }} $unit · ${songCount(parent)} bài"
            },
            cover = { library.of(it).firstOrNull()?.tracks?.firstOrNull()?.contentUri },
            onOpen = onOpen,
        )
    }
}

/** Danh sách bộ trong một nhóm mẹ. */
@Composable
internal fun SourceSeriesList(
    parent: SourceParent,
    library: SourceLibrary,
    /** Nhạc Vocaloid: true = chia theo producer, false = theo giọng. */
    byProducer: Boolean,
    onByProducer: (Boolean) -> Unit,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (SourceSeries) -> Unit,
) {
    val vocaloid = parent == SourceParent.VOCALOID
    val series = if (vocaloid && byProducer) library.producers else library.of(parent)
    SongGrid(contentPadding = contentPadding) { cells ->
        wide {
            Row(Modifier.statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                }
                Text(parent.label, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                ListLookButton()
            }
        }
        if (vocaloid) {
            wide {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !byProducer, onClick = { onByProducer(false) }, label = { Text("Theo giọng") })
                    FilterChip(selected = byProducer, onClick = { onByProducer(true) }, label = { Text("Theo producer") })
                }
            }
        }
        if (series.isEmpty()) {
            wide { Text("Chưa có bài nào", modifier = Modifier.padding(16.dp)) }
        }
        groups(
            groups = series,
            cells = cells,
            key = { it.id },
            title = { it.name },
            count = { "${it.songs.size} bài" },
            cover = { it.tracks.first().contentUri },
            onOpen = onOpen,
        )
    }
}

/** Bảng sửa bộ nhạc của một bài. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SourceSheet(
    item: SortedTrack,
    library: SourceLibrary,
    onDismiss: () -> Unit,
    onSave: (SourceEdit) -> Unit,
    onReset: () -> Unit,
) {
    val label = item.label
    val source = item.groups.source
    val oldTitle = source?.title.orEmpty()
    val oldFranchise = source?.franchise.orEmpty()
    val oldType = source?.type ?: label?.sourceTypeFixed
    var type by rememberSaveable { mutableStateOf(oldType) }
    var title by rememberSaveable { mutableStateOf(oldTitle) }
    var franchise by rememberSaveable { mutableStateOf(oldFranchise) }

    val info = item.groups.vocaloid
    val oldVoices = info?.voices.orEmpty()
    val oldProducer = info?.producer.orEmpty()
    var vocaloid by rememberSaveable { mutableStateOf(info != null) }
    var voices by rememberSaveable { mutableStateOf(oldVoices.joinToString(", ")) }
    var producer by rememberSaveable { mutableStateOf(oldProducer) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Bộ nhạc", style = MaterialTheme.typography.titleLarge)
            Text(
                item.track.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceType.entries.forEach { option ->
                    FilterChip(selected = type == option, onClick = { type = option }, label = { Text(option.label) })
                }
            }
            if (type != null && type != SourceType.NONE) {
                NameField("Tên bộ", title, library.titles) { title = it }
                NameField("Tên chung", franchise, library.franchises) { franchise = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Nhạc Vocaloid", modifier = Modifier.weight(1f))
                Switch(checked = vocaloid, onCheckedChange = { vocaloid = it })
            }
            if (vocaloid) {
                NameField("Giọng hát", voices, library.voices, many = true) { voices = it }
                NameField("Producer", producer, library.producerNames) { producer = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        // Chỉ ghi phần vừa đổi, phần còn lại vẫn để AI hoặc app tự nhận.
                        val newVoices = voices.split(',', '、').map { it.trim() }.filter { it.isNotEmpty() }
                        onSave(
                            SourceEdit(
                                type = type.takeIf { it != oldType },
                                title = title.trim().takeIf { it != oldTitle },
                                franchise = franchise.trim().takeIf { it != oldFranchise },
                                vocaloid = vocaloid.takeIf { it != (info != null) },
                                voices = newVoices.takeIf { vocaloid && it != oldVoices },
                                producer = producer.trim().takeIf { vocaloid && it != oldProducer },
                            ),
                        )
                        onDismiss()
                    },
                ) { Text("Lưu") }
                if (label?.hasOwnSource == true) {
                    TextButton(onClick = {
                        onReset()
                        onDismiss()
                    }) { Text("Bỏ phần tự sửa") }
                }
            }
        }
    }
}

/** Ô nhập tên, bên dưới là các tên đã có để bấm chọn. [many] = nhập được nhiều tên. */
@Composable
private fun NameField(
    label: String,
    value: String,
    known: List<String>,
    many: Boolean = false,
    onChange: (String) -> Unit,
) {
    // Nhập nhiều tên thì chỉ gợi ý cho tên đang gõ dở ở cuối.
    val done = if (many && ',' in value) value.substringBeforeLast(',') + ", " else ""
    val typing = value.substring(minOf(done.length, value.length)).trim()
    val matches = remember(value, known) {
        val key = typing.searchKey()
        val chosen = done.split(',').map { it.trim() }
        known.filter { it != typing && it !in chosen && it.searchKey().contains(key) }.take(MAX_SUGGESTIONS)
    }
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            matches.forEach { name -> AssistChip(onClick = { onChange(done + name) }, label = { Text(name) }) }
        }
    }
}

private const val MAX_SUGGESTIONS = 12
