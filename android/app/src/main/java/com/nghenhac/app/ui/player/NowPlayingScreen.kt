package com.nghenhac.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.media3.common.Player
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.activity.compose.LocalActivity
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameMillis
import androidx.core.view.WindowCompat
import com.nghenhac.app.data.settings.CoverShape
import com.nghenhac.app.data.settings.PlayerFace
import com.nghenhac.app.ui.theme.LocalPaint
import com.nghenhac.app.ui.theme.corner
import com.nghenhac.app.ui.theme.rememberMotion
import kotlinx.coroutines.delay
import com.nghenhac.app.data.youtube.download.DownloadRequest
import com.nghenhac.app.ui.youtube.DownloadButton
import com.nghenhac.app.ui.audio.AudioInfoChip
import com.nghenhac.app.ui.theme.AnimatedCharacter
import com.nghenhac.app.ui.theme.EventTransitionOverlay
import com.nghenhac.app.ui.theme.LocalStyle
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.common.formatDuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

/** Trình phát toàn màn hình. */
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    /** Tên gốc, hiện nhỏ khi tên bài đang là phiên âm + tựa Việt. */
    originalTitle: String? = null,
    onAskAi: (() -> Unit)? = null,
    onVideo: () -> Unit = {},
    onEqualizer: () -> Unit,
    favorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    onStage: () -> Unit = {},
    /** Trang Đang chờ và Đã nghe. */
    queue: @Composable () -> Unit,
    viewModel: SongViewModel = viewModel(factory = SongViewModel.Factory),
) {
    // Trang Thông tin chỉ dành cho bài trong máy.
    val pages = if (state.youTubeId != null) PlayerPage.entries - PlayerPage.INFO else PlayerPage.entries
    val pager = rememberPagerState(initialPage = PlayerPage.DISC.ordinal) { pages.size }
    val look = LocalPlayerLook.current
    val scope = rememberCoroutineScope()
    // Giữ ở đây để vuốt sang trang khác rồi về, đĩa quay tiếp chứ không giật lại từ đầu.
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(state.currentMediaId) { viewModel.show(state.currentMediaId?.toLongOrNull()) }
    BackHandler(enabled = pager.currentPage != PlayerPage.DISC.ordinal) {
        scope.launch { pager.animateScrollToPage(PlayerPage.DISC.ordinal) }
    }

    val actions = PlayerActions(onPlayPause, onNext, onPrevious, onSeek, onToggleShuffle, onCycleRepeat, onFavorite)
    if (look.face != PlayerFace.PLAIN) {
        val face = rememberFace(look.face, state.artworkUri)
        DarkBarIcons(face.dark)
        FaceTheme(face) {
            FaceWall(face, state.artworkUri)
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
                TopBar(state, pager.currentPage == PlayerPage.QUEUE.ordinal, onClose, onEqualizer, onVideo, onAskAi, onStage) { page ->
                    scope.launch { pager.animateScrollToPage(page.ordinal) }
                }
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 24.dp) { index ->
                    val active = pager.settledPage == index
                    when (pages.getOrElse(index) { PlayerPage.DISC }) {
                        PlayerPage.QUEUE -> queue()
                        PlayerPage.LYRICS ->
                            if (state.youTubeId != null) YouTubeLyricsPage(state, active, onSeek) else LyricsPage(state, viewModel, active, onSeek)
                        PlayerPage.DISC -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            FaceArt(face, state, min(maxWidth, maxHeight * 0.88f), state.fraction)
                        }
                        PlayerPage.INFO -> InfoPage(state, viewModel, active)
                    }
                }
                PageDots(pager.currentPage, pages.size)
                FacePanel(face, Modifier.fillMaxWidth()) { FaceBody(face, state, favorite, actions) }
                Spacer(Modifier.height(20.dp))
            }
        }
        return
    }

    val colors = MaterialTheme.colorScheme

    PlayerBackdrop(state.artworkUri, look.background)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        TopBar(state, pager.currentPage == PlayerPage.QUEUE.ordinal, onClose, onEqualizer, onVideo, onAskAi, onStage) { page ->
            scope.launch { pager.animateScrollToPage(page.ordinal) }
        }

        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 24.dp) { index ->
            // Chỉ khi dừng hẳn ở trang đó mới tính là mở, lúc đó mới được lên mạng.
            val active = pager.settledPage == index
            when (pages.getOrElse(index) { PlayerPage.DISC }) {
                PlayerPage.QUEUE -> queue()
                PlayerPage.LYRICS ->
                    if (state.youTubeId != null) YouTubeLyricsPage(state, active, onSeek) else LyricsPage(state, viewModel, active, onSeek)
                PlayerPage.DISC -> DiscPage(state, look.cover, rotation)
                PlayerPage.INFO -> InfoPage(state, viewModel, active)
            }
        }
        PageDots(pager.currentPage, pages.size)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onFavorite != null) {
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (favorite) "Bỏ yêu thích" else "Yêu thích",
                        tint = if (favorite) LocalPaint.current.pink else colors.onSurfaceVariant,
                    )
                }
            }
        }
        if (originalTitle != null) {
            Text(
                text = originalTitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = state.artist,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        AudioInfoChip()
        Spacer(Modifier.height(4.dp))
        PlainSeek(state, onSeek)

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = "Ngẫu nhiên",
                    tint = if (state.shuffle) colors.primary else colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Bài trước", modifier = Modifier.size(36.dp))
            }
            FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(72.dp)) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Tạm dừng" else "Phát",
                    modifier = Modifier.size(40.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Bài sau", modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = onCycleRepeat) {
                Icon(
                    imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = "Lặp lại",
                    tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) colors.onSurfaceVariant else colors.primary,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun PlainSeek(state: PlayerUiState, onSeek: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val times: @Composable (Float) -> Unit = { at ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration((at * state.durationMs).toLong()), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text(formatDuration(state.durationMs), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    val bars = rememberWave(state.currentMediaId)
    val growth = rememberWaveGrowth(bars)
    if (bars != null) {
        SeekArea(state, 48.dp, onSeek, times) { at ->
            waveBars(bars, at, growth, SolidColor(colors.primary), colors.onSurfaceVariant.copy(alpha = 0.35f))
        }
        return
    }
    var drag by remember(state.currentMediaId) { mutableStateOf<Float?>(null) }
    val at = drag ?: state.fraction
    Slider(
        value = at,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            drag?.let { onSeek((it * state.durationMs).toLong()) }
            drag = null
        },
        enabled = state.durationMs > 0,
        modifier = Modifier.height(48.dp),
    )
    times(at)
}

/** Vuốt đĩa sang phải ra Lời, vuốt thêm lần nữa ra hàng chờ, sang trái ra Thông tin. */
private enum class PlayerPage { QUEUE, LYRICS, DISC, INFO }

@Composable
private fun TopBar(
    state: PlayerUiState,
    queueOpen: Boolean,
    onClose: () -> Unit,
    onEqualizer: () -> Unit,
    onVideo: () -> Unit,
    onAskAi: (() -> Unit)?,
    onStage: () -> Unit,
    onPage: (PlayerPage) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Thu nhỏ")
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onStage) { Icon(Icons.Rounded.Fullscreen, contentDescription = "Toàn màn hình") }
        IconButton(onClick = { onPage(if (queueOpen) PlayerPage.DISC else PlayerPage.QUEUE) }) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Danh sách chờ")
        }
        IconButton(onClick = onEqualizer) { Icon(Icons.Rounded.Tune, contentDescription = "Âm thanh") }
        if (state.youTubeId != null) {
            DownloadButton(DownloadRequest(state.youTubeId, state.title, state.artist, state.artworkUri))
            TextButton(onClick = onVideo) { Text("Video") }
        }
        if (onAskAi != null) TextButton(onClick = onAskAi) { Text("Hỏi AI") }
    }
}

@Composable
private fun DarkBarIcons(dark: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, dark) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val before = bars.isAppearanceLightStatusBars
        bars.isAppearanceLightStatusBars = !dark
        bars.isAppearanceLightNavigationBars = !dark
        onDispose {
            bars.isAppearanceLightStatusBars = before
            bars.isAppearanceLightNavigationBars = before
        }
    }
}

@Composable
private fun PageDots(current: Int, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        repeat(count) { i ->
            val color = if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(6.dp).background(color, CircleShape))
        }
    }
}

@Composable
private fun DiscPage(state: PlayerUiState, cover: CoverShape, rotation: Animatable<Float, AnimationVector1D>) {
    val env = LocalStyle.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = min(maxWidth, maxHeight)
        val shape = if (cover == CoverShape.AUTO) (if (env.spec.isPlayful) CoverShape.DISC else CoverShape.SQUARE) else cover
        if (shape == CoverShape.DISC) {
            SpinningDisc(state, size = side * 0.9f, spin = state.isPlaying && (env.effectsEnabled || !env.spec.isPlayful), rotation)
        } else {
            Artwork(
                uri = state.artworkUri,
                title = state.title,
                size = if (env.spec.isPlayful) side * 0.9f else side,
                cornerRadius = if (shape == CoverShape.ROUND) side else corner(8.dp, 22.dp),
            )
        }
        if (env.spec.isPlayful) {
            // Khung tranh của nhân vật khi qua bài, lùi bài, tạm dừng...
            EventTransitionOverlay(Modifier.size(side * 0.95f))
            AnimatedCharacter(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .height(side * 0.5f),
                animate = env.effectsEnabled,
                framesOnCover = env.effectsEnabled,
            )
        }
    }
}

/** Ảnh bìa dạng đĩa than, quay khi đang phát. */
@Composable
private fun SpinningDisc(state: PlayerUiState, size: Dp, spin: Boolean, rotation: Animatable<Float, AnimationVector1D>) {
    val moving = spin && rememberMotion()
    LaunchedEffect(moving) {
        if (moving) {
            var last = withFrameMillis { it }
            while (true) {
                delay(33)
                val now = withFrameMillis { it }
                rotation.snapTo((rotation.value + 360f * (now - last).coerceAtMost(200) / DISC_TURN_MS) % 360f)
                last = now
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = rotation.value % 360f }
            .clip(CircleShape)
            .background(Color(0xFF111111)),
        contentAlignment = Alignment.Center,
    ) {
        Artwork(
            uri = state.artworkUri,
            title = state.title,
            size = size * 0.78f,
            cornerRadius = size,
        )
        // Viền màu nhân vật và lỗ giữa đĩa.
        Box(
            Modifier
                .size(size)
                .border(4.dp, colors.primary.copy(alpha = 0.8f), CircleShape),
        )
        Box(
            Modifier
                .size(size * 0.12f)
                .clip(CircleShape)
                .background(colors.background)
                .border(2.dp, colors.primary, CircleShape),
        )
    }
}

private const val DISC_TURN_MS = 8_000
