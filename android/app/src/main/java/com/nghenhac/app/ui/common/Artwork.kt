package com.nghenhac.app.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nghenhac.app.appContainer
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap

/**
 * Ảnh bìa bài hát. Không có ảnh thì vẽ hình đĩa kèm chữ cái đầu ([GeneratedCover]).
 */
@Composable
fun Artwork(
    uri: String?,
    title: String,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 4.dp,
) {
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val cover = rememberCover(uri, sizePx)
    val image = cover.image

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else if (cover.loading) {
            Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHigh))
        } else {
            GeneratedCover(title = title, size = size, disc = cornerRadius >= size / 2)
        }
    }
}

/** Đọc ảnh bìa của bài [uri] ở cỡ khoảng [sizePx]. Không có ảnh thì trả về null. */
@Composable
fun rememberArtwork(uri: String?, sizePx: Int): ImageBitmap? = rememberCover(uri, sizePx).image

/** [loading]: chưa biết bài có ảnh hay không. */
private class Cover(val image: ImageBitmap?, val loading: Boolean)

@Composable
private fun rememberCover(uri: String?, sizePx: Int): Cover {
    val container = LocalContext.current.appContainer
    val loader = container.artworkLoader
    val px = sizePx.coerceAtMost(MAX_PX)
    // Đổi ảnh bìa của bài này thì đọc lại ngay.
    val start = remember(uri) { container.artworkStore.all.value[uri]?.updatedAt }
    val version by remember(uri) { container.artworkStore.all.map { it[uri]?.updatedAt }.distinctUntilChanged() }.collectAsState(start)
    val cover by produceState(
        initialValue = remember {
            val ready = uri?.let { loader.cached(it, px) }
            Cover(ready?.asImageBitmap(), loading = ready == null && uri != null && !loader.isMissing(uri, px))
        },
        uri, px, version,
    ) {
        val bitmap = uri?.let { loader.load(it, px) }
        if (bitmap == null || value.image?.asAndroidBitmap() !== bitmap) value = Cover(bitmap?.asImageBitmap(), loading = false)
    }
    return cover
}

private const val MAX_PX = 1024
