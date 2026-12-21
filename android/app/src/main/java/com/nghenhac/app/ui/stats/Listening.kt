package com.nghenhac.app.ui.stats

import com.nghenhac.app.data.library.PlayLog
import com.nghenhac.app.data.library.PlayStats
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.ui.library.splitArtists
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

internal enum class ListenRange(val label: String) {
    WEEK("Tuần này"), MONTH("Tháng này"), YEAR("Năm nay"), ALL("Tất cả");

    fun start(today: LocalDate): LocalDate? = when (this) {
        WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        MONTH -> today.withDayOfMonth(1)
        YEAR -> today.withDayOfYear(1)
        ALL -> null
    }
}

internal data class HeardSong(
    val mediaId: String,
    val title: String,
    val artist: String,
    val artwork: String?,
    val plays: Int = 1,
    val at: Long = 0,
    val gone: Boolean = false,
)

internal class Listening(
    val plays: Int,
    val listenedMs: Long,
    val songs: List<HeardSong>,
    val artists: List<Pair<String, Int>>,
    val olderPlays: Boolean,
)

internal fun PlayLog.day(zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

internal fun PlayLog.heard(tracks: Map<String, Track>): HeardSong {
    val track = tracks[mediaId]
    return HeardSong(
        mediaId, track?.title ?: title, track?.artist ?: artist, track?.contentUri ?: artwork, at = at,
        gone = track == null && mediaId.toLongOrNull() != null,
    )
}

internal fun listening(
    log: List<PlayLog>,
    stats: Map<Long, PlayStats>,
    tracks: Map<String, Track>,
    range: ListenRange,
    today: LocalDate,
    zone: ZoneId,
): Listening {
    val from = range.start(today)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MIN_VALUE
    val inside = log.filter { it.at >= from }
    val songs = LinkedHashMap<String, HeardSong>()
    inside.groupBy { it.mediaId }.forEach { (id, list) -> songs[id] = list.maxBy { it.at }.heard(tracks).copy(plays = list.size) }
    var older = false
    if (range == ListenRange.ALL) {
        stats.values.forEach { stat ->
            val id = stat.trackId.toString()
            val logged = songs[id]
            if (stat.playCount <= (logged?.plays ?: 0)) return@forEach
            val track = tracks[id]
            songs[id] = logged?.copy(plays = stat.playCount)
                ?: track?.let { HeardSong(id, it.title, it.artist, it.contentUri, stat.playCount, stat.lastPlayedAt) }
                ?: return@forEach
            older = true
        }
    }
    val artists = HashMap<String, Pair<String, Int>>()
    songs.values.forEach { song ->
        if (song.artist.isBlank()) return@forEach
        splitArtists(song.artist).forEach { name ->
            val key = name.lowercase()
            val known = artists[key]
            artists[key] = (known?.first ?: name) to (known?.second ?: 0) + song.plays
        }
    }
    return Listening(
        plays = songs.values.sumOf { it.plays },
        listenedMs = inside.sumOf { it.listenedMs },
        songs = songs.values.sortedWith(compareByDescending<HeardSong> { it.plays }.thenByDescending { it.at }),
        artists = artists.values.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }),
        olderPlays = older,
    )
}
