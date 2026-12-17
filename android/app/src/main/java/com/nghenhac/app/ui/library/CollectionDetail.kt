package com.nghenhac.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.SongSort
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.settings.SortScreen
import com.nghenhac.app.data.settings.choice
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.common.SongSortButton
import com.nghenhac.app.ui.common.SortState
import com.nghenhac.app.ui.common.formatDuration
import com.nghenhac.app.ui.common.rememberSorted
import com.nghenhac.app.ui.theme.corner

/** Trang một album hoặc một nghệ sĩ: ảnh lớn, nút phát, danh sách bài. */
@Composable
fun CollectionDetail(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    roundArtwork: Boolean,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onTrackMenu: (Track) -> Unit,
    /** Hiện ảnh từng bài ở dạng danh sách. Trang album các bài chung ảnh nên ẩn đi. */
    showTrackArtwork: Boolean = roundArtwork,
    trackSubtitle: (Track) -> String = { it.artist },
    /** Nút thêm, đứng bên trái các nút phát. */
    action: (@Composable () -> Unit)? = null,
    sortScreen: SortScreen,
    sort: SortState,
    defaultSort: SongSort = SongSort.NAME_ASC,
) {
    val totalMs = tracks.sumOf { it.durationMs }
    val songs = rememberSorted(tracks, sort.choices.choice(sortScreen, defaultSort), sort.stats)

    SongGrid(contentPadding = contentPadding) { cells ->
        wide {
            IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
            }
        }
        wide {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Artwork(
                    uri = tracks.firstOrNull()?.contentUri,
                    title = title,
                    size = 200.dp,
                    cornerRadius = if (roundArtwork) 100.dp else corner(8.dp, 20.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$subtitle · ${tracks.size} bài · ${formatDuration(totalMs)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        wide {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                action?.invoke()
                SongSortButton(sortScreen, sort, defaultSort)
                ListLookButton()
                IconButton(onClick = { onShuffle(songs) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Phát ngẫu nhiên")
                }
                FilledIconButton(
                    onClick = { onPlay(songs, 0) },
                    modifier = Modifier.padding(start = 8.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Phát")
                }
            }
        }
        songs(
            tracks = songs,
            cells = cells,
            currentMediaId = currentMediaId,
            onPlay = { onPlay(songs, it) },
            onMenu = onTrackMenu,
            showArtwork = showTrackArtwork,
            subtitle = { _, track -> trackSubtitle(track) },
        )
    }
}
