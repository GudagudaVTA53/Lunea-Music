package com.nghenhac.app.data.backup

import com.nghenhac.app.data.info.SongMatch
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.Track
import java.text.Normalizer
import kotlin.math.abs

class SongFinder(tracks: List<Track>) {
    private class Song(val track: Track) {
        val path = parts(track.folder + "/" + track.fileName)
        val title = SongMatch.key(track.title)
        val artist = SongMatch.key(track.artist.takeIf { it != MediaStoreScanner.UNKNOWN_ARTIST }.orEmpty())
        val seconds = track.durationMs / 1000.0
    }

    private val songs = tracks.map(::Song)
    private val byFile = songs.groupBy { it.path.lastOrNull() }
    private val byTitle = songs.groupBy { it.title }

    fun find(path: String, title: String, artist: String, seconds: Double): Track? {
        val at = parts(path)
        val sameFile = if (at.isEmpty()) emptyList() else byFile[at.last()].orEmpty().filter { near(it.seconds, seconds) }
        sameFile.maxByOrNull { shared(it.path, at) }?.let { return it.track }
        val name = SongMatch.key(title).ifEmpty { return null }
        val by = SongMatch.key(artist)
        val sameTitle = byTitle[name].orEmpty().filter { near(it.seconds, seconds) }
        return (
            sameTitle.firstOrNull { it.artist == by }
                ?: sameTitle.firstOrNull { (it.artist.isEmpty() || by.isEmpty()) && it.seconds > 0 && seconds > 0 }
            )?.track
    }

    private fun near(a: Double, b: Double) = a <= 0 || b <= 0 || abs(a - b) <= 3

    private fun shared(a: List<String>, b: List<String>) = a.asReversed().zip(b.asReversed()).takeWhile { (x, y) -> x == y }.size

    private companion object {
        fun parts(path: String) = Normalizer.normalize(path, Normalizer.Form.NFC).lowercase().split('/', '\\').filter { it.isNotEmpty() && it != "." }
    }
}
