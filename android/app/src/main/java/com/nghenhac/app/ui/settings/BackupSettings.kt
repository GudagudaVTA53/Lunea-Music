package com.nghenhac.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.backup.Backup
import com.nghenhac.app.data.backup.BackupException
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
internal fun BackupSettings() {
    val backup = LocalContext.current.appContainer.backup
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<Backup.Opened?>(null) }
    fun run(doing: String, failed: String, job: suspend () -> String?) {
        busy = true
        said = doing
        scope.launch {
            said = try {
                job()
            } catch (e: BackupException) {
                e.message
            } catch (_: IOException) {
                failed
            } catch (_: SecurityException) {
                failed
            } finally {
                busy = false
            }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { file: Uri? ->
        if (file != null) run("Đang sao lưu", "Không ghi được file này") {
            backup.save(file)
            "Đã sao lưu xong"
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file: Uri? ->
        if (file != null) run("Đang đọc file", "Không đọc được file này") {
            opened = backup.open(file)
            null
        }
    }

    BackupRow("Lưu playlist, lịch sử nghe, lời, ảnh bìa và cài đặt", "Sao lưu", !busy) { save.launch("Lunea-${LocalDate.now()}.lunea") }
    BackupRow("Lấy lại từ file, dùng được cả file từ PC", "Khôi phục", !busy) { pick.launch(arrayOf("*/*")) }
    said?.let { Text(it, Modifier.padding(vertical = 8.dp)) }
    Hint("Không gồm file nhạc, khóa AI và tài khoản YouTube")

    opened?.let { file ->
        BackupDialog(file, onDismiss = { opened = null }) { withSettings ->
            opened = null
            run("Đang khôi phục", "Không khôi phục được, thử lại nha") {
                backup.use(file, withSettings)
                "Đã khôi phục xong"
            }
        }
    }
}

@Composable
private fun BackupRow(text: String, button: String, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        OutlinedButton(onClick = onClick, enabled = enabled) { Text(button) }
    }
}

@Composable
internal fun BackupDialog(file: Backup.Opened, onDismiss: () -> Unit, onUse: (Boolean) -> Unit) {
    var settings by remember { mutableStateOf(true) }
    val day = Instant.ofEpochMilli(file.at).atZone(ZoneId.systemDefault()).format(DAY)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bản sao lưu $day từ ${if (file.fromPc) "PC" else "Android"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${file.playlists} playlist, ${file.favorites} bài yêu thích")
                Text("${file.plays} lượt nghe, ${file.lyrics} bài có lời")
                Text("${file.coverCount} ảnh bìa tự chọn")
                if (file.missing > 0) Hint("${file.missing} bài trong playlist và yêu thích chưa có trong máy này")
                if (file.hasSettings) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Lấy cả cài đặt", Modifier.weight(1f))
                        Switch(checked = settings, onCheckedChange = { settings = it })
                    }
                }
                Hint("Những gì đang có vẫn giữ nguyên, app chỉ thêm phần còn thiếu.")
            }
        },
        confirmButton = { TextButton(onClick = { onUse(file.hasSettings && settings) }) { Text("Khôi phục") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Thôi") } },
    )
}
