package com.nghenhac.app.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.nghenhac.app.data.info.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Ảnh bìa app tự lưu cho một bài, thay cho ảnh trong file. File nhạc không bị sửa.
 * [path] null và [picked]: người dùng đã gỡ ảnh. [path] null và không [picked]: đã tìm mà không thấy.
 */
@Entity(tableName = "artwork_override")
data class ArtworkOverride(
    @PrimaryKey val uri: String,
    val path: String?,
    val source: String?,
    val picked: Boolean,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Dao
interface ArtworkDao {
    @Query("SELECT * FROM artwork_override")
    fun observeAll(): Flow<List<ArtworkOverride>>

    @Query("SELECT * FROM artwork_override WHERE uri = :uri")
    suspend fun get(uri: String): ArtworkOverride?

    @Query("SELECT COUNT(*) FROM artwork_override WHERE path = :path")
    suspend fun uses(path: String): Int

    @Upsert
    suspend fun save(row: ArtworkOverride)

    @Query("DELETE FROM artwork_override WHERE uri = :uri")
    suspend fun delete(uri: String)
}

/** Ảnh bìa tải về hoặc người dùng chọn, cất trong bộ nhớ riêng của app. */
class ArtworkStore(context: Context, private val dao: ArtworkDao, private val net: Net, scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val folder = File(appContext.filesDir, "artwork")
    private val lock = Mutex()

    val all: StateFlow<Map<String, ArtworkOverride>> = dao.observeAll().map { list -> list.associateBy { it.uri } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Tải ảnh rồi gán cho các bài [uris]. Ảnh hỏng hoặc mất mạng thì báo [IOException]. */
    suspend fun useUrl(uris: List<String>, url: String, source: String, picked: Boolean) = use(uris, net.image(url), source, picked)

    /** Ảnh nhỏ để xem trước khi chọn. null = không tải được. */
    suspend fun preview(url: String): Bitmap? = try {
        val bytes = net.image(url)
        withContext(Dispatchers.Default) { ArtworkLoader.decodeSampled(bytes, PREVIEW_PX) }
    } catch (_: IOException) {
        null
    }

    /** Ảnh chọn từ máy. */
    suspend fun useDevice(uri: String, image: Uri) = store(listOf(uri), jpegOf(image), ON_DEVICE, picked = true)

    suspend fun useJpeg(uris: List<String>, jpeg: ByteArray) = store(uris, jpeg, ON_DEVICE, picked = true)

    suspend fun jpegOf(image: Uri): ByteArray = withContext(Dispatchers.IO) {
        jpegOf(appContext.contentResolver.openInputStream(image)?.use { it.readBytes() } ?: throw IOException("no image"))
    }

    /** Bỏ ảnh, hiện hình mặc định. */
    suspend fun remove(uri: String) = put(uri, null, null, picked = true)

    suspend fun markMissing(uri: String) = put(uri, null, null, picked = false)

    /** Dùng lại ảnh trong file. */
    suspend fun restore(uri: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            val old = dao.get(uri)
            dao.delete(uri)
            dropUnused(old?.path)
        }
    }

    private suspend fun use(uris: List<String>, bytes: ByteArray, source: String, picked: Boolean) =
        store(uris, withContext(Dispatchers.IO) { jpegOf(bytes) }, source, picked)

    private fun jpegOf(bytes: ByteArray): ByteArray {
        val bitmap = ArtworkLoader.decodeSampled(bytes, MAX_PX / 2) ?: throw IOException("bad image")
        val scale = MAX_PX.toFloat() / maxOf(bitmap.width, bitmap.height)
        val small = if (scale >= 1f) bitmap else Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true,
        )
        return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private suspend fun store(uris: List<String>, jpeg: ByteArray, source: String, picked: Boolean) = withContext(Dispatchers.IO) {
        // Tên file theo nội dung: cả album dùng chung một ảnh thì chỉ lưu một bản.
        val name = MessageDigest.getInstance("SHA-256").digest(jpeg).take(16).joinToString("") { "%02x".format(it) }
        val file = File(folder, "$name.jpg")
        for (uri in uris) {
            lock.withLock {
                if (!file.exists()) {
                    folder.mkdirs()
                    val temp = File(folder, "$name.tmp")
                    temp.writeBytes(jpeg)
                    if (!temp.renameTo(file)) throw IOException("rename")
                }
                val old = dao.get(uri)
                dao.save(ArtworkOverride(uri, file.path, source, picked, System.currentTimeMillis()))
                if (old?.path != file.path) dropUnused(old?.path)
            }
        }
    }

    private suspend fun put(uri: String, path: String?, source: String?, picked: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock {
            val old = dao.get(uri)
            dao.save(ArtworkOverride(uri, path, source, picked, System.currentTimeMillis()))
            if (old?.path != path) dropUnused(old?.path)
        }
    }

    private suspend fun dropUnused(path: String?) {
        if (path != null && dao.uses(path) == 0) File(path).delete()
    }

    private companion object {
        const val ON_DEVICE = "Ảnh trong máy"
        const val MAX_PX = 1200
        const val PREVIEW_PX = 256
    }
}
