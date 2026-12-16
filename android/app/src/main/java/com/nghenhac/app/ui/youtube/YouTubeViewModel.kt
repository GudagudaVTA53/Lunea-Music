package com.nghenhac.app.ui.youtube

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.youtube.YouTubeAccount
import com.nghenhac.app.data.youtube.YouTubeFilter
import com.nghenhac.app.data.youtube.YouTubePage
import com.nghenhac.app.data.youtube.YouTubePlace
import com.nghenhac.app.data.youtube.YouTubeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Một trang đang mở. [page] null và không [failed] = đang tải. */
data class OpenedPlace(
    val id: Long,
    val place: YouTubePlace,
    val page: YouTubePage? = null,
    val failed: Boolean = false,
    val loadingMore: Boolean = false,
)

class YouTubeViewModel(
    private val repository: YouTubeRepository,
    private val account: YouTubeAccount,
) : ViewModel() {

    private var lastId = 0L
    private val jobs = HashMap<Long, Job>()

    /** Các trang chồng lên nhau, trang cuối đang hiện. */
    private val _stack = MutableStateFlow(listOf(OpenedPlace(0, YouTubePlace.Home())))
    val stack: StateFlow<List<OpenedPlace>> = _stack.asStateFlow()

    val signedIn: StateFlow<Boolean> = account.signedIn

    private val _query = MutableStateFlow<String?>(null)

    /** Chữ trong ô tìm kiếm, null = ô đang đóng. */
    val query: StateFlow<String?> = _query.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()
    private var suggestJob: Job? = null

    init {
        load(_stack.value.last())
    }

    fun open(place: YouTubePlace) {
        val entry = OpenedPlace(++lastId, place)
        _stack.update { it + entry }
        load(entry)
    }

    /** Đổi nội dung trang đang hiện (chọn chip, đổi bộ lọc) mà không chồng thêm trang. */
    fun replace(place: YouTubePlace) {
        val entry = OpenedPlace(++lastId, place)
        jobs.remove(_stack.value.last().id)?.cancel()
        _stack.update { it.dropLast(1) + entry }
        load(entry)
    }

    fun back() {
        val top = _stack.value.last()
        if (_stack.value.size > 1) {
            jobs.remove(top.id)?.cancel()
            _stack.update { it.dropLast(1) }
        }
        // Về tới trang nào thì ô tìm kiếm theo trang đó.
        _query.value = (_stack.value.last().place as? YouTubePlace.Search)?.query
        _suggestions.value = emptyList()
    }

    fun retry() = replace(_stack.value.last().place)

    fun more() {
        val top = _stack.value.last()
        val page = top.page ?: return
        if (top.loadingMore || page.next == null) return
        edit(top.id) { it.copy(loadingMore = true) }
        jobs[top.id] = viewModelScope.launch {
            val longer = attempt { repository.more(page) }
            // Hỏng thì thôi nối, phần đã có vẫn dùng được.
            edit(top.id) { it.copy(page = longer ?: page.copy(next = null), loadingMore = false) }
        }
    }

    fun openSearch() {
        _query.value = ""
    }

    fun closeSearch() {
        suggestJob?.cancel()
        _suggestions.value = emptyList()
        _query.value = null
        if (_stack.value.last().place is YouTubePlace.Search) back()
    }

    fun type(text: String) {
        _query.value = text
        suggestJob?.cancel()
        if (text.isBlank()) {
            _suggestions.value = emptyList()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(250) // đợi gõ xong một chút
            _suggestions.value = attempt { repository.suggestions(text) }.orEmpty()
        }
    }

    fun search(text: String) {
        if (text.isBlank()) return
        suggestJob?.cancel()
        _suggestions.value = emptyList()
        _query.value = text
        val current = _stack.value.last().place
        val place = YouTubePlace.Search(text.trim(), (current as? YouTubePlace.Search)?.filter ?: YouTubeFilter.ALL)
        if (current is YouTubePlace.Search) replace(place) else open(place)
    }

    suspend fun signIn(cookie: String, visitorData: String?, dataSyncId: String?, authUser: String?): Boolean {
        val done = account.signIn(cookie, visitorData, dataSyncId, authUser)
        if (done) restart()
        return done
    }

    fun signOut() {
        account.signOut()
        restart()
    }

    fun setLiked(videoId: String, liked: Boolean, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val done = attempt { repository.setLiked(videoId, liked) } != null
            onDone(if (!done) "Chưa được, thử lại nhé" else if (liked) "Đã thích" else "Đã bỏ thích")
        }
    }

    /** Đổi tài khoản thì trang chủ khác hẳn, tải lại từ đầu. */
    private fun restart() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        _query.value = null
        val home = OpenedPlace(++lastId, YouTubePlace.Home())
        _stack.value = listOf(home)
        load(home)
    }

    private fun load(entry: OpenedPlace) {
        jobs[entry.id] = viewModelScope.launch {
            account.awaitReady()
            val page = attempt { repository.open(entry.place) }
            edit(entry.id) { it.copy(page = page, failed = page == null) }
        }
    }

    private fun edit(id: Long, change: (OpenedPlace) -> OpenedPlace) =
        _stack.update { list -> list.map { if (it.id == id) change(it) else it } }

    /** null khi mất mạng hoặc YouTube từ chối. */
    private suspend fun <T : Any> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = checkNotNull(this[APPLICATION_KEY]).appContainer
                YouTubeViewModel(container.youTubeRepository, container.youTubeAccount)
            }
        }
    }
}
