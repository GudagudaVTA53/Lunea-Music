package com.nghenhac.app.data.video

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Đọc danh sách video trong máy từ MediaStore, mới nhất lên đầu. */
class VideoRepository(
    context: Context,
    private val dao: VideoDao,
    /** Scope sống cùng app, để đóng trình phát vẫn ghi kịp chỗ đang xem. */
    private val appScope: CoroutineScope,
) {

    private val appContext = context.applicationContext

    private val collection: Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

    suspend fun loadAll(): List<VideoItem> = withContext(Dispatchers.IO) {
        val folderColumn =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.RELATIVE_PATH
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Video.Media.DATA
            }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            folderColumn,
        )
        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

        val result = ArrayList<VideoItem>()
        appContext.contentResolver.query(collection, projection, null, null, sortOrder)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val widthCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val heightCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val modifiedCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID)
            val bucketNameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val folderCol = c.getColumnIndexOrThrow(folderColumn)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val fileName = c.getString(nameCol).orEmpty()
                val rawFolder = c.getString(folderCol).orEmpty()
                result += VideoItem(
                    id = id,
                    contentUri = ContentUris.withAppendedId(collection, id).toString(),
                    title = c.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: fileName.substringBeforeLast('.'),
                    fileName = fileName,
                    bucketId = c.getString(bucketCol).orEmpty(),
                    bucketName = c.getString(bucketNameCol).orEmpty(),
                    folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) rawFolder
                    else File(rawFolder).parent.orEmpty(),
                    durationMs = c.getLong(durationCol),
                    width = c.getInt(widthCol),
                    height = c.getInt(heightCol),
                    dateModified = c.getLong(modifiedCol),
                    sizeBytes = c.getLong(sizeCol),
                )
            }
        }
        result
    }

    /** Chỗ xem dở theo id video. */
    val progress: Flow<Map<Long, VideoProgress>> = dao.observeProgress().map { list -> list.associateBy { it.videoId } }

    /** Tên album người dùng tự đặt. */
    val albumNames: Flow<Map<String, String>> =
        dao.observeAlbumNames().map { list -> list.associate { it.albumKey to it.name } }

    /** Chỗ để xem tiếp, 0 = xem từ đầu. */
    suspend fun resumePosition(videoId: Long): Long = dao.getProgress(videoId)?.positionMs ?: 0

    fun savePosition(videoId: Long, positionMs: Long, finished: Boolean) {
        appScope.launch(Dispatchers.IO) { dao.savePosition(videoId, positionMs, finished, System.currentTimeMillis()) }
    }

    /** Đổi tên album trong app (trống = trả lại tên cũ). Thư mục và file giữ nguyên. */
    suspend fun renameAlbum(key: String, name: String) {
        if (name.isBlank()) dao.deleteAlbumName(key) else dao.upsertAlbumName(VideoAlbumName(key, name.trim()))
    }

    /** Báo khi video trong máy thay đổi. */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        appContext.contentResolver.registerContentObserver(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer,
        )
        awaitClose { appContext.contentResolver.unregisterContentObserver(observer) }
    }
}
