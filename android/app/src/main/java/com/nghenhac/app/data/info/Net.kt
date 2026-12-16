package com.nghenhac.app.data.info

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpFailure(val code: Int) : IOException("HTTP $code")

/**
 * Tải dữ liệu từ các trang thông tin nhạc. Giữ khoảng cách giữa hai lần hỏi cùng một trang
 * và nghỉ khi trang báo quá tải. Không ghi địa chỉ hay nội dung ra log (địa chỉ có thể chứa khóa).
 */
class Net {
    private class Host {
        val lock = Mutex()
        var next = 0L
    }

    private val hosts = ConcurrentHashMap<String, Host>()

    suspend fun text(
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        type: String = "application/json",
    ): String = String(bytes(url, headers, body?.toByteArray(), type, MAX_TEXT))

    suspend fun image(url: String): ByteArray = bytes(url, emptyMap(), null, "", MAX_IMAGE)

    /** Địa chỉ mà [url] chuyển tới, không đi theo. null khi trang không chuyển đi đâu. */
    suspend fun redirectOf(url: String): String? {
        awaitTurn(URL(url).host)
        val reply = withContext(Dispatchers.IO) { once(URL(url), emptyMap(), null, "", MAX_TEXT) }
        if (reply.code == 429 || reply.code >= 500) throw HttpFailure(reply.code)
        return reply.location.takeIf { reply.code in 300..399 }
    }

    private suspend fun bytes(url: String, headers: Map<String, String>, body: ByteArray?, type: String, max: Int): ByteArray {
        var attempt = 0
        while (true) {
            attempt++
            val host = URL(url).host
            awaitTurn(host)
            val reply = withContext(Dispatchers.IO) { follow(url, headers, body, type, max) }
            if (reply.code in 200..299) return reply.body
            if (reply.code == 429) {
                // Trang bảo chờ lâu thì thôi, để lần sau.
                rest(host, reply.retryAfterMs ?: 30_000L)
            } else if (reply.code == 503 && attempt < TRIES) {
                delay(reply.retryAfterMs?.coerceAtMost(5_000L) ?: (1_500L * attempt))
                continue
            }
            throw HttpFailure(reply.code)
        }
    }

    private suspend fun awaitTurn(name: String) {
        val host = hosts.getOrPut(name) { Host() }
        val wait = host.lock.withLock {
            val now = SystemClock.elapsedRealtime()
            val turn = maxOf(now, host.next)
            if (turn - now > MAX_WAIT_MS) throw HttpFailure(429)
            host.next = turn + (GAPS.entries.firstOrNull { name.endsWith(it.key) }?.value ?: 250L)
            turn - now
        }
        if (wait > 0) delay(wait)
    }

    private suspend fun rest(name: String, ms: Long) {
        val host = hosts.getOrPut(name) { Host() }
        host.lock.withLock { host.next = maxOf(host.next, SystemClock.elapsedRealtime() + ms) }
    }

    private class Reply(val code: Int, val body: ByteArray, val location: String?, val retryAfterMs: Long?)

    /** Tự đi theo địa chỉ chuyển tiếp, luôn dùng https. Khóa chỉ gửi cho đúng trang ban đầu. */
    private suspend fun follow(url: String, headers: Map<String, String>, body: ByteArray?, type: String, max: Int): Reply {
        var target = URL(secure(url))
        val first = target.host
        repeat(MAX_REDIRECTS) {
            val reply = once(target, if (target.host == first) headers else emptyMap(), body, type, max)
            if (reply.code !in 300..399 || reply.location == null) return reply
            target = URL(secure(URL(target, reply.location).toString()))
        }
        throw IOException("redirect")
    }

    private fun secure(url: String) = url.replaceFirst("http://", "https://")

    private suspend fun once(url: URL, headers: Map<String, String>, body: ByteArray?, type: String, max: Int): Reply {
        val connection = url.openConnection() as HttpURLConnection
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { thread { runCatching { connection.disconnect() } } }
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("User-Agent", USER_AGENT)
                connection.setRequestProperty("Accept", "application/json, image/*, */*")
                headers.forEach(connection::setRequestProperty)
                if (body != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", type)
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                val data = if (code in 200..299) connection.inputStream.use { it.readUpTo(max) } else ByteArray(0)
                val retry = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()?.times(1000)
                cont.resume(Reply(code, data, connection.getHeaderField("Location"), retry))
            } catch (e: Exception) {
                if (cont.isActive) cont.resumeWithException(e as? IOException ?: IOException(e.javaClass.simpleName))
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun InputStream.readUpTo(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = read(buffer)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > max) throw IOException("too big")
            out.write(buffer, 0, n)
        }
    }

    private companion object {
        /** Tên chung chung, không có thông tin của người dùng. */
        const val USER_AGENT = "Lunea/1.0"
        const val TRIES = 3
        const val MAX_REDIRECTS = 5
        const val MAX_WAIT_MS = 20_000L
        const val MAX_TEXT = 4 * 1024 * 1024
        const val MAX_IMAGE = 12 * 1024 * 1024

        /** Khoảng cách tối thiểu giữa hai lần hỏi cùng một trang (mili giây). */
        val GAPS = mapOf(
            "musicbrainz.org" to 1_100L,
            "itunes.apple.com" to 3_100L,
            "anilist.co" to 2_100L,
            "vndb.org" to 1_600L,
            "discogs.com" to 1_100L,
            "animethemes.moe" to 700L,
            "music.163.com" to 1_000L,
            "kugou.com" to 1_000L,
            "y.qq.com" to 1_000L,
            "spotify.com" to 300L,
            // Máy chủ ảnh của YouTube, danh sách dài cần tải nhiều ảnh một lúc.
            "googleusercontent.com" to 0L,
            "ggpht.com" to 0L,
            "ytimg.com" to 0L,
        )
    }
}
