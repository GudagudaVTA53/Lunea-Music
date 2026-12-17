package com.nghenhac.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.data.artwork.CoverProgress
import com.nghenhac.app.data.artwork.CoverWorker
import com.nghenhac.app.data.info.SourceGroup
import com.nghenhac.app.data.info.SourceId
import com.nghenhac.app.ui.audio.SwitchRow

/** Bật tắt từng trang app được hỏi, dán khóa của trang cần khóa. Giải thích nằm ở docs/nguon-thong-tin.md. */
@Composable
internal fun SourcesScreen(onClose: () -> Unit, viewModel: KeysViewModel = viewModel(factory = KeysViewModel.Factory)) {
    val settings = viewModel.sources
    val prefs by settings.state.collectAsStateWithLifecycle()
    val tails by viewModel.sourceTails.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)

    SettingsPage("Nguồn thông tin", onClose) {
        Column(Modifier.padding(bottom = 24.dp)) {
            SwitchRow("Tự tìm khi mở trang Thông tin", prefs.autoSearch, onChange = settings::setAutoSearch)
            CoverSearch()
            SourceGroup.entries.forEach { group ->
                Section(group.label)
                SourceId.entries.filter { it.group == group }.forEach { id ->
                    // Chưa dán đủ khóa thì trang đó chưa chạy được.
                    val ready = id.keys.all { tails[it] != null }
                    SwitchRow(id.label, checked = ready && id in prefs.on, enabled = ready) { settings.set(id, it) }
                    id.keys.forEach { key ->
                        KeyField(
                            label = key.label,
                            tail = tails[key],
                            onSave = { text, done -> viewModel.saveSource(key, text, done) },
                            onClear = { viewModel.clearSource(key) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverSearch() {
    val context = LocalContext.current
    val flow = remember { CoverWorker.progress(context.applicationContext) }
    val progress by flow.collectAsStateWithLifecycle(CoverProgress())
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Tìm ảnh bìa cho bài thiếu ảnh")
            when {
                progress.waiting -> Hint("Đang chờ Wi-Fi")
                progress.running -> Hint("${progress.done}/${progress.total} bài, ${progress.found} bài có ảnh mới")
                progress.finished -> Hint("Xong, ${progress.found} bài có ảnh mới")
            }
        }
        if (progress.running) OutlinedButton(onClick = { CoverWorker.stop(context) }) { Text("Dừng") }
        else Button(onClick = { CoverWorker.start(context) }) { Text("Tìm") }
    }
    if (progress.running && progress.total > 0) {
        LinearProgressIndicator(
            progress = { progress.done.toFloat() / progress.total },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
