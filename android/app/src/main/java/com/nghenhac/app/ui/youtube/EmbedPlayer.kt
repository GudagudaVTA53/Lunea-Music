package com.nghenhac.app.ui.youtube

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.nghenhac.app.playback.BlockedSong

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbedPlayer(song: BlockedSong, onNext: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val next by rememberUpdatedState(onNext)
    var view by remember { mutableStateOf<WebView?>(null) }
    LifecycleStartEffect(view) {
        view?.onResume()
        onStopOrDispose { view?.onPause() }
    }
    Column(modifier.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                song.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, contentDescription = "Bài sau") }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Đóng") }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (!request.isForMainFrame) return false
                            if (request.hasGesture() && request.url.scheme == "https") {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                            }
                            return true
                        }
                    }
                    addJavascriptInterface(Ended { post { next() } }, "app")
                    val home = "https://${context.packageName}"
                    loadDataWithBaseURL(home, page(song, home), "text/html", "utf-8", null)
                    view = this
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

private class Ended(private val action: () -> Unit) {
    @JavascriptInterface
    fun ended() = action()
}

private fun page(song: BlockedSong, home: String): String {
    val id = song.videoId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
    return """
        <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body,#p{margin:0;width:100%;height:100%;background:#000;border:0}</style></head><body><div id="p"></div>
        <script src="https://www.youtube.com/iframe_api"></script><script>
        function onYouTubeIframeAPIReady(){new YT.Player('p',{width:'100%',height:'100%',videoId:'$id',
        playerVars:{start:${song.positionMs / 1000},autoplay:1,playsinline:1,origin:'$home'},
        events:{onReady:function(e){e.target.playVideo()},onStateChange:function(e){if(e.data===0)app.ended()}}})}
        </script></body></html>
    """.trimIndent()
}
