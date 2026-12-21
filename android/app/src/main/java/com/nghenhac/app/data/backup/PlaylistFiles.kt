package com.nghenhac.app.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.TrackDao
import com.nghenhac.app.data.library.UserLists
import com.nghenhac.app.playback.youTubeId
import com.nghenhac.app.playback.youTubeMediaId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class PlaylistFiles(private val context: Context, private val trackDao: TrackDao, private val lists: UserLists) {
    class Imported(val found: Int, val missing: Int)

    suspend fun export(target: Uri, name: String, tracks: List<Track>, online: Map<Long, PlayedSong> = emptyMap()) = withContext(Dispatchers.IO) {
        val songs = tracks.mapNotNull {
            val video = online[it.id]?.let { song -> youTubeId(song.mediaId) }
            if (video == null && !it.contentUri.startsWith("content:")) return@mapNotNull null
            M3u.Line(video?.let(M3u.WATCH::plus) ?: pathOf(it), it.title, it.artist.takeIf { artist -> artist != MediaStoreScanner.UNKNOWN_ARTIST }.orEmpty(), it.durationMs / 1000.0)
        }
        val text = M3u.write(name, songs, folderOf(target))
        context.contentResolver.openOutputStream(target, "wt")?.use { it.write(text.toByteArray()) } ?: throw IOException("no file")
    }

    suspend fun import(files: List<Uri>): Imported = withContext(Dispatchers.IO) {
        val finder = SongFinder(trackDao.getAll())
        var missing = 0
        val online = ArrayList<PlayedSong>()
        val read = files.map { file ->
            val bytes = context.contentResolver.openInputStream(file)?.use { it.readBytes() } ?: throw IOException("no file")
            val list = M3u.parse(M3u.decode(bytes))
            val ids = list.songs.mapNotNull { song ->
                if (song.video != null) {
                    val id = youTubeMediaId(song.video)
                    online += PlayedSong(id, song.title, song.artist, "https://i.ytimg.com/vi/${song.video}/hqdefault.jpg", durationMs = (song.seconds * 1000).toLong())
                    return@mapNotNull id
                }
                val track = finder.find(song.path, song.title, song.artist, song.seconds)
                if (track == null) missing++
                track?.id?.toString()
            }
            list.name.ifEmpty { nameOf(file).substringBeforeLast('.') } to ids.distinct()
        }.filter { it.second.isNotEmpty() }
        if (read.isNotEmpty()) lists.addAll(read, online).join()
        Imported(read.sumOf { it.second.size }, missing)
    }

    private fun pathOf(track: Track): String {
        @Suppress("DEPRECATION")
        val column = MediaStore.MediaColumns.DATA
        val real = runCatching {
            context.contentResolver.query(track.contentUri.toUri(), arrayOf(column), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return real ?: "$MAIN/${track.folder.trim('/')}/${track.fileName}"
    }

    private fun folderOf(file: Uri): String? {
        if (file.authority != "com.android.externalstorage.documents") return null
        val id = runCatching { DocumentsContract.getDocumentId(file) }.getOrNull() ?: return null
        val volume = id.substringBefore(':')
        val root = if (volume == "primary") MAIN else "/storage/$volume"
        return "$root/${id.substringAfter(':')}".substringBeforeLast('/')
    }

    private fun nameOf(file: Uri): String =
        context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Playlist"

    private companion object {
        const val MAIN = "/storage/emulated/0"
    }
}
