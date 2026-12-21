package com.nghenhac.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.folderLabel
import com.nghenhac.app.data.tags.canEditTags

/** Bảng hiện khi giữ lâu một bài trong Thư viện. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackMenuSheet(
    track: Track,
    onDismiss: () -> Unit,
    onAskAi: () -> Unit,
    onEditSource: () -> Unit,
    onHide: () -> Unit,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onPlaylist: () -> Unit,
    onEditTags: () -> Unit,
    onSelect: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleLarge)
            Text(
                listOfNotNull(track.originalTitle, track.artist).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                track.folderLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onFavorite) { Text(if (favorite) "Bỏ yêu thích" else "Yêu thích") }
                OutlinedButton(onClick = onPlaylist) { Text("Thêm vào playlist") }
                if (track.canEditTags) {
                    OutlinedButton(onClick = onEditTags) { Text("Sửa thông tin") }
                    OutlinedButton(onClick = onSelect) { Text("Chọn nhiều bài") }
                }
                OutlinedButton(onClick = onAskAi) { Text("Hỏi AI") }
                OutlinedButton(onClick = onEditSource) { Text("Bộ nhạc") }
                TextButton(onClick = onHide) { Text("Ẩn bài này") }
            }
        }
    }
}
