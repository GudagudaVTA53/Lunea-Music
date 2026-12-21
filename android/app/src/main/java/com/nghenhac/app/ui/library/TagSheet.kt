package com.nghenhac.app.ui.library

import android.app.Activity
import android.content.IntentSender
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.tags.CoverEdit
import com.nghenhac.app.data.tags.TagEdit
import com.nghenhac.app.data.tags.TagEditor
import com.nghenhac.app.data.tags.TagField
import com.nghenhac.app.data.tags.TagResult
import com.nghenhac.app.ui.common.Artwork
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import java.io.IOException

internal class TagForm(private val single: Boolean, private val inFile: Map<TagField, String>, private val shown: Map<TagField, String>, val mixed: Set<TagField>) {
    val text = mutableStateMapOf<TagField, String>().apply { putAll(shown) }

    fun edits(): Map<TagField, String> = text.filter { (field, value) ->
        val known = if (single && field != TagField.LYRICS) inFile[field] else shown[field]
        value.trim() != known.orEmpty()
    }

    companion object {
        suspend fun of(tracks: List<Track>, editor: TagEditor): TagForm {
            if (tracks.size > 1) {
                val all = tracks.map { track -> editor.read(track).orEmpty() + namesOf(track) }
                val fields = TagField.entries.filter { it.shared }
                val same = fields.associateWith { field -> all.map { it[field].orEmpty() }.distinct().singleOrNull() }
                return TagForm(false, emptyMap(), same.mapValues { it.value.orEmpty() }, same.filterValues { it == null }.keys)
            }
            val track = tracks.first()
            val inFile = editor.read(track).orEmpty()
            val lyrics = editor.savedLyrics(track).ifBlank { inFile[TagField.LYRICS].orEmpty() }
            val shown = TagField.entries.associateWith { inFile[it].orEmpty() } + namesOf(track) + (TagField.LYRICS to lyrics)
            return TagForm(true, inFile, shown, emptySet())
        }

        private fun namesOf(track: Track) = mapOf(
            TagField.TITLE to (track.originalTitle ?: track.title),
            TagField.ARTIST to (track.originalArtist ?: track.artist).takeIf { it != MediaStoreScanner.UNKNOWN_ARTIST }.orEmpty(),
            TagField.ALBUM to track.album.takeIf { it != MediaStoreScanner.UNKNOWN_ALBUM }.orEmpty(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagSheet(
    tracks: List<Track>,
    editor: TagEditor,
    whileReleased: suspend (List<Long>, suspend () -> TagResult) -> TagResult,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var form by remember { mutableStateOf<TagForm?>(null) }
    var cover by remember { mutableStateOf<CoverEdit?>(null) }
    var saving by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    LaunchedEffect(Unit) { form = TagForm.of(tracks, editor) }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        answer?.complete(it.resultCode == Activity.RESULT_OK)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answer?.complete(it) }
    suspend fun ask(launch: () -> Unit): Boolean {
        val waiting = CompletableDeferred<Boolean>()
        answer = waiting
        launch()
        return waiting.await()
    }
    suspend fun ask(sender: IntentSender) = ask { consent.launch(IntentSenderRequest.Builder(sender).build()) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { image: Uri? ->
        if (image != null) scope.launch {
            try {
                cover = CoverEdit.Use(editor.coverFrom(image))
            } catch (_: IOException) {
                note = "Không đọc được ảnh này"
            }
        }
    }

    fun save(edit: TagEdit) = scope.launch {
        saving = 0
        note = null
        try {
            val needed = editor.storagePermission
            if (needed != null && !ask { permission.launch(needed) }) {
                note = "Chưa có quyền ghi file"
                return@launch
            }
            val request = editor.writeRequest(tracks)
            if (request != null && !ask(request)) {
                note = "Chưa được phép sửa file"
                return@launch
            }
            val result = whileReleased(tracks.map { it.id }) { editor.save(tracks, edit, { ask(it) }) { saving = it } }
            onDone(
                when {
                    result.appOnly == 0 -> if (tracks.size == 1) "Đã sửa" else "Đã sửa ${result.written} bài"
                    result.written == 0 -> "Không ghi được vào file, chỉ đổi trong app"
                    else -> "Đã sửa ${result.written} bài, ${result.appOnly} bài chỉ đổi trong app"
                },
            )
        } catch (_: IOException) {
            note = "Không lưu được"
        } finally {
            saving = null
        }
    }

    val busy by rememberUpdatedState(saving != null)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || !busy }),
    ) {
        TagEditForm(tracks, form, cover, saving, note, { cover = it }, { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, ::save)
    }
}

@Composable
internal fun TagEditForm(
    tracks: List<Track>,
    form: TagForm?,
    cover: CoverEdit?,
    saving: Int?,
    note: String?,
    onCover: (CoverEdit?) -> Unit,
    onPickCover: () -> Unit,
    onSave: (TagEdit) -> Unit,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (tracks.size == 1) "Sửa thông tin" else "Sửa ${tracks.size} bài", style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val picture = remember(cover) { (cover as? CoverEdit.Use)?.jpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }
            if (picture != null) {
                Image(picture, "Ảnh bìa mới", Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            } else {
                Artwork(tracks.first().contentUri.takeIf { cover == null }, tracks.first().title, 96.dp, cornerRadius = 12.dp)
            }
            Column {
                OutlinedButton(onClick = onPickCover, enabled = saving == null) { Text("Đổi ảnh bìa") }
                if (cover == null) TextButton(onClick = { onCover(CoverEdit.Remove) }, enabled = saving == null) { Text("Gỡ ảnh") }
                else TextButton(onClick = { onCover(null) }, enabled = saving == null) { Text("Giữ ảnh cũ") }
            }
        }
        if (form == null) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@Column
        }
        TagField.entries.filter { it in form.text }.forEach { field ->
            OutlinedTextField(
                value = form.text[field].orEmpty(),
                onValueChange = { form.text[field] = it },
                label = { Text(if (field in form.mixed) "${field.label} (mỗi bài một khác)" else field.label) },
                enabled = saving == null,
                singleLine = field != TagField.LYRICS,
                maxLines = if (field == TagField.LYRICS) 8 else 1,
                keyboardOptions = if (field == TagField.YEAR) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        note?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val edit = TagEdit(form.edits(), cover)
        Button(onClick = { onSave(edit) }, enabled = saving == null && !edit.isEmpty, modifier = Modifier.align(Alignment.End)) {
            Text(if (saving == null) "Lưu vào file" else if (tracks.size == 1) "Đang lưu" else "Đang lưu ${saving + 1}/${tracks.size}")
        }
    }
}
