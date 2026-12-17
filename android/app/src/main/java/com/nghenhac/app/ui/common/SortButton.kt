package com.nghenhac.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.PlayStats
import com.nghenhac.app.data.library.SongSort
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.sortedBySong
import com.nghenhac.app.data.settings.SortScreen
import com.nghenhac.app.data.settings.choice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Nút "Sắp xếp theo", bấm vào hiện bảng chọn. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SortButton(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sắp xếp theo")
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp).selectableGroup(),
        ) {
            Text(
                "Sắp xếp theo",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            options.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(selected = option == selected, role = Role.RadioButton) {
                            onSelect(option)
                            open = false
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label(option), modifier = Modifier.weight(1f))
                    RadioButton(selected = option == selected, onClick = null)
                }
            }
        }
    }
}

/** Cách sắp xếp đã chọn ở từng màn hình, số lần nghe, và cách đổi lựa chọn. */
class SortState(
    val choices: Map<SortScreen, String> = emptyMap(),
    val stats: Map<Long, PlayStats> = emptyMap(),
    val choose: (SortScreen, Enum<*>) -> Unit = { _, _ -> },
)

/** Nút sắp xếp bài hát của một màn hình. */
@Composable
fun SongSortButton(screen: SortScreen, sort: SortState, default: SongSort = SongSort.NAME_ASC) {
    SortButton(
        options = SongSort.entries.filter { it != SongSort.DEFAULT || default == SongSort.DEFAULT },
        selected = sort.choices.choice(screen, default),
        label = { it.label },
        onSelect = { sort.choose(screen, it) },
    )
}

/** Danh sách bài đã sắp xếp. Danh sách dài thì làm ở luồng khác để màn hình không khựng. */
@Composable
fun rememberSorted(tracks: List<Track>, sort: SongSort, allStats: Map<Long, PlayStats>): List<Track> {
    // Các cách xếp khác không cần số lần nghe, khỏi xếp lại mỗi khi nghe xong một bài.
    val stats = if (sort == SongSort.MOST_PLAYED || sort == SongSort.RECENT) allStats else emptyMap()
    return if (tracks.size <= SMALL_LIST) {
        remember(tracks, sort, stats) { tracks.sortedBySong(sort, stats) { it } }
    } else {
        val sorted by produceState(tracks, tracks, sort, stats) {
            value = withContext(Dispatchers.Default) { tracks.sortedBySong(sort, stats) { it } }
        }
        sorted
    }
}

private const val SMALL_LIST = 200
