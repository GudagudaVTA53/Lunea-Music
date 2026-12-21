package com.nghenhac.app.data.info

import android.content.Context
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.playback.audio.formatRate
import com.nghenhac.app.playback.audio.toSourceInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/** Những gì đọc được ngay trong file nhạc, không cần mạng. */
class FileFacts(
    val tags: List<Finding> = emptyList(),
    /** Chất lượng: ("Định dạng", "FLAC")... */
    val quality: List<Pair<String, String>> = emptyList(),
    val lyrics: String? = null,
)

/** Đọc tag, chất lượng và lời nằm trong file hoặc file .lrc, .txt cạnh bài. */
@OptIn(UnstableApi::class)
class FileReader(context: Context) {
    private val context = context.applicationContext

    suspend fun read(track: Track): FileFacts = withContext(Dispatchers.IO) {
        val format = try {
            audioFormat(track)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val tags = format?.let(::tagsOf).orEmpty()
        fun tag(vararg names: String) = names.firstNotNullOfOrNull { n -> tags.firstOrNull { it.first == n }?.second }
        val out = FindBuilder(SOURCE)
        out.add(InfoField.SINGER, tag("TPE1", "ARTIST"))
        out.add(InfoField.COMPOSER, tag("TCOM", "COMPOSER"))
        out.add(InfoField.LYRICIST, tag("TEXT", "LYRICIST"))
        out.add(InfoField.ARRANGER, tag("ARRANGER"))
        out.add(InfoField.LANGUAGE, tag("TLAN", "LANGUAGE")?.let { languageName(it) ?: it })
        out.add(InfoField.ALBUM, tag("TALB", "ALBUM"))
        out.add(InfoField.TRACK_NUMBER, tag("TRCK", "TRACKNUMBER"))
        out.add(InfoField.YEAR, tag("TDRC", "TYER", "DATE", "YEAR")?.let { YEAR.find(it)?.value })
        out.add(InfoField.GENRE, tag("TCON", "GENRE")?.takeIf { g -> g.any(Char::isLetter) })
        out.add(InfoField.LABEL, tag("TPUB", "LABEL", "ORGANIZATION", "PUBLISHER"))
        out.add(InfoField.ISRC, tag("TSRC", "ISRC"))
        FileFacts(
            tags = out.build().findings,
            quality = quality(track, format, tag("REPLAYGAIN_TRACK_GAIN")),
            lyrics = (tag("SYLT", "SYNCEDLYRICS") ?: tag("USLT", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS") ?: beside(track))
                ?.takeIf { Lrc.parse(it).isNotEmpty() },
        )
    }

    private fun audioFormat(track: Track): Format? {
        val retriever = MetadataRetriever.Builder(context, MediaItem.fromUri(track.contentUri.toUri())).build()
        return retriever.use {
            val groups = it.retrieveTrackGroups().get(READ_SECONDS, TimeUnit.SECONDS)
            (0 until groups.length).map { i -> groups[i] }.firstOrNull { g -> g.type == C.TRACK_TYPE_AUDIO }?.getFormat(0)
        }
    }

    /** Tên tag viết hoa và giá trị. */
    private fun tagsOf(format: Format): List<Pair<String, String>> {
        val metadata = format.metadata ?: return emptyList()
        return (0 until metadata.length()).mapNotNull { i ->
            when (val entry = metadata[i]) {
                is TextInformationFrame -> {
                    // TXXX là tag tự đặt tên.
                    val name = if (entry.id == "TXXX") entry.description.orEmpty() else entry.id
                    name.uppercase() to entry.values.joinToString(", ")
                }
                is VorbisComment -> entry.key.uppercase() to entry.value
                is InternalFrame -> entry.description.uppercase() to entry.text
                is BinaryFrame -> when (entry.id) {
                    "USLT" -> Id3Lyrics.uslt(entry.data)?.let { "USLT" to it }
                    "SYLT" -> Id3Lyrics.sylt(entry.data)?.let { "SYLT" to it }
                    else -> null
                }
                else -> null
            }
        }.filter { it.second.isNotBlank() }
    }

    private fun quality(track: Track, format: Format?, gain: String?): List<Pair<String, String>> {
        val info = format?.toSourceInfo()
        // FLAC và MP3 bitrate thay đổi không ghi sẵn số này, tính từ dung lượng.
        val bitrate = if (track.durationMs > 0 && format?.sampleMimeType != MimeTypes.AUDIO_RAW) track.sizeBytes * 8 / track.durationMs else null
        return listOfNotNull(
            info?.let { "Định dạng" to it.codec + if (it.lossless) " · lossless" else "" },
            info?.bits?.takeIf { info.lossless }?.let { "Bit depth" to "$it-bit" },
            info?.sampleRate?.let { "Sample rate" to formatRate(it) },
            (info?.bitrateKbps?.toLong() ?: bitrate)?.takeIf { it > 0 }?.let { "Bitrate" to "$it kbps" },
            format?.channelCount?.takeIf { it > 0 }?.let { "Kênh" to if (it == 1) "Mono" else if (it == 2) "Stereo" else "$it" },
            "Dung lượng" to Formatter.formatShortFileSize(context, track.sizeBytes),
            gain?.let { "ReplayGain" to it },
        )
    }

    /** File .lrc hoặc .txt cùng tên, cùng thư mục. Android 11+ thường không cho đọc, khi đó coi như không có. */
    private fun beside(track: Track): String? {
        val song = pathOf(context, track.contentUri) ?: return null
        val base = song.path.substringBeforeLast('.')
        return listOf("$base.lrc", "$base.LRC", "$base.txt").firstNotNullOfOrNull { path ->
            runCatching { File(path).takeIf { it.canRead() && it.length() < MAX_TEXT }?.readBytes()?.let(::decodeText) }.getOrNull()
        }
    }

    companion object {
        const val SOURCE = "File"
        private const val READ_SECONDS = 15L
        private const val MAX_TEXT = 1024 * 1024L
        private val YEAR = Regex("\\d{4}")

        /** Đường dẫn thật của bài trong máy. null = không biết. */
        @Suppress("DEPRECATION")
        fun pathOf(context: Context, uri: String): File? = runCatching {
            if (!uri.startsWith("content://")) return null
            context.contentResolver.query(uri.toUri(), arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.let(::File) else null
            }
        }.getOrNull()

        /** File lời cũ của Trung Quốc hay dùng GB18030 thay vì UTF-8. */
        fun decodeText(bytes: ByteArray): String {
            if (bytes.size >= 2) {
                val start = bytes[0].toInt() and 0xFF to (bytes[1].toInt() and 0xFF)
                if (start == (0xFF to 0xFE) || start == (0xFE to 0xFF)) return String(bytes, Charsets.UTF_16)
            }
            return try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                String(bytes, Charset.forName("GB18030"))
            }
        }
    }
}
