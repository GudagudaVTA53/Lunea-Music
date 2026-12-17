package com.nghenhac.app.ui.youtube

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.youtube.StreamKind
import com.nghenhac.app.data.youtube.download.DownloadFormat
import com.nghenhac.app.data.youtube.download.DownloadRequest
import com.nghenhac.app.data.youtube.download.YouTubeDownload
import kotlinx.coroutines.CancellationException

/** Nút tải nhỏ, đang tải thì thành vòng xoay. */
@Composable
internal fun DownloadButton(request: DownloadRequest, tint: Color = LocalContentColor.current) {
    val context = LocalContext.current
    val running by remember(request.videoId) { YouTubeDownload.running(context, request.videoId) }.collectAsState(false)
    var open by remember(request.videoId) { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
        if (running) {
            CircularProgressIndicator(Modifier.size(18.dp), color = tint, strokeWidth = 2.dp)
        } else {
            Icon(Icons.Rounded.Download, contentDescription = "Tải về", tint = tint, modifier = Modifier.size(20.dp))
        }
    }
    if (open) DownloadSheet(request, onDismiss = { open = false })
}

/** Chọn nhạc hay video và chất lượng. Mở ra đã chọn sẵn nhạc hay nhất. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DownloadSheet(request: DownloadRequest, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var format by remember { mutableStateOf<DownloadFormat>(DownloadFormat.Original) }
    // null = đang hỏi YouTube có những cỡ nào.
    val heights by produceState<List<Int>?>(null, request.videoId) {
        value = try {
            context.appContainer.youTubeStreams.resolve(request.videoId, StreamKind.MP4).heights.filter { it >= MIN_HEIGHT }.reversed()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val start = {
        YouTubeDownload.start(context, request, format)
        onDismiss()
    }
    // Android 8, 9 phải xin quyền ghi file.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) start() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Text(request.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

            @Composable
            fun choice(option: DownloadFormat, label: String) =
                FilterChip(selected = format == option, onClick = { format = option }, label = { Text(label) })

            Text("Nhạc", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choice(DownloadFormat.Original, "Cao nhất")
                MP3_RATES.forEach { choice(DownloadFormat.Mp3(it), "MP3 $it") }
            }
            Text("Video MP4", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
            val sizes = heights
            if (sizes == null) {
                CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
            } else if (sizes.isEmpty()) {
                Text("Không có", Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sizes.forEach { choice(DownloadFormat.Mp4(it), YouTubeDownload.heightLabel(it)) }
                }
            }
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else start()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) { Text("Tải") }
        }
    }
}

private const val MIN_HEIGHT = 200
private val MP3_RATES = listOf(320, 192, 128)
