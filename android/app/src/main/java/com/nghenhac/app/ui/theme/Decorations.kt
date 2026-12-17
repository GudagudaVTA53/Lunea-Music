package com.nghenhac.app.ui.theme

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.withFrameMillis
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Nền của app: màu nền, thêm dải màu nhân vật và ký tự bay lơ lửng nếu là kiểu vui nhộn.
 */
@Composable
fun StyledBackground(modifier: Modifier = Modifier, running: Boolean = true, moon: Boolean = true) {
    val env = LocalStyle.current
    if (env.spec.isLunea) {
        LuneaBackdrop(running, ambient = env.effectsEnabled, moon)
        return
    }
    val colors = MaterialTheme.colorScheme
    Box(modifier.fillMaxSize().background(colors.background)) {
        if (env.spec.isPlayful) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to colors.primary.copy(alpha = 0.22f),
                        0.45f to colors.tertiary.copy(alpha = 0.06f),
                        1f to Color.Transparent,
                    ),
                ),
            )
            if (env.effectsEnabled && env.spec.particles.isNotEmpty()) {
                FloatingParticles(
                    running = running && rememberMotion(),
                    glyphs = env.spec.particles,
                    colors = listOf(colors.primary, colors.tertiary),
                )
            }
        }
    }
}

private class Particle(
    val x: Float,
    val speed: Float,
    val phase: Float,
    val swayAmount: Float,
    val alpha: Float,
    val layout: TextLayoutResult,
    val color: Color,
)

/** Các ký tự (♪, ♥, ❄...) trôi chậm từ dưới lên. Chỉ vẽ lại, không dựng lại giao diện mỗi khung hình. */
@Composable
private fun FloatingParticles(running: Boolean, glyphs: List<String>, colors: List<Color>) {
    val measurer = rememberTextMeasurer()
    val particles = remember(glyphs, colors) {
        val random = Random(42)
        List(PARTICLE_COUNT) {
            Particle(
                x = random.nextFloat(),
                speed = 0.015f + random.nextFloat() * 0.03f,
                phase = random.nextFloat(),
                swayAmount = 10f + random.nextFloat() * 24f,
                alpha = 0.15f + random.nextFloat() * 0.3f,
                layout = measurer.measure(
                    text = glyphs[random.nextInt(glyphs.size)],
                    style = TextStyle(fontSize = (12 + random.nextInt(18)).sp),
                ),
                color = colors[random.nextInt(colors.size)],
            )
        }
    }
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val start = withFrameMillis { it } - (seconds.floatValue * 1000).toLong()
        while (true) {
            delay(50)
            withFrameMillis { seconds.floatValue = (it - start) / 1000f }
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        val t = seconds.floatValue
        particles.forEach { p ->
            val progress = (p.phase + t * p.speed) % 1f
            val y = size.height * (1.05f - progress * 1.1f)
            val x = size.width * p.x + sin((t + p.phase * 10f) * 0.8f) * p.swayAmount
            // Mờ dần ở hai đầu cho mềm mắt.
            val fade = (minOf(progress, 1f - progress) * 5f).coerceIn(0f, 1f)
            drawText(
                textLayoutResult = p.layout,
                color = p.color,
                topLeft = Offset(x, y),
                alpha = p.alpha * fade,
            )
        }
    }
}

private const val PARTICLE_COUNT = 18
