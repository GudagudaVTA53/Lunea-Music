package com.nghenhac.app.data.ai

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

private fun JSONArray?.items(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

private fun json() = JSONObject()

/** Gemini của Google. Nhà duy nhất ở đây nhận file âm thanh. */
internal class GeminiEngine(slots: List<KeySlot>, settings: AiSettings) : AiEngine(AiVendor.GEMINI, slots, settings) {
    override val modelsUrl = "$BASE?pageSize=200"
    override fun headers(key: String) = mapOf("x-goog-api-key" to key)
    override fun askUrl(model: String) = "$BASE/$model:generateContent"

    private fun content(turn: AiTurn): JSONObject {
        val parts = JSONArray()
        turn.wav?.let {
            parts.put(json().put("inlineData", json().put("mimeType", "audio/wav").put("data", Base64.getEncoder().encodeToString(it))))
        }
        parts.put(json().put("text", turn.text))
        return json().put("role", if (turn.fromUser) "user" else "model").put("parts", parts)
    }

    override fun body(request: AiRequest, model: String): JSONObject {
        val system = if (request.web) request.systemWithSchema() else request.system
        val out = json()
            .put("systemInstruction", json().put("parts", JSONArray().put(json().put("text", system))))
            .put("contents", JSONArray(request.turns.map(::content)))
        if (request.web) {
            out.put("tools", JSONArray().put(json().put("google_search", json())))
        } else {
            val format = json().put("mimeType", "APPLICATION_JSON").put("schema", request.schema)
            out.put("generationConfig", json().put("responseFormat", json().put("text", format)))
        }
        return out
    }

    override fun hurry(body: JSONObject) {
        val config = body.optJSONObject("generationConfig") ?: json().also { body.put("generationConfig", it) }
        config.put("thinkingConfig", json().put("thinkingLevel", "MINIMAL"))
    }

    override fun pingBody(model: String): JSONObject = json()
        .put("contents", JSONArray().put(content(AiTurn(fromUser = true, text = "ping"))))
        .put("generationConfig", json().put("maxOutputTokens", 1))

    override fun read(reply: JSONObject): Answer {
        val first = reply.getJSONArray("candidates").getJSONObject(0)
        // Bỏ phần "suy nghĩ" của model nếu có.
        val text = first.getJSONObject("content").getJSONArray("parts").items()
            .filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
        val links = first.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks").items()
            .mapNotNull { it.optJSONObject("web") }
            .map { AiLink(it.optString("title").ifBlank { it.optString("uri") }, it.optString("uri")) }
        return Answer(text, links.filter { it.url.startsWith("http") })
    }

    override fun readModels(reply: JSONObject): List<String> = reply.optJSONArray("models").items()
        .filter { "generateContent" in it.optJSONArray("supportedGenerationMethods")?.toString().orEmpty() }
        .map { it.optString("name").removePrefix("models/") }
        .filter { it.startsWith("gemini-") && NOT_CHAT.none { word -> word in it } }

    private companion object {
        const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"
        val NOT_CHAT = listOf("image", "tts", "live", "audio", "embedding", "robotics", "computer")
    }
}

/** ChatGPT (OpenAI) và Grok (xAI): cùng kiểu Responses API, chỉ khác địa chỉ. */
internal class ResponsesEngine(vendor: AiVendor, private val base: String, slots: List<KeySlot>, settings: AiSettings) :
    AiEngine(vendor, slots, settings) {

    override val modelsUrl = "$base/models"
    override fun headers(key: String) = mapOf("Authorization" to "Bearer $key")
    override fun askUrl(model: String) = "$base/responses"

    private fun message(role: String, text: String) = json().put("role", role).put("content", text)

    override fun body(request: AiRequest, model: String): JSONObject {
        val input = JSONArray().put(message("system", request.system))
        request.turns.forEach { input.put(message(if (it.fromUser) "user" else "assistant", it.text)) }
        // strict = false vì nhiều mục trong khuôn được phép bỏ trống.
        val format = json().put("type", "json_schema").put("name", "answer").put("schema", request.schema.closed()).put("strict", false)
        val out = json().put("model", model).put("input", input).put("store", false).put("text", json().put("format", format))
        if (request.web) out.put("tools", JSONArray().put(json().put("type", "web_search")))
        return out
    }

    override fun hurry(body: JSONObject) {
        body.put("reasoning", json().put("effort", "low"))
    }

    override fun pingBody(model: String): JSONObject = json()
        .put("model", model).put("input", "ping").put("store", false).put("max_output_tokens", 16)

    override fun read(reply: JSONObject): Answer {
        val parts = reply.optJSONArray("output").items().filter { it.optString("type") == "message" }
            .flatMap { it.optJSONArray("content").items() }.filter { it.optString("type") == "output_text" }
        val links = parts.flatMap { it.optJSONArray("annotations").items() }.filter { it.optString("type") == "url_citation" }
            .map { AiLink(it.optString("title").ifBlank { it.optString("url") }, it.optString("url")) }
        return Answer(parts.joinToString("") { it.optString("text") }, links.filter { it.url.startsWith("http") })
    }

    override fun readModels(reply: JSONObject): List<String> = reply.optJSONArray("data").items().map { it.optString("id") }
        .filter { (it.startsWith("gpt-") || it.startsWith("grok-")) && NOT_CHAT.none { word -> word in it } }

    private companion object {
        val NOT_CHAT = listOf(
            "image", "imagine", "video", "audio", "realtime", "transcribe", "tts", "voice", "embedding", "instruct", "search-preview", "multi-agent",
        )
    }
}

/** Anthropic: Messages API. */
internal class ClaudeEngine(slots: List<KeySlot>, settings: AiSettings) : AiEngine(AiVendor.CLAUDE, slots, settings) {
    override val modelsUrl = "$BASE/models?limit=100"
    override fun headers(key: String) = mapOf("x-api-key" to key, "anthropic-version" to "2026-10-21")
    override fun askUrl(model: String) = "$BASE/messages"

    private fun messages(turns: List<AiTurn>) = JSONArray(
        turns.map { json().put("role", if (it.fromUser) "user" else "assistant").put("content", it.text) },
    )

    override fun body(request: AiRequest, model: String): JSONObject {
        val newer = !OLDER.containsMatchIn(model)
        val out = json().put("model", model).put("max_tokens", MAX_TOKENS).put("messages", messages(request.turns))
        val config = json()
        // Việc ở đây đều nhẹ, để mức thấp cho nhanh và rẻ. Model cũ không có mục này.
        if (newer) config.put("effort", "low")
        if (request.web) {
            out.put("system", request.systemWithSchema())
            val type = if (newer) "web_search_20260318" else "web_search_20250305"
            out.put("tools", JSONArray().put(json().put("type", type).put("name", "web_search").put("max_uses", 5)))
        } else {
            out.put("system", request.system)
            config.put("format", json().put("type", "json_schema").put("schema", request.schema.closed()))
        }
        if (config.length() > 0) out.put("output_config", config)
        return out
    }

    /** Tra web lâu thì API tạm ngưng giữa chừng, gửi lại phần đã có để nó làm tiếp. */
    override fun next(sent: JSONObject, reply: JSONObject): JSONObject? {
        if (reply.optString("stop_reason") != "pause_turn") return null
        val more = JSONObject(sent.toString())
        more.getJSONArray("messages").put(json().put("role", "assistant").put("content", reply.optJSONArray("content")))
        reply.optJSONObject("container")?.optString("id")?.takeIf { it.isNotEmpty() }?.let { more.put("container", it) }
        return more
    }

    override fun pingBody(model: String): JSONObject = json()
        .put("model", model).put("max_tokens", 16).put("messages", messages(listOf(AiTurn(fromUser = true, text = "ping"))))

    override fun read(reply: JSONObject): Answer {
        val blocks = reply.optJSONArray("content").items()
        val texts = blocks.filter { it.optString("type") == "text" }
        val links = texts.flatMap { it.optJSONArray("citations").items() } +
            blocks.filter { it.optString("type") == "web_search_tool_result" }.flatMap { it.optJSONArray("content").items() }
        // Trả lời bị cắt hoặc bị từ chối thì phần chữ không phải JSON, nơi gọi sẽ báo không đọc được.
        return Answer(
            texts.joinToString("") { it.optString("text") },
            links.map { AiLink(it.optString("title").ifBlank { it.optString("url") }, it.optString("url")) }.filter { it.url.startsWith("http") },
        )
    }

    override fun readModels(reply: JSONObject): List<String> = reply.optJSONArray("data").items().map { it.optString("id") }.filter { it.isNotBlank() }

    private companion object {
        const val BASE = "https://api.anthropic.com/v1"
        const val MAX_TOKENS = 16_000
        val OLDER = Regex("claude-3|-4-[0-5](?!\\d)|-4-20")
    }
}
