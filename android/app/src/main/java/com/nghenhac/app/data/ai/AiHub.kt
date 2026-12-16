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

/** Lần kiểm tra khóa gần nhất. */
data class KeyCheckState(val running: Boolean = false, val result: KeyCheck? = null)

/**
 * Cửa chung để mọi tính năng hỏi AI. Hỏi lần lượt các nhà đang bật theo thứ tự người dùng xếp:
 * nhà đầu hết lượt, hết tiền, khóa hỏng hay mất kết nối thì sang nhà kế tiếp.
 * Chỉ lên mạng khi người dùng bấm, hoặc khi đang mở trang Lời mà bật Vietsub.
 */
class AiHub(context: Context, scope: CoroutineScope) {
    val settings = AiSettings(context)

    private val engines: Map<AiVendor, AiEngine> = AiVendor.entries.associateWith { vendor ->
        val keys = ApiKeyStore(context, vendor.keyFile)
        when (vendor) {
            AiVendor.GEMINI -> GeminiEngine(keys, settings)
            AiVendor.OPENAI -> ResponsesEngine(vendor, "https://api.openai.com/v1", keys, settings)
            AiVendor.XAI -> ResponsesEngine(vendor, "https://api.x.ai/v1", keys, settings)
            AiVendor.CLAUDE -> ClaudeEngine(keys, settings)
        }
    }

    private fun usable(prefs: AiPrefs) =
        prefs.order.filter { it !in prefs.off }.map(engines::getValue).filter { it.keys.hasKey.value }

    /** Có ít nhất một nhà đang bật và đã có khóa. */
    val ready: StateFlow<Boolean> =
        combine(engines.values.map { it.keys.hasKey } + settings.state) { usable(settings.state.value).isNotEmpty() }
            .stateIn(scope, SharingStarted.Eagerly, usable(settings.state.value).isNotEmpty())

    val canHear: Boolean get() = usable(settings.state.value).any { it.vendor.hearsAudio }

    /** Hỏi AI. Lỗi ở mọi nhà thì báo lỗi của nhà cuối cùng đã thử. */
    suspend fun ask(request: AiRequest): AiReply {
        val all = usable(settings.state.value)
        if (all.isEmpty()) throw AiException("Chưa có khóa AI")
        val able = all.filter { !request.hasAudio || it.vendor.hearsAudio }
        if (able.isEmpty()) throw AiException("Chép lời cần khóa Gemini")
        var last: AiException? = null
        // Nhà đang nghỉ xếp sau, nhưng vẫn thử nếu không còn ai khác.
        val queue = able.filter { it.restLeftMs == 0L }.ifEmpty { listOf(able.minBy { it.restLeftMs }) }
        for (engine in queue) {
            try {
                return engine.ask(request, patient = queue.size == 1)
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

    fun keys(vendor: AiVendor): ApiKeyStore = engines.getValue(vendor).keys

    suspend fun saveKey(vendor: AiVendor, raw: String): Boolean {
        val saved = keys(vendor).save(raw)
        if (saved) {
            forget(vendor)
            settings.setOn(vendor, true)
        }
        return saved
    }

    fun clearKey(vendor: AiVendor) {
        keys(vendor).clear()
        forget(vendor)
    }

    private fun forget(vendor: AiVendor) {
        engines.getValue(vendor).forgetTrouble()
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
        if (!engine.keys.hasKey.value) return@withLock
        val old = _checks.value.getValue(vendor)
        val fresh = old.result != null && SystemClock.elapsedRealtime() - (checkedAt[vendor] ?: 0L) < KEEP_MS
        if (fresh && !again) return@withLock
        set(vendor, old.copy(running = true))
        var new = old.copy(running = false)
        try {
            new = KeyCheckState(result = engine.checkKey(withQuota = again))
            checkedAt[vendor] = SystemClock.elapsedRealtime()
        } finally {
            set(vendor, new)
        }
    }

    private companion object {
        const val KEEP_MS = 5 * 60_000L
    }
}
