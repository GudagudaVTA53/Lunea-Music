package com.nghenhac.app.data.library

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import com.nghenhac.app.data.settings.LibrarySettings
import com.nghenhac.app.data.sorting.TrackLabelDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.nghenhac.app.data.info.InfoDao
import com.nghenhac.app.data.info.searchNames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn

/** Nhiều màn hình cùng nghe thì chỉ tính một lần. Không còn ai nghe thì quên, lần sau tính lại từ đầu. */
internal fun <T> Flow<T>.shareLatest(scope: CoroutineScope): Flow<T> =
    shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0), replay = 1)

/**
 * Cửa duy nhất để UI lấy và cập nhật thư viện nhạc.
 * UI không gọi thẳng MediaStore hay Room.
 */
class LibraryRepository(
    private val trackDao: TrackDao,
    private val labelDao: TrackLabelDao,
    private val statsDao: PlayStatsDao,
    private val infoDao: InfoDao,
    private val settings: LibrarySettings,
    private val scanner: MediaStoreScanner,
    private val builtin: BuiltinMusic,
    /** Bật "phiên âm + tựa Việt" cho bài nước ngoài. */
    translateTitles: Flow<Boolean>,
    scope: CoroutineScope,
) {
    /** Mọi bài trong máy kèm id các bài người dùng đã ẩn. */
    private class Library(val all: List<Track>, val hidden: Set<Long>)

    /**
     * Danh sách bài, đã thay tên bài, nghệ sĩ, album bằng tên đúng nếu người dùng đã duyệt. File nhạc gốc không bị sửa.
     */
    private val library: Flow<Library> =
        combine(trackDao.observeAll(), labelDao.observeAll(), infoDao.observeInfo(), translateTitles) { tracks, labels, infos, translate ->
            val hidden = labels.filter { it.hidden }.mapTo(HashSet()) { it.trackId }
            if (labels.isEmpty() && infos.isEmpty()) return@combine Library(tracks, hidden)
            val byId = labels.associateBy { it.trackId }
            val foundNames = infos.associate { it.trackId to it.searchNames() }
            val named = tracks.map { track ->
                val label = byId[track.id]
                val found = foundNames[track.id].orEmpty()
                if (label == null && found.isEmpty()) return@map track
                val names = displayNames(track.title, track.artist, label, translate)
                track.copy(
                    title = names.title,
                    artist = names.artist,
                    album = label?.albumFixed ?: track.album,
                ).apply {
                    originalTitle = names.originalTitle.takeIf { it != names.title }
                    originalArtist = names.originalArtist.takeIf { it != names.artist }
                    otherNames = listOfNotNull(
                        names.originalTitle, names.originalArtist,
                        label?.titleRomanized, label?.titleVi, label?.artistRomanized,
                        label?.sourceTitleFixed ?: label?.sourceTitle, label?.franchiseFixed ?: label?.franchise,
                    ) + found
                }
            }.sortedBy { it.title.lowercase() }
            Library(named, hidden)
        }.flowOn(Dispatchers.Default).shareLatest(scope)

    /** Danh sách bài để hiện ra, không có bài đã ẩn. */
    val tracks: Flow<List<Track>> = library
        .map { lib -> if (lib.hidden.isEmpty()) lib.all else lib.all.filterNot { it.id in lib.hidden } }
        .flowOn(Dispatchers.Default)
        .shareLatest(scope)

    val hiddenTracks: Flow<List<Track>> = library
        .map { lib -> lib.all.filter { it.id in lib.hidden } }
        .flowOn(Dispatchers.Default)

    /** Ẩn hoặc hiện lại một bài. File vẫn còn trong máy. */
    suspend fun setHidden(trackId: Long, hidden: Boolean) =
        labelDao.editAll(listOf(trackId)) { it.copy(hidden = hidden) }

    /** Số lần nghe theo id bài. */
    val playStats: Flow<Map<Long, PlayStats>> = statsDao.observeAll().map { list -> list.associateBy { it.trackId } }

    suspend fun addPlay(trackId: Long) = statsDao.addPlay(trackId, System.currentTimeMillis())

    /** Báo khi nhạc trong máy thay đổi (vừa chép thêm, vừa xóa bài...). */
    val deviceMusicChanges: Flow<Unit> = scanner.observeChanges()

    /**
     * Quét lại toàn bộ: thêm bài mới, cập nhật bài đổi tag, xóa khỏi danh sách bài không còn trong máy hoặc không còn
     * thuộc thư mục nhạc. Nhãn, số lần nghe của bài bị xóa vẫn giữ, để chọn lại thư mục là có lại đủ.
     */
    suspend fun rescan(): ScanResult = withContext(Dispatchers.IO) {
        val folders = settings.folders.value
        @Suppress("DEPRECATION") // chỉ để xem trong thư mục có dấu hiệu của game không
        val games = if (folders.skipGames) GameFolders(DeviceFolderPeek(Environment.getExternalStorageDirectory())) else null
        val scanned = scanner.scan(ScanRules(folders.include, folders.exclude, games)) + builtin.tracks
        val scannedIds = scanned.mapTo(HashSet()) { it.id }
        val known = trackDao.getAll().associateBy { it.id }

        // Chỉ ghi bài mới hoặc vừa đổi. Không có gì đổi thì database đứng yên, các màn hình khỏi tính lại.
        scanned.filter { it != known[it.id] }.chunked(CHUNK).forEach { trackDao.upsertAll(it) }

        val removed = known.keys.filterNot { it in scannedIds }
        // Chia nhỏ để không vượt giới hạn số tham số của SQLite trên máy cũ.
        removed.chunked(CHUNK).forEach { trackDao.deleteByIds(it) }

        // Lần quét đầu tiên bài nào cũng mới, không tính.
        ScanResult(total = scanned.size, added = if (known.isEmpty()) 0 else scannedIds.count { it !in known })
    }

    /** [total]: số bài hiện có, [added]: số bài mới so với lần quét trước. */
    class ScanResult(val total: Int, val added: Int)

    private companion object {
        const val CHUNK = 500
    }
}
