package com.nghenhac.app.data.ai

import org.json.JSONObject

/** Các nhà AI dùng được. Mỗi nhà một khóa, thêm được khóa dự phòng. */
enum class AiVendor(
    val label: String,
    /** Nơi cất khóa, khóa dự phòng thêm đuôi _2, _3... Đổi tên thì khóa đã lưu trên máy không đọc lại được. */
    val keyFile: String,
    /** Model rẻ và nhanh dùng sẵn. Tên không còn thì app tự chọn model khác trong danh sách của nhà đó. */
    val defaultModel: String,
    /** Dấu hiệu model rẻ, xếp từ ưu tiên nhất. */
    val cheapWords: List<String>,
    /** Nghe được file âm thanh (để chép lời). */
    val hearsAudio: Boolean = false,
    val requestsPerMinute: Int = 20,
) {
    GEMINI("Gemini", "ai_key", "gemini-3.5-flash-lite", listOf("flash-lite", "flash"), hearsAudio = true, requestsPerMinute = 10),
    OPENAI("ChatGPT", "key_openai", "gpt-6-luna", listOf("luna", "nano", "mini")),
    XAI("Grok", "key_xai", "grok-4.3", listOf("grok-4.3", "non-reasoning", "fast", "mini")),
    CLAUDE("Claude", "key_claude", "claude-haiku-5-5", listOf("haiku", "sonnet")),
}

/** Một lượt trong cuộc trò chuyện. */
class AiTurn(
    val fromUser: Boolean,
    val text: String,
    /** File WAV gửi kèm, chỉ dùng khi người dùng bấm chép lời. */
    val wav: ByteArray? = null,
)

/** Một yêu cầu gửi cho AI. Câu trả lời luôn là JSON theo [schema]. */
class AiRequest(
    val system: String,
    val turns: List<AiTurn>,
    val schema: JSONObject,
    /** Cho AI tra web trước khi trả lời. */
    val web: Boolean = false,
    /** Người dùng đang ngồi chờ: bảo AI nghĩ ít, chậm hay bận thì chuyển ngay chứ không đợi. */
    val quick: Boolean = false,
) {
    val hasAudio: Boolean get() = turns.any { it.wav != null }
}

/** Trang web AI đã dùng để trả lời. */
data class AiLink(val title: String, val url: String)

class AiReply(
    val json: JSONObject,
    val links: List<AiLink>,
    /** "Gemini · gemini-3.5-flash-lite", lưu kèm kết quả để biết ai trả lời. */
    val by: String,
)

/** Loại lỗi, để biết có nên chuyển sang nhà khác không và nghỉ bao lâu. */
enum class AiTrouble { KEY, BLOCKED, MONEY, DAILY, BUSY, MODEL, SERVER, SLOW, REQUEST, NETWORK, ANSWER, SETUP }

/** Lỗi khi gọi AI. [message] là câu ngắn hiện thẳng cho người dùng. */
class AiException(override val message: String, val trouble: AiTrouble = AiTrouble.SETUP) : Exception(message) {
    /** true: chỉ hỏng lượt này (câu trả lời không đọc được), các lượt khác vẫn nên chạy tiếp. */
    val onlyThisRequest: Boolean get() = trouble == AiTrouble.ANSWER
}

/** Kết quả kiểm tra khóa. [text] là câu ngắn hiện thẳng cho người dùng. */
data class KeyCheck(val state: State, val text: String) {
    enum class State { GOOD, WAIT, BAD, UNKNOWN }
}
