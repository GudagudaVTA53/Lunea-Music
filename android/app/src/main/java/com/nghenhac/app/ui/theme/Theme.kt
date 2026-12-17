package com.nghenhac.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.nghenhac.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.data.settings.ThemeMode

// Màu nhấn riêng của app.
private val AccentDark = Color(0xFFB69DF8)
private val AccentLight = Color(0xFF6B4FBB)

private val DarkColors = darkColorScheme(
    primary = AccentDark,
    onPrimary = Color(0xFF1C1033),
    background = Color(0xFF121212),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFC7C7C7),
    surfaceContainerLow = Color(0xFF181818),
    surfaceContainer = Color(0xFF1F1F1F),
    surfaceContainerHigh = Color(0xFF282828),
    surfaceContainerHighest = Color(0xFF333333),
    secondaryContainer = Color(0xFF2A2A2A),
    onSecondaryContainer = Color(0xFFFFFFFF),
    outlineVariant = Color(0xFF3E3E3E),
)

private val LightColors = lightColorScheme(
    primary = AccentLight,
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF121212),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121212),
    onSurfaceVariant = Color(0xFF555555),
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerHigh = Color(0xFFE8E8E8),
    surfaceContainerHighest = Color(0xFFDDDDDD),
    secondaryContainer = Color(0xFFEDEDED),
    onSecondaryContainer = Color(0xFF121212),
    outlineVariant = Color(0xFFDADADA),
)

/*
 * Bảng màu của kiểu Tối giản: nền đen xám, nhấn xanh lá.
 * Khai báo đủ mọi màu, vì màu nào bỏ trống sẽ lấy màu tím mặc định của Material.
 */
private val MinimalDarkColors = darkColorScheme(
    primary = Color(0xFF1ED760),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF14532D),
    onPrimaryContainer = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF1AA34A),
    secondary = Color(0xFF1ED760),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF282828),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Color(0xFF1AA34A),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF14532D),
    onTertiaryContainer = Color(0xFFFFFFFF),
    background = Color(0xFF121212),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF282828),
    onSurfaceVariant = Color(0xFFB3B3B3),
    surfaceTint = Color(0xFF1ED760),
    inverseSurface = Color(0xFFFFFFFF),
    inverseOnSurface = Color(0xFF121212),
    outline = Color(0xFF727272),
    outlineVariant = Color(0xFF2A2A2A),
    surfaceBright = Color(0xFF2A2A2A),
    surfaceDim = Color(0xFF121212),
    surfaceContainerLowest = Color(0xFF0A0A0A),
    surfaceContainerLow = Color(0xFF181818),
    surfaceContainer = Color(0xFF181818),
    surfaceContainerHigh = Color(0xFF282828),
    surfaceContainerHighest = Color(0xFF333333),
)

private val MinimalLightColors = lightColorScheme(
    primary = Color(0xFF1AA34A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6F5E0),
    onPrimaryContainer = Color(0xFF121212),
    inversePrimary = Color(0xFF1ED760),
    secondary = Color(0xFF1AA34A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDEDED),
    onSecondaryContainer = Color(0xFF121212),
    tertiary = Color(0xFF1AA34A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD6F5E0),
    onTertiaryContainer = Color(0xFF121212),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF121212),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121212),
    surfaceVariant = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF6A6A6A),
    surfaceTint = Color(0xFF1AA34A),
    inverseSurface = Color(0xFF282828),
    inverseOnSurface = Color(0xFFFFFFFF),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFFDEDEDE),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE2E2E2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F6F6),
    surfaceContainer = Color(0xFFF6F6F6),
    surfaceContainerHigh = Color(0xFFEDEDED),
    surfaceContainerHighest = Color(0xFFE2E2E2),
)

/**
 * Be Vietnam Pro: font thiết kế cho tiếng Việt nên dấu không bị lệch, chồng.
 * Chữ Nhật, Trung, Hàn không có trong font này, Android tự lấy font hệ thống để hiện.
 * Giấy phép OFL, xem docs/giay-phep/be-vietnam-pro-OFL.txt.
 */
private val BeVietnamPro = FontFamily(
    Font(R.font.be_vietnam_pro_regular, FontWeight.Normal),
    Font(R.font.be_vietnam_pro_medium, FontWeight.Medium),
    Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold),
    Font(R.font.be_vietnam_pro_bold, FontWeight.Bold),
)

private val BaseTypography = Typography()

private fun TextStyle.app(weight: FontWeight? = null) =
    copy(fontFamily = BeVietnamPro, fontWeight = weight ?: fontWeight)

@OptIn(ExperimentalTextApi::class)
private fun nunito(weight: FontWeight, drawn: Int = weight.weight) =
    Font(R.font.nunito, weight, variationSettings = FontVariation.Settings(FontVariation.weight(drawn)))

internal val Nunito = FontFamily(
    nunito(FontWeight.Normal, 500),
    nunito(FontWeight.Medium, 600),
    nunito(FontWeight.SemiBold, 700),
    nunito(FontWeight.Bold, 800),
)

internal val RoundedKana = FontFamily(Font(R.font.m_plus_rounded, FontWeight.Bold))

private fun TextStyle.round() = copy(fontFamily = Nunito)

private fun Typography.round() = Typography(
    displayLarge.round(), displayMedium.round(), displaySmall.round(),
    headlineLarge.round(), headlineMedium.round(), headlineSmall.round(),
    titleLarge.round(), titleMedium.round(), titleSmall.round(),
    bodyLarge.round(), bodyMedium.round(), bodySmall.round(),
    labelLarge.round(), labelMedium.round(), labelSmall.round(),
)

/** Tiêu đề đậm, chữ thường vừa phải cho dễ đọc. */
private val AppTypography = Typography(
    displayLarge = BaseTypography.displayLarge.app(),
    displayMedium = BaseTypography.displayMedium.app(),
    displaySmall = BaseTypography.displaySmall.app(),
    headlineLarge = BaseTypography.headlineLarge.app(FontWeight.Bold),
    headlineMedium = BaseTypography.headlineMedium.app(FontWeight.Bold),
    headlineSmall = BaseTypography.headlineSmall.app(FontWeight.Bold),
    titleLarge = BaseTypography.titleLarge.app(FontWeight.Bold),
    titleMedium = BaseTypography.titleMedium.app(FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.app(FontWeight.SemiBold),
    bodyLarge = BaseTypography.bodyLarge.app(FontWeight.Medium),
    bodyMedium = BaseTypography.bodyMedium.app(),
    bodySmall = BaseTypography.bodySmall.app(),
    labelLarge = BaseTypography.labelLarge.app(FontWeight.SemiBold),
    labelMedium = BaseTypography.labelMedium.app(FontWeight.Medium),
    labelSmall = BaseTypography.labelSmall.app(FontWeight.Medium),
)

private val LuneaTypography = AppTypography.round()

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

/** Thông tin kiểu giao diện cho các màn hình dùng (nhân vật, hiệu ứng...). */
data class StyleEnvironment(
    val spec: StyleSpec,
    val effectsEnabled: Boolean,
    /** Hoạt cảnh Femme người dùng tự gán, theo [FemmeSlot.key]. Xem [femmeAnimationsFor]. */
    val femme: Map<String, String> = emptyMap(),
) {
    /** Có nhân vật hoạt hình. */
    val dances: Boolean get() = spec.hasCharacter

    fun animations(slot: FemmeSlot): List<FemmeAnimation> = femmeAnimationsFor(slot, femme)
}

val LocalStyle = staticCompositionLocalOf {
    StyleEnvironment(specFor(AppStyle.MINIMAL), effectsEnabled = false)
}

/** Màu riêng của kiểu giao diện. */
private fun styleColors(spec: StyleSpec, darkTheme: Boolean): ColorScheme {
    if (spec.isLunea) return if (darkTheme) YoruScheme else SakuraScheme
    val base = when {
        spec.style == AppStyle.MINIMAL -> if (darkTheme) MinimalDarkColors else MinimalLightColors
        darkTheme -> DarkColors
        else -> LightColors
    }
    return if (darkTheme) {
        base.copy(
            primary = spec.accentDark,
            background = spec.backgroundDark,
            surface = spec.backgroundDark,
            tertiary = spec.secondary,
        )
    } else {
        base.copy(
            primary = spec.accentLight,
            background = spec.backgroundLight,
            surface = spec.backgroundLight,
            tertiary = spec.secondary,
        )
    }
}

@Composable
fun LuneaTheme(
    darkTheme: Boolean,
    style: StyleEnvironment = StyleEnvironment(specFor(AppStyle.MINIMAL), false),
    /** Bảng màu người dùng chọn, null là màu của kiểu giao diện. */
    palette: ColorScheme? = null,
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val spec = style.spec
    val colors = (palette ?: styleColors(spec, darkTheme)).let { if (darkTheme && pureBlack) it.pureBlack() else it }
    val radius = spec.cornerRadiusDp.dp
    val typography = if (spec.isLunea) LuneaTypography else AppTypography
    val paint = remember(colors, darkTheme, spec.style, palette == null, pureBlack) {
        paintFor(colors, darkTheme, own = spec.isLunea && palette == null, black = darkTheme && pureBlack)
    }
    CompositionLocalProvider(LocalStyle provides style, LocalPaint provides paint) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography,
            shapes = Shapes(
                small = RoundedCornerShape(radius / 2),
                medium = RoundedCornerShape(radius),
                large = RoundedCornerShape(radius),
            ),
        ) {
            // Nền app trong suốt (để thấy hình nền) nên không có Surface nào đặt màu chữ.
            // Đặt ở đây để mọi chữ mặc định có màu rõ, không bị đen mờ trên nền tối.
            CompositionLocalProvider(
                LocalContentColor provides colors.onBackground,
                LocalTextStyle provides typography.bodyLarge,
                content = content,
            )
        }
    }
}
