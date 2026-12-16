package com.nghenhac.app.data.youtube

import android.content.Context
import android.webkit.CookieManager
import com.metrolist.innertubex.InnerTube
import com.nghenhac.app.data.ai.ApiKeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Phiên đăng nhập YouTube, cất mã hóa trong máy. App không thấy mật khẩu, người dùng gõ trên trang của Google.
 * Chỉ dùng cho trang chủ, thư viện và nút Thích. Không ghi nội dung ra log.
 */
class YouTubeAccount(context: Context, private val tube: InnerTube, private val scope: CoroutineScope) {

    private val store = ApiKeyStore(context, "youtube_session") { it.isNotBlank() }

    val signedIn: StateFlow<Boolean> = store.hasKey

    /** Nạp phiên đã lưu, gọi trước lần hỏi đầu tiên. */
    private val restoring = scope.launch { store.load()?.let { apply(JSONObject(it)) } }

    suspend fun awaitReady() = restoring.join()

    /** @return false nếu trang chưa đăng nhập xong. */
    suspend fun signIn(cookie: String, visitorData: String?, dataSyncId: String?, authUser: String?): Boolean {
        val raw = dataSyncId.orEmpty().trim()
        // "trang||tài khoản" là kênh phụ, "tài khoản||" là tài khoản chính.
        val page = raw.substringBefore("||").takeIf { raw.substringAfter("||", "").isNotBlank() && it.isNotBlank() }
        val session = JSONObject()
            .put("cookie", cookie)
            .put("visitor", visitorData.orEmpty())
            .put("user", raw.substringBefore("||").ifBlank { raw.substringAfter("||", "") })
            .put("page", page.orEmpty())
            .put("index", authUser.orEmpty())
        apply(session)
        if (!tube.hasSapCookieAuth() || !store.save(session.toString())) {
            signOut()
            return false
        }
        return true
    }

    fun signOut() {
        store.clear()
        tube.replaceSession(null, null, null, "0", useLoginForBrowse = false)
        CookieManager.getInstance().run {
            removeAllCookies(null)
            flush()
        }
    }

    private fun apply(session: JSONObject) = tube.replaceSession(
        cookie = session.getString("cookie"),
        visitorData = session.optString("visitor").ifBlank { null },
        dataSyncId = session.optString("user").ifBlank { null },
        authUser = session.optString("index"),
        useLoginForBrowse = true,
        delegatedSessionId = session.optString("page").ifBlank { null },
    )
}
