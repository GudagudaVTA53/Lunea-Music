package com.nghenhac.app.data.tags

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.nghenhac.app.data.artwork.ArtworkStore
import com.nghenhac.app.data.info.FileReader
import com.nghenhac.app.data.info.InfoDao
import com.nghenhac.app.data.info.InfoField
import com.nghenhac.app.data.info.LyricsRepository
import com.nghenhac.app.data.library.LibraryRepository
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.TrackDao
import com.nghenhac.app.data.sorting.TrackLabel
import com.nghenhac.app.data.sorting.TrackLabelDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

enum class TagField(val label: String, val key: String, val shared: Boolean = true, internal val info: InfoField? = null) {
    TITLE("Tên bài", "TITLE", shared = false),
    ARTIST("Nghệ sĩ", "ARTIST", info = InfoField.SINGER),
    ALBUM("Album", "ALBUM", info = InfoField.ALBUM),
    ALBUM_ARTIST("Nghệ sĩ album", "ALBUMARTIST"),
    TRACK_NUMBER("Bài số", "TRACKNUMBER", shared = false, info = InfoField.TRACK_NUMBER),
    YEAR("Năm", "DATE", info = InfoField.YEAR),
    GENRE("Thể loại", "GENRE", info = InfoField.GENRE),
    LYRICS("Lời", "LYRICS", shared = false),
}

sealed interface CoverEdit {
    data object Remove : CoverEdit
    class Use(val jpeg: ByteArray) : CoverEdit
}

class TagEdit(val fields: Map<TagField, String>, val cover: CoverEdit? = null) {
    val isEmpty get() = fields.isEmpty() && cover == null
}

class TagResult(val written: Int, val appOnly: Int)

val Track.canEditTags get() = contentUri.startsWith("content://media/")

typealias TagMap = Map<String, List<String>>

internal fun TagMap.field(field: TagField): String {
    val values = get(field.key) ?: if (field == TagField.LYRICS) entries.firstOrNull { it.key.isLyrics }?.value else null
    return values.orEmpty().filter { it.isNotBlank() }.joinToString("; ").trim()
}

private val String.isLyrics get() = this == "LYRICS" || startsWith("LYRICS:") || this == "UNSYNCEDLYRICS" || this == "UNSYNCED LYRICS"

internal fun TagMap.edited(fields: Map<TagField, String>): TagMap {
    val out = LinkedHashMap(this)
    for ((field, value) in fields) {
        if (field == TagField.LYRICS) out.keys.removeAll { it.isLyrics } else out.remove(field.key)
        if (value.isNotBlank()) out[field.key] = listOf(value.trim())
    }
    return out
}

internal fun TrackLabel.renamed(fields: Map<TagField, String>, scanned: Track?): TrackLabel {
    fun fixed(field: TagField, old: String?, found: String?, unknown: String): String? {
        val text = fields[field] ?: return old
        return text.ifBlank { unknown }.takeIf { it != found }
    }
    val title = fields[TagField.TITLE]
    val artist = fields[TagField.ARTIST]
    return copy(
        titleFixed = if (title.isNullOrBlank()) titleFixed else title.takeIf { it != scanned?.title },
        titleRomanized = titleRomanized.takeIf { title.isNullOrBlank() },
        titleVi = titleVi.takeIf { title.isNullOrBlank() },
        artistFixed = fixed(TagField.ARTIST, artistFixed, scanned?.artist, MediaStoreScanner.UNKNOWN_ARTIST),
        artistRomanized = artistRomanized.takeIf { artist == null },
        albumFixed = fixed(TagField.ALBUM, albumFixed, scanned?.album, MediaStoreScanner.UNKNOWN_ALBUM),
        pendingNames = pendingNames.takeIf { title == null && artist == null },
    )
}

internal interface TagFiles {
    fun read(file: ParcelFileDescriptor): TagMap?
    fun write(file: ParcelFileDescriptor, tags: TagMap): Boolean
    fun cover(file: ParcelFileDescriptor, jpeg: ByteArray?): Boolean
}

class TagEditor internal constructor(
    context: Context,
    private val library: LibraryRepository,
    private val trackDao: TrackDao,
    private val labelDao: TrackLabelDao,
    private val infoDao: InfoDao,
    private val lyrics: LyricsRepository,
    private val artwork: ArtworkStore,
    private val files: TagFiles = NativeTags,
) {
    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    val storagePermission: String?
        get() = Manifest.permission.WRITE_EXTERNAL_STORAGE.takeIf {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

    fun writeRequest(tracks: List<Track>): IntentSender? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) null
        else MediaStore.createWriteRequest(resolver, tracks.map { it.contentUri.toUri() }).intentSender

    suspend fun read(track: Track): Map<TagField, String>? = withContext(Dispatchers.IO) {
        val tags = try {
            resolver.openFileDescriptor(track.contentUri.toUri(), "r")?.use { files.read(it) }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
        tags?.let { map -> TagField.entries.associateWith(map::field) }
    }

    suspend fun savedLyrics(track: Track): String = infoDao.lyrics(track.id)?.content.orEmpty()

    suspend fun coverFrom(image: Uri): ByteArray = artwork.jpegOf(image)

    suspend fun save(
        tracks: List<Track>,
        edit: TagEdit,
        ask: suspend (IntentSender) -> Boolean,
        onProgress: (Int) -> Unit,
    ): TagResult = withContext(NonCancellable) {
        val written = HashSet<Long>()
        tracks.forEachIndexed { index, track ->
            onProgress(index)
            if (writeAsking(track, edit, ask)) written += track.id
        }
        val changed = tracks.filter { it.id in written }
        scan(changed)
        try {
            library.rescan()
        } catch (_: SecurityException) {
        }
        remember(tracks, edit, written)
        TagResult(written.size, tracks.size - written.size)
    }

    private suspend fun writeAsking(track: Track, edit: TagEdit, ask: suspend (IntentSender) -> Boolean): Boolean {
        repeat(2) {
            try {
                return withContext(Dispatchers.IO) { writeFile(track, edit) }
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT != Build.VERSION_CODES.Q || e !is RecoverableSecurityException) return false
                if (!ask(e.userAction.actionIntent.intentSender)) return false
            } catch (_: IOException) {
                return false
            }
        }
        return false
    }

    private fun writeFile(track: Track, edit: TagEdit): Boolean {
        val file = resolver.openFileDescriptor(track.contentUri.toUri(), "rw") ?: return false
        return file.use {
            val backup = File.createTempFile("tag", null, context.cacheDir)
            try {
                backup.outputStream().use { out ->
                    val from = FileInputStream(file.fileDescriptor)
                    from.channel.position(0)
                    from.copyTo(out)
                }
                if (backup.length() != file.statSize) return@use false
                val done = apply(file, edit)
                if (!done) restore(backup, file)
                done
            } finally {
                backup.delete()
            }
        }
    }

    private fun apply(file: ParcelFileDescriptor, edit: TagEdit): Boolean {
        val old = files.read(file) ?: return false
        if (edit.fields.isNotEmpty()) {
            if (!files.write(file, old.edited(edit.fields))) return false
            val now = files.read(file) ?: return false
            if (CHECKED.any { field -> edit.fields[field]?.let { now.field(field) != it.trim() } == true }) return false
        }
        return when (val cover = edit.cover) {
            null -> true
            CoverEdit.Remove -> files.cover(file, null)
            is CoverEdit.Use -> files.cover(file, cover.jpeg)
        } && files.read(file) != null
    }

    private fun restore(backup: File, file: ParcelFileDescriptor) {
        val out = FileOutputStream(file.fileDescriptor)
        out.channel.position(0)
        backup.inputStream().use { it.copyTo(out) }
        out.channel.truncate(backup.length())
    }

    private suspend fun scan(tracks: List<Track>) {
        val paths = withContext(Dispatchers.IO) { tracks.mapNotNull { FileReader.pathOf(context, it.contentUri)?.path } }
        if (paths.isEmpty()) return
        val left = AtomicInteger(paths.size)
        withTimeoutOrNull(SCAN_MS) {
            suspendCancellableCoroutine { waiting ->
                MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                    if (left.decrementAndGet() == 0 && waiting.isActive) waiting.resume(Unit)
                }
            }
        }
    }

    private suspend fun remember(tracks: List<Track>, edit: TagEdit, written: Set<Long>) = withContext(Dispatchers.IO) {
        val fields = edit.fields
        if (fields.isNotEmpty()) {
            val scanned = trackDao.getAll().associateBy { it.id }
            labelDao.editAll(tracks.map { it.id }) { it.renamed(fields, scanned[it.trackId]) }
            val infos = fields.entries.mapNotNull { (field, value) -> field.info?.let { it to value.trim() } }
            for (track in tracks) {
                infoDao.editInfo(track.id) { old ->
                    old.copy(edited = if (track.id in written) old.edited - infos.map { it.first }.toSet() else old.edited + infos.filter { it.second.isNotEmpty() })
                }
                fields[TagField.LYRICS]?.let { lyrics.edit(track, it) }
            }
        }
        val uris = tracks.map { it.contentUri }
        when (val cover = edit.cover) {
            null -> Unit
            CoverEdit.Remove -> uris.forEach { artwork.remove(it) }
            is CoverEdit.Use -> artwork.useJpeg(uris, cover.jpeg)
        }
    }

    private companion object {
        val CHECKED = listOf(TagField.TITLE, TagField.ARTIST, TagField.ALBUM)
        const val SCAN_MS = 10_000L
    }
}
