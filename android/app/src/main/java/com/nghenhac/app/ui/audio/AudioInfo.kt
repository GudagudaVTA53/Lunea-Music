package com.nghenhac.app.ui.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.playback.audio.ONLY_NEAR_BIT_PERFECT
import com.nghenhac.app.playback.audio.OutputInfo
import com.nghenhac.app.playback.audio.SourceInfo
import com.nghenhac.app.playback.audio.formatRate
import com.nghenhac.app.playback.audio.isUsb

/** Chip "FLAC · 24-bit · 96 kHz" ở màn hình Đang phát, bấm vào xem chi tiết. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioInfoChip() {
    val context = LocalContext.current
    val state = context.appContainer.audioState
    val source by state.source.collectAsStateWithLifecycle()
    val output by state.output.collectAsStateWithLifecycle()
    val prefs by context.appContainer.audioSettings.prefs.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }

    val info = source ?: return
    AssistChip(onClick = { open = true }, label = { Text(info.label) })
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }) {
        val mixerRate = remember { mixerRate(context) }
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Text("Âm thanh", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            InfoRow("File", info.codec + if (info.lossless) " · lossless" else " · nén mất tiếng")
            InfoRow(
                "Gốc",
                listOfNotNull(
                    info.bits?.takeIf { info.lossless }?.let { "$it-bit" },
                    info.sampleRate?.let(::formatRate),
                    info.bitrateKbps?.let { "$it kbps" },
                ).joinToString(" · "),
            )
            output?.let { out ->
                out.device?.let { InfoRow("Phát ra", it.describe()) }
                if (ONLY_NEAR_BIT_PERFECT && prefs.bitPerfect && out.device?.isUsb() == true) {
                    InfoRow("Gửi tới DAC", "${formatRate(out.sampleRate)} · ${if (out.bits == 32) "float" else "${out.bits}-bit"}")
                    InfoRow("Chế độ", "Gần bit-perfect")
                    Text(nearVerdict(info, out), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
                    return@let
                }
                // Bit-perfect thì biết chắc, còn lại là tần số máy trộn tiếng của loa và tai nghe dây.
                val rate = if (out.exact) out.sampleRate else mixerRate.takeIf { out.device?.usesMainMixer() == true }
                if (rate != null) InfoRow("Xuất", (if (out.exact) "${out.bits}-bit · " else "") + formatRate(rate))
                verdict(info, out, rate)?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun InfoRow(name: String, value: String) {
    if (value.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
        Text(value, modifier = Modifier.weight(1f))
    }
}

/** Kết luận một dòng. Tần số bộ trộn chỉ là con số Android báo, nên ghi "có thể". */
private fun verdict(source: SourceInfo, output: OutputInfo, rate: Int?): String? {
    val sourceRate = source.sampleRate
    return when {
        output.exact -> "Bit-perfect".takeIf { source.lossless && source.bits != null && output.bits >= source.bits }
        output.device?.isBluetooth() == true -> "Bluetooth nén lại âm thanh"
        sourceRate == null || rate == null -> null
        sourceRate > rate -> "Có thể bị hạ mẫu xuống ${formatRate(rate)}"
        sourceRate < rate -> "Có thể được đổi mẫu lên ${formatRate(rate)}"
        else -> null
    }
}

/** Android 10-13 với DAC USB: chỉ biết app gửi gì và DAC nhận được tần số nào. */
private fun nearVerdict(source: SourceInfo, output: OutputInfo): String {
    val rate = source.sampleRate
    return when {
        rate != null && output.sampleRate < rate -> "Bị hạ mẫu xuống ${formatRate(output.sampleRate)}"
        rate == output.sampleRate && output.device?.sampleRates?.contains(rate) == true -> "Khớp với file"
        else -> "Có thể bị hệ thống đổi mẫu"
    }
}

private fun mixerRate(context: Context): Int? =
    context.getSystemService(AudioManager::class.java)
        ?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()

private fun AudioDeviceInfo.isBluetooth(): Boolean = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
    -> true
    else -> false
}

private fun AudioDeviceInfo.usesMainMixer(): Boolean = when (type) {
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> true
    else -> false
}

private fun AudioDeviceInfo.describe(): String = when {
    type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Loa trong"
    type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Tai nghe dây"
    isBluetooth() -> "Bluetooth · $productName"
    type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC · $productName"
    else -> productName.toString()
}
