package com.nghenhac.app.data.ai

import com.nghenhac.app.data.library.UserLists
import com.nghenhac.app.data.sorting.SortedTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class SongFolder(val name: String, val trackIds: List<Long>)

data class OrganizeMessage(val fromUser: Boolean, val text: String)

data class OrganizeState(
    val messages: List<OrganizeMessage> = emptyList(),
    val folders: List<SongFolder> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val saved: Boolean = false,
    val error: String? = null,
    val failed: String? = null,
) {
    val running: Boolean get() = total > 0
}

class AiOrganizer(private val hub: AiHub, private val userLists: UserLists, private val scope: CoroutineScope) {
    val ready: StateFlow<Boolean> = hub.ready

    private val _state = MutableStateFlow(OrganizeState())
    val state: StateFlow<OrganizeState> = _state.asStateFlow()

    private var job: Job? = null

    fun send(text: String, songs: List<SortedTrack>) {
        val wish = text.trim().take(MAX_WISH)
        if (wish.isEmpty() || songs.isEmpty() || job?.isActive == true) return
        val before = _state.value
        val messages = before.messages + OrganizeMessage(fromUser = true, text = wish)
        _state.value = before.copy(messages = messages, done = 0, total = songs.size, error = null, failed = null)
        job = scope.launch(Dispatchers.Default) {
            try {
                val (answer, folders) = arrange(messages.filter { it.fromUser }.takeLast(MAX_WISHES).map { it.text }, songs, before.folders)
                _state.value = OrganizeState(messages + OrganizeMessage(fromUser = false, text = answer), folders.ifEmpty { before.folders }, saved = folders.isEmpty() && before.saved)
            } catch (e: AiException) {
                _state.value = before.copy(error = e.message, failed = wish)
            } finally {
                _state.update { if (it.running) before else it }
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun clear() {
        stop()
        _state.value = OrganizeState()
    }

    fun save() {
        val folders = _state.value.folders
        if (folders.isEmpty() || _state.value.saved || _state.value.running) return
        userLists.addAll(folders.map { folder -> folder.name to folder.trackIds.map { it.toString() } })
        _state.update { it.copy(saved = true) }
    }

    private suspend fun arrange(wishes: List<String>, songs: List<SortedTrack>, old: List<SongFolder>): Pair<String, List<SongFolder>> {
        val folders = LinkedHashMap<String, LinkedHashSet<Long>>()
        val names = LinkedHashMap<String, String>()
        val current = HashMap<Long, MutableList<String>>()
        old.forEach { folder -> folder.trackIds.forEach { current.getOrPut(it) { ArrayList() } += folder.name } }
        var answer = ""

        songs.chunked(BATCH).forEach { batch ->
            val input = JSONObject()
                .put("requests", JSONArray(wishes))
                .put("folders", JSONArray(if (names.isEmpty()) old.map { it.name } else names.values.toList()))
                .put(
                    "songs",
                    JSONArray(
                        batch.mapIndexed { i, item ->
                            AiPrompts.songJson(item)
                                .put("i", i)
                                .put("language", item.groups.language?.name)
                                .put("mood", item.groups.mood?.name)
                                .put("situation", item.groups.situation?.name)
                                .put("genre", item.label?.aiGenre)
                                .put("in", current[item.track.id]?.let { JSONArray(it) })
                        },
                    ),
                )
            val reply = hub.ask(
                AiRequest(AiPrompts.ORGANIZE, listOf(AiTurn(fromUser = true, text = input.toString())), AiPrompts.organizeSchema),
            ).json
            if (answer.isEmpty()) answer = reply.cleanText("answer", 400).orEmpty()
            val list = reply.optJSONArray("folders") ?: JSONArray()
            for (n in 0 until list.length()) {
                val folder = list.optJSONObject(n) ?: continue
                val name = folder.cleanText("name", 60) ?: continue
                val picked = folder.optJSONArray("songs") ?: continue
                val ids = (0 until picked.length()).mapNotNull { batch.getOrNull(picked.optInt(it, -1))?.track?.id }
                if (ids.isEmpty()) continue
                val key = name.lowercase()
                names.getOrPut(key) { name }
                folders.getOrPut(key) { LinkedHashSet() } += ids
            }
            _state.update { it.copy(done = it.done + batch.size) }
        }

        val result = folders.map { (key, ids) -> SongFolder(names.getValue(key), ids.toList()) }
        val text = answer.ifEmpty { if (result.isEmpty()) "Không có bài nào hợp." else "Xong rồi." }
        return text to result
    }

    private companion object {
        const val BATCH = 120
        const val MAX_WISH = 500
        const val MAX_WISHES = 6
    }
}
