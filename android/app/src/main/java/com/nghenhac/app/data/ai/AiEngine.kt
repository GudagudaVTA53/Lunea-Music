package com.nghenhac.app.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Gọi một nhà AI bằng HttpURLConnection. Mỗi nhà chỉ khác cách viết yêu cầu và đọc câu trả lời,
 * phần chờ lượt, thử lại, báo lỗi dùng chung ở đây.
 * Không ghi khóa hay nội dung gửi đi ra log.
 */
abstract class AiEngine(val vendor: AiVendor, val slots: List<KeySlot>, private val settings: AiSettings) {

    /** Câu trả lời thô: chữ và các trang web đã dùng. */
    protected class Answer(val text: String, val links: List<AiLink> = emptyList())

    protected abstract val modelsUrl: String
    protected abstract fun headers(key: String): Map<String, String>
    protected abstract fun askUrl(model: String): String
    protected abstract fun body(request: AiRequest, model: String): JSONObject
    protected abstract fun read(reply: JSONObject): Answer
    protected abstract fun readModels(reply: JSONObject): List<String>

    /** Câu hỏi ngắn nhất, để biết còn lượt hay không. */
    protected abstract fun pingBody(model: String): JSONObject

    /** Thêm vào yêu cầu phần bảo model nghĩ ít cho nhanh. Model không nhận thì gửi lại yêu cầu thường. */
    protected open fun hurry(body: JSONObject) = Unit

    /** Câu trả lời mới được nửa chừng thì trả về yêu cầu kế tiếp, null = đã xong. */
    protected open fun next(sent: JSONObject, reply: JSONObject): JSONObject? = null

    val model: String get() = settings.model(vendor)

    val hasKey: Boolean get() = slots.any { it.filled }

    /** Còn phải nghỉ bao lâu vì hết lượt hay khóa hỏng, tính theo khóa rảnh sớm nhất. 0 = dùng được ngay. */
    val restLeftMs: Long get() = choices().minOfOrNull { (slot, model) -> slot.restLeftMs(model) } ?: 0L

    /** Thứ tự thử: mọi khóa với model đang chọn, rồi mọi khóa với model nhẹ hơn. */
    private fun choices(): List<Pair<KeySlot, String>> {
        val filled = slots.filter { it.filled }
        return listOfNotNull(model, lighterModel()).flatMap { model -> filled.map { it to model } }
    }

    /** Thứ tự thử cho việc gấp: đổi model trước rồi mới đổi khóa, vì máy chủ bận là bận theo model. */
    private fun quickChoices(): List<Pair<KeySlot, String>> {
        val models = listOf(model) + lighterModels().take(QUICK_MODELS - 1)
        return slots.filter { it.filled }.flatMap { slot -> models.map { slot to it } }
    }

    private fun lighterModel(): String? = lighterModels().firstOrNull()

    /** Các model khác rẻ bằng hoặc rẻ hơn model đang chọn, rẻ nhất đứng trước, bản thử nghiệm và tên gọi chung đứng sau. */
    private fun lighterModels(): List<String> {
        fun tier(name: String) = vendor.cheapWords.indexOfFirst { it in name }.let { if (it < 0) vendor.cheapWords.size else it }
        val limit = tier(model).coerceAtMost(vendor.cheapWords.lastIndex)
        return settings.state.value.models[vendor].orEmpty().filter { it != model && tier(it) <= limit }
            .sortedWith(compareBy({ tier(it) }, { name -> UNSURE.any { it in name } }))
    }

    /**
     * Gửi yêu cầu và nhận JSON. Khóa hết lượt, hỏng hay máy chủ bận thì thử khóa kế tiếp.
     * @param patient true: không còn nhà nào khác, nên khi quá tải thì đợi rồi thử lại.
     */
    suspend fun ask(request: AiRequest, patient: Boolean): AiReply {
        if (request.quick) return race(request)
        val choices = choices()
        if (choices.isEmpty()) throw trouble(AiTrouble.KEY)
        var last: AiException? = null
        if (choices.size > 1) {
            for ((slot, model) in choices) {
                if (slot.restLeftMs(model) > 0) continue
                try {
                    return send(slot, model, request, patient = false)
                } catch (e: AiException) {
                    if (e.trouble !in TRY_NEXT) throw e
                    last = e
                }
            }
            if (!patient && last != null) throw last
        }
        val (slot, model) = choices.filter { it.first.filled }.minByOrNull { (slot, model) -> slot.restLeftMs(model) }
            ?: throw last ?: trouble(AiTrouble.KEY)
        return send(slot, model, request, patient)
    }

    /** Hỏi một model, lỗi thì hỏi ngay model kế tiếp, chậm thì hỏi thêm model kế tiếp. Ai trả lời trước thì lấy. */
    private suspend fun race(request: AiRequest): AiReply = coroutineScope {
        val all = quickChoices()
        if (all.isEmpty()) throw trouble(AiTrouble.KEY)
        val queue = ArrayDeque(all.filter { (slot, model) -> slot.restLeftMs(model) == 0L })
        if (queue.isEmpty()) throw trouble(all.minBy { (slot, model) -> slot.restLeftMs(model) }.let { (slot, model) -> slot.trouble(model) } ?: AiTrouble.BUSY)
        val replies = Channel<Result<AiReply>>(Channel.UNLIMITED)
        var running = 0
        var last: AiException? = null
        var won: AiReply? = null
        try {
            while (won == null) {
                if (running < QUICK_AT_ONCE) queue.removeFirstOrNull()?.let { (slot, model) ->
                    running++
                    launch {
                        replies.send(
                            try {
                                Result.success(send(slot, model, request, patient = false))
                            } catch (e: AiException) {
                                Result.failure(e)
                            },
                        )
                    }
                }
                if (running == 0) throw last ?: trouble(AiTrouble.BUSY)
                val more = queue.isNotEmpty() && running < QUICK_AT_ONCE
                val reply = (if (more) withTimeoutOrNull(QUICK_STEP_MS) { replies.receive() } else replies.receive()) ?: continue
                running--
                won = reply.getOrNull()
                last = reply.exceptionOrNull() as? AiException
                if (last?.trouble == AiTrouble.NETWORK) throw last
            }
            won
        } finally {
            coroutineContext.cancelChildren()
        }
    }

    private suspend fun send(slot: KeySlot, firstModel: String, request: AiRequest, patient: Boolean): AiReply {
        val key = slot.store.load() ?: throw trouble(AiTrouble.KEY)
        var model = firstModel
        var pickedAgain = false
        var hurried = request.quick
        fun write() = body(request, model).also { if (hurried) hurry(it) }
        var sent = write()
        var attempt = 0
        var rounds = 0
        while (true) {
            attempt++
            if (!slot.awaitTurn(model, if (patient) MAX_WAIT_MS else 0L, if (request.quick) 0L else MAX_WAIT_MS)) throw trouble(slot.trouble(model) ?: AiTrouble.BUSY)
            val reply = try {
                post(key, askUrl(model), sent.toString().toByteArray(), timeoutOf(request))
            } catch (e: IOException) {
                if (request.quick && e is SocketTimeoutException) throw trouble(AiTrouble.SLOW)
                if (!request.quick && attempt <= NETWORK_RETRIES) {
                    delay(RETRY_PAUSE_MS)
                    continue
                }
                throw trouble(AiTrouble.NETWORK)
            }
            if (reply.code == 200) {
                val json = try {
                    JSONObject(reply.body)
                } catch (_: JSONException) {
                    throw trouble(AiTrouble.ANSWER)
                }
                val more = next(sent, json)
                if (more != null && ++rounds <= MAX_ROUNDS) {
                    sent = more
                    attempt = 0
                    continue
                }
                return parse(json, model)
            }
            val kind = troubleOf(reply)
            when (kind) {
                AiTrouble.BUSY -> {
                    slot.rest(reply.retryAfterMs ?: DEFAULT_BUSY_MS, kind, model)
                    if (!patient || attempt > BUSY_RETRIES) throw trouble(kind)
                }
                AiTrouble.SERVER -> {
                    val retries = if (patient) BUSY_RETRIES else if (request.quick) 0 else 1
                    if (attempt > retries) {
                        if (request.quick) slot.rest(SERVER_REST_MS, kind, model)
                        throw trouble(kind)
                    }
                    delay(RETRY_PAUSE_MS * attempt)
                }
                AiTrouble.MODEL -> {
                    // Model bị gỡ: tự chọn model rẻ khác trong danh sách hiện có rồi gửi lại.
                    if (pickedAgain || (request.quick && model != this.model)) throw trouble(kind)
                    pickedAgain = true
                    model = pickAgain(key, model) ?: throw trouble(kind)
                    sent = write()
                }
                AiTrouble.REQUEST -> {
                    if (!hurried) throw trouble(kind)
                    hurried = false
                    sent = write()
                }
                else -> {
                    if (kind == AiTrouble.MONEY || kind == AiTrouble.DAILY) slot.rest(LONG_REST_MS, kind, model)
                    if (kind == AiTrouble.KEY || kind == AiTrouble.BLOCKED) slot.rest(KEY_REST_MS, kind, model)
                    throw trouble(kind)
                }
            }
        }
    }

    private fun timeoutOf(request: AiRequest) = when {
        request.quick -> QUICK_TIMEOUT_MS
        request.web || request.hasAudio -> SLOW_TIMEOUT_MS
        else -> READ_TIMEOUT_MS
    }

    private fun parse(json: JSONObject, model: String): AiReply = try {
        val answer = read(json)
        // Có nhà viết thêm vài chữ quanh JSON khi tra web.
        val from = answer.text.indexOf('{')
        val to = answer.text.lastIndexOf('}')
        AiReply(JSONObject(answer.text.substring(from, to + 1)), answer.links.distinctBy { it.url }.take(8), "${vendor.label} · $model")
    } catch (_: JSONException) {
        throw trouble(AiTrouble.ANSWER)
    } catch (_: IndexOutOfBoundsException) {
        throw trouble(AiTrouble.ANSWER)
    }

    /**
     * Kiểm tra khóa bằng cách hỏi danh sách model (không tốn lượt), nhân tiện chọn lại model nếu model cũ không còn.
     * @param withQuota gửi thêm một câu cực ngắn để biết còn lượt hay không.
     */
    suspend fun checkKey(slot: KeySlot, withQuota: Boolean): KeyCheck {
        val key = slot.store.load() ?: return KeyCheck(KeyCheck.State.BAD, "Chưa có khóa")
        return try {
            val reply = request(key, modelsUrl, null, READ_TIMEOUT_MS)
            if (reply.code != 200) return describe(reply)
            useModels(reply.body)
            slot.unblock()
            if (!withQuota) return GOOD
            val ping = post(key, askUrl(model), pingBody(model).toString().toByteArray(), READ_TIMEOUT_MS)
            if (ping.code == 429) slot.rest(ping.retryAfterMs ?: DEFAULT_BUSY_MS, troubleOf(ping), model)
            if (ping.code == 200) {
                slot.forgetTrouble()
                GOOD
            } else describe(ping)
        } catch (_: IOException) {
            KeyCheck(KeyCheck.State.UNKNOWN, "Không có mạng")
        }
    }

    private suspend fun pickAgain(key: String, missing: String): String? = try {
        val reply = request(key, modelsUrl, null, READ_TIMEOUT_MS)
        if (reply.code == 200) useModels(reply.body, missing)
        model.takeIf { it != missing }
    } catch (_: IOException) {
        null
    }

    private fun useModels(body: String, missing: String? = null) {
        val list = try {
            readModels(JSONObject(body)).filter { it != missing }.distinct().sortedDescending()
        } catch (_: JSONException) {
            return
        }
        if (list.isEmpty()) return
        settings.setModels(vendor, list)
        if (model in list) return
        val cheap = vendor.cheapWords.firstNotNullOfOrNull { word -> list.firstOrNull { word in it } } ?: list.first()
        settings.setModel(vendor, cheap)
    }

    // ------------------------------------------------------------------------ lỗi

    private fun troubleOf(reply: Reply): AiTrouble {
        val text = reply.body.lowercase()
        fun has(vararg words: String) = words.any { it in text }
        return when {
            has("insufficient_quota", "credit balance", "billing_hard_limit", "used all available credits", "out of credits") -> AiTrouble.MONEY
            has("incorrect api key", "invalid x-api-key", "api_key_invalid", "api key not valid", "api key expired") -> AiTrouble.KEY
            reply.code == 429 -> if ("perday" in text) AiTrouble.DAILY else AiTrouble.BUSY
            reply.code == 401 -> AiTrouble.KEY
            reply.code == 402 -> AiTrouble.MONEY
            reply.code == 403 -> AiTrouble.BLOCKED
            reply.code == 404 || has("model_not_found", "model not found") -> AiTrouble.MODEL
            reply.code >= 500 -> AiTrouble.SERVER
            else -> AiTrouble.REQUEST
        }
    }

    private fun words(kind: AiTrouble): String = when (kind) {
        AiTrouble.KEY -> "Khóa sai hoặc đã bị xóa"
        AiTrouble.BLOCKED -> "Khóa bị chặn"
        AiTrouble.MONEY -> "Tài khoản hết tiền"
        AiTrouble.DAILY -> "Hết lượt hôm nay"
        AiTrouble.BUSY -> "Đang chạm giới hạn lượt"
        AiTrouble.MODEL -> "Không tìm thấy model"
        AiTrouble.SERVER -> "Máy chủ đang bận"
        AiTrouble.SLOW -> "Trả lời quá lâu"
        AiTrouble.REQUEST -> "Yêu cầu bị từ chối"
        AiTrouble.NETWORK -> "Không có mạng"
        AiTrouble.ANSWER -> "Câu trả lời không đọc được"
        AiTrouble.SETUP -> "Không dùng được"
    }

    private fun trouble(kind: AiTrouble) = AiException("${vendor.label}: ${words(kind).replaceFirstChar { it.lowercase() }}", kind)

    private fun describe(reply: Reply): KeyCheck {
        val kind = troubleOf(reply)
        val state = when (kind) {
            AiTrouble.BUSY, AiTrouble.DAILY, AiTrouble.MONEY -> KeyCheck.State.WAIT
            AiTrouble.KEY, AiTrouble.BLOCKED, AiTrouble.MODEL -> KeyCheck.State.BAD
            else -> KeyCheck.State.UNKNOWN
        }
        return KeyCheck(state, words(kind))
    }

    // ------------------------------------------------------------------------ mạng

    private class Reply(val code: Int, val body: String, val retryAfterMs: Long?)

    private suspend fun post(key: String, url: String, body: ByteArray, timeoutMs: Int) = request(key, url, body, timeoutMs)

    private suspend fun request(key: String, url: String, body: ByteArray?, timeoutMs: Int): Reply = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        suspendCancellableCoroutine { cont ->
            // Bấm Dừng thì ngắt kết nối ngay. Ngắt ở luồng riêng vì có thể đang ở luồng chính.
            cont.invokeOnCancellation { thread { runCatching { connection.disconnect() } } }
            try {
                connection.connectTimeout = minOf(CONNECT_TIMEOUT_MS, timeoutMs)
                connection.readTimeout = timeoutMs
                headers(key).forEach(connection::setRequestProperty)
                if (body != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                val stream = if (code < 400) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                cont.resume(Reply(code, text, retryAfter(connection.getHeaderField("Retry-After"), text)))
            } catch (e: IOException) {
                cont.resumeWithException(e)
            } finally {
                connection.disconnect()
            }
        }
    }

    /** Thời gian phải chờ: ở header Retry-After hoặc "retryDelay": "23s" trong nội dung lỗi của Google. */
    private fun retryAfter(header: String?, body: String): Long? {
        val seconds = header?.trim()?.toDoubleOrNull() ?: RETRY_DELAY.find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
        return (seconds * 1000).toLong()
    }

    private companion object {
        val GOOD = KeyCheck(KeyCheck.State.GOOD, "Khóa dùng được")

        /** Lỗi của riêng một khóa, một model hay máy chủ bận: đổi khóa hoặc model thì còn cơ hội. */
        val TRY_NEXT = setOf(
            AiTrouble.KEY, AiTrouble.BLOCKED, AiTrouble.MONEY, AiTrouble.DAILY, AiTrouble.BUSY, AiTrouble.MODEL, AiTrouble.SERVER,
        )
        const val CONNECT_TIMEOUT_MS = 30_000
        const val READ_TIMEOUT_MS = 90_000
        /** Tên model bản thử nghiệm, hoặc tên gọi chung trỏ tới một model khác trong danh sách. */
        val UNSURE = listOf("preview", "latest")
        const val QUICK_MODELS = 4
        const val QUICK_AT_ONCE = 3
        const val QUICK_STEP_MS = 4_000L
        const val SERVER_REST_MS = 30_000L
        const val QUICK_TIMEOUT_MS = 20_000
        const val SLOW_TIMEOUT_MS = 180_000
        const val RETRY_PAUSE_MS = 2_000L
        const val NETWORK_RETRIES = 1
        const val BUSY_RETRIES = 4
        const val MAX_ROUNDS = 4
        const val DEFAULT_BUSY_MS = 20_000L
        const val MAX_WAIT_MS = 120_000L
        const val KEY_REST_MS = 5 * 60_000L
        const val LONG_REST_MS = 30 * 60_000L
        val RETRY_DELAY = Regex("\"retryDelay\"\\s*:\\s*\"([0-9.]+)s\"")
    }
}

/** Nhắc AI chỉ trả JSON, dùng khi nhà đó không cho vừa tra web vừa ép khuôn câu trả lời. */
internal fun AiRequest.systemWithSchema(): String =
    "$system\n\nReply with one JSON object only, no other text. It must match this JSON schema:\n$schema"

/** Bản sao của khuôn, mọi object đều ghi rõ không nhận thêm mục lạ (Messages API bắt buộc có). */
internal fun JSONObject.closed(): JSONObject {
    fun fix(value: Any?): Any? = when (value) {
        is JSONObject -> {
            if (value.optString("type") == "object") value.put("additionalProperties", false)
            value.keys().asSequence().toList().forEach { fix(value.opt(it)) }
            value
        }
        is JSONArray -> {
            for (i in 0 until value.length()) fix(value.opt(i))
            value
        }
        else -> value
    }
    return fix(JSONObject(toString())) as JSONObject
}
