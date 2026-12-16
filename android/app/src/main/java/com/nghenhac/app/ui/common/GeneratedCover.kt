package com.nghenhac.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.absoluteValue

/**
 * Hình mặc định cho bài không có ảnh: đĩa nhạc có rãnh và chữ cái đầu. Màu cố định theo tên bài.
 * @param disc đang nằm trong đĩa xoay: chữ tránh lỗ giữa, không vẽ thêm đĩa bên trong.
 */
@Composable
internal fun GeneratedCover(title: String, size: Dp, disc: Boolean) {
    val colors = remember(title) { coverColors(title) }
    val letters = remember(title) { initials(title) }
    Box(
        modifier = Modifier.size(size).drawBehind {
            drawRect(Brush.linearGradient(colors))
            if (disc) {
                grooves(from = 0.16f, to = 0.5f, Color.Black.copy(alpha = 0.16f))
            } else {
                drawCircle(Color(0xFF141414), radius = this.size.minDimension * 0.44f)
                grooves(from = 0.26f, to = 0.43f, Color.White.copy(alpha = 0.1f))
                drawCircle(Brush.linearGradient(colors), radius = this.size.minDimension * 0.23f)
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (disc) {
            Text(
                letters,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.17f).sp,
                modifier = Modifier.offset(y = -size * 0.26f),
            )
            Text(
                title,
                color = Color.White.copy(alpha = 0.9f),
                fontSize = (size.value * 0.052f).sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(size * 0.6f).offset(y = size * 0.24f),
            )
        } else {
            Text(letters, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.18f).sp, maxLines = 1)
        }
    }
}

private fun DrawScope.grooves(from: Float, to: Float, color: Color) {
    val side = size.minDimension
    // Ảnh nhỏ thì ít rãnh hơn cho khỏi rối.
    val count = if (side > 200.dp.toPx()) 14 else 4
    repeat(count) { i ->
        drawCircle(color, radius = side * (from + (to - from) * i / count), style = Stroke(1.dp.toPx()))
    }
}

/** "Uchiage Hanabi" → "UH", "打上花火" → "打上". */
private fun initials(title: String): String {
    val words = title.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    val first = words.firstOrNull() ?: return "♪"
    if (Character.isIdeographic(first.codePointAt(0)) || first[0] in '぀'..'ヿ' || first[0] in '가'..'힣') return first.take(2)
    return words.take(2).joinToString("") { it.first().uppercase() }
}

private val Palette = listOf(
    Color(0xFF8E44AD), Color(0xFF2E86C1), Color(0xFF16A085), Color(0xFFD35400),
    Color(0xFFC0392B), Color(0xFF2C3E50), Color(0xFF7D3C98), Color(0xFF1E8449),
    Color(0xFFB9770E), Color(0xFF1F618D), Color(0xFFA93226), Color(0xFF117A65),
)

private fun coverColors(title: String): List<Color> {
    // Chia lấy dư trước rồi mới bỏ dấu, vì số âm nhỏ nhất bỏ dấu vẫn là số âm.
    val hash = title.hashCode()
    val first = Palette[(hash % Palette.size).absoluteValue]
    val second = Palette[(hash / Palette.size % Palette.size).absoluteValue]
    return listOf(first, if (second == first) Color(0xFF1B1B1B) else second)
}
