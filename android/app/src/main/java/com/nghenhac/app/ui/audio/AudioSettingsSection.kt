package com.nghenhac.app.ui.audio

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.nghenhac.app.playback.audio.BitPerfectSupport
import com.nghenhac.app.playback.audio.ReplayGainMode
import com.nghenhac.app.playback.audio.bitPerfectSupport

/** Các dòng của mục "Âm thanh" trong Cài đặt. Giải thích chi tiết nằm ở docs/am-thanh.md. */
@Composable
internal fun AudioSettingsRows(onOpenEqualizer: () -> Unit) {
    val settings = LocalContext.current.appContainer.audioSettings
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val support = rememberBitPerfectSupport()

    SwitchRow(
        title = "Bit-perfect qua DAC USB",
        checked = prefs.bitPerfect,
        // Đang bật thì luôn cho tắt, kể cả khi vừa đổi sang DAC không hỗ trợ.
        enabled = prefs.bitPerfect || support == BitPerfectSupport.READY || support == BitPerfectSupport.NO_DAC,
        onChange = { on -> settings.update { it.copy(bitPerfect = on, eqOn = it.eqOn && !on) } },
    )
    SwitchRow(
        title = "Hi-Res (float output)",
        checked = prefs.floatActive,
        enabled = !prefs.bitPerfect,
        onChange = { on -> settings.update { it.copy(floatOutput = on) } },
    )
    Text("ReplayGain", modifier = Modifier.padding(top = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReplayGainMode.entries.forEach { mode ->
            FilterChip(
                selected = prefs.replayGainActive == mode,
                enabled = !prefs.bitPerfect,
                onClick = { settings.update { it.copy(replayGain = mode) } },
                label = { Text(mode.label) },
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Equalizer", modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onOpenEqualizer) { Text("Mở") }
    }
    SoundControls()
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

/** Bật EQ khi đang bit-perfect: hỏi trước vì hai thứ không chạy cùng lúc được. */
@Composable
internal fun ConfirmEqDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bật Equalizer sẽ tắt Bit-perfect") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Bật Equalizer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } },
    )
}

/** Cắm hay rút DAC thì tự xem lại. */
@Composable
private fun rememberBitPerfectSupport(): BitPerfectSupport {
    val context = LocalContext.current
    var support by remember { mutableStateOf(bitPerfectSupport(context)) }
    DisposableEffect(context) {
        val audio = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(devices: Array<out AudioDeviceInfo>) {
                support = bitPerfectSupport(context)
            }

            override fun onAudioDevicesRemoved(devices: Array<out AudioDeviceInfo>) {
                support = bitPerfectSupport(context)
            }
        }
        audio?.registerAudioDeviceCallback(callback, null)
        onDispose { audio?.unregisterAudioDeviceCallback(callback) }
    }
    return support
}
