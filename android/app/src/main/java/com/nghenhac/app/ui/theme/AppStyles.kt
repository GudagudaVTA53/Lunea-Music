package com.nghenhac.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.nghenhac.app.R
import com.nghenhac.app.data.settings.AppStyle

/** Mọi thứ khác nhau giữa các kiểu giao diện. */
data class StyleSpec(
    val style: AppStyle,
    val label: String,
    val accentDark: Color,
    val accentLight: Color,
    /** Màu phụ cho hiệu ứng và nền chuyển màu. */
    val secondary: Color,
    /** Nền tối pha chút màu nhân vật. */
    val backgroundDark: Color,
    val backgroundLight: Color,
    /** Ký tự bay lơ lửng ở nền. Rỗng = không có hiệu ứng. */
    val particles: List<String>,
    /** Bo góc to hơn cho kiểu vui nhộn. */
    val cornerRadiusDp: Int,
    val greeting: String,
    /** Ảnh ngang lớn ở đầu Thư viện (thay cho dòng chào). null = không có. */
    @DrawableRes val banner: Int? = null,
    /** Có nhân vật hoạt hình Femme. */
    val hasCharacter: Boolean = false,
    /** Ảnh tròn trong Cài đặt, Kiểu giao diện. null = vòng tròn màu. */
    @DrawableRes val previewImage: Int? = null,
) {
    val isPlayful: Boolean get() = style == AppStyle.FEMME
    val isLunea: Boolean get() = style == AppStyle.LUNEA
}

fun specFor(style: AppStyle): StyleSpec = when (style) {
    AppStyle.LUNEA -> StyleSpec(
        style = style,
        label = "Lunéa",
        accentDark = Color(0xFFBDA6F2),
        accentLight = Color(0xFF7A63B0),
        secondary = Color(0xFFECAACB),
        backgroundDark = Color(0xFF241F36),
        backgroundLight = Color(0xFFF4E7F8),
        particles = emptyList(),
        cornerRadiusDp = 18,
        greeting = "Lunéa",
        previewImage = R.drawable.mascot,
    )
    AppStyle.MINIMAL -> StyleSpec(
        style = style,
        label = "Tối giản",
        accentDark = Color(0xFF1ED760),
        accentLight = Color(0xFF1AA34A),
        secondary = Color(0xFF1AA34A),
        backgroundDark = Color(0xFF121212),
        backgroundLight = Color(0xFFFFFFFF),
        particles = emptyList(),
        cornerRadiusDp = 8,
        greeting = "Thư viện",
    )
    AppStyle.FEMME -> StyleSpec(
        style = style,
        label = "Femme",
        accentDark = Color(0xFFFF5FA2),
        accentLight = Color(0xFFC2185B),
        secondary = Color(0xFF9B5CFF),
        backgroundDark = Color(0xFF140A17),
        backgroundLight = Color(0xFFFFF0F6),
        particles = listOf("✚", "✕", "♪", "♥"),
        cornerRadiusDp = 16,
        greeting = "Cạn ly rồi nghe nhạc",
        banner = R.drawable.banner_reflux,
        hasCharacter = true,
        previewImage = R.drawable.style_femme,
    )
}
