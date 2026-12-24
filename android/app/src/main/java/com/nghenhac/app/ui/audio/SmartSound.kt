package com.nghenhac.app.ui.audio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.audio.PhoneModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Punch, Smart EQ, Volume Leveler và AutoEQ tai nghe. */
@Composable
internal fun SmartSoundRows() {
    val container = LocalContext.current.appContainer
    val settings = container.audioSettings
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val phone by container.phoneTuner.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    val open = !prefs.bitPerfect

    SwitchRow("Punch", prefs.punchActive, open) { on -> settings.update { it.copy(punch = on) } }
    SwitchRow("Smart EQ", prefs.smartActive, open) { on -> settings.update { it.copy(smartEq = on) } }
    SwitchRow("Volume Leveler", prefs.levelerActive, open) { on -> settings.update { it.copy(leveler = on) } }
    SwitchRow("AutoEQ tai nghe", prefs.autoEqActive, open) { on -> settings.update { it.copy(autoEq = on) } }
    if (prefs.autoEqActive) {
        val curve = phone.curve
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    phone.device.isEmpty() -> "Nối tai nghe để dùng"
                    curve != null -> curve.model.name
                    phone.failed -> "Chưa tải được, có mạng em thử lại"
                    prefs.phones[phone.device] == "" -> "Không dùng cho ${phone.device}"
                    else -> "Chưa nhận ra ${phone.device}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            OutlinedButton(onClick = { picking = true }, enabled = phone.device.isNotEmpty()) { Text("Chọn tai nghe") }
        }
    }
    if (picking) {
        val device = phone.device
        PhoneDialog(onDismiss = { picking = false }) { path ->
            picking = false
            settings.update { it.copy(phones = if (path == null) it.phones - device else it.phones + (device to path)) }
        }
    }
}

/** [onPick]: null = tự nhận theo tên, "" = không dùng cho thiết bị này. */
@Composable
private fun PhoneDialog(onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val autoEq = LocalContext.current.appContainer.autoEq
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<PhoneModel>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            found = null
            return@LaunchedEffect
        }
        delay(250)
        try {
            found = autoEq.search(query)
            failed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chọn tai nghe") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Ví dụ WH-1000XM4") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (failed) {
                    Text("Chưa tải được danh sách tai nghe, có mạng thì thử lại nha", modifier = Modifier.padding(top = 12.dp))
                } else if (found?.isEmpty() == true) {
                    Text("Chưa ai đo tai nghe này", modifier = Modifier.padding(top = 12.dp))
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(found.orEmpty(), key = { it.path }) { model ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(model.path) }.padding(vertical = 10.dp)) {
                            Text(model.name)
                            Text(
                                "Đo bởi ${model.by}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null) }) { Text("Tự nhận") } },
        dismissButton = { TextButton(onClick = { onPick("") }) { Text("Không dùng cho thiết bị này") } },
    )
}
