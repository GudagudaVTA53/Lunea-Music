package com.nghenhac.app.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.ui.library.search
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.nghenhac.app.ui.library.SongGrid
import com.nghenhac.app.ui.library.songs

/**
 * Ô tìm kiếm mỏng, chỉ hiện sau khi bấm kính lúp ở đầu Thư viện. Gõ không dấu cũng được.
 * Nút X xóa chữ và đóng ô lại.
 */
@Composable
fun SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Tìm bài, nghệ sĩ",
    onSearch: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    // Mở ra là gõ được ngay.
    LaunchedEffect(Unit) { focus.requestFocus() }

    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.height(40.dp).focusRequester(focus),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            keyboard?.hide()
            onSearch()
        }),
        decorationBox = { field ->
            Row(
                modifier = Modifier
                    .background(colors.surfaceContainerHigh, CircleShape)
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    field()
                }
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng tìm kiếm", modifier = Modifier.size(20.dp))
                }
            }
        },
    )
}

/** Kết quả tìm theo tên bài, nghệ sĩ, album. */
@Composable
fun SearchResults(
    query: String,
    tracks: List<Track>,
    currentMediaId: String?,
    onPlay: (List<Track>, Int) -> Unit,
    onTrackMenu: (Track) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val results by produceState(emptyList<Track>(), query, tracks) {
        delay(150) // đợi gõ xong một chút rồi mới tìm
        value = withContext(Dispatchers.Default) { tracks.search(query) }
    }

    if (results.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
            Text("Không tìm thấy.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    SongGrid(contentPadding = contentPadding) { cells ->
        songs(results, cells, currentMediaId, { onPlay(results, it) }, onTrackMenu)
    }
}
