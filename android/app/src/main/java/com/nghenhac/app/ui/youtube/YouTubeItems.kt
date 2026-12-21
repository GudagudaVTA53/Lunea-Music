package com.nghenhac.app.ui.youtube

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.innertubex.pages.ArtistItem
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.YTItem
import com.nghenhac.app.data.youtube.caption
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.common.formatDuration

/** Một dòng: bài hát, album, nghệ sĩ hoặc playlist. Bài hát có nút mở thêm lựa chọn. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun YouTubeRow(
    item: YTItem,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onMenu: (SongItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = item as? SongItem
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = song?.let { { onMenu(it) } })
            .padding(start = 16.dp, end = if (song != null) 4.dp else 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(item.thumbnail, item.title, size = 56.dp, cornerRadius = if (item is ArtistItem) 28.dp else 6.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.caption.isNotBlank()) {
                Text(
                    item.caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (song != null) {
            song.durationSeconds?.let {
                Text(
                    formatDuration(it * 1_000L),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            IconButton(onClick = { onMenu(song) }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Thêm") }
        }
    }
}

/** Một ô trong hàng ngang. */
@Composable
internal fun YouTubeCard(item: YTItem, onClick: () -> Unit) {
    Column(
        Modifier.width(CARD).clickable(onClick = onClick),
        horizontalAlignment = if (item is ArtistItem) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Artwork(item.thumbnail, item.title, size = CARD, cornerRadius = if (item is ArtistItem) CARD / 2 else 8.dp)
        Text(
            item.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            item.caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Các việc làm được với một bài. */
class SongActions(
    val favorite: Boolean,
    val onFavorite: () -> Unit,
    val onPlaylist: () -> Unit,
    val onRadio: () -> Unit,
    val onNext: () -> Unit,
    val onQueue: () -> Unit,
    val onVideo: () -> Unit,
    val onDownload: () -> Unit,
    val onArtist: (() -> Unit)?,
    val onAlbum: (() -> Unit)?,
    /** null = chưa đăng nhập. */
    val onLike: (() -> Unit)?,
    val onUnlike: (() -> Unit)?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongMenuSheet(song: SongItem, actions: SongActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.thumbnail, song.title, size = 56.dp, cornerRadius = 6.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        song.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            @Composable
            fun entry(icon: ImageVector, label: String, action: (() -> Unit)?) {
                if (action == null) return
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            action()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null)
                    Text(label, Modifier.padding(start = 20.dp))
                }
            }
            entry(if (actions.favorite) Icons.Rounded.HeartBroken else Icons.Rounded.FavoriteBorder, if (actions.favorite) "Bỏ yêu thích" else "Yêu thích", actions.onFavorite)
            entry(Icons.AutoMirrored.Rounded.PlaylistAdd, "Thêm vào playlist", actions.onPlaylist)
            entry(Icons.AutoMirrored.Rounded.PlaylistPlay, "Phát tiếp theo", actions.onNext)
            entry(Icons.AutoMirrored.Rounded.QueueMusic, "Thêm vào hàng chờ", actions.onQueue)
            entry(Icons.Rounded.Radio, "Phát các bài giống vậy", actions.onRadio)
            entry(Icons.Rounded.SmartDisplay, "Xem video", actions.onVideo)
            entry(Icons.Rounded.Download, "Tải về", actions.onDownload)
            entry(Icons.Rounded.ThumbUp, "Thích trên YouTube", actions.onLike)
            entry(Icons.Rounded.ThumbDown, "Bỏ thích trên YouTube", actions.onUnlike)
            entry(Icons.Rounded.Person, "Mở nghệ sĩ", actions.onArtist)
            entry(Icons.Rounded.Album, "Mở album", actions.onAlbum)
        }
    }
}

private val CARD = 148.dp
