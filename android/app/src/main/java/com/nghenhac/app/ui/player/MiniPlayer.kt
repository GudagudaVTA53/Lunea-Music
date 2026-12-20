package com.nghenhac.app.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.settings.MiniPlayerStyle
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.theme.LocalStyle
import com.nghenhac.app.ui.theme.corner
import androidx.compose.foundation.shape.RoundedCornerShape

/** Thanh phát nhỏ nổi phía trên thanh điều hướng. Chạm vào để mở trình phát lớn. */
@Composable
fun MiniPlayer(
    state: PlayerUiState,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    favorite: Boolean,
    onFavorite: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    val look = LocalPlayerLook.current.mini
    val pill = look == MiniPlayerStyle.PILL
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val cover = if (look == MiniPlayerStyle.COLOR) rememberCoverColor(state.artworkUri) else null
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        shape = if (pill) CircleShape else RoundedCornerShape(corner(0.dp, 18.dp)).takeIf { LocalStyle.current.spec.isLunea } ?: MaterialTheme.shapes.small,
        color = if (cover != null) lerp(base, cover, 0.4f) else base,
        border = if (LocalStyle.current.spec.isPlayful) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
        } else {
            null
        },
    ) {
        Column(Modifier.clickable(onClick = onOpen)) {
            Row(
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(uri = state.artworkUri, title = state.title, size = 40.dp, cornerRadius = if (pill) 20.dp else corner(4.dp, 12.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = state.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onFavorite != null) {
                    IconButton(onClick = onFavorite) {
                        Icon(
                            imageVector = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (favorite) "Bỏ yêu thích" else "Yêu thích",
                            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onPlayPause) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "Tạm dừng" else "Phát",
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Bài sau")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (pill) 28.dp else 8.dp)
                    .height(2.dp),
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                gapSize = 0.dp,
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}
