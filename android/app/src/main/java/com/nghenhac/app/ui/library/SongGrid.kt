package com.nghenhac.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.settings.GridSize
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.theme.corner

/** Danh sách hiện theo dòng hay theo lưới ảnh bìa, dùng chung cho mọi màn hình có bài hát. */
data class ListLook(val grid: Boolean, val size: GridSize, val setGrid: (Boolean) -> Unit)

val LocalListLook = compositionLocalOf { ListLook(grid = false, GridSize.MEDIUM) {} }

/** Cách chia ô đang dùng. [cover] = cạnh ảnh bìa, chỉ có nghĩa khi [grid]. */
class Cells(val grid: Boolean, val columns: Int, val cover: Dp)

/** Nút đổi nhanh giữa danh sách và lưới. */
@Composable
fun ListLookButton() {
    val look = LocalListLook.current
    IconButton(onClick = { look.setGrid(!look.grid) }) {
        if (look.grid) Icon(Icons.AutoMirrored.Rounded.ViewList, contentDescription = "Hiện dạng danh sách")
        else Icon(Icons.Rounded.GridView, contentDescription = "Hiện dạng lưới")
    }
}

/**
 * Khung cuộn của mọi danh sách bài. Dạng danh sách là lưới một cột, nên đổi qua lại vẫn giữ chỗ đang cuộn.
 * Phần không phải bài hát (tiêu đề, nút...) đặt trong [wide] để chiếm trọn chiều ngang.
 */
@Composable
fun SongGrid(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: LazyGridScope.(Cells) -> Unit,
) {
    val look = LocalListLook.current
    val state = rememberLazyGridState()
    if (!look.grid) {
        LazyVerticalGrid(GridCells.Fixed(1), modifier.fillMaxSize(), state, contentPadding) {
            content(Cells(grid = false, columns = 1, cover = 0.dp))
        }
        return
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val room = maxWidth - EDGE * 2
        // Điện thoại dọc được khoảng 5, 4, 3 cột. Xoay ngang hoặc máy tính bảng thì tự nhiều cột hơn.
        val minCover = when (look.size) {
            GridSize.SMALL -> 62.dp
            GridSize.MEDIUM -> 78.dp
            GridSize.LARGE -> 104.dp
        }
        val columns = ((room + GAP) / (minCover + GAP)).toInt().coerceAtLeast(2)
        val cells = Cells(grid = true, columns, cover = (room - GAP * (columns - 1)) / columns)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(
                start = EDGE,
                end = EDGE,
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding(),
            ),
            horizontalArrangement = Arrangement.spacedBy(GAP),
        ) { content(cells) }
    }
}

/** Một mục chiếm trọn chiều ngang. */
fun LazyGridScope.wide(content: @Composable () -> Unit) = item(
    span = { GridItemSpan(maxLineSpan) },
    contentType = "wide",
) {
    // Lưới có lề hai bên cho ô ảnh, mục này tự có lề riêng nên nới ra sát mép.
    val edge = if (LocalListLook.current.grid) EDGE else 0.dp
    Column(
        Modifier.layout { measurable, constraints ->
            val extra = edge.roundToPx()
            val full = constraints.maxWidth + extra * 2
            val placeable = measurable.measure(constraints.copy(minWidth = full, maxWidth = full))
            layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
        },
    ) { content() }
}

/** Các bài hát, theo dòng hoặc theo ô. */
fun LazyGridScope.songs(
    tracks: List<Track>,
    cells: Cells,
    currentMediaId: String?,
    onPlay: (Int) -> Unit,
    onMenu: (Track) -> Unit,
    /** Để một bài nằm ở hai mục trong cùng một trang không bị trùng khóa. */
    keyPrefix: String = "",
    /** Hai thứ dưới đây chỉ dùng cho dạng danh sách. */
    showArtwork: Boolean = true,
    subtitle: (Int, Track) -> String = { _, track -> track.artist },
) = itemsIndexed(
    items = tracks,
    key = { _, track -> if (keyPrefix.isEmpty()) track.id else keyPrefix + track.id },
    contentType = { _, _ -> "song" },
) { index, track ->
    val isCurrent = currentMediaId == track.id.toString()
    val selection = LocalSelection.current
    val picked = selection.on && track.id in selection.ids
    val onClick = { if (selection.on) selection.toggle(track) else onPlay(index) }
    val onLongClick = { if (selection.on) selection.toggle(track) else onMenu(track) }
    if (cells.grid) {
        CoverTile(
            uri = track.contentUri,
            title = track.title,
            subtitle = track.artist,
            size = cells.cover,
            isCurrent = isCurrent,
            picked = picked,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        TrackRow(
            track = track,
            isCurrent = isCurrent,
            modifier = if (picked) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier,
            onClick = onClick,
            onLongClick = onLongClick,
            showArtwork = showArtwork,
            subtitle = subtitle(index, track),
        )
    }
}

/** Các album, nghệ sĩ, bộ nhạc. [detail] hiện ở dạng danh sách, [count] hiện dưới ô lưới. */
fun <T> LazyGridScope.groups(
    groups: List<T>,
    cells: Cells,
    key: (T) -> Any,
    title: (T) -> String,
    count: (T) -> String,
    cover: (T) -> String?,
    onOpen: (T) -> Unit,
    detail: (T) -> String = count,
    round: Boolean = false,
) = items(groups, key = key, contentType = { "group" }) { group ->
    if (cells.grid) {
        CoverTile(
            uri = cover(group),
            title = title(group),
            subtitle = count(group),
            size = cells.cover,
            round = round,
            onClick = { onOpen(group) },
        )
    } else {
        CollectionRow(
            title = title(group),
            subtitle = detail(group),
            artworkUri = cover(group),
            round = round,
            onClick = { onOpen(group) },
        )
    }
}

/** Một ô lưới: ảnh bìa vuông, tên và dòng phụ bên dưới. Bài đang phát có viền và biểu tượng sóng nhạc. */
@Composable
private fun CoverTile(
    uri: String?,
    title: String,
    subtitle: String,
    size: Dp,
    onClick: () -> Unit,
    isCurrent: Boolean = false,
    picked: Boolean = false,
    round: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val edge = corner(CORNER, 14.dp)
    val align = if (round) TextAlign.Center else TextAlign.Start
    Column(
        Modifier
            .clip(RoundedCornerShape(edge))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(bottom = 10.dp),
    ) {
        Box {
            Artwork(uri = uri, title = title, size = size, cornerRadius = if (round) size / 2 else edge)
            if (picked) {
                Box(Modifier.size(size).background(colors.primary.copy(alpha = 0.55f), RoundedCornerShape(edge)), Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = "Đã chọn", tint = colors.onPrimary)
                }
            }
            if (isCurrent) {
                Box(Modifier.size(size).border(2.dp, colors.primary, RoundedCornerShape(edge)))
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = "Đang phát",
                    tint = colors.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .background(colors.primary, CircleShape)
                        .padding(3.dp),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (isCurrent) colors.primary else colors.onSurface,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private val EDGE = 12.dp
private val GAP = 6.dp
private val CORNER = 6.dp
