package com.nghenhac.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nghenhac.app.appContainer
import com.nghenhac.app.ui.theme.AnimationPreview
import com.nghenhac.app.ui.theme.FemmeAnimation
import com.nghenhac.app.ui.theme.FemmeAnimations
import com.nghenhac.app.ui.theme.FemmeGroup
import com.nghenhac.app.ui.theme.FemmeSlot
import com.nghenhac.app.ui.theme.LocalStyle
import com.nghenhac.app.ui.theme.femmeAnimationsFor

private const val NONE_LABEL = "Không dùng"

/** Chọn hoạt cảnh Femme cho từng lúc trong app. */
@Composable
fun FemmeAnimationsScreen(onClose: () -> Unit) {
    val settings = LocalContext.current.appContainer.appearanceSettings
    val assigned = LocalStyle.current.femme
    var choosing by rememberSaveable { mutableStateOf<FemmeSlot?>(null) }
    BackHandler(onBack = onClose)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding()) {
            TopRow("Hoạt cảnh Femme", onClose)
            LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(FemmeSlot.entries, key = { it.key }) { slot ->
                    SlotRow(slot, femmeAnimationsFor(slot, assigned)) { choosing = slot }
                }
            }
        }
    }

    choosing?.let { slot ->
        AnimationPicker(
            slot = slot,
            chosen = femmeAnimationsFor(slot, assigned),
            isDefault = assigned[slot.key] == null,
            onClose = { choosing = null },
            onChange = { ids -> settings.setFemmeAnimations(slot.key, ids) },
        )
    }
}

@Composable
private fun TopRow(title: String, onBack: () -> Unit) {
    Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
        }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SlotRow(slot: FemmeSlot, animations: List<FemmeAnimation>, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Preview(animations.firstOrNull(), Modifier.size(64.dp))
        Column(Modifier.weight(1f)) {
            Text(slot.label)
            Hint(
                when {
                    animations.isEmpty() -> NONE_LABEL
                    animations.size <= 3 -> animations.joinToString(", ") { it.name }
                    else -> "${animations.size} hoạt cảnh"
                },
            )
        }
    }
}

/** Ô xem trước, hoạt cảnh chạy lặp. */
@Composable
private fun Preview(animation: FemmeAnimation?, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (animation != null) {
            AnimationPreview(animation, Modifier.fillMaxSize())
        }
    }
}

/** Tích được nhiều hoạt cảnh. [onChange] nhận null = trở về mặc định. */
@Composable
private fun AnimationPicker(
    slot: FemmeSlot,
    chosen: List<FemmeAnimation>,
    isDefault: Boolean,
    onClose: () -> Unit,
    onChange: (List<String>?) -> Unit,
) {
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding()) {
            TopRow(slot.label, onClose)
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = isDefault, onClick = { onChange(null) }, label = { Text("Mặc định") })
                FilterChip(
                    selected = chosen.isEmpty(),
                    onClick = { onChange(emptyList()) },
                    label = { Text(NONE_LABEL) },
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(100.dp),
                modifier = Modifier.navigationBarsPadding(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FemmeGroup.entries.forEach { group ->
                    item(key = group.name, span = { GridItemSpan(maxLineSpan) }) { Section(group.label) }
                    items(FemmeAnimations.all.filter { it.group == group }, key = { it.id }) { animation ->
                        val selected = animation in chosen
                        Tile(animation, selected) {
                            onChange((if (selected) chosen - animation else chosen + animation).map { it.id })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(animation: FemmeAnimation, selected: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier.clip(shape).toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() }),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Preview(
                animation,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
            )
            if (selected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp),
                )
            }
        }
        Text(
            text = animation.name,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}
