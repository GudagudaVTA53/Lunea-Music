package com.nghenhac.app.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import com.nghenhac.app.data.library.openBuiltin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.nghenhac.app.data.info.FileReader
import com.nghenhac.app.data.info.Net
import com.nghenhac.app.data.youtube.thumbnailAt
import java.io.File
import java.io.IOException

/**
 * Đọc ảnh bìa nhúng trong file nhạc (hoặc ảnh khung hình của video), thu nhỏ và giữ trong bộ nhớ đệm để cuộn mượt.
 * Ảnh app tự lưu cho bài ([ArtworkStore]) được dùng trước ảnh trong file.
 * Bài không có ảnh trả về null (giao diện sẽ tự vẽ ô màu thay thế).
 */
class ArtworkLoader(context: Context, private val store: ArtworkStore, private val net: Net) {

    private val appContext = context.applicationContext

    /** Đệm theo dung lượng: khoảng 1/8 bộ nhớ app được phép dùng. */
    private val cache = object : LruCache<String, Bitmap>(cacheSizeKb()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    /** Bài đã biết là không có ảnh, để khỏi đọc lại. */
    private val missing = LruCache<String, Boolean>(5_000)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(4)

    /** Hai nơi cùng cần một ảnh thì nơi đến sau đợi rồi lấy từ bộ nhớ đệm, không đọc file lần hai. */
    private val loading = List(LOCKS) { Mutex() }

    fun cached(uri: String, sizePx: Int): Bitmap? = cache.get(key(uri, sizePx))

    /** Đã đọc rồi và bài không có ảnh. */
    fun isMissing(uri: String, sizePx: Int): Boolean = missing.get(key(uri, sizePx)) == true

    suspend fun load(uri: String, sizePx: Int, video: Boolean = false): Bitmap? {
        val key = key(uri, sizePx)
        cache.get(key)?.let { return it }
        if (uri.startsWith("http")) return loadWeb(uri, sizePx)?.also { cache.put(key, it) }
        if (missing.get(key) == true) return null

        return withContext(ioDispatcher) {
            loading[Math.floorMod(key.hashCode(), LOCKS)].withLock {
                cache.get(key)?.let { return@withLock it }
                if (missing.get(key) == true) return@withLock null
                val own = store.all.value[uri]
                val bitmap = when {
                    own?.path != null -> decodeFile(own.path, sizePx)
                    own?.picked == true -> null // người dùng đã gỡ ảnh
                    else -> decode(Uri.parse(uri), sizePx, video)
                }
                if (bitmap != null) cache.put(key, bitmap) else missing.put(key, true)
                bitmap
            }
        }
    }

    /** Ảnh trên mạng (bài YouTube). Mất mạng thì lần sau thử lại. */
    private suspend fun loadWeb(url: String, sizePx: Int): Bitmap? = try {
        val bytes = net.image(url.thumbnailAt(sizePx))
        withContext(Dispatchers.Default) { decodeSampled(bytes, sizePx) }
    } catch (_: IOException) {
        null
    }

    private fun decode(uri: Uri, sizePx: Int, video: Boolean): Bitmap? {
        // Android 10+: hệ thống có sẵn ảnh thu nhỏ, nhanh hơn tự đọc file.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return appContext.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
            } catch (_: Exception) {
                // Không có ảnh thu nhỏ: thử đọc thẳng trong file bên dưới.
            }
        }
        return if (video) decodeVideoFrame(appContext, uri, sizePx)
        else decodeEmbedded(appContext, uri, sizePx) ?: decodeBeside(uri, sizePx)
    }

    /** Ảnh cover.jpg, folder.jpg cạnh bài. Android 10+ đã tự tính ảnh này vào ảnh thu nhỏ. */
    private fun decodeBeside(uri: Uri, sizePx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return null
        val folder = FileReader.pathOf(appContext, uri.toString())?.parentFile ?: return null
        return runCatching {
            folder.listFiles { f -> f.nameWithoutExtension.lowercase() in COVER_NAMES && f.extension.lowercase() in IMAGE_TYPES }
                ?.firstOrNull()?.let { decodeFile(it.path, sizePx) }
        }.getOrNull()
    }

    private fun decodeFile(path: String, sizePx: Int): Bitmap? =
        runCatching { decodeSampled(File(path).readBytes(), sizePx) }.getOrNull()

    /** Đổi ảnh thì mốc giờ đổi theo, nên không lấy nhầm ảnh cũ trong bộ nhớ đệm. */
    private fun key(uri: String, sizePx: Int) = "$uri@$sizePx@${store.all.value[uri]?.updatedAt ?: 0}"

    private fun cacheSizeKb(): Int = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()

    companion object {
        private const val LOCKS = 32
        private val COVER_NAMES = setOf("cover", "folder", "front", "albumart")
        private val IMAGE_TYPES = setOf("jpg", "jpeg", "png", "webp")

        /** Đọc ảnh nhúng trong file nhạc và thu nhỏ về khoảng [sizePx]. */
        fun decodeEmbedded(context: Context, uri: Uri, sizePx: Int): Bitmap? {
            val bytes = try {
                MediaMetadataRetriever().run {
                    try {
                        val builtin = context.openBuiltin(uri)
                        if (builtin != null) {
                            builtin.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                        } else {
                            setDataSource(context, uri)
                        }
                        embeddedPicture
                    } finally {
                        release()
                    }
                }
            } catch (_: Exception) {
                null
            } ?: return null
            return decodeSampled(bytes, sizePx)
        }

        /** Lấy một khung hình ở giây thứ 1 của video, dùng cho máy Android 9. */
        fun decodeVideoFrame(context: Context, uri: Uri, sizePx: Int): Bitmap? = try {
            MediaMetadataRetriever().run {
                try {
                    setDataSource(context, uri)
                    getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?.let { frame ->
                            val scale = sizePx.toFloat() / maxOf(frame.width, frame.height)
                            if (scale >= 1f) frame
                            else Bitmap.createScaledBitmap(
                                frame,
                                (frame.width * scale).toInt().coerceAtLeast(1),
                                (frame.height * scale).toInt().coerceAtLeast(1),
                                true,
                            )
                        }
                } finally {
                    release()
                }
            }
        } catch (_: Exception) {
            null
        }

        /** Giải mã ảnh, bỏ bớt điểm ảnh để không tốn bộ nhớ khi ảnh gốc quá lớn. */
        fun decodeSampled(bytes: ByteArray, sizePx: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= sizePx && bounds.outHeight / (sample * 2) >= sizePx) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    }
}
