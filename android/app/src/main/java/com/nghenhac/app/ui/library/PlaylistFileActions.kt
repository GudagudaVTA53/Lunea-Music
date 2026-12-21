package com.nghenhac.app.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.backup.PlaylistFiles
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.data.library.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

private fun CoroutineScope.tell(onMessage: (String) -> Unit, failed: String, job: suspend () -> String) = launch {
    onMessage(
        try {
            job()
        } catch (_: IOException) {
            failed
        } catch (_: SecurityException) {
            failed
        },
    )
}

@Composable
internal fun rememberPlaylistImport(onMessage: (String) -> Unit): () -> Unit {
    val files = LocalContext.current.appContainer.playlistFiles
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked: List<Uri> ->
        if (picked.isNotEmpty()) scope.tell(onMessage, "Không đọc được file này") { files.import(picked).say() }
    }
    return { pick.launch(arrayOf("*/*")) }
}

private fun PlaylistFiles.Imported.say() = listOfNotNull(
    "Đã nhập $found bài",
    "$missing bài không có trong máy".takeIf { missing > 0 },
).joinToString(", ")

@Composable
internal fun rememberPlaylistExport(name: String, tracks: List<Track>, online: Map<Long, PlayedSong>, onMessage: (String) -> Unit): () -> Unit {
    val files = LocalContext.current.appContainer.playlistFiles
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { file: Uri? ->
        if (file != null) scope.tell(onMessage, "Không ghi được file này") {
            files.export(file, name, tracks, online)
            "Đã xuất playlist"
        }
    }
    return { save.launch(name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_") + ".m3u8") }
}
