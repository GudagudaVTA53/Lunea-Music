package com.nghenhac.app.ui.settings

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.data.settings.OtherAppAudioMode
import com.nghenhac.app.ui.audio.AudioSettingsRows
import com.nghenhac.app.ui.theme.specFor
import com.nghenhac.app.data.settings.ThemeMode
import androidx.compose.material3.FilterChip
import com.nghenhac.app.data.settings.GridSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.nghenhac.app.data.settings.CoverShape
import com.nghenhac.app.data.settings.MiniPlayerStyle
import com.nghenhac.app.data.settings.PlayerBackground
import com.nghenhac.app.data.settings.PlayerFace
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.IconButton

@Composable
fun SettingsScreen(
    contentPadding: PaddingValues,
    onOpenEqualizer: () -> Unit,
    onOpenFemmeAnimations: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenOrganize: () -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val open = { title: String? -> opened = title }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Row(Modifier.padding(top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
            }
            Text("Cài đặt", style = MaterialTheme.typography.headlineMedium)
        }

        SettingsGroup("Giao diện", Icons.Rounded.Palette, opened, open) {
            StylePicker(selected = state.style, onSelect = viewModel::setStyle)
            Column(Modifier.selectableGroup()) {
                Choice(if (state.style == AppStyle.LUNEA) "Yoru Night" else "Tối", state.themeMode == ThemeMode.DARK) { viewModel.setThemeMode(ThemeMode.DARK) }
                Choice(if (state.style == AppStyle.LUNEA) "Sakura Dream" else "Sáng", state.themeMode == ThemeMode.LIGHT) { viewModel.setThemeMode(ThemeMode.LIGHT) }
                Choice("Theo máy", state.themeMode == ThemeMode.SYSTEM) { viewModel.setThemeMode(ThemeMode.SYSTEM) }
            }

            ColorPicker(state.color, state.style, viewModel::setColor)
            if (state.themeMode != ThemeMode.LIGHT) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Đen tuyền", modifier = Modifier.weight(1f))
                    Switch(checked = state.pureBlack, onCheckedChange = viewModel::setPureBlack)
                }
            }

            if (state.style == AppStyle.LUNEA) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Mascot", modifier = Modifier.weight(1f))
                    Switch(checked = state.mascot, onCheckedChange = viewModel::setMascot)
                }
            }
            if (state.style != AppStyle.MINIMAL) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (state.style == AppStyle.LUNEA) "Nền động" else "Hiệu ứng", modifier = Modifier.weight(1f))
                    Switch(checked = state.effectsEnabled, onCheckedChange = viewModel::setEffectsEnabled)
                }
            }
            if (specFor(state.style).hasCharacter) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenFemmeAnimations)
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Hoạt cảnh Femme", modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
        }

        SettingsGroup("Danh sách bài", Icons.AutoMirrored.Rounded.QueueMusic, opened, open) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Phiên âm + tựa Việt", modifier = Modifier.weight(1f))
                Switch(checked = state.translateTitles, onCheckedChange = viewModel::setTranslateTitles)
            }
            ChipChoice("Kiểu danh sách", listOf(false, true), state.songGrid, { if (it) "Lưới" else "Danh sách" }, viewModel::setSongGrid)
            if (state.songGrid) {
                ChipChoice("Cỡ ô lưới", GridSize.entries, state.gridSize, { it.label }, viewModel::setGridSize)
            }
        }

        SettingsGroup("Trình phát", Icons.Rounded.PlayCircle, opened, open) {
            val look = state.player
            LookChoice("Khung đang phát", PlayerFace.entries, look.face, { it.label }) { viewModel.setPlayerLook(look.copy(face = it)) }
            if (look.face == PlayerFace.PLAIN) {
                LookChoice("Ảnh bìa", CoverShape.entries, look.cover, { it.label }) { viewModel.setPlayerLook(look.copy(cover = it)) }
                LookChoice("Hình nền", PlayerBackground.entries, look.background, { it.label }) { viewModel.setPlayerLook(look.copy(background = it)) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Thanh tua hình sóng nhạc", modifier = Modifier.weight(1f))
                Switch(checked = look.wave, onCheckedChange = { viewModel.setPlayerLook(look.copy(wave = it)) })
            }
            LookChoice("Thanh phát nhỏ", MiniPlayerStyle.entries, look.mini, { it.label }) { viewModel.setPlayerLook(look.copy(mini = it)) }
        }

        SettingsGroup("Thư mục nhạc", Icons.Rounded.Folder, opened, open) {
            val folders by viewModel.folders.collectAsStateWithLifecycle()
            val hidden by viewModel.hiddenTracks.collectAsStateWithLifecycle()
            MusicFolderSettings(
                folders = folders,
                hidden = hidden,
                onChange = viewModel::setFolders,
                onUnhide = viewModel::unhide,
            )
        }

        SettingsGroup("Âm thanh", Icons.Rounded.GraphicEq, opened, open) {
            AudioSettingsRows(onOpenEqualizer)

            Section("Khi app khác phát tiếng")
            Column(Modifier.selectableGroup()) {
                Choice(
                    "Vẫn phát",
                    state.otherAppAudioMode == OtherAppAudioMode.PLAY_ALONGSIDE,
                    "Mặc định",
                ) { viewModel.setOtherAppAudioMode(OtherAppAudioMode.PLAY_ALONGSIDE) }
                Choice(
                    "Nhỏ tiếng lại",
                    state.otherAppAudioMode == OtherAppAudioMode.LOWER_VOLUME,
                ) { viewModel.setOtherAppAudioMode(OtherAppAudioMode.LOWER_VOLUME) }
                Choice(
                    "Tạm dừng",
                    state.otherAppAudioMode == OtherAppAudioMode.PAUSE,
                ) { viewModel.setOtherAppAudioMode(OtherAppAudioMode.PAUSE) }
            }

            Section("Cuộc gọi")
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Dừng khi gọi Zalo, Messenger")
                    Hint("Tắt nếu voice chat trong game làm nhạc dừng")
                }
                Switch(checked = state.pauseForAppCalls, onCheckedChange = viewModel::setPauseForAppCalls)
            }
        }

        SettingsGroup("AI", Icons.Rounded.AutoAwesome, opened, open) {
            LinkRow("Sắp xếp bằng AI", onOpenOrganize)
            LinkRow("Khóa và model", onOpenAi)
            LinkRow("Nguồn thông tin", onOpenSources)
        }
        SettingsGroup("Chạy nền", Icons.Rounded.BatteryChargingFull, opened, open) { BatteryRow() }
        SettingsGroup("Sao lưu", Icons.Rounded.Backup, opened, open) { BackupSettings() }
        SettingsGroup("Cập nhật", Icons.Rounded.SystemUpdate, opened, open) { UpdateSettings() }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun Section(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
    )
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Choice(title: String, selected: Boolean, hint: String? = null, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (hint != null) Hint(hint)
        }
        RadioButton(selected = selected, onClick = null)
    }
}

/** Tên cài đặt bên trái, các lựa chọn ngắn bên phải. */
@Composable
private fun <T> ChipChoice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f))
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

/** Như [ChipChoice] nhưng nhiều lựa chọn hơn nên để xuống dòng dưới. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> LookChoice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Text(title, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
private fun BatteryRow() {
    val context = LocalContext.current
    var ignoring by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        ignoring = isIgnoringBatteryOptimizations(context)
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Tối ưu pin")
            Hint(if (ignoring) "Đã tắt" else "Đang bật, nhạc có thể bị tắt khi khóa máy lâu")
        }
        if (!ignoring) {
            OutlinedButton(onClick = { openBatteryOptimizationSettings(context) }) { Text("Tắt") }
        }
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) == true

@SuppressLint("BatteryLife") // App dùng riêng, không lên Play Store.
private fun openBatteryOptimizationSettings(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData("package:${context.packageName}".toUri())
    try {
        context.startActivity(direct)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}

@Composable
private fun StylePicker(selected: AppStyle, onSelect: (AppStyle) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ring = MaterialTheme.colorScheme.onBackground
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppStyle.entries.forEach { style ->
            val spec = specFor(style)
            val accent = if (dark) spec.accentDark else spec.accentLight
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected = style == selected, onClick = { onSelect(style) }, role = Role.RadioButton)
                    .padding(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(accent, spec.secondary)))
                        .then(
                            // Vẽ sau cùng để ảnh không che mất viền.
                            if (style == selected) {
                                Modifier.drawWithContent {
                                    drawContent()
                                    val line = 3.dp.toPx()
                                    drawCircle(ring, radius = (size.minDimension - line) / 2, style = Stroke(line))
                                }
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (spec.previewImage != null) {
                        Image(
                            painter = painterResource(spec.previewImage),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text("Aa", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    }
                }
                Text(
                    text = spec.label,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
