package com.nghenhac.app.ui.settings

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nghenhac.app.data.ai.KeyCheck

/** Khung một màn hình con của Cài đặt: nút quay lại, tiêu đề, nội dung cuộn được. */
@Composable
internal fun SettingsPage(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                }
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) { content() }
        }
    }
}

/** Ô dán một khóa. Khóa đang gõ không hiện ra, không ghi vào trạng thái lưu của hệ thống. */
@Composable
internal fun KeyField(
    label: String,
    onSave: (String, onResult: (Boolean) -> Unit) -> Unit,
    /** 4 ký tự cuối của khóa đã lưu, null = chưa có khóa hoặc khóa hiện ở chỗ khác. */
    tail: String? = null,
    onClear: () -> Unit = {},
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun save(text: String, onSaved: () -> Unit = {}) {
        if (text.isBlank()) return
        onSave(text) { ok ->
            if (ok) {
                input = ""
                error = null
                onSaved()
            } else {
                error = "Không lưu được. Chỉ dán một khóa, không có khoảng trắng."
            }
        }
    }

    // Rời màn hình khi ô còn chữ thì lưu luôn.
    val unsaved by rememberUpdatedState(input)
    DisposableEffect(Unit) {
        onDispose { if (unsaved.isNotBlank()) onSave(unsaved) {} }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = input,
            onValueChange = {
                input = it
                error = null
            },
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { if (!it.isFocused) save(input) },
            label = { Text(label) },
            singleLine = true,
            isError = error != null,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        Button(
            modifier = Modifier.padding(start = 8.dp),
            onClick = {
                val text = readClipboard(context)
                if (text.isNullOrBlank()) error = "Chưa sao chép khóa nào."
                else save(text) { clearClipboard(context, text) }
            },
        ) { Text("Dán") }
    }
    error?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (tail != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Đã lưu ••••$tail", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onClear) { Text("Xóa") }
        }
    }
}

@Composable
internal fun CheckResult(result: KeyCheck) {
    val color = when (result.state) {
        KeyCheck.State.GOOD -> Color(0xFF1DB954)
        KeyCheck.State.WAIT -> Color(0xFFF5A623)
        KeyCheck.State.BAD -> MaterialTheme.colorScheme.error
        KeyCheck.State.UNKNOWN -> MaterialTheme.colorScheme.outline
    }
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(result.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun readClipboard(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)
        ?.primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(context)?.toString()

/** Xóa khóa khỏi bộ nhớ tạm để app khác không đọc được. Android 8 không có lệnh này. */
private fun clearClipboard(context: Context, text: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    if (readClipboard(context) == text) {
        context.getSystemService(ClipboardManager::class.java)?.clearPrimaryClip()
    }
}
