package com.nghenhac.app.data.library

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaMetadataRetriever
import android.net.Uri

/**
 * Nhạc đóng sẵn trong app (thư mục assets/builtin). Hiện như bài trong máy, quét lại không mất.
 * Thư mục này không bao giờ đưa lên Git.
 */
class BuiltinMusic(private val context: Context) {

    /** Đọc tag một lần mỗi lần mở app. */
    val tracks: List<Track> by lazy {
        val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime / 1000
        context.assets.list(FOLDER).orEmpty().sorted().mapIndexedNotNull { i, name ->
            runCatching { read(name, id = -1L - i, installedAt) }.getOrNull()
        }
    }

    private fun read(name: String, id: Long, installedAt: Long): Track {
        val uri = Uri.Builder().scheme(SCHEME).authority("").path("/$FOLDER/$name").build()
        return checkNotNull(context.openBuiltin(uri)).use { file ->
            val tags = MediaMetadataRetriever()
            try {
                tags.setDataSource(file.fileDescriptor, file.startOffset, file.length)
                fun tag(key: Int) = tags.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
                Track(
                    // MediaStore chỉ dùng số dương nên không bao giờ trùng.
                    id = id,
                    contentUri = uri.toString(),
                    title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: name.substringBeforeLast('.'),
                    artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: MediaStoreScanner.UNKNOWN_ARTIST,
                    album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: MediaStoreScanner.UNKNOWN_ALBUM,
                    albumId = id,
                    durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                    // Không dấu, vì chữ trong tên thư mục được dùng để đoán ngôn ngữ.
                    folder = "Lunea/",
                    fileName = name,
                    mimeType = tag(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty(),
                    sizeBytes = file.length,
                    dateModified = installedAt,
                )
            } finally {
                tags.release()
            }
        }
    }

    private companion object {
        const val FOLDER = "builtin"
    }
}

private const val SCHEME = "asset"

/** Mở file của bài đóng sẵn trong app. null = [uri] là bài trong máy. */
internal fun Context.openBuiltin(uri: Uri): AssetFileDescriptor? =
    if (uri.scheme == SCHEME) assets.openFd(uri.path.orEmpty().trimStart('/')) else null
