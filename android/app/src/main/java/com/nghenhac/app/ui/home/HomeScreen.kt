package com.nghenhac.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nghenhac.app.R
import com.nghenhac.app.data.library.PlayStats
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.playback.QueueSong
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.library.AlbumGroup
import com.nghenhac.app.ui.player.PlayerUiState
import com.nghenhac.app.ui.theme.Feel
import com.nghenhac.app.ui.theme.LocalPaint
import com.nghenhac.app.ui.theme.Period
import com.nghenhac.app.ui.theme.RoundedKana
import com.nghenhac.app.ui.theme.feelOrder
import com.nghenhac.app.ui.theme.periodOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    tracks: List<Track>,
    sorted: List<SortedTrack>,
    stats: Map<Long, PlayStats>,
    albums: List<AlbumGroup>,
    recent: List<QueueSong>,
    player: PlayerUiState,
    mascot: Boolean,
    contentPadding: PaddingValues,
    onSettings: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onContinue: () -> Unit,
    onRecent: (QueueSong) -> Unit,
    onAlbum: (AlbumGroup) -> Unit,
    onAllSongs: () -> Unit,
    onAllAlbums: () -> Unit,
    onTrackMenu: (Track) -> Unit,
    onHistory: () -> Unit,
) {
    val time = rememberClock()
    val period = periodOf(time.hour)
    val today = LocalDate.now()
    val newest = remember(tracks) { tracks.sortedByDescending { it.dateModified }.take(SHELF) }
    val forgotten = remember(tracks, stats, newest, recent.size, today) {
        val old = System.currentTimeMillis() - FORGOTTEN_MS
        val shown = newest.mapTo(HashSet()) { it.id.toString() }
        recent.take(SHELF).mapTo(shown) { it.mediaId }
        val seed = today.toEpochDay().toInt()
        tracks.filter { it.id.toString() !in shown && (stats[it.id]?.lastPlayedAt ?: 0L) < old }
            .sortedBy { scatter(it.id.toString(), seed) }
            .take(SHELF)
    }
    val feels = remember(sorted, period) {
        feelOrder(period).mapNotNull { feel ->
            val songs = sorted.filter {
                (feel.mood != null && it.groups.mood == feel.mood) || (feel.situation != null && it.groups.situation == feel.situation)
            }.map { it.track }
            if (songs.isEmpty()) null else feel to songs
        }
    }
    val heard = remember(stats, today) {
        val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        stats.values.count { it.lastPlayedAt >= start }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(contentType = "top") {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(start = 20.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (mascot) {
                    Text("おかえり", style = TextStyle(fontFamily = RoundedKana, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = 0.04.em), color = LocalPaint.current.title)
                    Icon(Icons.Rounded.Favorite, null, Modifier.padding(start = 8.dp).size(18.dp), tint = LocalPaint.current.pink)
                } else {
                    Text("Lunéa", style = MaterialTheme.typography.headlineMedium, color = LocalPaint.current.title)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onHistory) { Icon(Icons.Rounded.BarChart, contentDescription = "Thống kê nghe nhạc") }
                IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Cài đặt") }
            }
        }
        item(contentType = "banner") {
            Banner(time, period, player, recent.firstOrNull(), tracks, onContinue, onRecent, onShuffle)
        }
        if (mascot) item(contentType = "mascot") { Mascot(time.hour, period, player.isActive, heard) }
        if (feels.isNotEmpty()) item(contentType = "feels") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) { feels.forEach { (feel, songs) -> FeelCard(feel, songs.size) { onShuffle(songs) } } }
        }
        if (recent.isNotEmpty()) item(contentType = "shelf") {
            Shelf("Nghe gần đây", recent.take(SHELF), { it.key }, onHistory) { song ->
                Cover(song.artwork, song.title, song.artist, onClick = { onRecent(song) })
            }
        }
        if (forgotten.isNotEmpty()) item(contentType = "shelf") {
            Shelf("Lâu rồi chưa nghe", forgotten, { it.id }) { track ->
                Cover(track.contentUri, track.title, track.artist, { onPlay(forgotten, forgotten.indexOf(track)) }) { onTrackMenu(track) }
            }
        }
        if (newest.isNotEmpty()) item(contentType = "shelf") {
            Shelf("Mới thêm", newest, { it.id }, onAllSongs) { track ->
                Cover(track.contentUri, track.title, track.artist, { onPlay(newest, newest.indexOf(track)) }) { onTrackMenu(track) }
            }
        }
        if (albums.isNotEmpty()) item(contentType = "shelf") {
            Shelf("Album", albums.take(SHELF), { it.id }, onAllAlbums) { album ->
                Cover(album.tracks.first().contentUri, album.title, album.artist, onClick = { onAlbum(album) })
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun scatter(text: String, seed: Int): Int {
    var h = seed
    for (c in text) h = (h xor c.code) * 16777619
    return h xor (h ushr 13)
}

@Composable
private fun rememberClock(): LocalTime {
    var time by remember { mutableStateOf(LocalTime.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                time = LocalTime.now()
                delay(60_000L - time.second * 1000L + 50)
            }
        }
    }
    return time
}

private fun greeting(hour: Int): String = when {
    hour < 4 || hour >= 22 -> "Khuya rồi"
    hour < 11 -> "Chào buổi sáng"
    hour < 14 -> "Chào buổi trưa"
    hour < 18 -> "Chào buổi chiều"
    else -> "Chào buổi tối"
}

@Composable
private fun Banner(
    time: LocalTime,
    period: Period,
    player: PlayerUiState,
    last: QueueSong?,
    tracks: List<Track>,
    onContinue: () -> Unit,
    onRecent: (QueueSong) -> Unit,
    onShuffle: (List<Track>) -> Unit,
) {
    val paint = LocalPaint.current
    val sky = remember(paint, period) { paint.sky(period) }
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(196.dp).clip(RoundedCornerShape(22.dp))) {
        SkyScene(sky, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Color(0xFF3B2F70).copy(alpha = 0.8f), 0.75f to Color(0xFF3B2F70).copy(alpha = 0f)),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(
                "%d:%02d".format(time.hour, time.minute),
                style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            Text(greeting(time.hour), style = MaterialTheme.typography.titleLarge, color = Color.White)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val paused = player.hasMedia && !player.isActive
                if (paused) {
                    Pill(Icons.Rounded.PlayArrow, "Nghe tiếp ${player.title}", true, onContinue)
                } else if (!player.hasMedia && last != null) {
                    Pill(Icons.Rounded.PlayArrow, "Nghe tiếp ${last.title}", true) { onRecent(last) }
                }
                if (tracks.isNotEmpty()) Pill(Icons.Rounded.Shuffle, "Phát ngẫu nhiên", false) { onShuffle(tracks) }
            }
        }
    }
}

@Composable
private fun Pill(icon: ImageVector, label: String, main: Boolean, onClick: () -> Unit) {
    val color = if (main) Color(0xFF4B3A86) else Color.White
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (main) Color.White else Color.White.copy(alpha = 0.24f))
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp)
            .height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = color)
        Spacer(Modifier.width(6.dp))
        Text(
            label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 150.dp),
        )
    }
}

private fun linesFor(hour: Int, period: Period, playing: Boolean, heard: Int): List<String> = buildList {
    if (playing) add("Bài này hay ghê")
    if (hour < 4) add("Khuya lắm rồi, ngủ thôi")
    addAll(
        when (period) {
            Period.DAWN -> listOf("Dậy rồi hả, nghe gì cho tỉnh nè", "Sáng nay trời đẹp ghê", "Oáp... em còn buồn ngủ")
            Period.DAY -> listOf("Nghỉ tay nghe một bài nha", "Uống nước chưa đó", "Trưa rồi, nghe gì nhẹ nhẹ hen")
            Period.DUSK -> listOf("Về rồi hả, hôm nay mệt không", "Trời chiều hợp nghe nhạc ghê", "Ngồi xuống đây nghe với em")
            Period.NIGHT -> listOf("Tối nay nghe gì nè", "Nằm xuống, em mở nhạc cho", "Đừng thức khuya quá nha")
        },
    )
    if (heard > 2) add("Hôm nay nghe $heard bài rồi đó")
}

@Composable
private fun Mascot(hour: Int, period: Period, playing: Boolean, heard: Int) {
    val paint = LocalPaint.current
    val lines = linesFor(hour, period, playing, heard)
    var turn by remember(period, playing) { mutableIntStateOf(0) }
    val hop = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, null) {
                turn++
                scope.launch {
                    hop.animateTo(-14f, tween(160))
                    hop.animateTo(0f, tween(240))
                }
            }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(R.drawable.mascot),
            contentDescription = null,
            modifier = Modifier
                .offset(y = (-16).dp)
                .height(116.dp)
                .graphicsLayer { translationY = hop.value * density },
        )
        Text(
            text = lines[turn % lines.size],
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(start = 8.dp)
                .background(paint.solid, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 4.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

private val Feel.icon: ImageVector
    get() = when (this) {
        Feel.HAPPY -> Icons.Rounded.WbSunny
        Feel.CHILL -> Icons.Rounded.Coffee
        Feel.HYPE -> Icons.Rounded.LocalFireDepartment
        Feel.SAD -> Icons.Rounded.WaterDrop
        Feel.SLEEP -> Icons.Rounded.Bedtime
    }

@Composable
private fun FeelCard(feel: Feel, count: Int, onClick: () -> Unit) {
    val (back, text) = feel.colors(LocalPaint.current.dark)
    Column(
        Modifier
            .width(128.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(back)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Icon(feel.icon, null, Modifier.size(24.dp), tint = text)
        Text(
            feel.label, style = MaterialTheme.typography.titleSmall, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp),
        )
        Text("$count bài", style = MaterialTheme.typography.bodySmall, color = text)
    }
}

@Composable
private fun <T : Any> Shelf(title: String, list: List<T>, key: (T) -> Any, onMore: (() -> Unit)? = null, cover: @Composable (T) -> Unit) {
    Column(Modifier.padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = LocalPaint.current.title, modifier = Modifier.weight(1f))
            if (onMore != null) TextButton(onClick = onMore) { Text("Xem hết") }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = key) { cover(it) }
        }
    }
}

@Composable
private fun Cover(uri: String?, title: String, sub: String, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Column(
        Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(bottom = 6.dp),
    ) {
        Artwork(uri, title, 132.dp, cornerRadius = 16.dp)
        Text(
            title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp),
        )
        Text(
            sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

private const val SHELF = 10
private const val FORGOTTEN_MS = 14L * 24 * 60 * 60 * 1000
