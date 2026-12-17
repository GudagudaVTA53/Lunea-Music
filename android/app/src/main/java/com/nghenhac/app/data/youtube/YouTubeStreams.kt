package com.nghenhac.app.data.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Cần lấy gì từ một bài. */
enum class StreamKind {
    /** Tiếng hay nhất, gần như luôn là Opus. */
    AUDIO,

    /** Tiếng và hình để xem ngay. */
    VIDEO,

    /** Tiếng AAC và hình H.264 để ghép thành file MP4. */
    MP4,
}

/** Địa chỉ thật của tiếng và hình, chỉ dùng được một thời gian. */
class YouTubeStream(
    val source: String,
    val headers: Map<String, String>,
    val audioUrl: String,
    val videoUrl: String?,
    /** Các cỡ hình có thể chọn, từ nhỏ tới lớn. */
    val heights: List<Int>,
    val expiresAtMs: Long,
    internal val step: Int = 0,
)

/** [unavailable]: YouTube không cho phát bài này, thử lại cũng vậy. */
class YouTubeStreamFailure(val unavailable: Boolean, cause: Throwable?) : IOException("stream", cause)

/**
 * Đổi mã bài YouTube thành địa chỉ phát được.
 * Cách lấy dựa trên trình phát của Metrolist (GPL-3.0), rút gọn còn các nguồn không cần đăng nhập hay mã xác minh.
 * [tube] là phiên riêng không có tài khoản, nên nghe nhạc không gắn với tài khoản đã đăng nhập.
 */
class YouTubeStreams(http: HttpClient, private val tube: InnerTube) {

    private val extractor: InnerTubeExtractor by lazy {
        val cipher = YouTubeCipherService(http)
        InnerTubeExtractor(YtConfigParserImpl(http, tube, cipherService = cipher), cipher, tube)
    }
    private val cache = ConcurrentHashMap<String, YouTubeStream>()
    private val locks = List(8) { Mutex() }

    /** [rejected]: địa chỉ vừa bị YouTube từ chối, lấy lại từ nguồn khác. */
    suspend fun resolve(
        videoId: String,
        kind: StreamKind,
        maxHeight: Int = MAX_HEIGHT,
        rejected: YouTubeStream? = null,
    ): YouTubeStream {
        val key = "$videoId:$kind:$maxHeight"
        return locks[Math.floorMod(key.hashCode(), locks.size)].withLock {
            cache[key]?.takeIf { it !== rejected && it.expiresAtMs > System.currentTimeMillis() }?.let { return@withLock it }
            val first = if (rejected == null) 0 else rejected.step + 1
            var failure: Throwable? = null
            for (turn in first until first + STEPS.size) {
                val step = turn % STEPS.size
                try {
                    val stream = extract(videoId, kind, maxHeight, step) ?: continue
                    if (cache.size > MAX_CACHED) cache.clear()
                    cache[key] = stream
                    return@withLock stream
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e
                }
            }
            val reason = (failure as? StreamResolveException)?.reason
            throw YouTubeStreamFailure(
                unavailable = reason == StreamResolveException.Reason.UNAVAILABLE ||
                    reason == StreamResolveException.Reason.AGE_RESTRICTED,
                cause = failure,
            )
        }
    }

    private suspend fun extract(videoId: String, kind: StreamKind, maxHeight: Int, step: Int): YouTubeStream? {
        val source = STEPS[step]
        val video = kind != StreamKind.AUDIO
        val hints = ContentHints(
            playbackClientOverrideId = source,
            wantVideo = video,
            maxVideoHeight = maxHeight.takeIf { video },
        ).withStreamCapabilities(
            allowHls = false,
            allowSabr = false,
            allowProgressive = true,
            allowWebmVideo = kind != StreamKind.MP4,
        )
        val quality = if (kind == StreamKind.MP4) AudioQuality.MP4 else AudioQuality.HIGH
        val found = extractor.extract(videoId, hints, emptySet(), quality) ?: return null
        if (video && found.videoUrl == null) return null
        val expires = found.expiresAt?.toEpochMilliseconds() ?: (System.currentTimeMillis() + DEFAULT_LIFE_MS)
        return YouTubeStream(
            source = source,
            headers = found.headers,
            audioUrl = found.audioUrl,
            videoUrl = found.videoUrl,
            heights = found.availableVideoHeights.filter { it <= MAX_HEIGHT }.sorted(),
            expiresAtMs = expires - EXPIRY_MARGIN_MS,
            step = step,
        )
    }

    companion object {
        /** Nhanh nhất đứng trước. Hai nguồn sau chỉ dùng khi nguồn đầu bị từ chối. */
        private const val MAIN = "VISIONOS_0_1"
        private val STEPS = listOf(MAIN, MAIN, "TVHTML5_SAMSUNG", "IOS_PRODUCER")
        const val MAX_HEIGHT = 1080
        private const val MAX_CACHED = 100
        private const val DEFAULT_LIFE_MS = 60 * 60_000L
        private const val EXPIRY_MARGIN_MS = 5 * 60_000L
    }
}
