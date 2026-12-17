package com.nghenhac.app.ui.youtube

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * Trang đăng nhập của Google. Cách nhận phiên sau khi đăng nhập dựa theo Metrolist (GPL-3.0).
 * App không đọc những gì người dùng gõ, chỉ lấy phiên khi trang đã về YouTube Music.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun YouTubeLogin(viewModel: YouTubeViewModel, onClose: () -> Unit) {
    var view by remember { mutableStateOf<WebView?>(null) }
    var arrivals by remember { mutableIntStateOf(0) }
    var working by remember { mutableStateOf(false) }

    BackHandler { view?.takeIf { it.canGoBack() }?.goBack() ?: onClose() }

    // Về tới YouTube Music rồi thì đợi trang sẵn sàng và nhận phiên.
    LaunchedEffect(arrivals) {
        val web = view ?: return@LaunchedEffect
        if (arrivals == 0) return@LaunchedEffect
        working = true
        repeat(READY_TRIES) {
            val cookie = CookieManager.getInstance().getCookie(MUSIC).orEmpty()
            val config = if ("SAPISID=" in cookie) web.readConfig() else null
            if (config != null && viewModel.signIn(
                    cookie = cookie,
                    visitorData = config.text("VISITOR_DATA"),
                    dataSyncId = config.text("DATASYNC_ID"),
                    authUser = config.text("SESSION_INDEX"),
                )
            ) {
                CookieManager.getInstance().flush()
                onClose()
                return@LaunchedEffect
            }
            delay(500)
        }
        working = false
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().imePadding(),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Đóng") }
            Text("Nên dùng tài khoản phụ", style = MaterialTheme.typography.titleSmall)
        }
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { context ->
                WebView(context).apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            request.url.scheme != "https" // không mở app khác hay trang không mã hóa

                        override fun onPageFinished(view: WebView, url: String) {
                            if (url.startsWith("$MUSIC/")) arrivals++
                        }
                    }
                    view = this
                    loadUrl(SIGN_IN)
                }
            },
            onRelease = {
                view = null
                it.stopLoading()
                it.destroy()
            },
        )
    }
}

/** Đọc cấu hình của trang YouTube Music, null nếu trang chưa tải xong. */
private suspend fun WebView.readConfig(): JSONObject? = suspendCancellableCoroutine { cont ->
    evaluateJavascript(
        "(function(){if(location.origin!=='$MUSIC'||!window.yt||!yt.config_||!yt.config_.VISITOR_DATA)return null;" +
            "var c=yt.config_;return {VISITOR_DATA:c.VISITOR_DATA,DATASYNC_ID:c.DATASYNC_ID,SESSION_INDEX:c.SESSION_INDEX};})()",
    ) { value ->
        if (cont.isActive) cont.resume(runCatching { JSONObject(value) }.getOrNull())
    }
}

private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key)

private const val MUSIC = "https://music.youtube.com"
private const val SIGN_IN = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"
private const val READY_TRIES = 20
