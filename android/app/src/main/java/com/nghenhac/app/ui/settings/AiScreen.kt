package com.nghenhac.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.data.ai.AiHub
import com.nghenhac.app.data.ai.AiVendor
import com.nghenhac.app.data.ai.KeyCheckState
import kotlin.math.roundToInt

/** Các nhà AI. Kéo để xếp thứ tự: nhà trên hỏng hoặc hết lượt thì app tự hỏi nhà dưới. */
@Composable
internal fun AiScreen(onClose: () -> Unit, viewModel: KeysViewModel = viewModel(factory = KeysViewModel.Factory)) {
    val settings = viewModel.hub.settings
    val prefs by settings.state.collectAsStateWithLifecycle()
    val checks by viewModel.hub.checks.collectAsStateWithLifecycle()
    val tails by viewModel.aiTails.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { viewModel.checkAll() }

    var open by rememberSaveable { mutableStateOf<AiVendor?>(null) }
    var order by remember(prefs.order) { mutableStateOf(prefs.order) }
    var dragged by remember { mutableStateOf<AiVendor?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<AiVendor, Int>() }

    fun move(vendor: AiVendor, by: Int): Boolean {
        val from = order.indexOf(vendor)
        val to = from + by
        if (to !in order.indices) return false
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        return true
    }

    SettingsPage("AI", onClose) {
        Column {
            order.forEach { vendor ->
                key(vendor) {
                    val handle = Modifier
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction("Đưa lên") { move(vendor, -1).also { settings.setOrder(order) } },
                                CustomAccessibilityAction("Đưa xuống") { move(vendor, 1).also { settings.setOrder(order) } },
                            )
                        }
                        .pointerInput(vendor) {
                            detectDragGestures(
                                onDragStart = {
                                    dragged = vendor
                                    offset = 0f
                                },
                                onDragEnd = {
                                    dragged = null
                                    settings.setOrder(order)
                                },
                                onDragCancel = {
                                    dragged = null
                                    settings.setOrder(order)
                                },
                            ) { change, amount ->
                                change.consume()
                                offset += amount.y
                                val step = if (offset > 0) 1 else -1
                                val neighbour = order.getOrNull(order.indexOf(vendor) + step)
                                val height = heights[neighbour] ?: return@detectDragGestures
                                // Kéo quá nửa hàng bên cạnh thì đổi chỗ.
                                if (offset * step > height / 2f && move(vendor, step)) offset -= step * height
                            }
                        }
                    Box(
                        Modifier
                            .onSizeChanged { heights[vendor] = it.height }
                            .zIndex(if (dragged == vendor) 1f else 0f)
                            .offset { IntOffset(0, if (dragged == vendor) offset.roundToInt() else 0) }
                            .padding(vertical = 4.dp),
                    ) {
                        VendorCard(
                            vendor = vendor,
                            handle = handle,
                            on = vendor !in prefs.off,
                            tails = tails[vendor].orEmpty(),
                            check = checks[vendor] ?: KeyCheckState(),
                            model = prefs.model.getValue(vendor),
                            models = prefs.models[vendor].orEmpty(),
                            open = open == vendor,
                            onOpen = { open = if (open == vendor) null else vendor },
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VendorCard(
    vendor: AiVendor,
    handle: Modifier,
    on: Boolean,
    tails: Map<Int, String>,
    check: KeyCheckState,
    model: String,
    models: List<String>,
    open: Boolean,
    onOpen: () -> Unit,
    viewModel: KeysViewModel,
) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DragHandle, contentDescription = "Kéo để xếp thứ tự", modifier = handle.padding(8.dp))
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(vendor.label, style = MaterialTheme.typography.titleMedium)
                    val result = check.result
                    when {
                        tails.isEmpty() -> Text(
                            "Chưa có khóa",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        check.running -> Text("Đang kiểm tra...", style = MaterialTheme.typography.bodySmall)
                        result != null -> CheckResult(result)
                    }
                }
                Switch(
                    checked = on && tails.isNotEmpty(),
                    enabled = tails.isNotEmpty(),
                    onCheckedChange = { viewModel.hub.settings.setOn(vendor, it) },
                )
            }
            if (open) {
                SavedKeys(vendor, tails, check, viewModel)
                if (tails.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModelPicker(model, models) { viewModel.hub.settings.setModel(vendor, it) }
                        Box(Modifier.weight(1f))
                        TextButton(onClick = { viewModel.checkAgain(vendor) }, enabled = !check.running) { Text("Kiểm tra lại") }
                    }
                }
            }
        }
    }
}

/** Các khóa đã lưu và ô dán khóa. Có khóa rồi thì phải bấm mới hiện ô thêm khóa dự phòng. */
@Composable
private fun SavedKeys(vendor: AiVendor, tails: Map<Int, String>, check: KeyCheckState, viewModel: KeysViewModel) {
    var adding by rememberSaveable { mutableStateOf(false) }
    tails.toSortedMap().forEach { (index, tail) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("••••$tail", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 12.dp))
            Box(Modifier.weight(1f)) { if (tails.size > 1) check.results[index]?.let { CheckResult(it) } }
            TextButton(onClick = { viewModel.clearAi(vendor, index) }) { Text("Xóa") }
        }
    }
    if (tails.isEmpty() || adding) {
        KeyField(
            label = if (tails.isEmpty()) "Khóa ${vendor.label}" else "Khóa dự phòng",
            onSave = { text, done ->
                viewModel.saveAi(vendor, text) { ok ->
                    if (ok) adding = false
                    done(ok)
                }
            },
        )
    } else if (tails.size < AiHub.MAX_KEYS) {
        TextButton(onClick = { adding = true }) { Text("Thêm khóa dự phòng") }
    }
    if (adding || tails.size > 1) {
        Text(
            "Dùng nhiều khóa để vượt giới hạn có thể trái điều khoản của ${vendor.label}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun ModelPicker(model: String, models: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, enabled = models.isNotEmpty()) { Text(model) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            models.forEach { name ->
                DropdownMenuItem(
                    text = { Text(name, color = if (name == model) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    onClick = {
                        open = false
                        onPick(name)
                    },
                )
            }
        }
    }
}
