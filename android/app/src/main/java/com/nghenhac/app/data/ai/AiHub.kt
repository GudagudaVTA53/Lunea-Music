package com.nghenhac.app.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

data class AiPrefs(
    /** Nhà đứng trước được hỏi trước, lỗi thì sang nhà kế tiếp. */
    val order: List<AiVendor>,
    val off: Set<AiVendor>,
    val model: Map<AiVendor, String>,
    /** Các model nhà đó đang có, lấy lúc kiểm tra khóa. */
    val models: Map<AiVendor, List<String>>,
)

/** Thứ tự các nhà AI, nhà nào đang bật, model đang chọn. Khóa nằm riêng ở [ApiKeyStore]. */
class AiSettings(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("ai_settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AiPrefs> = _state.asStateFlow()

    fun model(vendor: AiVendor): String = _state.value.model.getValue(vendor)

    fun setOrder(order: List<AiVendor>) = change { putString("order", order.joinToString(",") { it.name }) }

    fun setOn(vendor: AiVendor, on: Boolean) = change { putBoolean("off_${vendor.name}", !on) }

    fun setModel(vendor: AiVendor, model: String) = change { putString("model_${vendor.name}", model) }

    fun setModels(vendor: AiVendor, models: List<String>) = change { putString("models_${vendor.name}", models.joinToString("\n")) }

    private fun change(edit: SharedPreferences.Editor.() -> Unit) {
        prefs.edit { edit() }
        _state.value = read()
    }

    private fun read(): AiPrefs {
        val saved = prefs.getString("order", null).orEmpty().split(',').mapNotNull { n -> AiVendor.entries.firstOrNull { it.name == n } }
        return AiPrefs(
            order = (saved + AiVendor.entries).distinct(),
            off = AiVendor.entries.filterTo(HashSet()) { prefs.getBoolean("off_${it.name}", false) },
            model = AiVendor.entries.associateWith { prefs.getString("model_${it.name}", null) ?: it.defaultModel },
            models = AiVendor.entries.associateWith { v ->
                prefs.getString("models_${v.name}", null).orEmpty().split('\n').filter { it.isNotBlank() }
            },
        )
    }
}

/** Lần kiểm tra gần nhất của các khóa một nhà, theo số thứ tự khóa. */
data class KeyCheckState(val running: Boolean = false, val results: Map<Int, KeyCheck> = emptyMap()) {
    /** Kết quả tốt nhất: còn một khóa dùng được là nhà đó dùng được. */
    val result: KeyCheck? get() = results.values.minByOrNull { it.state }
}

/**
 * Cửa chung để mọi tính năng hỏi AI. Hỏi lần lượt các nhà đang bật theo thứ tự người dùng xếp:
 * nhà đầu đã thử hết khóa mà vẫn hết lượt, hết tiền, khóa hỏng hay mất kết nối thì sang nhà kế tiếp.
 * Chỉ lên mạng khi người dùng bấm, hoặc khi đang mở trang Lời mà bật Vietsub.
 */
class AiHub(context: Context, scope: CoroutineScope) {
    val settings = AiSettings(context)

    private val engines: Map<AiVendor, AiEngine> = AiVendor.entries.associateWith { vendor ->
        val keys = List(MAX_KEYS) { i ->
            KeySlot(ApiKeyStore(context, if (i == 0) vendor.keyFile else "${vendor.keyFile}_${i + 1}"), vendor.requestsPerMinute)
        }
        when (vendor) {
            AiVendor.GEMINI -> GeminiEngine(keys, settings)
            AiVendor.OPENAI -> ResponsesEngine(vendor, "https://api.openai.com/v1", keys, settings)
            AiVendor.XAI -> ResponsesEngine(vendor, "https://api.x.ai/v1", keys, settings)
            AiVendor.CLAUDE -> ClaudeEngine(keys, settings)
        }
    }

    private fun usable(prefs: AiPrefs) =
        prefs.order.filter { it !in prefs.off }.map(engines::getValue).filter { it.hasKey }

    /** Có ít nhất một nhà đang bật và đã có khóa. */
    val ready: StateFlow<Boolean> =
        combine(engines.values.flatMap { engine -> engine.slots.map { it.store.hasKey } } + settings.state) { usable(settings.state.value).isNotEmpty() }
            .stateIn(scope, SharingStarted.Eagerly, usable(settings.state.value).isNotEmpty())

    val canHear: Boolean get() = usable(settings.state.value).any { it.vendor.hearsAudio }

    /** Hỏi AI. Lỗi ở mọi nhà thì báo lỗi của nhà cuối cùng đã thử. Việc gấp thì cả lượt hỏi có hạn giờ. */
    suspend fun ask(request: AiRequest): AiReply =
        if (!request.quick) askAll(request)
        else withTimeoutOrNull(QUICK_MS) { askAll(request) } ?: throw AiException("AI trả lời quá lâu", AiTrouble.SLOW)

    private suspend fun askAll(request: AiRequest): AiReply {
        val all = usable(settings.state.value)
        if (all.isEmpty()) throw AiException("Chưa có khóa AI")
        val able = all.filter { !request.hasAudio || it.vendor.hearsAudio }
        if (able.isEmpty()) throw AiException("Chép lời cần khóa Gemini")
        var last: AiException? = null
        // Nhà đang nghỉ xếp sau, nhưng vẫn thử nếu không còn ai khác.
        val queue = able.filter { it.restLeftMs == 0L }.ifEmpty { listOf(able.minBy { it.restLeftMs }) }
        for (engine in queue) {
            try {
                return engine.ask(request, patient = queue.size == 1 && !request.quick)
            } catch (e: AiException) {
                if (e.onlyThisRequest) throw e
                last = e
            }
        }
        throw checkNotNull(last)
    }

    // ------------------------------------------------------------------ khóa

    private val _checks = MutableStateFlow(AiVendor.entries.associateWith { KeyCheckState() })
    val checks: StateFlow<Map<AiVendor, KeyCheckState>> = _checks.asStateFlow()

    private val locks = AiVendor.entries.associateWith { Mutex() }
    private val checkedAt = HashMap<AiVendor, Long>()

    /** 4 ký tự cuối của các khóa đã lưu, theo số thứ tự khóa. */
    suspend fun tails(vendor: AiVendor): Map<Int, String> =
        engines.getValue(vendor).slots.mapIndexedNotNull { i, slot -> slot.store.tail()?.let { i to it } }.toMap()

    /** Lưu vào chỗ trống đầu tiên. Khóa đã có sẵn thì thôi. */
    suspend fun saveKey(vendor: AiVendor, raw: String): Boolean {
        val slots = engines.getValue(vendor).slots
        if (slots.any { it.store.load() == raw.trim() }) return true
        val saved = slots.firstOrNull { !it.filled }?.store?.save(raw) ?: false
        if (saved) {
            forget(vendor)
            settings.setOn(vendor, true)
        }
        return saved
    }

    fun clearKey(vendor: AiVendor, index: Int) {
        engines.getValue(vendor).slots[index].store.clear()
        forget(vendor)
    }

    private fun forget(vendor: AiVendor) {
        engines.getValue(vendor).slots.forEach { it.forgetTrouble() }
        checkedAt.remove(vendor)
        set(vendor, KeyCheckState())
    }

    private fun set(vendor: AiVendor, state: KeyCheckState) {
        _checks.value = _checks.value + (vendor to state)
    }

    /**
     * Xem khóa còn dùng được không. Vừa kiểm tra trong 5 phút thì dùng lại kết quả.
     * @param again người dùng bấm kiểm tra lại: xem cả còn lượt hay không (tốn một lượt rất nhỏ).
     */
    suspend fun check(vendor: AiVendor, again: Boolean = false) = locks.getValue(vendor).withLock {
        val engine = engines.getValue(vendor)
        if (!engine.hasKey) return@withLock
        val old = _checks.value.getValue(vendor)
        val fresh = old.result != null && SystemClock.elapsedRealtime() - (checkedAt[vendor] ?: 0L) < KEEP_MS
        if (fresh && !again) return@withLock
        set(vendor, old.copy(running = true))
        var new = old.copy(running = false)
        try {
            val results = LinkedHashMap<Int, KeyCheck>()
            engine.slots.forEachIndexed { i, slot -> if (slot.filled) results[i] = engine.checkKey(slot, withQuota = again) }
            new = KeyCheckState(results = results)
            checkedAt[vendor] = SystemClock.elapsedRealtime()
        } finally {
            set(vendor, new)
        }
    }

    companion object {
        const val MAX_KEYS = 5
        private const val QUICK_MS = 40_000L
        private const val KEEP_MS = 5 * 60_000L
    }
}
