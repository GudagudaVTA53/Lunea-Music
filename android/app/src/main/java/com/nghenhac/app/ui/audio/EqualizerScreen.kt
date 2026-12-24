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
import com.nghenhac.app.playback.audio.Eq
import kotlin.math.roundToInt

/** Bộ chỉnh âm. Kéo tới đâu nghe thấy tới đó. */
@Composable
fun EqualizerScreen(onClose: () -> Unit) {
    val settings = LocalContext.current.appContainer.audioSettings
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    QuickResponse()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                }
                Text("Equalizer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Switch(
                    checked = prefs.eqActive,
                    onCheckedChange = { on ->
                        if (on && prefs.bitPerfect) confirming = true else settings.update { it.copy(eqOn = on) }
                    },
                )
            }
            EqControls(prefs) { change -> settings.update(change) }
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
private fun EqControls(prefs: AudioPrefs, update: ((AudioPrefs) -> AudioPrefs) -> Unit) {
    val levels = Eq.BANDS.indices.map { prefs.eqLevels.getOrElse(it) { 0 } }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Eq.PRESETS.forEach { (name, preset) ->
            val wanted = preset.map { it * 100 }
            FilterChip(
                selected = levels == wanted,
                enabled = prefs.eqActive,
                onClick = { update { it.copy(eqLevels = wanted) } },
                label = { Text(name) },
            )
        }
    }
    Eq.BANDS.forEachIndexed { band, hz ->
        SliderRow(
            label = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz",
            value = levels[band],
            range = -Eq.LIMIT * 100..Eq.LIMIT * 100,
            text = { if (it == 0) "0 dB" else "%+d dB".format(it / 100) },
            enabled = prefs.eqActive,
        ) { level ->
            update { it.copy(eqLevels = levels.toMutableList().also { l -> l[band] = level }) }
        }
    }
    SliderRow("Bass", prefs.bass, 0..1000, { "${it / 10}%" }, prefs.eqActive) { bass -> update { it.copy(bass = bass) } }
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
