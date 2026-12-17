package com.nghenhac.app.data.ai

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Một chỗ cất khóa của một nhà, nhớ khóa đó đang phải nghỉ tới bao giờ. */
class KeySlot(val store: ApiKeyStore, private val requestsPerMinute: Int) {

    private class Rest(val until: Long, val trouble: AiTrouble)

    private val lock = Mutex()
    private val recent = ArrayDeque<Long>()
    private var rests = emptyMap<String, Rest>()

    val filled: Boolean get() = store.hasKey.value

    /** Nghỉ của cả khóa hoặc của riêng [model], lấy cái lâu hơn. */
    private fun rest(model: String): Rest? = listOfNotNull(rests[ALL], rests[model]).maxByOrNull { it.until }

    /** Còn phải nghỉ bao lâu. 0 = dùng được ngay. */
    fun restLeftMs(model: String): Long = ((rest(model)?.until ?: 0L) - SystemClock.elapsedRealtime()).coerceAtLeast(0)

    fun trouble(model: String): AiTrouble? = rest(model)?.trouble

    /** Hết lượt hay máy chủ bận thì chỉ [model] đó nghỉ, khóa hỏng hay hết tiền thì nghỉ cả khóa. */
    @Synchronized
    fun rest(ms: Long, trouble: AiTrouble, model: String) {
        val where = if (trouble == AiTrouble.BUSY || trouble == AiTrouble.DAILY || trouble == AiTrouble.SERVER) model else ALL
        val until = SystemClock.elapsedRealtime() + ms.coerceAtLeast(1_000)
        rests = rests + (where to Rest(maxOf(until, rests[where]?.until ?: 0L), trouble))
    }

    @Synchronized
    fun forgetTrouble() {
        rests = emptyMap()
    }

    /** Khóa đọc được danh sách model tức là hết bị chặn. */
    @Synchronized
    fun unblock() {
        val trouble = rests[ALL]?.trouble
        if (trouble == AiTrouble.KEY || trouble == AiTrouble.BLOCKED) rests = rests - ALL
    }

    /**
     * Chờ tới lượt: không quá số lượt cho phép trong 60 giây.
     * @return false nếu khóa phải nghỉ lâu hơn [maxRestMs], hoặc phải chờ lượt lâu hơn [maxTurnMs].
     */
    suspend fun awaitTurn(model: String, maxRestMs: Long, maxTurnMs: Long = MINUTE_MS): Boolean {
        while (true) {
            if (restLeftMs(model) > maxRestMs) return false
            val wait = lock.withLock {
                val now = SystemClock.elapsedRealtime()
                while (recent.isNotEmpty() && now - recent.first() >= MINUTE_MS) recent.removeFirst()
                val full = if (recent.size >= requestsPerMinute) recent.first() + MINUTE_MS - now else 0L
                val w = maxOf(full, restLeftMs(model))
                if (w <= 0) recent.addLast(now)
                w
            }
            if (wait <= 0) return true
            if (wait > maxOf(maxRestMs, maxTurnMs)) return false
            delay(wait)
        }
    }

    private companion object {
        const val ALL = ""
        const val MINUTE_MS = 60_000L
    }
}
