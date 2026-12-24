package com.nghenhac.app.ui.audio

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.settings.SpatialMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundSheet(onDismiss: () -> Unit, onEqualizer: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            SoundControls()
            OutlinedButton(onClick = onEqualizer, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Equalizer") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SoundControls() {
    val settings = LocalContext.current.appContainer.audioSettings
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val open = !prefs.bitPerfect
    QuickResponse()

    if (!open) {
        Text(
            "Bit-perfect đang bật nên các mục này nghỉ",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }

    Heading("Tốc độ", "${speedText(prefs.speedActive)}×", open && prefs.speed != 1f) { settings.update { it.copy(speed = 1f) } }
    Slider(
        value = prefs.speedActive,
        onValueChange = { raw ->
            val next = (raw * 20).roundToInt() / 20f
            if (next != prefs.speed) settings.update { it.copy(speed = next) }
        },
        valueRange = 0.5f..2f,
        enabled = open,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SPEEDS.forEach { speed ->
            FilterChip(
                selected = prefs.speedActive == speed,
                enabled = open,
                onClick = { settings.update { it.copy(speed = speed) } },
                label = { Text(speedText(speed)) },
            )
        }
    }

    val tone = if (open) prefs.semitones else 0
    Heading("Pitch", if (tone == 0) "Gốc" else "%+d".format(tone), tone != 0) { settings.update { it.copy(semitones = 0) } }
    Slider(
        value = tone.toFloat(),
        onValueChange = { raw ->
            val next = raw.roundToInt()
            if (next != prefs.semitones) settings.update { it.copy(semitones = next) }
        },
        valueRange = -12f..12f,
        enabled = open,
    )

    val system = LocalContext.current.appContainer.systemSpatial
    val ready by system.ready.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { system.refresh() }
    Heading("Panoramic Sound")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpatialMode.entries.forEach { mode ->
            FilterChip(
                selected = prefs.spatialActive == mode && !prefs.systemSpatialActive,
                enabled = open,
                onClick = { settings.update { it.copy(spatial = mode, systemSpatial = false) } },
                label = { Text(mode.label) },
            )
        }
        if (ready || prefs.systemSpatial) {
            FilterChip(
                selected = prefs.systemSpatialActive,
                enabled = open,
                onClick = { settings.update { it.copy(systemSpatial = true) } },
                label = { Text("Spatial của máy") },
            )
        }
    }
    if (prefs.spatialActive != SpatialMode.OFF || prefs.systemSpatialActive) {
        Heading("Độ rộng", "${prefs.spatialDepth}%")
        Slider(
            value = prefs.spatialDepth.toFloat(),
            onValueChange = { raw ->
                val next = (raw / 5).roundToInt() * 5
                if (next != prefs.spatialDepth) settings.update { it.copy(spatialDepth = next) }
            },
            valueRange = 10f..100f,
        )
        val container = LocalContext.current.appContainer
        val best by container.autoSpatial.mode.collectAsStateWithLifecycle()
        val running by container.audioState.spatial.collectAsStateWithLifecycle()
        val output by container.audioState.output.collectAsStateWithLifecycle()
        Text(
            when {
                prefs.systemSpatialActive -> if (ready) "App gửi nhạc 5.1, máy tự dựng âm vòm" else "Tai nghe đang nối chưa dùng được Spatial của máy"
                output != null && running != SpatialMode.OFF -> "Đang chạy ${running.label}"
                prefs.spatialActive == SpatialMode.AUTO -> "Auto chọn ${best.label} cho thiết bị này"
                else -> "Phát nhạc để nghe thử"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    SmartSoundRows()
    val curve by LocalContext.current.appContainer.phoneTuner.state.collectAsStateWithLifecycle()
    val changed = prefs.spatialActive != SpatialMode.OFF || prefs.smartActive || prefs.levelerActive || prefs.punchActive || prefs.eqActive || curve.curve != null
    if (open && changed && !prefs.systemSpatialActive) Compare(LocalContext.current.appContainer.audioState.original)
    if (open) SystemEffect { settings.update { it.copy(spatial = SpatialMode.OFF, systemSpatial = false, smartEq = false, leveler = false, punch = false) } }

    Heading("Crossfade", if (prefs.crossfadeActive == 0) "Tắt" else "${prefs.crossfadeActive} giây")
    Slider(
        value = prefs.crossfadeActive.toFloat(),
        onValueChange = { raw ->
            val next = raw.roundToInt()
            if (next != prefs.crossfadeSeconds) settings.update { it.copy(crossfadeSeconds = next) }
        },
        valueRange = 0f..12f,
        enabled = open,
    )
}

/** Còn mở mục chỉnh âm thanh thì bấm gì nghe thấy ngay. */
@Composable
internal fun QuickResponse() {
    val state = LocalContext.current.appContainer.audioState
    LifecycleResumeEffect(state) {
        state.tuning(true)
        onPauseOrDispose { state.tuning(false) }
    }
}

/** Giữ để nghe tiếng gốc ở cùng âm lượng, thả ra là có lại các hiệu ứng. */
@Composable
private fun Compare(original: MutableStateFlow<Boolean>) {
    val touch = remember { MutableInteractionSource() }
    val held by touch.collectIsPressedAsState()
    LaunchedEffect(held) { original.value = held }
    DisposableEffect(Unit) { onDispose { original.value = false } }
    FilledTonalButton(onClick = {}, interactionSource = touch, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(if (held) "Đang nghe tiếng gốc" else "Giữ để so với tiếng gốc")
    }
}

/** Nhường cho hiệu ứng có sẵn của máy (Dolby Atmos...): tắt của app rồi mở bảng của máy. */
@Composable
private fun SystemEffect(onUse: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    TextButton(
        onClick = {
            onUse()
            val panel = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, context.appContainer.audioState.session)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            runCatching { launcher.launch(panel) }
                .recoverCatching { launcher.launch(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Tắt của app, dùng hiệu ứng của máy") }
}

@Composable
private fun Heading(title: String, value: String? = null, changed: Boolean = false, onReset: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (changed) TextButton(onClick = onReset) { Text("Về gốc") }
        if (value != null) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun speedText(speed: Float): String = "%.2f".format(speed).trimEnd('0').trimEnd('.', ',')

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
