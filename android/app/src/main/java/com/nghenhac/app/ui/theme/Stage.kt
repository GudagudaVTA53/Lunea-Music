package com.nghenhac.app.ui.theme

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Một chuỗi khung hình. [durationsMs] cùng độ dài với [frames]. */
data class FrameAnimation(val frames: List<Int>, val durationsMs: List<Int>)

/** Một khung đang hiện. [centerX]: giữa người Femme nằm ở đâu theo chiều ngang. */
internal class Shot(val image: ImageBitmap, val centerX: Float)

/**
 * Nơi Femme diễn. Đổi hoạt cảnh thì mờ chuyển rất ngắn, hình cũ ở lại tới khi hình mới sẵn sàng nên không chớp.
 * Khung kế tiếp được giải mã ở luồng nền trong lúc khung hiện tại đang hiện,
 * nên hoạt cảnh dài cả trăm khung cũng không phải nằm hết trong bộ nhớ.
 */
internal class Stage(private val resources: Resources, private val small: Boolean) {
    var current by mutableStateOf<Shot?>(null)
        private set
    var previous by mutableStateOf<Shot?>(null)
    var fade by mutableFloatStateOf(1f)

    /** Tăng mỗi lần đổi hoạt cảnh, để [StageCanvas] chạy chuyển mờ. */
    var changes by mutableIntStateOf(0)
        private set
    private var playing: FemmeAnimation? = null

    fun clear() = change(null, null)

    suspend fun showStill(animation: FemmeAnimation) {
        show(animation, decodeFrame(resources, load(animation).frames.first()))
    }

    /** Diễn một lượt rồi giữ khung cuối. Động tác quá ngắn thì giữ thêm cho kịp nhìn. */
    suspend fun playOnce(animation: FemmeAnimation) {
        val frames = load(animation)
        play(animation, frames, loops = 1, speed = 1f)
        delay((MIN_ONE_SHOT_MS - frames.durationsMs.sum()).coerceAtLeast(0).toLong())
    }

    /** Lặp tới khi bị hủy. */
    suspend fun loop(animation: FemmeAnimation) {
        val frames = load(animation)
        if (frames.frames.size == 1) {
            showStill(animation)
            awaitCancellation()
        }
        while (true) play(animation, frames, loops = LOOPS_PER_ROUND, speed = 1f)
    }

    suspend fun play(animation: FemmeAnimation, source: FrameAnimation, loops: Int, speed: Float) {
        val (frames, durations) = source
        val steps = frames.size * loops
        show(animation, decodeFrame(resources, frames[0]))
        for (step in 0 until steps) {
            val started = SystemClock.uptimeMillis()
            val next = if (step + 1 < steps) decodeFrame(resources, frames[(step + 1) % frames.size]) else null
            val length = (durations[step % frames.size] / speed).toLong()
            delay((length - (SystemClock.uptimeMillis() - started)).coerceAtLeast(1))
            if (next != null) show(animation, next)
        }
    }

    suspend fun loadDance(animation: FemmeAnimation): FrameAnimation =
        withContext(Dispatchers.IO) { animation.loadForDance(resources, small) }

    private suspend fun load(animation: FemmeAnimation): FrameAnimation =
        withContext(Dispatchers.IO) { animation.load(resources, small) }

    private fun show(animation: FemmeAnimation, image: ImageBitmap) {
        val shot = Shot(image, animation.centerX)
        if (animation === playing) current = shot else change(animation, shot)
    }

    private fun change(animation: FemmeAnimation?, shot: Shot?) {
        playing = animation
        if (current == null && shot == null) return
        previous = current
        current = shot
        fade = 0f
        changes++
    }
}

/**
 * Vẽ [stage]. [fit]: thu gọn vừa khung. Không [fit]: cao bằng khung, người đứng giữa,
 * để các hoạt cảnh rộng hẹp khác nhau nối vào nhau mà người không bị xê dịch.
 */
@Composable
internal fun StageCanvas(stage: Stage, fit: Boolean, modifier: Modifier = Modifier) {
    LaunchedEffect(stage, stage.changes) {
        if (stage.changes == 0) return@LaunchedEffect
        Animatable(0f).animateTo(1f, tween(FADE_MS, easing = LinearEasing)) { stage.fade = value }
        stage.previous = null
    }
    Canvas(modifier) {
        val fade = stage.fade
        // Hình mới hiện đủ rồi hình cũ mới tan, giữa chừng không bị trong suốt.
        val old = if (stage.current == null) 1 - fade else (2 - 2 * fade).coerceAtMost(1f)
        stage.previous?.let { draw(it, fit, old) }
        stage.current?.let { draw(it, fit, (2 * fade).coerceAtMost(1f)) }
    }
}

private fun DrawScope.draw(shot: Shot, fit: Boolean, alpha: Float) {
    val image = shot.image
    val byHeight = size.height / image.height
    val scale = if (fit) min(byHeight, size.width / image.width) else byHeight
    val width = image.width * scale
    val height = image.height * scale
    val left = if (fit) (size.width - width) / 2 else size.width / 2 - width * shot.centerX
    val top = if (fit) (size.height - height) / 2 else 0f
    drawImage(
        image = image,
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(width.roundToInt(), height.roundToInt()),
        alpha = alpha.coerceIn(0f, 1f),
    )
}

private const val MIN_ONE_SHOT_MS = 800
private const val LOOPS_PER_ROUND = 8
private const val FADE_MS = 130

/** Bộ nhớ đệm khung hình dùng chung, giới hạn khoảng 24 MB. */
private val frameCache = object : LruCache<Int, ImageBitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: Int, value: ImageBitmap) = value.width * value.height * 4
}

private suspend fun decodeFrame(resources: Resources, @DrawableRes id: Int): ImageBitmap =
    frameCache.get(id) ?: withContext(Dispatchers.IO) {
        BitmapFactory.decodeResource(resources, id).asImageBitmap().also { frameCache.put(id, it) }
    }
