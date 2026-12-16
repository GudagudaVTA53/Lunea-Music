package com.nghenhac.app.data.update

import android.content.Context
import androidx.core.content.edit
import com.nghenhac.app.data.info.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.io.IOException

/**
 * Xem trên GitHub có bản mới chưa.
 * Trang "bản mới nhất" tự chuyển tới địa chỉ có số bản ở cuối, đọc địa chỉ đó là đủ,
 * không cần API của GitHub (API giới hạn lượt hỏi theo mạng, nhiều người dùng chung mạng là hết).
 */
class UpdateChecker(
    context: Context,
    private val net: Net,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Outcome { UP_TO_DATE, NEW_VERSION, NO_NETWORK }

    private val prefs = context.applicationContext.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val checking = Mutex()

    val current: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** Số bản mới đang chờ báo, null là không có gì để báo. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean(KEY_ENABLED, value) }
        _enabled.value = value
        if (!value) _notice.value = null
    }

    /** Gọi mỗi lần mở app. Mỗi ngày hỏi nhiều nhất một lần, lỗi mạng thì im lặng. */
    fun checkIfDue() {
        if (!_enabled.value) return
        val since = now() - prefs.getLong(KEY_CHECKED_AT, 0L)
        if (since in 0 until DAY_MS) return
        if (!checking.tryLock()) return
        scope.launch {
            try {
                val latest = latest()
                prefs.edit { putLong(KEY_CHECKED_AT, now()) }
                if (latest != null && _enabled.value && !isPostponed(latest)) _notice.value = latest
            } catch (_: IOException) {
                // Lần mở app sau hỏi lại.
            } finally {
                checking.unlock()
            }
        }
    }

    /** Người dùng tự bấm kiểm tra. Có bản mới thì báo, kể cả bản vừa hẹn để sau. */
    suspend fun check(): Outcome = try {
        val latest = latest()
        prefs.edit { putLong(KEY_CHECKED_AT, now()) }
        _notice.value = latest
        if (latest == null) Outcome.UP_TO_DATE else Outcome.NEW_VERSION
    } catch (_: IOException) {
        Outcome.NO_NETWORK
    }

    /** Vài ngày nữa mới nhắc lại bản này. Có bản mới hơn nữa thì vẫn báo. */
    fun postpone() {
        prefs.edit {
            putString(KEY_POSTPONED, _notice.value)
            putLong(KEY_POSTPONED_AT, now())
        }
        _notice.value = null
    }

    /** Đã mở trang tải. */
    fun downloadStarted() = postpone()

    private fun isPostponed(version: String) =
        prefs.getString(KEY_POSTPONED, null) == version && now() - prefs.getLong(KEY_POSTPONED_AT, 0L) in 0 until REMIND_MS

    /** Số bản mới hơn bản đang dùng và đã có file APK để tải. */
    private suspend fun latest(): String? {
        val version = versionIn(net.redirectOf("$RELEASES/latest")) ?: return null
        if (!isNewer(version, current)) return null
        return version.takeIf { net.redirectOf(apkUrl(version)) != null }
    }

    companion object {
        private const val RELEASES = "https://github.com/GudagudaVTA53/Lunea-Music/releases"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val REMIND_MS = 3 * DAY_MS
        private const val KEY_ENABLED = "enabled"
        private const val KEY_CHECKED_AT = "checked_at"
        private const val KEY_POSTPONED = "postponed"
        private const val KEY_POSTPONED_AT = "postponed_at"

        fun apkUrl(version: String) = "$RELEASES/download/v$version/Lunea.apk"

        /** "…/releases/tag/v1.3" ra "1.3". Chưa có bản nào thì địa chỉ không có phần tag. */
        internal fun versionIn(url: String?): String? =
            url?.let { Regex("/releases/tag/v(\\d+(?:\\.\\d+)*)$").find(it) }?.groupValues?.get(1)

        /** So từng số, vì 1.10 mới hơn 1.9. */
        internal fun isNewer(version: String, than: String): Boolean {
            val a = version.split('.').map { it.toIntOrNull() ?: 0 }
            val b = than.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(a.size, b.size)) {
                val order = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
                if (order != 0) return order > 0
            }
            return false
        }
    }
}