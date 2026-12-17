package com.nghenhac.app.ui.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

@Composable
internal fun rememberSavingPower(): Boolean {
    val context = LocalContext.current
    val power = remember { context.getSystemService<PowerManager>() }
    var saving by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saving = power?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saving
}

@Composable
internal fun rememberMotion(): Boolean {
    val context = LocalContext.current
    val started by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val allowed = remember(started) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    return started.isAtLeast(Lifecycle.State.STARTED) && allowed && !rememberSavingPower()
}

@Composable
internal fun LuneaBackdrop(running: Boolean, ambient: Boolean, moon: Boolean) {
    val paint = LocalPaint.current
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val base = Brush.linearGradient(paint.backdrop, Offset(size.width * 0.35f, 0f), Offset(size.width * 0.65f, size.height))
            val reach = max(size.width, size.height) * 0.62f
            val glows = listOf(
                paint.topRight to Offset(size.width, 0f),
                paint.bottomLeft to Offset(0f, size.height),
                paint.topLeft to Offset(0f, 0f),
            ).filter { it.first.alpha > 0f }.map { (color, at) ->
                Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), at, reach)
            }
            onDrawBehind {
                drawRect(base)
                glows.forEach { drawRect(it) }
            }
        },
    ) {
        if (ambient) Ambient(night = paint.dark, running = running, moon = moon)
    }
}

@Composable
internal fun Ambient(night: Boolean, running: Boolean, moon: Boolean = false) {
    val paint = LocalPaint.current
    val density = LocalDensity.current.density
    val motion = rememberMotion() && running
    val clock = remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth.value
        val height = maxHeight.value
        val scene = remember(night, paint, width, height) {
            if (night) NightSky(width, height, density, paint) else FallingPetals(width, height, density, paint)
        }
        LaunchedEffect(scene, motion) {
            if (!motion) return@LaunchedEffect
            var last = withFrameNanos { it }
            while (true) {
                delay(FRAME_MS)
                val now = withFrameNanos { it }
                val step = ((now - last) / 1e9f).coerceAtMost(0.15f)
                last = now
                scene.move(clock.floatValue + step, step)
                clock.floatValue += step
            }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.ModulateAlpha)) {
            val time = clock.floatValue
            withTransform({ scale(density, density, Offset.Zero) }) { with(scene) { paint(time, moon) } }
        }
    }
}

private abstract class AmbientScene {
    abstract fun move(time: Float, step: Float)
    abstract fun DrawScope.paint(time: Float, moon: Boolean)
}

private fun between(a: Float, b: Float) = a + Random.nextFloat() * (b - a)

private fun sprite(width: Float, height: Float, density: Float, draw: DrawScope.() -> Unit): ImageBitmap {
    val image = ImageBitmap((width * density).roundToInt().coerceAtLeast(1), (height * density).roundToInt().coerceAtLeast(1))
    CanvasDrawScope().draw(
        Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat()),
    ) { withTransform({ scale(density, density, Offset.Zero) }) { draw() } }
    return image
}

private fun DrawScope.put(image: ImageBitmap, x: Float, y: Float, width: Float, height: Float, alpha: Float) {
    withTransform({
        translate(x, y)
        scale(width / image.width, height / image.height, Offset.Zero)
    }) { drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), alpha = alpha.coerceIn(0f, 1f)) }
}

private fun cloud(color: Color): ImageBitmap = sprite(CLOUD_W, CLOUD_H, 0.5f) {
    repeat(9) {
        val r = between(48f, 92f)
        val x = between(r, CLOUD_W - r)
        val y = 150f - sin(x / CLOUD_W * PI.toFloat()) * between(20f, 70f)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.5f), color.copy(alpha = 0f)), Offset(x, y), r), r, Offset(x, y))
    }
}

private class Drift(
    var x: Float,
    var y: Float,
    val size: Float,
    val speed: Float,
    val sway: Float,
    val alpha: Float,
    val phase: Float = between(0f, 6.3f),
    var turn: Float = between(0f, 6.3f),
    val spin: Float = between(-0.7f, 0.7f),
    val shape: Int = Random.nextInt(2),
)

private fun List<Drift>.sail(width: Float, step: Float) = forEach { c ->
    c.x += c.speed * step
    if (c.x > width + 40f) c.x = -CLOUD_W * c.size - 40f
}

private class FallingPetals(val w: Float, val h: Float, density: Float, colors: LuneaPaint) : AmbientScene() {
    private val petal = sprite(64f, 64f, min(density, 2f) * 0.5f) {
        withTransform({
            translate(32f, 58f)
            scale(2.5f, 2.5f, Offset.Zero)
        }) {
            drawPath(
                PathParser().parsePathString("M0 0C-7-6-8-15-3-20L0-17 3-20C8-15 7-6 0 0Z").toPath(),
                Brush.verticalGradient(listOf(colors.petal.copy(alpha = 0.55f), colors.petal), -20f, 0f),
            )
        }
    }
    private val shapes = List(2) { cloud(Color.White) }
    private val clouds = List(3) { Drift(between(-200f, w), between(-40f, h * 0.55f), between(0.6f, 1.1f), between(4f, 10f), 0f, between(0.45f, 0.85f)) }
    private val petals = List((w * h / 24000f).roundToInt().coerceIn(8, 22)) {
        Drift(between(0f, w), between(-h * 0.2f, h), between(12f, 22f), between(16f, 34f), between(14f, 36f), between(0.65f, 1f))
    }

    override fun move(time: Float, step: Float) {
        clouds.sail(w, step)
        petals.forEach { p ->
            p.y += p.speed * step
            p.x += (p.speed * 0.35f + cos(time * 0.8f + p.phase) * p.sway * 0.5f) * step
            p.turn += p.spin * step
            if (p.y > h + 30f) {
                p.y = -30f
                p.x = between(-w * 0.15f, w)
            }
            if (p.x > w + 30f) p.x = -30f
        }
    }

    override fun DrawScope.paint(time: Float, moon: Boolean) {
        clouds.forEach { put(shapes[it.shape], it.x, it.y, CLOUD_W * it.size, CLOUD_H * it.size, it.alpha) }
        petals.forEach { p ->
            withTransform({
                translate(p.x, p.y)
                rotate(p.turn * 57.3f, Offset.Zero)
                scale(cos(time * 0.9f + p.phase) * 0.45f + 0.55f, 1f, Offset.Zero)
            }) { put(petal, -p.size / 2, -p.size / 2, p.size, p.size, p.alpha) }
        }
    }
}

private class Star(val x: Float, val y: Float, val r: Float, val pace: Float, val phase: Float, val tint: Boolean)

private class NightSky(val w: Float, val h: Float, density: Float, val colors: LuneaPaint) : AmbientScene() {
    private val light = colors.moon
    private val disc = sprite(128f, 128f, min(density, 2f) * 0.6f) {
        drawCircle(light, 46f, Offset(64f, 64f))
        drawCircle(Color.Black, 40f, Offset(84f, 50f), blendMode = BlendMode.Clear)
    }
    private val halo = glow(210f, 0f to 0.34f, 0.25f to 0.14f, 1f to 0f)
    private val spark = glow(48f, 0f to 1f, 0.18f to 0.75f, 0.45f to 0.2f, 1f to 0f)
    private val mist = cloud(colors.accent)
    private val mists = List(2) { Drift(between(-300f, w), between(h * 0.45f, h * 0.8f), between(1f, 1.6f), between(3f, 7f), 0f, 0.17f) }
    private val stars = List((w * h / 6500f).roundToInt().coerceIn(24, 64)) {
        Star(between(0f, w), between(0f, 1f).pow(1.06f) * h * 0.8f, between(0.5f, 1.5f), between(0.4f, 1.5f), between(0f, 6.3f), Random.nextFloat() < 0.3f)
    }
    private val flies = List(8) {
        Drift(between(0f, w), between(h * 0.35f, h), between(12f, 24f), between(6f, 15f), between(14f, 36f), between(0.5f, 1f), spin = between(0.5f, 1.1f))
    }
    private var nextFall = between(6f, 16f)
    private var fallAt = -1f
    private var fallX = 0f
    private var fallY = 0f

    private fun glow(size: Float, vararg stops: Pair<Float, Float>) = sprite(size, size, 1f) {
        drawRect(
            Brush.radialGradient(*stops.map { (at, alpha) -> at to light.copy(alpha = alpha) }.toTypedArray(), center = Offset(size / 2, size / 2), radius = size / 2),
        )
    }

    override fun move(time: Float, step: Float) {
        mists.sail(w, step)
        flies.forEach { f ->
            f.y -= f.speed * step * 0.6f
            f.x += cos(time * 0.45f + f.phase) * f.sway * step * 0.6f
            if (f.y < h * 0.2f) {
                f.y = h + 20f
                f.x = between(0f, w)
            }
        }
        if (fallAt < 0f && time > nextFall) {
            fallAt = time
            fallX = between(w * 0.3f, w * 0.95f)
            fallY = between(0f, h * 0.25f)
        } else if (fallAt >= 0f && time - fallAt > FALL_S) {
            fallAt = -1f
            nextFall = time + between(14f, 34f)
        }
    }

    override fun DrawScope.paint(time: Float, moon: Boolean) {
        if (moon) {
            val x = w * 0.6f
            val y = 64f + sin(time * 0.12f) * 4f
            put(halo, x - 105f, y - 105f, 210f, 210f, 0.85f + sin(time * 0.5f) * 0.15f)
            put(disc, x - 28f, y - 28f, 56f, 56f, 0.8f)
        }
        mists.forEach { put(mist, it.x, it.y, CLOUD_W * it.size, CLOUD_H * it.size, it.alpha) }
        stars.forEach { s ->
            drawCircle(
                if (s.tint) colors.accent else STAR, s.r, Offset(s.x, s.y),
                alpha = 0.25f + 0.6f * (0.5f + 0.5f * sin(time * s.pace + s.phase)),
            )
        }
        flies.forEach { f ->
            val edge = min(1f, (f.y - h * 0.2f) / (h * 0.2f))
            put(spark, f.x - f.size / 2, f.y - f.size / 2, f.size, f.size, f.alpha * edge * (0.35f + 0.65f * max(0f, sin(time * f.spin + f.turn))))
        }
        if (fallAt >= 0f) {
            val t = ((time - fallAt) / FALL_S).coerceIn(0f, 1f)
            val head = Offset(fallX - t * 200f, fallY + t * 92f)
            val tail = head + Offset(80f, -37f)
            drawLine(
                Brush.linearGradient(listOf(STAR, STAR.copy(alpha = 0f)), head, tail), head, tail, 1.6f, StrokeCap.Round,
                alpha = sin(t * PI.toFloat()) * 0.8f,
            )
        }
    }
}

private val STAR = Color(0xFFFFF8EC)
private const val CLOUD_W = 520f
private const val CLOUD_H = 220f
private const val FALL_S = 0.9f
private const val FRAME_MS = 58L
