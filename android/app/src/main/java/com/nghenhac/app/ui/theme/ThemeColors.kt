package com.nghenhac.app.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeTonalSpot
import com.nghenhac.app.data.settings.ThemeColor

/** Hình nền điện thoại chỉ cho lấy màu từ Android 12. */
val ThemeColor.isSupported: Boolean
    get() = this != ThemeColor.WALLPAPER || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Bảng màu của [color], null là dùng màu của kiểu giao diện. [cover] là màu ảnh bìa bài đang phát. */
@Composable
fun rememberThemeColors(color: ThemeColor, dark: Boolean, cover: Color? = null): ColorScheme? {
    if (color == ThemeColor.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        // Đổi hình nền thì hệ thống báo qua Configuration.
        val configuration = LocalConfiguration.current
        return remember(configuration, dark) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
    }
    val seed = if (color == ThemeColor.COVER) cover else color.seed?.let { Color(it) }
    return remember(seed, dark) { seed?.let { colorsFrom(it, dark) } }
}

/** Nền đen hẳn, hợp màn hình AMOLED. Các lớp nổi vẫn sáng hơn nền để nhìn ra. */
fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
)

/** Tính cả bảng màu từ một màu gốc theo công thức của Material. Màu gần như xám thì giữ xám. */
internal fun colorsFrom(seed: Color, dark: Boolean): ColorScheme {
    val hct = Hct.fromInt(seed.toArgb())
    val s = if (hct.chroma < GREY_CHROMA) SchemeMonochrome(hct, dark, 0.0) else SchemeTonalSpot(hct, dark, 0.0)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = Color(s.primary),
        onPrimary = Color(s.onPrimary),
        primaryContainer = Color(s.primaryContainer),
        onPrimaryContainer = Color(s.onPrimaryContainer),
        inversePrimary = Color(s.inversePrimary),
        secondary = Color(s.secondary),
        onSecondary = Color(s.onSecondary),
        secondaryContainer = Color(s.secondaryContainer),
        onSecondaryContainer = Color(s.onSecondaryContainer),
        tertiary = Color(s.tertiary),
        onTertiary = Color(s.onTertiary),
        tertiaryContainer = Color(s.tertiaryContainer),
        onTertiaryContainer = Color(s.onTertiaryContainer),
        background = Color(s.background),
        onBackground = Color(s.onBackground),
        surface = Color(s.surface),
        onSurface = Color(s.onSurface),
        surfaceVariant = Color(s.surfaceVariant),
        onSurfaceVariant = Color(s.onSurfaceVariant),
        surfaceTint = Color(s.primary),
        inverseSurface = Color(s.inverseSurface),
        inverseOnSurface = Color(s.inverseOnSurface),
        outline = Color(s.outline),
        outlineVariant = Color(s.outlineVariant),
        surfaceBright = Color(s.surfaceBright),
        surfaceDim = Color(s.surfaceDim),
        surfaceContainerLowest = Color(s.surfaceContainerLowest),
        surfaceContainerLow = Color(s.surfaceContainerLow),
        surfaceContainer = Color(s.surfaceContainer),
        surfaceContainerHigh = Color(s.surfaceContainerHigh),
        surfaceContainerHighest = Color(s.surfaceContainerHighest),
    )
}

private const val GREY_CHROMA = 5.0