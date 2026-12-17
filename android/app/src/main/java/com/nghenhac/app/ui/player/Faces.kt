package com.nghenhac.app.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.nghenhac.app.data.settings.PlayerFace
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.common.formatDuration
import com.nghenhac.app.ui.common.rememberArtwork
import com.nghenhac.app.ui.theme.LocalPaint
import com.nghenhac.app.ui.theme.SakuraScheme
import com.nghenhac.app.ui.theme.YoruScheme
import kotlin.random.Random

internal class PlayerActions(
    val playPause: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val seek: (Long) -> Unit,
    val shuffle: () -> Unit,
    val repeat: () -> Unit,
    val favorite: (() -> Unit)?,
)

internal class FaceLook(
    val face: PlayerFace,
    val dark: Boolean,
    val wall: List<Color>,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val artist: Color,
    val pink: Color,
    val cardText: Color = text,
    val cardMuted: Color = muted,
    val track: Color,
    val played: List<Color>,
    val glow: Color,
    val up: Color = Color.Transparent,
    val down: Color = Color.Transparent,
) {
    val scheme: ColorScheme = (if (dark) YoruScheme else SakuraScheme).copy(
        primary = accent,
        onPrimary = if (accent.luminance() > 0.4f) Color(0xFF1B1826) else Color.White,
        background = wall.first(),
        onBackground = text,
        surface = wall.first(),
        onSurface = text,
        onSurfaceVariant = muted,
    )
}

@Composable
internal fun rememberFace(face: PlayerFace, artwork: String?): FaceLook {
    val night = LocalPaint.current.dark
    val cover = rememberCoverColor(artwork)
    return remember(face, night, cover) { lookOf(face, night, cover?.bright() ?: Color(0xFFCBB8F7)) }
}

private fun Color.bright(): Color {
    var c = this
    repeat(8) { if (c.luminance() < 0.42f) c = lerp(c, Color.White, 0.18f) }
    return c
}

private fun lookOf(face: PlayerFace, night: Boolean, glow: Color): FaceLook = when (face) {
    PlayerFace.PLAIN, PlayerFace.GLASS, PlayerFace.DARK -> FaceLook(
        face = face,
        dark = true,
        wall = if (face == PlayerFace.DARK) listOf(Color(0xFF0C0B10), Color(0xFF15131C)) else listOf(Color(0xFF12101A), Color(0xFF12101A)),
        text = Color.White,
        muted = Color.White.copy(alpha = 0.68f),
        accent = glow,
        artist = if (face == PlayerFace.DARK) glow else Color.White.copy(alpha = 0.68f),
        pink = Color(0xFFFF9CC2),
        track = Color.White.copy(alpha = 0.2f),
        played = listOf(glow, glow),
        glow = glow,
    )
    PlayerFace.RING -> FaceLook(
        face = face,
        dark = night,
        wall = if (night) listOf(Color(0xFF3B2547), Color(0xFF2B2243), Color(0xFF1D1C38)) else listOf(Color(0xFFFFC2E2), Color(0xFFFBD0D4), Color(0xFFEFE2FF)),
        text = if (night) Color(0xFFF6EEF9) else Color(0xFF37323F),
        muted = if (night) Color(0xFFB3A7C6) else Color(0xFF6F6880),
        accent = if (night) Color(0xFFB0A2F7) else Color(0xFF8069C4),
        artist = if (night) Color(0xFFCBB8F7) else Color(0xFF8069C4),
        pink = Color(0xFFE0679C),
        track = if (night) Color(0xFF584A78) else Color(0xFFDCD4F8),
        played = listOf(Color(0xFFF9C6E4), Color(0xFF9179F0)),
        glow = glow,
        up = if (night) Color(0xFF30294A) else Color.White,
    )
    PlayerFace.PHOTO -> FaceLook(
        face = face,
        dark = night,
        wall = if (night) listOf(Color(0xFF302C5C), Color(0xFF45336B), Color(0xFF5C3D70)) else listOf(Color(0xFFA9B8F0), Color(0xFFB9A6EA), Color(0xFFC9A0DD)),
        text = if (night) Color.White else Color(0xFF2B2350),
        muted = if (night) Color(0xFFDDD0F0) else Color(0xFF453A70),
        accent = if (night) Color(0xFFE5D8FF) else Color(0xFF3C3557),
        artist = Color(0xFF6A6279),
        pink = Color(0xFFE0679C),
        cardText = Color(0xFF2D2838),
        cardMuted = Color(0xFF6A6279),
        track = Color(0xFFD9D4E2),
        played = listOf(Color(0xFF2D2838), Color(0xFF2D2838)),
        glow = glow,
    )
    PlayerFace.SOFT -> FaceLook(
        face = face,
        dark = night,
        wall = if (night) listOf(Color(0xFF2B2735), Color(0xFF2B2735)) else listOf(Color(0xFFF3EFEA), Color(0xFFF3EFEA)),
        text = if (night) Color(0xFFF3EDF5) else Color(0xFF39363A),
        muted = if (night) Color(0xFFA9A0B6) else Color(0xFF736B66),
        accent = if (night) Color(0xFFC9A7D8) else Color(0xFFB07F6F),
        artist = if (night) Color(0xFFA9A0B6) else Color(0xFF736B66),
        pink = Color(0xFFD98E8E),
        track = if (night) Color(0xFF3D3749) else Color(0xFFE2DBD4),
        played = if (night) listOf(Color(0xFFC9A7D8), Color(0xFFC9A7D8)) else listOf(Color(0xFFD7AB9C), Color(0xFFD7AB9C)),
        glow = glow,
        up = if (night) Color(0xFF393446) else Color.White,
        down = if (night) Color(0xFF17141E) else Color(0xFFCFC6BD),
    )
}

@Composable
internal fun FaceTheme(look: FaceLook, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = look.scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        CompositionLocalProvider(LocalContentColor provides look.text, content = content)
    }
}

@Composable
internal fun FaceWall(look: FaceLook, artwork: String?) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(look.wall))) {
        when (look.face) {
            PlayerFace.GLASS -> {
                val art = rememberArtwork(artwork, 160)
                if (art != null) {
                    val tiny = remember(art) {
                        val source = art.asAndroidBitmap()
                        val readable = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
                        Bitmap.createScaledBitmap(readable, 12, 12, true).asImageBitmap()
                    }
                    Image(tiny, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
                }
                Box(Modifier.fillMaxSize().background(Color(0xFF12101A).copy(alpha = 0.58f)))
            }
            PlayerFace.DARK -> Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    Brush.radialGradient(
                        listOf(look.glow.copy(alpha = 0.22f), Color.Transparent), Offset(size.width * 0.3f, size.height * 0.2f), size.maxDimension * 0.7f,
                    ),
                )
            }
            PlayerFace.PHOTO -> Canvas(Modifier.fillMaxSize()) { grid(look.dark); lights(look.dark) }
            else -> Unit
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.grid(dark: Boolean) {
    val step = 30.dp.toPx()
    val line = Color.White.copy(alpha = if (dark) 0.07f else 0.18f)
    var x = 0f
    while (x < size.width) { drawRect(line, Offset(x, 0f), Size(1.5.dp.toPx(), size.height)); x += step }
    var y = 0f
    while (y < size.height) { drawRect(line, Offset(0f, y), Size(size.width, 1.5.dp.toPx())); y += step }
}

private val BULBS = listOf(Color(0xFFFFE3A3), Color(0xFFFFB8D2), Color(0xFFBFE6D9), Color(0xFFD9C9F4))

private fun androidx.compose.ui.graphics.drawscope.DrawScope.lights(dark: Boolean) {
    val wire = if (dark) Color(0xFF15122A) else Color(0xFF3C3557)
    val top = 34.dp.toPx()
    val drop = 26.dp.toPx()
    val spans = if (size.width > size.height) 3 else 2
    val span = size.width / spans
    var index = 0
    repeat(spans) { n ->
        val left = n * span
        drawPath(
            Path().apply {
                moveTo(left, top)
                quadraticTo(left + span / 2, top + drop * 2, left + span, top)
            },
            wire, style = Stroke(2.dp.toPx()),
        )
        for (i in 1..4) {
            val t = i / 5f
            val at = Offset(left + span * t, top + 4 * drop * t * (1 - t))
            val color = BULBS[index++ % BULBS.size]
            drawRect(wire, at - Offset(2.dp.toPx(), 0f), Size(4.dp.toPx(), 5.dp.toPx()))
            val bulb = at + Offset(0f, 10.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), bulb, 18.dp.toPx()), 18.dp.toPx(), bulb)
            drawCircle(color, 5.dp.toPx(), bulb)
        }
    }
}

private fun Modifier.raised(shape: Shape, look: FaceLook, far: Boolean): Modifier {
    val move = if (far) 7.dp else 4.dp
    val blur = if (far) 15.dp else 9.dp
    return this
        .dropShadow(shape, Shadow(radius = blur, color = look.down, offset = DpOffset(move, move)))
        .dropShadow(shape, Shadow(radius = blur, color = look.up, offset = DpOffset(-move, -move)))
        .background(look.wall.first(), shape)
}

@Composable
internal fun FaceArt(look: FaceLook, state: PlayerUiState, side: Dp, fraction: Float) {
    when (look.face) {
        PlayerFace.PLAIN, PlayerFace.DARK -> Artwork(state.artworkUri, state.title, side, cornerRadius = 18.dp)
        PlayerFace.GLASS -> {
            val shape = RoundedCornerShape(20.dp)
            Box(
                Modifier.background(Color.Black.copy(alpha = 0.24f), shape).border(1.dp, Color.White.copy(alpha = 0.14f), shape).padding(10.dp),
            ) { Artwork(state.artworkUri, state.title, side - 20.dp, cornerRadius = 12.dp) }
        }
        PlayerFace.RING -> Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val line = size.minDimension * 0.05f
                val inset = line / 2
                val area = Size(size.width - line, size.height - line)
                drawArc(look.track, 0f, 360f, false, Offset(inset, inset), area, style = Stroke(line * 0.5f))
                rotate(-90f) {
                    drawArc(
                        Brush.sweepGradient(listOf(Color(0xFF9F8BF3), Color(0xFFC5CFFD), Color(0xFF9F8BF3))),
                        0f, 360f * fraction, false, Offset(inset, inset), area, style = Stroke(line, cap = StrokeCap.Round),
                    )
                }
            }
            Artwork(state.artworkUri, state.title, side * 0.82f, cornerRadius = side)
        }
        PlayerFace.PHOTO -> PhotoCard(look, Modifier.rotate(-2f)) {
            val cover = side - 46.dp
            Artwork(state.artworkUri, state.title, cover, cornerRadius = 2.dp)
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleMedium,
                color = look.cardText,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(cover).padding(top = 8.dp),
            )
        }
        PlayerFace.SOFT -> Box(Modifier.padding(10.dp).raised(RoundedCornerShape(30.dp), look, far = true).padding(6.dp)) {
            Artwork(state.artworkUri, state.title, side - 32.dp, cornerRadius = 25.dp)
        }
    }
}

@Composable
private fun PhotoCard(look: FaceLook, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Box(modifier) {
        Column(
            Modifier
                .dropShadow(shape, Shadow(radius = 18.dp, color = Color(0x4D35285E), offset = DpOffset(0.dp, 8.dp)))
                .background(Color(0xFFFFFDFB), shape)
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = (-12).dp).rotate(4f).size(14.dp, 26.dp)
                .background(Color(0xFFEE7F9F), RoundedCornerShape(2.dp)),
        )
    }
}

@Composable
internal fun FacePanel(look: FaceLook, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    when (look.face) {
        PlayerFace.GLASS -> {
            val shape = RoundedCornerShape(24.dp)
            Column(
                modifier
                    .background(Brush.linearGradient(listOf(Color(0x801A1C28), Color(0xB30D0E16))), shape)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                    .padding(16.dp),
                content = content,
            )
        }
        PlayerFace.RING -> {
            val shape = RoundedCornerShape(24.dp)
            Column(
                modifier
                    .dropShadow(shape, Shadow(radius = 24.dp, color = Color(0x385B3F8F), offset = DpOffset(0.dp, 10.dp)))
                    .background(look.up, shape)
                    .padding(16.dp),
                content = content,
            )
        }
        PlayerFace.PHOTO -> {
            val shape = RoundedCornerShape(6.dp)
            Column(
                modifier
                    .dropShadow(shape, Shadow(radius = 18.dp, color = Color(0x4D35285E), offset = DpOffset(0.dp, 8.dp)))
                    .background(Color(0xFFFFFDFB), shape)
                    .padding(16.dp),
                content = content,
            )
        }
        else -> Column(modifier, content = content)
    }
}

@Composable
internal fun FaceInfo(look: FaceLook, state: PlayerUiState, favorite: Boolean, actions: PlayerActions, large: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = state.title,
                style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
                color = look.cardText,
                maxLines = if (large) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state.artist,
                style = MaterialTheme.typography.titleMedium,
                color = look.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (actions.favorite != null) HeartButton(look, favorite, actions.favorite)
    }
}

@Composable
private fun HeartButton(look: FaceLook, on: Boolean, onClick: () -> Unit) {
    val back = when (look.face) {
        PlayerFace.DARK -> Modifier.background(look.glow.copy(alpha = 0.2f), CircleShape)
        PlayerFace.GLASS -> Modifier.background(Color.White.copy(alpha = 0.06f), CircleShape).border(1.dp, Color.White.copy(alpha = 0.17f), CircleShape)
        PlayerFace.SOFT -> Modifier.raised(CircleShape, look, far = false)
        else -> Modifier
    }
    Tap(44.dp, if (on) "Bỏ yêu thích" else "Yêu thích", onClick, back) {
        Icon(
            if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, Modifier.size(22.dp),
            tint = if (on) look.pink else if (look.face == PlayerFace.DARK) look.glow else look.cardMuted,
        )
    }
}

@Composable
private fun Tap(size: Dp, label: String, onClick: () -> Unit, back: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .size(size)
            .then(back)
            .clip(CircleShape)
            .clickable(remember { MutableInteractionSource() }, ripple(), onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
internal fun FaceControls(look: FaceLook, state: PlayerUiState, actions: PlayerActions, modifier: Modifier = Modifier) {
    @Composable
    fun button(icon: ImageVector, label: String, size: Dp, main: Boolean = false, on: Boolean = false, side: Boolean = false, action: () -> Unit) {
        val back = when (look.face) {
            PlayerFace.GLASS -> when {
                main -> Modifier.background(Color(0xFFF3F2F7), CircleShape)
                on -> Modifier.background(look.accent.copy(alpha = 0.18f), CircleShape).border(1.dp, look.accent, CircleShape)
                else -> Modifier.background(Color.White.copy(alpha = 0.06f), CircleShape).border(1.dp, Color.White.copy(alpha = 0.17f), CircleShape)
            }
            PlayerFace.RING ->
                if (side) Modifier else Modifier.background(Brush.linearGradient(listOf(Color(0xFF93A4F8), Color(0xFF9179F0))), CircleShape)
            PlayerFace.SOFT -> Modifier.raised(CircleShape, look, far = false)
            else -> Modifier
        }
        val tint = when {
            look.face == PlayerFace.GLASS && main -> Color(0xFF14121C)
            look.face == PlayerFace.RING && !side -> Color.White
            on -> if (look.face == PlayerFace.PHOTO) look.pink else look.accent
            side -> look.cardMuted
            else -> look.cardText
        }
        val share = when {
            side -> 0.5f
            look.face == PlayerFace.DARK || look.face == PlayerFace.PHOTO -> 0.74f
            else -> 0.52f
        }
        Tap(size, label, action, back) { Icon(icon, null, Modifier.size(size * share), tint = tint) }
    }
    Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        button(Icons.Rounded.Shuffle, "Ngẫu nhiên", 44.dp, on = state.shuffle, side = true, action = actions.shuffle)
        button(Icons.Rounded.SkipPrevious, "Bài trước", 52.dp, action = actions.previous)
        button(
            if (state.isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (state.isActive) "Tạm dừng" else "Phát", 68.dp, main = true, action = actions.playPause,
        )
        button(Icons.Rounded.SkipNext, "Bài sau", 52.dp, action = actions.next)
        button(
            if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Lặp lại", 44.dp,
            on = state.repeatMode != Player.REPEAT_MODE_OFF, side = true, action = actions.repeat,
        )
    }
}

@Composable
internal fun FaceSeek(look: FaceLook, state: PlayerUiState, onSeek: (Long) -> Unit) {
    var drag by remember(state.currentMediaId) { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1L)
    val at = drag ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val seek by rememberUpdatedState { fraction: Float -> if (state.durationMs > 0) onSeek((fraction.coerceIn(0f, 1f) * state.durationMs).toLong()) }
    val waves = look.face == PlayerFace.GLASS
    val heights = remember(state.currentMediaId) {
        val random = Random(state.currentMediaId.hashCode())
        FloatArray(160) { 0.22f + 0.78f * random.nextFloat() * (0.6f + 0.4f * kotlin.math.sin(it / 7f)) }
    }
    Column(Modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(if (waves) 48.dp else 32.dp)
                .semantics {
                    contentDescription = "Tua"
                    progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
                    setProgress { seek(it); true }
                }
                .pointerInput(Unit) { detectTapGestures { seek(it.x / size.width) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { drag?.let { f -> seek(f) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ ->
                        change.consume()
                        drag = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                },
        ) {
            val edge = size.width * at
            if (waves) {
                val step = 5.dp.toPx()
                val wide = 2.5.dp.toPx()
                val count = (size.width / step).toInt()
                for (i in 0 until count) {
                    val x = i * step
                    val h = size.height * heights[i % heights.size]
                    drawRoundRect(
                        if (x <= edge) look.accent else Color.White.copy(alpha = 0.3f),
                        Offset(x, (size.height - h) / 2), Size(wide, h), CornerRadius(wide / 2),
                    )
                }
                return@Canvas
            }
            val thick = when (look.face) {
                PlayerFace.RING -> 7.dp
                PlayerFace.SOFT -> 6.dp
                else -> 4.dp
            }.toPx()
            val y = size.height / 2
            val round = CornerRadius(thick / 2)
            drawRoundRect(look.track, Offset(0f, y - thick / 2), Size(size.width, thick), round)
            drawRoundRect(Brush.horizontalGradient(look.played, 0f, edge.coerceAtLeast(1f)), Offset(0f, y - thick / 2), Size(edge, thick), round)
            val knob = Offset(edge.coerceIn(8.dp.toPx(), size.width - 8.dp.toPx()), y)
            if (look.face == PlayerFace.SOFT) {
                drawCircle(Color.Black.copy(alpha = 0.14f), 9.dp.toPx(), knob + Offset(0f, 1.5.dp.toPx()))
                drawCircle(look.up, 8.dp.toPx(), knob)
            } else {
                drawCircle(look.played.last(), 7.dp.toPx(), knob)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            val now = (at * duration).toLong()
            val rest = look.face == PlayerFace.GLASS || look.face == PlayerFace.DARK
            Text(formatDuration(now), style = MaterialTheme.typography.bodySmall, color = look.cardMuted)
            Text(
                if (rest) "-" + formatDuration((state.durationMs - now).coerceAtLeast(0L)) else formatDuration(state.durationMs),
                style = MaterialTheme.typography.bodySmall, color = look.cardMuted,
            )
        }
    }
}

@Composable
internal fun FaceBody(look: FaceLook, state: PlayerUiState, favorite: Boolean, actions: PlayerActions, large: Boolean = false) {
    FaceInfo(look, state, favorite, actions, large)
    Spacer(Modifier.height(8.dp))
    FaceSeek(look, state, actions.seek)
    Spacer(Modifier.height(if (large) 10.dp else 14.dp))
    FaceControls(look, state, actions)
}
