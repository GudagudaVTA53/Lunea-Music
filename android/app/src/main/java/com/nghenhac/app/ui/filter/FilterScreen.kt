package com.nghenhac.app.ui.filter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.folderLabel
import com.nghenhac.app.data.settings.SortScreen
import com.nghenhac.app.data.sorting.Language
import com.nghenhac.app.data.sorting.Mood
import com.nghenhac.app.data.sorting.Situation
import com.nghenhac.app.data.sorting.SortProgress
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.SourceType
import com.nghenhac.app.ui.common.SongSortButton
import com.nghenhac.app.ui.library.SongGrid
import com.nghenhac.app.ui.library.songs
import com.nghenhac.app.ui.library.wide

private val Situation.icon: ImageVector
    get() = when (this) {
        Situation.HYPE -> Icons.Rounded.LocalFireDepartment
        Situation.CHILL -> Icons.Rounded.Spa
        Situation.SLEEP -> Icons.Rounded.Bedtime
    }

private val SOURCES = SourceType.entries - SourceType.NONE

/** Tab Lọc: chọn nhóm (hoàn cảnh, tâm trạng, ngôn ngữ, thể loại) để ra danh sách bài. Có nút Tự sắp xếp. */
@Composable
fun FilterScreen(
    currentMediaId: String?,
    contentPadding: PaddingValues,
    onPlay: (List<Track>, Int) -> Unit,
    onAskAi: (trackId: Long) -> Unit,
    onEditSource: (trackId: Long) -> Unit,
    onHide: (trackId: Long) -> Unit,
    viewModel: FilterViewModel = viewModel(factory = FilterViewModel.Factory),
) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val collapsed by viewModel.collapsedGroups.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()

    val hasAiKey by viewModel.hasAiKey.collectAsStateWithLifecycle()
    val aiProgress by viewModel.aiProgress.collectAsStateWithLifecycle()

    // Phân loại xong mà có tên cần duyệt thì tự mở bảng duyệt.
    var reviewOpen by rememberSaveable { mutableStateOf(false) }
    var aiWasRunning by remember { mutableStateOf(aiProgress.running) }
    LaunchedEffect(aiProgress.running) {
        if (aiProgress.running) reviewOpen = false else if (aiWasRunning) reviewOpen = true
        aiWasRunning = aiProgress.running
    }

    // Bài đang sửa nhóm (giữ lâu một dòng để mở).
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editing = editingId?.let { id -> all?.firstOrNull { it.track.id == id } }

    val list = all
    if (list == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
        }
        return
    }

    val resultTracks = remember(results) { results.map { it.track } }
    val unanalyzed = remember(list) { list.count { it.label?.analyzedAt == null } }

    val aiRemaining = remember(list) { list.count { it.label?.aiAt == null } }
    val renamed = remember(list) { list.filter { it.label?.pendingNames != null } }
    // Thể loại nhiều bài đứng trước.
    val genres = remember(list) {
        list.mapNotNull { it.groups.genre }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }
    }

    SongGrid(contentPadding = contentPadding) { cells ->
        wide {
            Text(
                text = "Lọc",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.statusBarsPadding().padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
            )
        }
        wide {
            AutoSortCard(
                progress = progress,
                unanalyzed = unanalyzed,
                onStart = viewModel::autoSort,
                onStop = viewModel::stopSorting,
            )
        }
        wide {
            AiCard(
                hasKey = hasAiKey,
                progress = aiProgress,
                remaining = aiRemaining,
                total = list.size,
                pendingNames = renamed.size,
                onStart = viewModel::classifyWithAi,
                onStop = viewModel::stopAi,
                onReview = { reviewOpen = true },
            )
        }
        wide {
            GroupTitle("Hoàn cảnh", if (selection.situation == null) 0 else 1, collapsed, viewModel::toggleGroup)
            if ("Hoàn cảnh" !in collapsed) Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Situation.entries.forEach { s ->
                    SituationCard(
                        situation = s,
                        count = list.count { it.groups.situation == s },
                        selected = selection.situation == s,
                        onClick = { viewModel.toggleSituation(s) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        wide {
            GroupTitle("Tâm trạng", selection.moods.size, collapsed, viewModel::toggleGroup)
            if ("Tâm trạng" !in collapsed) ChipRow(
                items = Mood.entries.map { m -> Triple(m.label, list.count { it.groups.mood == m }, m in selection.moods) },
                onClick = { i -> viewModel.toggleMood(Mood.entries[i]) },
            )
        }
        wide {
            GroupTitle("Ngôn ngữ", selection.languages.size, collapsed, viewModel::toggleGroup)
            if ("Ngôn ngữ" !in collapsed) ChipRow(
                items = Language.entries.map { l -> Triple(l.label, list.count { it.groups.language == l }, l in selection.languages) },
                onClick = { i -> viewModel.toggleLanguage(Language.entries[i]) },
            )
        }
        if (selection.sources.isNotEmpty() || selection.vocaloid || list.any { it.groups.source != null || it.groups.vocaloid != null }) {
            wide {
                GroupTitle("Nguồn", selection.sources.size + (if (selection.vocaloid) 1 else 0), collapsed, viewModel::toggleGroup)
                if ("Nguồn" !in collapsed) ChipRow(
                    items = SOURCES.map { s -> Triple(s.label, list.count { it.groups.source?.type == s }, s in selection.sources) } +
                        Triple("Vocaloid", list.count { it.groups.vocaloid != null }, selection.vocaloid),
                    onClick = { i -> SOURCES.getOrNull(i)?.let(viewModel::toggleSource) ?: viewModel.toggleVocaloid() },
                )
            }
        }
        if (genres.isNotEmpty()) {
            wide {
                GroupTitle("Thể loại", selection.genres.size, collapsed, viewModel::toggleGroup)
                if ("Thể loại" !in collapsed) ChipRow(
                    items = genres.map { (name, count) -> Triple(name, count, name in selection.genres) },
                    onClick = { i -> viewModel.toggleGenre(genres[i].first) },
                )
            }
        }
        wide {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (selection.isEmpty) "Tất cả · ${results.size} bài" else "${results.size} bài",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (!selection.isEmpty) {
                    TextButton(onClick = viewModel::clearSelection) { Text("Bỏ lọc") }
                }
                if (results.isNotEmpty()) {
                    SongSortButton(SortScreen.FILTER, sort)
                    Button(onClick = { onPlay(resultTracks, 0) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Phát")
                    }
                }
            }
        }
        if (results.isEmpty()) {
            wide {
                Text(
                    text = "Không có bài nào",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
        }
        songs(
            tracks = resultTracks,
            cells = cells,
            currentMediaId = currentMediaId,
            onPlay = { onPlay(resultTracks, it) },
            onMenu = { editingId = it.id },
            subtitle = { index, _ -> results[index].describe() },
        )
    }

    if (editing != null) {
        EditGroupsSheet(
            item = editing,
            onDismiss = { editingId = null },
            onSituation = { viewModel.fixSituation(editing.track.id, it) },
            onMood = { viewModel.fixMood(editing.track.id, it) },
            onLanguage = { viewModel.fixLanguage(editing.track.id, it) },
            onAskAi = {
                editingId = null
                onAskAi(editing.track.id)
            },
            onEditSource = {
                editingId = null
                onEditSource(editing.track.id)
            },
            onResetNames = { viewModel.resetNames(editing.track.id) },
            onHide = {
                editingId = null
                onHide(editing.track.id)
            },
        )
    }

    if (reviewOpen && renamed.isNotEmpty() && !aiProgress.running) {
        NameReviewSheet(
            items = renamed,
            onDismiss = { reviewOpen = false },
            onFinish = { accepted ->
                reviewOpen = false
                viewModel.finishNameReview(accepted)
            },
        )
    }
}

/** "Nghệ sĩ · Đi đường chill · Nhạc Nhật" */
private fun SortedTrack.describe(): String =
    listOfNotNull(track.artist, groups.situation?.label, groups.language?.label, groups.genre)
        .joinToString(" · ")

@Composable
private fun AutoSortCard(progress: SortProgress, unanalyzed: Int, onStart: () -> Unit, onStop: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(10.dp))
                Text("Tự sắp xếp", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                when {
                    progress.running -> TextButton(onClick = onStop) { Text("Dừng") }
                    unanalyzed > 0 -> Button(onClick = onStart) { Text("Bắt đầu") }
                }
            }
            Spacer(Modifier.height(6.dp))
            when {
                progress.running -> {
                    Text("Đang nghe thử ${progress.done}/${progress.total} bài", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress.done.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                unanalyzed > 0 -> Text(
                    "$unanalyzed bài chưa xếp",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Text(
                    "Đã xếp hết",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SituationCard(
    situation: Situation,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) colors.primary else colors.surfaceContainerHigh,
            contentColor = if (selected) colors.onPrimary else colors.onSurface,
        ),
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Icon(situation.icon, contentDescription = null)
            Spacer(Modifier.height(8.dp))
            Text(
                situation.label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(40.dp),
            )
            Text("$count bài", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Tên nhóm, bấm để ẩn hiện. Đang ẩn mà có lựa chọn bên trong thì ghi kèm số lượng: "Ngôn ngữ · 2". */
@Composable
private fun GroupTitle(name: String, selected: Int, collapsed: Set<String>, onToggle: (String) -> Unit) {
    val hidden = name in collapsed
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clickable(onClickLabel = if (hidden) "Hiện" else "Ẩn") { onToggle(name) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (hidden && selected > 0) "$name · $selected" else name,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (hidden) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

/** Hàng chip chọn nhiều. items: (tên, số bài, đang chọn). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(items: List<Triple<String, Int, Boolean>>, onClick: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEachIndexed { i, (label, count, selected) ->
            // Ẩn nhóm trống, trừ khi đang chọn (để còn bỏ chọn được).
            if (count == 0 && !selected) return@forEachIndexed
            FilterChip(
                selected = selected,
                onClick = { onClick(i) },
                label = { Text("$label  $count") },
            )
        }
    }
}

/** Bảng sửa nhóm cho một bài. Chọn lại đúng nhóm đang có = để app tự đoán. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditGroupsSheet(
    item: SortedTrack,
    onDismiss: () -> Unit,
    onSituation: (Situation?) -> Unit,
    onMood: (Mood?) -> Unit,
    onLanguage: (Language?) -> Unit,
    onAskAi: () -> Unit,
    onEditSource: () -> Unit,
    onResetNames: () -> Unit,
    onHide: () -> Unit,
) {
    val label = item.label
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                item.track.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                item.track.folderLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onAskAi) { Text("Hỏi AI") }
                OutlinedButton(onClick = onEditSource) { Text("Bộ nhạc") }
                if (label?.hasOwnNames == true) TextButton(onClick = onResetNames) { Text("Trả lại tên trong file") }
                TextButton(onClick = onHide) { Text("Ẩn bài này") }
            }
            SectionTitle("Hoàn cảnh")
            PickRow(Situation.entries, item.groups.situation, label?.situationFixed, label?.aiSituation, { it.label }, onSituation)
            SectionTitle("Tâm trạng")
            PickRow(Mood.entries, item.groups.mood, label?.moodFixed, label?.aiMood, { it.label }, onMood)
            SectionTitle("Ngôn ngữ")
            PickRow(Language.entries, item.groups.language, label?.languageFixed, label?.aiLanguage, { it.label }, onLanguage)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> PickRow(
    options: List<T>,
    current: T?,
    fixed: T?,
    byAi: T?,
    name: (T) -> String,
    onPick: (T?) -> Unit,
) {
    FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = current == option,
                // Đang là nhóm người dùng tự chọn → bấm lại để bỏ, trả về cho app đoán.
                onClick = { onPick(if (fixed == option) null else option) },
                label = {
                    val source = when {
                        current != option || fixed != null -> ""
                        byAi == option -> " (AI)"
                        else -> " (đoán)"
                    }
                    Text(name(option) + source)
                },
            )
        }
    }
}
