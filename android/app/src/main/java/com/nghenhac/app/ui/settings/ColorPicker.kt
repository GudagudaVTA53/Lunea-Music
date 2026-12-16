package com.nghenhac.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.data.settings.ThemeColor
import com.nghenhac.app.ui.theme.isSupported
import com.nghenhac.app.ui.theme.rememberThemeColors
import com.nghenhac.app.ui.theme.specFor

/** Các ô màu giao diện. Mỗi ô vẽ bằng đúng màu chính, màu phụ và màu nhấn sẽ dùng. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorPicker(selected: ThemeColor, style: AppStyle, onSelect: (ThemeColor) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val spec = specFor(style)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Màu", modifier = Modifier.weight(1f))
        Text(selected.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    FlowRow(Modifier.selectableGroup().padding(vertical = 4.dp)) {
        ThemeColor.entries.filter { it.isSupported }.forEach { color ->
            val colors = rememberThemeColors(color, dark)
            val accent = if (dark) spec.accentDark else spec.accentLight
            val active = color == selected
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .selectable(selected = active, onClick = { onSelect(color) }, role = Role.RadioButton)
                    .semantics { contentDescription = color.label }
                    .then(if (active) Modifier.border(2.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier)
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    color == ThemeColor.COVER -> Symbol(Icons.Rounded.Album)
                    color == ThemeColor.STYLE -> Canvas(Modifier.fillMaxSize()) { drawCircle(accent) }
                    colors != null -> Swatch(colors)
                }
                val mark = when {
                    color == ThemeColor.COVER -> null
                    color == ThemeColor.WALLPAPER -> Icons.Rounded.Wallpaper
                    active -> Icons.Rounded.Check
                    else -> null
                }
                if (mark != null) {
                    // Nền riêng cho biểu tượng, vì ô màu chia ba phần sáng tối khác nhau.
                    val under = colors?.primary ?: accent
                    Box(Modifier.size(26.dp).background(under, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(
                            mark,
                            contentDescription = null,
                            tint = if (under.luminance() > 0.35f) Color.Black else Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Symbol(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Canvas(Modifier.fillMaxSize()) { drawCircle(Color(0xFF808080), alpha = 0.3f) }
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
}

/** Nửa trên là màu chính, hai góc dưới là màu phụ và màu nhấn. */
@Composable
private fun Swatch(colors: ColorScheme) = Canvas(Modifier.fillMaxSize().clip(CircleShape)) {
    drawArc(colors.primary, 180f, 180f, useCenter = true)
    drawArc(colors.secondaryContainer, 90f, 90f, useCenter = true)
    drawArc(colors.tertiary, 0f, 90f, useCenter = true)
}