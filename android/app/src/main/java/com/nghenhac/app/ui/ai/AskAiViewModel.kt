package com.nghenhac.app.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.ai.AiException
import com.nghenhac.app.data.ai.AiGroups
import com.nghenhac.app.data.ai.AiRepository
import com.nghenhac.app.data.ai.AiTurn
import com.nghenhac.app.data.sorting.SortedTrack
import com.nghenhac.app.data.sorting.SortingRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Một tin nhắn. [groups] là nhóm AI gợi ý gắn cho bài (chỉ có ở câu trả lời). */
data class ChatMessage(
    val fromUser: Boolean,
    val text: String,
    val groups: AiGroups = AiGroups(),
)

data class AskAiState(
    val messages: List<ChatMessage> = emptyList(),
    val waiting: Boolean = false,
    val error: String? = null,
    /** Câu hỏi vừa gửi lỗi, để người dùng gửi lại. */
    val failedQuestion: String? = null,
)

/** Hỏi AI về một bài. Cuộc trò chuyện chỉ nằm trong bộ nhớ, tắt app là mất. */
class AskAiViewModel(
    private val trackId: Long,
    private val ai: AiRepository,
    private val sorting: SortingRepository,
    val hasKey: StateFlow<Boolean>,
) : ViewModel() {

    val item: StateFlow<SortedTrack?> = sorting.sortedTracks
        .map { list -> list.firstOrNull { it.track.id == trackId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _state = MutableStateFlow(AskAiState())
    val state: StateFlow<AskAiState> = _state.asStateFlow()

    fun ask(question: String) {
        val text = question.trim().take(MAX_QUESTION)
        val song = item.value ?: return
        if (text.isEmpty() || _state.value.waiting) return

        val messages = _state.value.messages + ChatMessage(fromUser = true, text = text)
        _state.value = AskAiState(messages, waiting = true)
        viewModelScope.launch {
            try {
                // Lịch sử luôn bắt đầu bằng câu của người dùng, bỏ bớt phần quá cũ.
                val turns = messages.takeLast(MAX_TURNS)
                    .dropWhile { !it.fromUser }
                    .map { AiTurn(it.fromUser, it.text) }
                val answer = ai.ask(song, turns)
                _state.value = AskAiState(messages + ChatMessage(fromUser = false, text = answer.text, groups = answer.groups))
            } catch (e: AiException) {
                // Bỏ câu hỏi bị lỗi khỏi lịch sử, màn hình đưa lại vào ô nhập để gửi lại.
                _state.value = AskAiState(messages.dropLast(1), error = e.message, failedQuestion = text)
            } finally {
                _state.update { it.copy(waiting = false) }
            }
        }
    }

    /** Gắn nhóm AI gợi ý cho bài, tính như người dùng tự chọn. */
    fun apply(groups: AiGroups) {
        groups.language?.let { sorting.setLanguage(trackId, it) }
        groups.mood?.let { sorting.setMood(trackId, it) }
        groups.situation?.let { sorting.setSituation(trackId, it) }
        groups.genre?.let { sorting.setGenre(trackId, it) }
    }

    companion object {
        private const val MAX_QUESTION = 500
        private const val MAX_TURNS = 20

        fun factory(trackId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = checkNotNull(this[APPLICATION_KEY]).appContainer
                AskAiViewModel(trackId, container.aiRepository, container.sortingRepository, container.aiHub.ready)
            }
        }
    }
}
