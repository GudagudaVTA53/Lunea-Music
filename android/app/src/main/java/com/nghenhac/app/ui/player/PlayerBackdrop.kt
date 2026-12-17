package com.nghenhac.app.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import com.nghenhac.app.data.settings.PlayerBackground
import com.nghenhac.app.data.settings.PlayerLook
import com.nghenhac.app.ui.common.rememberArtwork

/** Kiểu trình phát người dùng chọn trong Cài đặt. */
val LocalPlayerLook = staticCompositionLocalOf { PlayerLook() }

/** Nền của trình phát lớn. Luôn pha với màu nền giao diện để chữ vẫn rõ. */
@Composable
internal fun PlayerBackdrop(uri: String?, style: PlayerBackground) {
    val colors = MaterialTheme.colorScheme
    val art = if (style == PlayerBackground.THEME) null else rememberArtwork(uri, SAMPLE_PX)
    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (style == PlayerBackground.BLUR && art != null) {
            // Thu ảnh còn vài điểm rồi phóng to là thành ảnh mờ, nhẹ và chạy được trên mọi máy.
            val tiny = remember(art) { art.asAndroidBitmap().shrink(BLUR_PX).asImageBitmap() }
            Image(
                bitmap = tiny,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.62f)))
        } else {
            val target = remember(art) { art?.asAndroidBitmap()?.mainColor() }?.let { lerp(colors.background, it, 0.5f) }
            val top by animateColorAsState(target ?: colors.surfaceContainerHighest, label = "nền")
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, colors.background))))
        }
    }
}

/** Màu nổi nhất của ảnh bìa, null khi chưa có ảnh. */
@Composable
internal fun rememberCoverColor(uri: String?): Color? {
    val art = rememberArtwork(uri, SAMPLE_PX)
    return remember(art) { art?.asAndroidBitmap()?.mainColor() }
}

private fun Bitmap.shrink(px: Int): Bitmap {
    // Ảnh nằm trong bộ nhớ đồ họa thì phải chép ra mới đọc được.
    val readable = if (config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, false)
    return Bitmap.createScaledBitmap(readable, px, px, true)
}

/** Chia các điểm ảnh theo sắc màu, lấy nhóm đậm và đông nhất. */
private fun Bitmap.mainColor(): Color {
    val small = shrink(COLOR_PX)
    val pixels = IntArray(COLOR_PX * COLOR_PX)
    small.getPixels(pixels, 0, COLOR_PX, 0, 0, COLOR_PX, COLOR_PX)
    val weight = FloatArray(HUES)
    val sum = Array(HUES) { FloatArray(3) }
    val hsv = FloatArray(3)
    for (pixel in pixels) {
        android.graphics.Color.colorToHSV(pixel, hsv)
        // Điểm xám hoặc tối vẫn tính một chút, để ảnh đen trắng cũng ra màu.
        val w = 0.02f + hsv[1] * hsv[2]
        val bucket = (hsv[0] / 360f * HUES).toInt().coerceIn(0, HUES - 1)
        weight[bucket] += w
        sum[bucket][0] += w * android.graphics.Color.red(pixel)
        sum[bucket][1] += w * android.graphics.Color.green(pixel)
        sum[bucket][2] += w * android.graphics.Color.blue(pixel)
    }
    val best = weight.indices.maxBy { weight[it] }
    val (r, g, b) = sum[best].map { (it / weight[best] / 255f).coerceIn(0f, 1f) }
    return Color(r, g, b)
}

private const val SAMPLE_PX = 160
private const val BLUR_PX = 12
private const val COLOR_PX = 24
private const val HUES = 12
