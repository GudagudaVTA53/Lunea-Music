package com.nghenhac.app.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nghenhac.app.appContainer

@Composable
internal fun rememberWave(mediaId: String?): FloatArray? {
    val waves = LocalContext.current.appContainer.waves
    val id = if (LocalPlayerLook.current.wave) mediaId?.toLongOrNull() else null
    var bars by remember(id) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(id) { if (id != null) bars = waves.get(id) }
    return bars
}

@Composable
internal fun SeekArea(
    state: PlayerUiState,
    height: Dp,
    onSeek: (Long) -> Unit,
    time: @Composable (Float) -> Unit,
    draw: DrawScope.(Float) -> Unit,
) {
    var drag by remember(state.currentMediaId) { mutableStateOf<Float?>(null) }
    val at = drag ?: state.fraction
    val seek by rememberUpdatedState { fraction: Float ->
        if (state.durationMs > 0) onSeek((fraction.coerceIn(0f, 1f) * state.durationMs).toLong())
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = "Tua"
                progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
                setProgress { seek(it); true }
            }
            .pointerInput(Unit) { detectTapGestures { seek(it.x / size.width) } }
            .pointerInput(state.currentMediaId) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { f -> seek(f) }; drag = null },
                    onDragCancel = { drag = null },
                ) { change, _ ->
                    change.consume()
                    drag = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
    ) { draw(at) }
    time(at)
}

@Composable
internal fun rememberWaveGrowth(bars: FloatArray?): Float {
    val growth by animateFloatAsState(if (bars == null) 0f else 1f, tween(if (bars == null) 0 else 450), label = "wave")
    return growth
}

internal fun DrawScope.waveBars(bars: FloatArray, at: Float, growth: Float, played: Brush, rest: Color) {
    val step = 5.dp.toPx()
    val wide = 2.5.dp.toPx()
    val count = (size.width / step).toInt().coerceAtLeast(1)
    val head = at * count
    for (i in 0 until count) {
        val place = i.toFloat() / count * bars.size
        val left = place.toInt().coerceAtMost(bars.lastIndex)
        val right = (left + 1).coerceAtMost(bars.lastIndex)
        val level = bars[left] + (bars[right] - bars[left]) * (place - left)
        val h = (size.height * level * growth).coerceAtLeast(wide)
        val corner = Offset(i * step + (step - wide) / 2, (size.height - h) / 2)
        if (i < head) drawRoundRect(played, corner, Size(wide, h), CornerRadius(wide / 2))
        else drawRoundRect(rest, corner, Size(wide, h), CornerRadius(wide / 2))
    }
}
