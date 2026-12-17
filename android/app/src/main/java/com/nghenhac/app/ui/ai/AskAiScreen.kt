package com.nghenhac.app.ui.ai

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.data.ai.AiGroups
import com.nghenhac.app.data.sorting.SortedTrack

private val QUICK_QUESTIONS = listOf("Tone gì?", "Buồn hay vui?", "Hợp nghe lúc nào?", "Thể loại gì?")

/** Màn hình hỏi AI về một bài. Chỉ dùng mạng khi bấm gửi. */
@Composable
fun AskAiScreen(
    trackId: Long,
    onClose: () -> Unit,
    viewModel: AskAiViewModel = viewModel(key = "ask-$trackId", factory = AskAiViewModel.factory(trackId)),
) {
    val item by viewModel.item.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasKey by viewModel.hasKey.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val ready = hasKey && item != null && !state.waiting

    BackHandler(onBack = onClose)

    // Tin mới thì cuộn xuống cuối.
    LaunchedEffect(state.messages.size, state.waiting) {
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }

    LaunchedEffect(state.failedQuestion) {
        state.failedQuestion?.let { if (input.isEmpty()) input = it }
    }

    fun send(text: String) {
        viewModel.ask(text)
        input = ""
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                }
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        item?.track?.title ?: "Hỏi AI",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        item?.track?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!hasKey) item {
                    Text(
                        text = "Chưa có khóa",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(state.messages) { message ->
                    Bubble(message)
                    if (!message.fromUser) GroupButtons(message.groups, item, viewModel::apply)
                }
                if (state.waiting) {
                    item { CircularProgressIndicator(Modifier.padding(8.dp).size(24.dp), strokeWidth = 2.dp) }
                }
                state.error?.let { error ->
                    item { Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QUICK_QUESTIONS.forEach { question ->
                    AssistChip(onClick = { send(question) }, enabled = ready, label = { Text(question) })
                }
            }
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Hỏi về bài này") },
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (ready) send(input) }),
                )
                IconButton(onClick = { send(input) }, enabled = ready && input.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Gửi")
                }
            }
        }
    }
}

@Composable
private fun Bubble(message: ChatMessage) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (message.fromUser) colors.primary else colors.surfaceContainerHigh,
            contentColor = if (message.fromUser) colors.onPrimary else colors.onSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                message.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

/** Nút gắn nhanh nhóm AI vừa gợi ý. Nhóm đã gắn thì sáng lên. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupButtons(groups: AiGroups, item: SortedTrack?, onApply: (AiGroups) -> Unit) {
    val label = item?.label
    val buttons = listOfNotNull(
        groups.mood?.let { Triple(it.label, label?.moodFixed == it, AiGroups(mood = it)) },
        groups.situation?.let { Triple(it.label, label?.situationFixed == it, AiGroups(situation = it)) },
        groups.language?.let { Triple(it.label, label?.languageFixed == it, AiGroups(language = it)) },
        groups.genre?.let { Triple(it, label?.aiGenre == it, AiGroups(genre = it)) },
    )
    if (buttons.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        buttons.forEach { (name, applied, value) ->
            FilterChip(
                selected = applied,
                onClick = { if (!applied) onApply(value) },
                label = { Text(if (applied) "Đã gắn: $name" else "Gắn: $name") },
            )
        }
    }
}
