package com.nghenhac.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import com.nghenhac.app.data.sorting.Mood
import com.nghenhac.app.data.sorting.Situation

internal val SakuraScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF7A63B0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCCDF1),
    onPrimaryContainer = Color(0xFF39334D),
    inversePrimary = Color(0xFFBDA6F2),
    secondary = Color(0xFF8B78B8),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCCDF1),
    onSecondaryContainer = Color(0xFF39334D),
    tertiary = Color(0xFFE27AA9),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFBD5E3),
    onTertiaryContainer = Color(0xFF6E2C4C),
    background = Color(0xFFF4E7F8),
    onBackground = Color(0xFF39334D),
    surface = Color(0xFFF4E7F8),
    onSurface = Color(0xFF39334D),
    surfaceVariant = Color(0xFFE6DAF3),
    onSurfaceVariant = Color(0xFF6E6091),
    surfaceTint = Color(0xFF7A63B0),
    inverseSurface = Color(0xFF39334D),
    inverseOnSurface = Color(0xFFFBF5FC),
    outline = Color(0xFFA99BC6),
    outlineVariant = Color(0xFFDDD2EC),
    surfaceBright = Color(0xFFFFF9FC),
    surfaceDim = Color(0xFFE6DAF3),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFF9FC),
    surfaceContainer = Color(0xFFFCF5FB),
    surfaceContainerHigh = Color(0xFFFBF5FC),
    surfaceContainerHighest = Color(0xFFE6DAF3),
)

internal val YoruScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFBDA6F2),
    onPrimary = Color(0xFF211D30),
    primaryContainer = Color(0xFF4F4370),
    onPrimaryContainer = Color(0xFFF6EEF9),
    inversePrimary = Color(0xFF7A63B0),
    secondary = Color(0xFFBDA6F2),
    onSecondary = Color(0xFF211D30),
    secondaryContainer = Color(0xFF4F4370),
    onSecondaryContainer = Color(0xFFF6EEF9),
    tertiary = Color(0xFFECAACB),
    onTertiary = Color(0xFF3A1F30),
    tertiaryContainer = Color(0xFF553249),
    onTertiaryContainer = Color(0xFFFFC4D8),
    background = Color(0xFF241F36),
    onBackground = Color(0xFFF6EEF9),
    surface = Color(0xFF241F36),
    onSurface = Color(0xFFF6EEF9),
    surfaceVariant = Color(0xFF493D5A),
    onSurfaceVariant = Color(0xFFB3A7C6),
    surfaceTint = Color(0xFFBDA6F2),
    inverseSurface = Color(0xFFF6EEF9),
    inverseOnSurface = Color(0xFF241F36),
    outline = Color(0xFF7D7196),
    outlineVariant = Color(0xFF453B5C),
    surfaceBright = Color(0xFF493D5A),
    surfaceDim = Color(0xFF211D30),
    surfaceContainerLowest = Color(0xFF1C182A),
    surfaceContainerLow = Color(0xFF302941),
    surfaceContainer = Color(0xFF342C48),
    surfaceContainerHigh = Color(0xFF3A3150),
    surfaceContainerHighest = Color(0xFF493D5A),
)

internal class LuneaPaint(
    val dark: Boolean,
    val backdrop: List<Color>,
    val topRight: Color,
    val bottomLeft: Color,
    val topLeft: Color,
    val panel: Color,
    val solid: Color,
    val select: Color,
    val title: Color,
    val pink: Color,
    val fill: List<Color>,
    val onFill: Color,
    val empty: List<Color>,
    val moon: Color,
    val petal: Color,
    val accent: Color,
    val waves: List<Color>,
    val tint: Color? = null,
) {
    val fillBrush: Brush get() = Brush.linearGradient(fill)

    fun sky(period: Period): Sky {
        val sky = skyOf(period, dark)
        return if (tint == null) sky else sky.tinted(tint)
    }
}

private val SakuraPaint = LuneaPaint(
    dark = false,
    backdrop = listOf(Color(0xFFE9DFF7), Color(0xFFF4E7F8)),
    topRight = Color(0xFFFBDCEA),
    bottomLeft = Color(0xFFF9DBE8),
    topLeft = Color(0xFFD9C9F4),
    panel = Color.White.copy(alpha = 0.6f),
    solid = Color(0xFFFFF9FC),
    select = Color(0x338B78B8),
    title = Color(0xFF514087),
    pink = Color(0xFFE27AA9),
    fill = listOf(Color(0xFF9A86CB), Color(0xFF7459AB)),
    onFill = Color.White,
    empty = listOf(Color(0xFFF6C1D7), Color(0xFFCDBCF1)),
    moon = Color(0xFFF7CF9A),
    petal = Color(0xFFF9B6D2),
    accent = Color(0xFF8B78B8),
    waves = listOf(Color(0xFF8F78C6), Color(0xFFC9A6E0)),
)

private val YoruPaint = LuneaPaint(
    dark = true,
    backdrop = listOf(Color(0xFF211D30), Color(0xFF282240)),
    topRight = Color(0xFF4A3560),
    bottomLeft = Color(0xFF3A3263),
    topLeft = Color.Transparent,
    panel = Color(0xFF302941).copy(alpha = 0.66f),
    solid = Color(0xFF302941),
    select = Color(0x33BDA6F2),
    title = Color(0xFFF6EEF9),
    pink = Color(0xFFECAACB),
    fill = listOf(Color(0xFFCBB8F7), Color(0xFFA98FE8)),
    onFill = Color(0xFF211D30),
    empty = listOf(Color(0xFF493D5A), Color(0xFF6A5A96)),
    moon = Color(0xFFFFF0D8),
    petal = Color(0xFFECAACB),
    accent = Color(0xFFBDA6F2),
    waves = listOf(Color(0xFFBDA6F2), Color(0xFFECAACB)),
)

internal fun paintFor(scheme: ColorScheme, dark: Boolean, own: Boolean, black: Boolean): LuneaPaint {
    val base = if (dark) YoruPaint else SakuraPaint
    if (own && !black) return base
    if (own) {
        return LuneaPaint(
            dark = true,
            backdrop = listOf(Color.Black, Color.Black),
            topRight = Color.Transparent,
            bottomLeft = Color.Transparent,
            topLeft = Color.Transparent,
            panel = Color(0xFF15121E),
            solid = Color(0xFF15121E),
            select = base.select,
            title = base.title,
            pink = base.pink,
            fill = base.fill,
            onFill = base.onFill,
            empty = base.empty,
            moon = base.moon,
            petal = base.petal,
            accent = base.accent,
            waves = base.waves,
        )
    }
    val ground = scheme.background
    return LuneaPaint(
        dark = dark,
        backdrop = listOf(ground, ground),
        topRight = if (black) Color.Transparent else scheme.primary.copy(alpha = 0.2f).compositeOver(ground),
        bottomLeft = if (black) Color.Transparent else scheme.tertiary.copy(alpha = 0.14f).compositeOver(ground),
        topLeft = Color.Transparent,
        panel = scheme.surfaceContainer.copy(alpha = 0.8f),
        solid = scheme.surfaceContainer,
        select = scheme.primary.copy(alpha = 0.2f),
        title = scheme.onSurface,
        pink = scheme.tertiary,
        fill = listOf(scheme.primary, scheme.primary),
        onFill = scheme.onPrimary,
        empty = listOf(scheme.primaryContainer, scheme.tertiaryContainer),
        moon = base.moon,
        petal = lerp(base.petal, scheme.primary, 0.3f),
        accent = scheme.primary,
        waves = listOf(scheme.primary, scheme.tertiary),
        tint = scheme.primary,
    )
}

internal val LocalPaint = staticCompositionLocalOf { YoruPaint }

@Composable
internal fun corner(plain: Dp, round: Dp): Dp = if (LocalStyle.current.spec.isLunea) round else plain

internal enum class Period { DAWN, DAY, DUSK, NIGHT }

internal fun periodOf(hour: Int): Period = when (hour) {
    in 5..9 -> Period.DAWN
    in 10..15 -> Period.DAY
    in 16..18 -> Period.DUSK
    else -> Period.NIGHT
}

internal class Sky(
    val top: Color,
    val bottom: Color,
    val orb: Color,
    val far: Color,
    val snow: Color,
    val mid: Color,
    val near: Color,
    val water: Color,
    val branch: Color,
    val flower: Color,
    val gate: Color,
    val moon: Color,
    val orbDrop: Float,
    val stars: Float,
) {
    fun tinted(color: Color): Sky {
        fun mix(c: Color) = lerp(c, color, 0.3f)
        return Sky(
            mix(top), mix(bottom), orb, mix(far), snow, mix(mid), mix(near), mix(water), branch, mix(flower), gate, moon, orbDrop, stars,
        )
    }
}

private fun skyOf(period: Period, dark: Boolean): Sky {
    val drop = when (period) {
        Period.DAWN -> 34f
        Period.DAY -> -14f
        Period.DUSK -> 58f
        Period.NIGHT -> 0f
    }
    val stars = if (period == Period.DAY || period == Period.DAWN) 0f else if (dark) 0.9f else 0.5f
    val cream = Color(0xFFFFF0D8)
    if (dark) {
        val (top, bottom) = when (period) {
            Period.DAWN -> Color(0xFF2C2854) to Color(0xFF93749F)
            Period.DAY -> Color(0xFF2D3563) to Color(0xFF7A78AD)
            Period.DUSK -> Color(0xFF2C2150) to Color(0xFFA5647F)
            Period.NIGHT -> Color(0xFF1B1836) to Color(0xFF6A5597)
        }
        return Sky(
            top, bottom, cream, Color(0xFF594A8C), Color(0xFFBDA6F2), Color(0xFF3A3163), Color(0xFF221D3B), Color(0xFF40366C),
            Color(0xFF1B162C), Color(0xFFECAACB), Color(0xFF17132A), cream, drop, stars,
        )
    }
    fun light(top: Long, bottom: Long, orb: Long, far: Long, mid: Long, near: Long, water: Long, gate: Long = 0xFF8A4A7E) = Sky(
        Color(top), Color(bottom), Color(orb), Color(far), Color(0xFFFFF9FC), Color(mid), Color(near), Color(water),
        Color(0xFF5A4376), Color(0xFFF9B6D2), Color(gate), cream, drop, stars,
    )
    return when (period) {
        Period.DAWN -> light(0xFFA9A4E6, 0xFFFFDCD0, 0xFFFFF4DC, 0xFFB3A4E4, 0xFF8B7BC4, 0xFF54458C, 0xFFC3AEE4)
        Period.DAY -> light(0xFF9CC3EE, 0xFFF4E4F6, 0xFFFFF8E0, 0xFFA7AEE6, 0xFF8290CC, 0xFF5A5F9E, 0xFFA9C4EA)
        Period.DUSK -> light(0xFF8A6CC0, 0xFFFFB9A6, 0xFFFFDFAE, 0xFFA27FC8, 0xFF77529C, 0xFF54386F, 0xFFD295B8)
        Period.NIGHT -> light(0xFF4D4A96, 0xFFC79BD0, 0xFFFFF0D8, 0xFF7D70C0, 0xFF594A98, 0xFF3F3574, 0xFF8272C0, 0xFF5D366E)
    }
}

internal enum class Feel(val mood: Mood?, val situation: Situation?) {
    HAPPY(Mood.HAPPY, null),
    CHILL(null, Situation.CHILL),
    HYPE(null, Situation.HYPE),
    SAD(Mood.SAD, null),
    SLEEP(null, Situation.SLEEP);

    val label: String get() = mood?.label ?: situation?.label.orEmpty()

    fun colors(dark: Boolean): Pair<Color, Color> = when (this) {
        HAPPY -> if (dark) Color(0xFF4E4339) to Color(0xFFFFE4B8) else Color(0xFFFFECCB) to Color(0xFF75501C)
        CHILL -> if (dark) Color(0xFF2F4A4B) to Color(0xFFB9ECDD) else Color(0xFFCDEBE1) to Color(0xFF27594A)
        HYPE -> if (dark) Color(0xFF553249) to Color(0xFFFFC4D8) else Color(0xFFFBCBD9) to Color(0xFF7E2C4C)
        SAD -> if (dark) Color(0xFF333D61) to Color(0xFFC9D6FF) else Color(0xFFD3DCF7) to Color(0xFF374A80)
        SLEEP -> if (dark) Color(0xFF43356A) to Color(0xFFDCCDFF) else Color(0xFFDCCDF6) to Color(0xFF4D3A83)
    }
}

internal fun feelOrder(period: Period): List<Feel> = when (period) {
    Period.DAWN -> listOf(Feel.HAPPY, Feel.HYPE, Feel.CHILL, Feel.SAD, Feel.SLEEP)
    Period.DAY -> listOf(Feel.CHILL, Feel.HAPPY, Feel.HYPE, Feel.SAD, Feel.SLEEP)
    Period.DUSK -> listOf(Feel.CHILL, Feel.HYPE, Feel.HAPPY, Feel.SAD, Feel.SLEEP)
    Period.NIGHT -> listOf(Feel.SLEEP, Feel.CHILL, Feel.SAD, Feel.HAPPY, Feel.HYPE)
}
