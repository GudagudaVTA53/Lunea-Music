package com.nghenhac.app.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Thư mục người dùng chọn, dạng khóa của FolderKey. [include] trống = quét cả máy. */
data class FolderChoice(
    val include: Set<String> = emptySet(),
    val exclude: Set<String> = emptySet(),
    /** Bỏ qua nhạc nằm trong game. */
    val skipGames: Boolean = true,
)

/** Các màn hình nhớ cách sắp xếp riêng. */
enum class SortScreen { SONGS, ALBUMS, ARTISTS, ALBUM_PAGE, ARTIST_PAGE, SOURCE_PAGE, PLAYLIST_PAGE, FAVORITES, FILTER, VIDEO_ALBUMS, VIDEO_PAGE }

/** Cài đặt thư viện: thư mục nhạc và cách sắp xếp. */
class LibrarySettings(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("library_settings", Context.MODE_PRIVATE)

    private val _folders = MutableStateFlow(readFolders())
    val folders: StateFlow<FolderChoice> = _folders.asStateFlow()

    fun setFolders(choice: FolderChoice) {
        prefs.edit {
            putStringSet(KEY_INCLUDE, choice.include)
            putStringSet(KEY_EXCLUDE, choice.exclude)
            putBoolean(KEY_SKIP_GAMES, choice.skipGames)
        }
        _folders.value = choice
    }

    private val _sorts = MutableStateFlow(readSorts())

    /** Cách sắp xếp đã chọn của từng màn hình (tên enum). Đọc bằng [choice]. */
    val sorts: StateFlow<Map<SortScreen, String>> = _sorts.asStateFlow()

    fun setSort(screen: SortScreen, value: Enum<*>) {
        prefs.edit { putString(KEY_SORT + screen.name, value.name) }
        _sorts.value += screen to value.name
    }

    private val _collapsed = MutableStateFlow(readCollapsed())

    /** Các nhóm đang thu gọn ở màn hình Lọc. */
    val collapsedGroups: StateFlow<Set<String>> = _collapsed.asStateFlow()

    fun toggleGroup(name: String) {
        val new = _collapsed.value.let { if (name in it) it - name else it + name }
        prefs.edit { putStringSet(KEY_COLLAPSED, new) }
        _collapsed.value = new
    }

    fun reload() {
        _folders.value = readFolders()
        _sorts.value = readSorts()
        _collapsed.value = readCollapsed()
    }

    private fun readFolders() = FolderChoice(
        include = prefs.getStringSet(KEY_INCLUDE, null).orEmpty().toSet(),
        exclude = prefs.getStringSet(KEY_EXCLUDE, null).orEmpty().toSet(),
        skipGames = prefs.getBoolean(KEY_SKIP_GAMES, true),
    )

    private fun readSorts() = SortScreen.entries.mapNotNull { s -> prefs.getString(KEY_SORT + s.name, null)?.let { s to it } }.toMap()

    private fun readCollapsed() = prefs.getStringSet(KEY_COLLAPSED, null).orEmpty().toSet()

    private companion object {
        const val KEY_COLLAPSED = "filter_collapsed"
        const val KEY_INCLUDE = "folders_include"
        const val KEY_EXCLUDE = "folders_exclude"
        const val KEY_SKIP_GAMES = "skip_games"
        const val KEY_SORT = "sort_"
    }
}

/** Cách sắp xếp đang chọn ở [screen], chưa chọn thì là [default]. */
inline fun <reified E : Enum<E>> Map<SortScreen, String>.choice(screen: SortScreen, default: E): E =
    enumValues<E>().firstOrNull { it.name == this[screen] } ?: default
