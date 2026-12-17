package com.nghenhac.app.ui.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.update.UpdateChecker

/** Thẻ nhỏ báo có bản mới, nằm trên thanh phát nhỏ. Tải mở trình duyệt để tải APK. */
@Composable
fun UpdateNotice() {
    val context = LocalContext.current
    val updates = context.appContainer.updateChecker
    val version by updates.notice.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { updates.checkIfDue() }
    AnimatedVisibility(visible = version != null) {
        UpdateCard(
            version = version.orEmpty(),
            onLater = updates::postpone,
            onDownload = { version?.let { if (openDownload(context, it)) updates.downloadStarted() } },
        )
    }
}

@Composable
internal fun UpdateCard(version: String, onLater: () -> Unit, onDownload: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Có bản $version", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onLater) { Text("Để sau") }
            Button(onClick = onDownload) { Text("Tải") }
        }
    }
}

private fun openDownload(context: Context, version: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, UpdateChecker.apkUrl(version).toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}