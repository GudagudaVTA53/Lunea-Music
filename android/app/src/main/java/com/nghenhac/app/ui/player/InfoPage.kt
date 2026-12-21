package com.nghenhac.app.ui.player

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.info.CoverFound
import com.nghenhac.app.data.info.InfoField
import com.nghenhac.app.data.info.InfoLine
import com.nghenhac.app.ui.common.Artwork
import com.nghenhac.app.ui.library.LocalEditTags

/** Trang thông tin bài hát, bên phải đĩa. Bấm vào ảnh để đổi ảnh bìa, bấm vào dòng để sửa. */
@Composable
internal fun InfoPage(state: PlayerUiState, viewModel: SongViewModel, active: Boolean) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val file by viewModel.file.collectAsStateWithLifecycle()
    val links by viewModel.links.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    var editing by rememberSaveable(state.currentMediaId) { mutableStateOf<InfoField?>(null) }
    var choosingCover by rememberSaveable(state.currentMediaId) { mutableStateOf(false) }
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(active, state.currentMediaId) { if (active && state.currentMediaId != null) viewModel.openInfo() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                uri = state.currentUri,
                title = state.title,
                size = 88.dp,
                cornerRadius = 8.dp,
                modifier = Modifier.clickable(onClickLabel = "Đổi ảnh bìa") { choosingCover = true },
            )
            Column(Modifier.padding(start = 16.dp)) {
                Button(onClick = viewModel::searchInfo, enabled = !search.running) {
                    if (search.running) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
                    Text(if (search.running) "Đang tìm" else "Tìm thêm thông tin")
                }
                val editTags = LocalEditTags.current
                state.currentMediaId?.toLongOrNull()?.takeIf { it > 0 }?.let { id ->
                    TextButton(onClick = { editTags(listOf(id)) }) { Text("Sửa trong file nhạc") }
                }
                search.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            }
        }

        lines.forEach { line -> InfoRow(line) { editing = line.field } }

        var adding by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick = { adding = true }) { Text("Thêm mục") }
            DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                val shown = lines.map { it.field }
                InfoField.entries.filter { it !in shown }.forEach { field ->
                    DropdownMenuItem(
                        text = { Text(field.label) },
                        onClick = {
                            adding = false
                            editing = field
                        },
                    )
                }
            }
        }

        file?.quality?.takeIf { it.isNotEmpty() }?.let { quality ->
            Text("Chất lượng", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            quality.forEach { (name, value) ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(name, color = colors.onSurfaceVariant, modifier = Modifier.width(104.dp))
                    Text(value)
                }
            }
        }
        if (links.isNotEmpty()) {
            Text("Trang web", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            links.forEach { link ->
                Text(
                    link.title,
                    color = colors.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            try {
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, link.url.toUri()))
                            } catch (_: ActivityNotFoundException) {
                                // Máy không có trình duyệt.
                            }
                        }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }

    editing?.let { field ->
        EditSheet(
            field = field,
            line = lines.firstOrNull { it.field == field },
            onDismiss = { editing = null },
            onSave = {
                viewModel.edit(field, it)
                editing = null
            },
        )
    }
    if (choosingCover) CoverSheet(state, viewModel) { choosingCover = false }
}

@Composable
private fun InfoRow(line: InfoLine, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Sửa", onClick = onClick).padding(vertical = 6.dp)) {
        Text(line.field.label, color = colors.onSurfaceVariant, modifier = Modifier.width(104.dp))
        Column(Modifier.weight(1f)) {
            Text(line.value)
            Text(line.source, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            line.others.forEach {
                Text(
                    "${it.source}: ${it.value}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.tertiary,
                )
            }
        }
    }
}

/** Chọn giá trị của nguồn khác hoặc tự gõ. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSheet(field: InfoField, line: InfoLine?, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by rememberSaveable(field) { mutableStateOf(line?.value.orEmpty()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            line?.others?.forEach { other ->
                Column(Modifier.fillMaxWidth().clickable { onSave(other.value) }.padding(vertical = 10.dp)) {
                    Text(other.value)
                    Text(other.source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(field.label) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                if (line?.edited == true) TextButton(onClick = { onSave(null) }) { Text("Bỏ phần đã sửa") }
                Button(onClick = { onSave(text) }, modifier = Modifier.padding(start = 8.dp)) { Text("Lưu") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CoverSheet(state: PlayerUiState, viewModel: SongViewModel, onDismiss: () -> Unit) {
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    val message by viewModel.coverMessage.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val saved by LocalContext.current.appContainer.artworkStore.all.collectAsStateWithLifecycle()
    val own = saved[state.currentUri]?.takeIf { it.picked || it.path != null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.useDeviceCover(uri)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(uri = state.currentUri, title = state.title, size = 120.dp, cornerRadius = 8.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Ảnh bìa", style = MaterialTheme.typography.titleLarge)
                    own?.source?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            FlowRow(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                ) { Text("Ảnh trong máy") }
                OutlinedButton(onClick = viewModel::searchInfo, enabled = !search.running) {
                    Text(if (search.running) "Đang tìm" else "Tìm trên mạng")
                }
                if (own != null) OutlinedButton(onClick = viewModel::restoreCover) { Text("Ảnh trong file") }
                if (own == null || own.path != null) OutlinedButton(onClick = viewModel::removeCover) { Text("Gỡ ảnh") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                covers.take(MAX_COVERS).forEach { cover -> FoundCover(cover, viewModel) }
            }
        }
    }
}

@Composable
private fun FoundCover(cover: CoverFound, viewModel: SongViewModel) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, cover.url) { value = viewModel.preview(cover.url) }
    val image = remember(bitmap) { bitmap?.asImageBitmap() } ?: return
    Column(Modifier.width(100.dp).clickable { viewModel.useCover(cover) }) {
        Box(Modifier.size(100.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Image(image, contentDescription = "Dùng ảnh này", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Text(cover.source, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}

private const val MAX_COVERS = 12
