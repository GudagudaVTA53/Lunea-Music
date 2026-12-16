package com.nghenhac.app.ui.audio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.settings.AudioPrefs
import com.nghenhac.app.playback.audio.EqCaps
import com.nghenhac.app.playback.audio.readEqCaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Bộ chỉnh âm, dùng bộ lọc có sẵn của máy. Kéo tới đâu nghe thấy tới đó. */
@Composable
fun EqualizerScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val settings = context.appContainer.audioSettings
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    // Đọc xong mới biết máy có bộ chỉnh âm hay không.
    val loaded by produceState<Result<EqCaps?>?>(null) {
        value = Result.success(withContext(Dispatchers.Default) { readEqCaps(context.applicationContext) })
    }
    var confirming by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())) {
            val caps = loaded?.getOrNull()
            Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                }
                Text("Bộ chỉnh âm", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Switch(
                    checked = prefs.eqActive,
                    enabled = caps != null,
                    onCheckedChange = { on ->
                        if (on && prefs.bitPerfect) confirming = true else settings.update { it.copy(eqOn = on) }
                    },
                )
            }
            if (caps != null) {
                EqControls(caps, prefs) { change -> settings.update(change) }
            } else if (loaded != null) {
                Text("Máy này không có bộ chỉnh âm", modifier = Modifier.padding(16.dp))
            }
        }
    }

    if (confirming) {
        ConfirmEqDialog(
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                settings.update { it.copy(bitPerfect = false, eqOn = true) }
            },
        )
    }
}

@Composable
private fun EqControls(caps: EqCaps, prefs: AudioPrefs, update: ((AudioPrefs) -> AudioPrefs) -> Unit) {
    val levels = caps.bands.indices.map { prefs.eqLevels.getOrElse(it) { 0 } }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        caps.presets.forEachIndexed { i, preset ->
            FilterChip(
                selected = prefs.eqPreset == i,
                enabled = prefs.eqActive,
                onClick = { update { it.copy(eqPreset = i, eqLevels = preset.levels) } },
                label = { Text(PRESET_NAMES[preset.name] ?: preset.name) },
            )
        }
        FilterChip(
            selected = prefs.eqPreset == AudioPrefs.CUSTOM,
            enabled = prefs.eqActive,
            onClick = { update { it.copy(eqPreset = AudioPrefs.CUSTOM, eqLevels = levels) } },
            label = { Text("Tùy chỉnh") },
        )
    }
    caps.bands.forEachIndexed { band, hz ->
        SliderRow(
            label = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz",
            value = levels[band],
            range = caps.range,
            text = { "%+d dB".format((it / 100f).roundToInt()) },
            enabled = prefs.eqActive,
        ) { level ->
            update { it.copy(eqPreset = AudioPrefs.CUSTOM, eqLevels = levels.toMutableList().also { l -> l[band] = level }) }
        }
    }
    if (caps.hasBass) {
        SliderRow("Trầm", prefs.bass, 0..1000, { "${it / 10}%" }, prefs.eqActive) { bass -> update { it.copy(bass = bass) } }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Int,
    range: IntRange,
    text: (Int) -> String,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(64.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { raw ->
                // Làm tròn từng nấc để không ghi cài đặt liên tục khi kéo.
                val step = STEP * (raw / STEP).roundToInt()
                val next = step.coerceIn(range)
                if (next != value) onChange(next)
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        Text(
            text(value),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(60.dp),
        )
    }
}

/** 1 dB, hoặc 10% tiếng trầm. */
private const val STEP = 100

private val PRESET_NAMES = mapOf(
    "Normal" to "Thường",
    "Classical" to "Cổ điển",
    "Flat" to "Phẳng",
    "Folk" to "Dân ca",
)
