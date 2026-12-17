package com.nghenhac.app.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import com.nghenhac.app.ui.theme.Sky

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

private class Shapes {
    val petal = path("M0 0C-5-4-6-10-2-13L0-11 2-13C6-10 5-4 0 0Z")
    val far = path("M330 232 L560 108 Q585 96 610 108 L860 232Z")
    val snow = path("M520 130 L560 108 Q585 96 610 108 L652 129 630 140 608 128 588 142 566 129 544 142Z")
    val mid = path("M0 220 Q140 186 280 208 T560 216 T880 206 T1200 196 V300 H0Z")
    val shore = path("M0 226 Q200 218 400 246 H0Z")
    val roof = path("M884 150 Q960 162 1036 150 L1032 163 Q960 173 888 163Z")
    val posts = path("M914 166h11l-3 92h-12zM995 166h11l4 92h-12z")
    val branch = path("M1200 20 Q1120 60 1040 78 T880 130")
    val twigs = path("M1120 58 Q1130 100 1166 130 M1030 80 Q1010 100 1004 116 M1080 68 Q1060 46 1036 34")
}

private val BLOSSOMS = floatArrayOf(
    1010f, 62f, 1.5f, 968f, 86f, 1.2f, 1052f, 92f, 1.7f, 926f, 112f, 1f, 1094f, 52f, 1.4f, 1120f, 104f, 1.6f,
    1006f, 112f, 1.1f, 1150f, 66f, 1.3f, 886f, 128f, 0.9f, 1072f, 132f, 1.2f, 1164f, 134f, 1.5f, 1034f, 34f, 1.1f,
)
private val STARS = floatArrayOf(640f, 40f, 676f, 96f, 712f, 30f, 748f, 78f, 866f, 36f, 906f, 70f, 604f, 34f, 690f, 72f, 470f, 128f, 350f, 92f)
private val FALLING = floatArrayOf(820f, 168f, 20f, 902f, 186f, 80f, 760f, 208f, 140f, 980f, 176f, 40f, 660f, 172f, 200f)
private val TREES = floatArrayOf(20f, 150f, 70f, 78f, 128f, 84f, 138f, 158f, 62f, 196f, 140f, 78f, 258f, 170f, 54f, 312f, 184f, 44f)

@Composable
internal fun SkyScene(sky: Sky, modifier: Modifier = Modifier) {
    val shapes = remember { Shapes() }
    Spacer(
        modifier.drawWithCache {
            val scale = maxOf(size.height / 300f, size.width / 1200f)
            val left = size.width - 1200f * scale
            val top = (size.height - 300f * scale) / 2
            val air = Brush.verticalGradient(0f to sky.top, 0.8f to sky.bottom, startY = 0f, endY = 300f)
            onDrawBehind {
                withTransform({
                    translate(left, top)
                    scale(scale, scale, Offset.Zero)
                }) { scene(sky, shapes, air, narrow = size.width / scale < 800f) }
            }
        },
    )
}

private fun DrawScope.scene(sky: Sky, s: Shapes, air: Brush, narrow: Boolean) {
    drawRect(air, size = Size(1200f, 300f))
    if (sky.stars > 0f) {
        for (i in STARS.indices step 2) drawCircle(sky.moon, 1.8f, Offset(STARS[i], STARS[i + 1]), alpha = sky.stars)
    }
    drawCircle(sky.orb, 34f, Offset(if (narrow) 846f else 770f, 84f + sky.orbDrop))
    withTransform({ translate(if (narrow) 150f else 0f, 0f) }) {
        drawPath(s.far, sky.far)
        drawPath(s.snow, sky.snow)
    }
    drawPath(s.mid, sky.mid)
    for (i in TREES.indices step 3) {
        val r = TREES[i + 2]
        drawOval(sky.near, Offset(TREES[i] - r * 0.62f, TREES[i + 1]), Size(r * 1.24f, r * 2))
    }
    drawPath(s.shore, sky.near)
    drawRect(sky.water, Offset(0f, 244f), Size(1200f, 56f))
    withTransform({ translate(if (narrow) 76f else 0f, 0f) }) {
        for ((x, y, w) in listOf(Triple(728f, 252f, 84f), Triple(742f, 263f, 56f), Triple(734f, 274f, 72f))) {
            drawRoundRect(sky.moon, Offset(x, y), Size(w, 3f), CornerRadius(1.5f), alpha = 0.6f)
        }
    }
    drawPath(s.roof, sky.gate)
    drawRect(sky.gate, Offset(900f, 182f), Size(120f, 8f))
    drawPath(s.posts, sky.gate)
    drawRect(sky.gate, Offset(955f, 168f), Size(10f, 16f))
    drawPath(s.branch, sky.branch, style = Stroke(7f, cap = StrokeCap.Round))
    drawPath(s.twigs, sky.branch, style = Stroke(4f, cap = StrokeCap.Round))
    for (i in BLOSSOMS.indices step 3) {
        withTransform({
            translate(BLOSSOMS[i], BLOSSOMS[i + 1])
            scale(BLOSSOMS[i + 2], BLOSSOMS[i + 2], Offset.Zero)
        }) {
            repeat(5) { n -> withTransform({ rotate(n * 72f, Offset.Zero) }) { drawPath(s.petal, sky.flower) } }
            drawCircle(sky.moon, 2f, Offset.Zero)
        }
    }
    for (i in FALLING.indices step 3) {
        withTransform({
            translate(FALLING[i], FALLING[i + 1])
            rotate(FALLING[i + 2], Offset.Zero)
            scale(0.8f, 0.8f, Offset.Zero)
        }) { drawPath(s.petal, sky.flower) }
    }
}
