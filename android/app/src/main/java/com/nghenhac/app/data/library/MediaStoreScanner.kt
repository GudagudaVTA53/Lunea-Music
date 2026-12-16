package com.nghenhac.app.data.library

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File

/**
 * Đọc danh sách nhạc từ MediaStore (kho media hệ thống Android tự quét).
 * Không tự duyệt thư mục: MediaStore nhanh hơn nhiều và hiểu mọi định dạng hệ thống hỗ trợ
 * (mp3, flac, m4a, ogg, opus, wav...).
 *
 * Giới hạn: thư mục có file ".nomedia" bị MediaStore bỏ qua, nên nhạc trong đó sẽ không hiện.
 */
class MediaStoreScanner(private val context: Context) {

    fun scan(rules: ScanRules): List<Track> {
        val collection: Uri =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

        val folderColumn =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.RELATIVE_PATH
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Audio.Media.DATA
            }

        // Cột chỉ có ở một số đời Android.
        val volumeColumn = MediaStore.Audio.Media.VOLUME_NAME.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q }
        val recordingColumn = MediaStore.Audio.Media.IS_RECORDING.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }

        val projection = listOfNotNull(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.IS_MUSIC,
            MediaStore.Audio.Media.IS_RINGTONE,
            MediaStore.Audio.Media.IS_ALARM,
            MediaStore.Audio.Media.IS_NOTIFICATION,
            folderColumn,
            volumeColumn,
            recordingColumn,
        ).toTypedArray()

        // Bỏ file quá ngắn. Nhạc chuông, ghi âm, thư mục được chọn thì xét bằng ScanRules ở dưới.
        val selection = "${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf(ScanRules.MIN_DURATION_MS.toString())

        val result = ArrayList<Pair<AudioFacts, Track>>()
        context.contentResolver.query(collection, projection, selection, selectionArgs, null)
            ?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val modifiedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val folderCol = c.getColumnIndexOrThrow(folderColumn)
                val musicCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_MUSIC)
                val toneCols = listOf(
                    MediaStore.Audio.Media.IS_RINGTONE,
                    MediaStore.Audio.Media.IS_ALARM,
                    MediaStore.Audio.Media.IS_NOTIFICATION,
                ).map(c::getColumnIndexOrThrow)
                val volumeCol = volumeColumn?.let(c::getColumnIndexOrThrow)
                val recordingCol = recordingColumn?.let(c::getColumnIndexOrThrow)

                while (c.moveToNext()) {
                    val folder = toFolder(c.getString(folderCol))
                    val artist = cleanText(c.getString(artistCol))
                    val album = cleanText(c.getString(albumCol))
                    val facts = AudioFacts(
                        folder = if (volumeCol != null) FolderKey.of(c.getString(volumeCol), folder) else FolderKey.fromPath(folder),
                        durationMs = c.getLong(durationCol),
                        isMusic = c.getInt(musicCol) != 0,
                        isTone = toneCols.any { c.getInt(it) != 0 },
                        isRecording = recordingCol != null && c.getInt(recordingCol) != 0,
                        fileName = c.getString(nameCol).orEmpty(),
                        // Bài không có thẻ album thì Android lấy tên thư mục thay vào.
                        tagged = artist != null || (album != null && album != folder.trimEnd('/').substringAfterLast('/')),
                    )
                    if (!rules.keeps(facts)) continue

                    val id = c.getLong(idCol)
                    val fileName = c.getString(nameCol).orEmpty()
                    result += facts to Track(
                        id = id,
                        contentUri = ContentUris.withAppendedId(collection, id).toString(),
                        title = cleanText(c.getString(titleCol))
                            ?: fileName.substringBeforeLast('.').ifBlank { fileName },
                        artist = artist ?: UNKNOWN_ARTIST,
                        album = album ?: UNKNOWN_ALBUM,
                        albumId = c.getLong(albumIdCol),
                        durationMs = c.getLong(durationCol),
                        folder = folder,
                        fileName = fileName,
                        mimeType = c.getString(mimeCol).orEmpty(),
                        sizeBytes = c.getLong(sizeCol),
                        dateModified = c.getLong(modifiedCol),
                    )
                }
            }
        return rules.dropGameMusic(result) { it.first }.map { it.second }
    }

    /**
     * Phát ra mỗi khi kho nhạc của hệ thống thay đổi (thêm, xóa, sửa bài),
     * ví dụ khi vừa chép nhạc vào máy. Dùng để tự quét lại, không cần bấm nút.
     */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            /* notifyForDescendants = */ true,
            observer,
        )
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    /** RELATIVE_PATH đã là thư mục; DATA (máy cũ) là đường dẫn đầy đủ nên cắt lấy thư mục. */
    private fun toFolder(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) raw
        else File(raw).parent.orEmpty()
    }

    /** MediaStore ghi "<unknown>" khi tag trống; coi như không có. */
    private fun cleanText(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING }

    companion object {
        const val UNKNOWN_ARTIST = "Không rõ nghệ sĩ"
        const val UNKNOWN_ALBUM = "Không rõ album"
    }
}
