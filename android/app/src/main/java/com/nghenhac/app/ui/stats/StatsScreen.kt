package com.nghenhac.app.ui.stats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.PlayLog
import com.nghenhac.app.data.library.PlayStats
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.playback.QueueSong
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.theme.corner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun StatsScreen(tracks: List<Track>, stats: Map<Long, PlayStats>, onPlay: (QueueSong) -> Unit, onClose: () -> Unit) {
    val dao = LocalContext.current.appContainer.database.playLogDao()
    val log by produceState<List<PlayLog>?>(null, dao) { dao.observeAll().collect { value = it } }
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        log?.let { StatsPage(it, stats, tracks, LocalDate.now(), onPlay, onClose) }
    }
}

@Composable
internal fun StatsPage(
    log: List<PlayLog>,
    stats: Map<Long, PlayStats>,
    tracks: List<Track>,
    today: LocalDate,
    onPlay: (QueueSong) -> Unit,
    onClose: () -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    val byId = remember(tracks) { tracks.associateBy { it.id.toString() } }
    val days = remember(log) { log.groupBy { it.day(zone) } }
    var range by rememberSaveable { mutableStateOf(ListenRange.MONTH) }
    var all by rememberSaveable { mutableStateOf(false) }
    var dayAt by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var monthAt by rememberSaveable { mutableStateOf(today.withDayOfMonth(1).toEpochDay()) }
    val day = LocalDate.ofEpochDay(dayAt)
    val month = YearMonth.from(LocalDate.ofEpochDay(monthAt))
    val heard by produceState<Listening?>(null, log, stats, byId, range, today) {
        value = withContext(Dispatchers.Default) { listening(log, stats, byId, range, today, zone) }
    }
    val play = { song: HeardSong -> if (!song.gone) onPlay(QueueSong(song.mediaId, song.mediaId, song.title, song.artist, song.artwork)) }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = bottom + 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") }
                Text("Lịch sử nghe", style = MaterialTheme.typography.titleLarge)
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ListenRange.entries.forEach { FilterChip(selected = it == range, onClick = { range = it }, label = { Text(it.label) }) }
            }
        }
        val now = heard ?: return@LazyColumn
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                Figure("${now.plays}", "lượt nghe", Modifier.weight(1f))
                Figure(hours(now.listenedMs), "đã nghe", Modifier.weight(1.3f))
                Figure("${now.songs.size}", "bài khác nhau", Modifier.weight(1f))
            }
            if (now.olderPlays) {
                val since = log.lastOrNull()?.day(zone)
                Note(if (since == null) "Thời gian nghe tính từ bản này" else "Thời gian nghe tính từ ${since.format(DATE)}", Modifier.padding(horizontal = 20.dp))
            }
        }
        if (now.songs.isEmpty()) {
            item { Note("Chưa có bài nào trong khoảng này", Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) }
        } else {
            item { Title("Nghe nhiều nhất") }
            itemsIndexed(now.songs.take(if (all) MANY else FEW), key = { _, song -> "top-${song.mediaId}" }) { i, song ->
                SongLine(song, "${i + 1}", "${song.plays} lượt") { play(song) }
            }
            if (now.songs.size > FEW) item {
                TextButton(onClick = { all = !all }, modifier = Modifier.padding(start = 8.dp)) { Text(if (all) "Thu gọn" else "Xem thêm") }
            }
            if (now.artists.isNotEmpty()) {
                item { Title("Nghệ sĩ") }
                val top = now.artists.first().second
                items(now.artists.take(FEW), key = { "artist-${it.first}" }) { (name, plays) -> ArtistLine(name, plays, plays.toFloat() / top) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tháng ${month.monthValue}/${month.year}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { monthAt = month.minusMonths(1).atDay(1).toEpochDay() }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Tháng trước")
                }
                IconButton(enabled = month < YearMonth.from(today), onClick = { monthAt = month.plusMonths(1).atDay(1).toEpochDay() }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Tháng sau")
                }
            }
            MonthGrid(month, today, day, { days[it]?.size ?: 0 }) { dayAt = it.toEpochDay() }
        }
        val list = days[day].orEmpty()
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (day == today) "Hôm nay" else day.format(DATE), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Note(if (list.isEmpty()) "Không nghe bài nào" else "${list.size} lượt")
            }
        }
        items(list, key = { "day-${it.at}" }) { entry ->
            val song = entry.heard(byId)
            SongLine(song, null, Instant.ofEpochMilli(entry.at).atZone(zone).format(CLOCK)) { play(song) }
        }
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
        Note(label)
    }
}

@Composable
private fun Title(text: String) {
    Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SongLine(song: HeardSong, place: String?, end: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !song.gone, onClick = onClick).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (place != null) Text(place, Modifier.widthIn(min = 28.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Artwork(song.artwork, song.title, 48.dp, cornerRadius = corner(6.dp, 12.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (song.gone) "${song.artist} · không còn trong máy" else song.artist,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Note(end)
    }
}

@Composable
private fun ArtistLine(name: String, plays: Int, share: Float) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Note("$plays lượt", Modifier.padding(start = 12.dp))
        }
        Box(Modifier.padding(top = 4.dp).fillMaxWidth(share.coerceIn(0.02f, 1f)).height(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
    }
}

@Composable
private fun MonthGrid(month: YearMonth, today: LocalDate, chosen: LocalDate, playsOn: (LocalDate) -> Int, onDay: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val blanks = month.atDay(1).dayOfWeek.value - 1
    val counts = (1..month.lengthOfMonth()).map { playsOn(month.atDay(it)) }
    val most = counts.max().coerceAtLeast(1)
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            WEEK.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center) }
        }
        (0 until (blanks + counts.size + 6) / 7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..7).forEach { column ->
                    val number = week * 7 + column - blanks
                    if (number !in 1..counts.size) {
                        Spacer(Modifier.weight(1f))
                        return@forEach
                    }
                    val date = month.atDay(number)
                    val plays = counts[number - 1]
                    val back = if (plays == 0) colors.surfaceContainerHigh
                    else colors.primary.copy(alpha = STEPS[(plays * STEPS.size - 1) / most]).compositeOver(colors.background)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(shape)
                            .background(back)
                            .then(if (date == chosen) Modifier.border(2.dp, colors.onBackground, shape) else Modifier)
                            .clickable(enabled = date <= today) { onDay(date) }
                            .semantics { contentDescription = "Ngày $number, $plays lượt nghe" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$number", style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                date > today -> colors.onSurfaceVariant.copy(alpha = 0.4f)
                                plays == 0 -> colors.onSurface
                                back.luminance() > 0.2f -> Color(0xFF1B1826)
                                else -> Color.White
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun hours(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "$minutes phút" else "${minutes / 60} giờ ${minutes % 60}"
}

private const val FEW = 5
private const val MANY = 50
private val WEEK = listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
private val STEPS = floatArrayOf(0.25f, 0.5f, 0.75f, 1f)
private val DATE = DateTimeFormatter.ofPattern("d/M/yyyy")
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")
