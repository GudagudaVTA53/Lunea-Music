package com.nghenhac.app.ui.video

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.library.GroupSort
import com.nghenhac.app.ui.common.SortButton

private val videoPermission: String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

/** Tab Video: video trong máy chia theo bộ phim hoặc thư mục, chạm để mở. */
@Composable
fun VideoScreen(
    contentPadding: PaddingValues,
    viewModel: VideoViewModel = viewModel(factory = VideoViewModel.Factory),
) {
    val context = LocalContext.current
    var granted by rememberSaveable { mutableStateOf(hasVideoPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it || hasVideoPermission(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasVideoPermission(context) }
    LaunchedEffect(granted) { if (granted) viewModel.start() }

    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val albumSort by viewModel.albumSort.collectAsStateWithLifecycle()
    val opened by viewModel.opened.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    var renamingKey by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = opened != null) { viewModel.open(null) }

    Column(Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding()) {
        val page = opened
        if (page != null) {
            VideoAlbumPage(
                album = page.album,
                videos = page.videos,
                sort = page.sort,
                onSort = viewModel::sortVideos,
                onBack = { viewModel.open(null) },
                onRename = { renamingKey = page.album.key },
                onPlay = { VideoPlayerActivity.start(context, it) },
            )
            return@Column
        }
        val list = albums
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Video", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (granted && !list.isNullOrEmpty()) {
                SortButton(
                    options = GroupSort.entries,
                    selected = albumSort,
                    label = { if (it == GroupSort.COUNT) "Số video" else it.label },
                    onSelect = viewModel::sortAlbums,
                )
            }
        }
        when {
            !granted -> Message("Cho phép đọc video trong máy.") {
                Button(onClick = { launcher.launch(videoPermission) }) { Text("Cho phép") }
            }
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() -> Message("Chưa có video nào.")
            else -> VideoAlbumGrid(list, gridState, onOpen = viewModel::open, onRename = { renamingKey = it.key })
        }
    }

    albums?.firstOrNull { it.key == renamingKey }?.let { album ->
        RenameAlbumDialog(
            album = album,
            onDismiss = { renamingKey = null },
            onSave = {
                viewModel.rename(album, it)
                renamingKey = null
            },
        )
    }
}

@Composable
internal fun VideoThumbnail(uri: String) {
    val loader = LocalContext.current.appContainer.artworkLoader
    val bitmap by produceState(loader.cached(uri, THUMB_PX), uri) {
        value = loader.load(uri, THUMB_PX, video = true)
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    if (image != null) {
        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    } else {
        Icon(Icons.Rounded.Movie, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Message(text: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}

private fun hasVideoPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, videoPermission) == PackageManager.PERMISSION_GRANTED

private const val THUMB_PX = 320
