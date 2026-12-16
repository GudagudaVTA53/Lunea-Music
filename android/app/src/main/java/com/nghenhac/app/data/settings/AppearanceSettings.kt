package com.nghenhac.app.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class ThemeMode { DARK, LIGHT, SYSTEM }

/** Kiểu giao diện. Tối giản là kiểu gọn, kiểu Femme có nhân vật hoạt hình và hiệu ứng. */
enum class AppStyle { MINIMAL, FEMME }

/** Cỡ ô khi danh sách hiện dạng lưới ảnh bìa. */
enum class GridSize(val label: String) { SMALL("Nhỏ"), MEDIUM("Vừa"), LARGE("Lớn") }

/** Hình bìa ở trình phát lớn. Mặc định: kiểu Femme hiện đĩa quay, Tối giản hiện ảnh vuông. */
enum class CoverShape(val label: String) { AUTO("Mặc định"), SQUARE("Vuông"), ROUND("Tròn"), DISC("Đĩa quay") }

enum class PlayerBackground(val label: String) { THEME("Mặc định"), COLOR("Màu ảnh bìa"), BLUR("Ảnh bìa mờ") }

enum class MiniPlayerStyle(val label: String) { CARD("Thẻ"), PILL("Viên tròn"), COLOR("Màu ảnh bìa") }

data class PlayerLook(
    val cover: CoverShape = CoverShape.AUTO,
    val background: PlayerBackground = PlayerBackground.THEME,
    val mini: MiniPlayerStyle = MiniPlayerStyle.CARD,
)

data class AppearanceState(
    val themeMode: ThemeMode,
    val style: AppStyle,
    val effectsEnabled: Boolean,
    /** Bài nước ngoài hiện tên phiên âm và tựa Việt. */
    val translateTitles: Boolean,
    /** Hoạt cảnh Femme tự gán: lúc nào → các id cách nhau bằng dấu phẩy. Rỗng = không dùng, thiếu = mặc định. */
    val femmeAnimations: Map<String, String>,
    /** Danh sách bài hiện dạng lưới ảnh bìa. */
    val songGrid: Boolean,
    val gridSize: GridSize,
    val player: PlayerLook,
)

/** Cài đặt giao diện. */
class AppearanceSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    init {
        if (prefs.getInt(KEY_FEMME_VERSION, 1) < FEMME_VERSION) moveToAnimationLists()
    }

    /**
     * Chuyển từ kiểu lưu một hoạt cảnh mỗi lúc sang danh sách: bỏ lựa chọn cũ để dùng mặc định mới,
     * trừ hai lúc không có mặc định mới.
     */
    private fun moveToAnimationLists() = prefs.edit {
        putInt(KEY_FEMME_VERSION, FEMME_VERSION)
        val kept = setOf("queue_ended", "app_opened").map { KEY_FEMME_PREFIX + it }
        prefs.all.keys.filter { it.startsWith(KEY_FEMME_PREFIX) && it !in kept }.forEach { remove(it) }
    }

    var themeMode: ThemeMode
        get() = enumOrDefault(prefs.getString(KEY_THEME_MODE, null), ThemeMode.DARK)
        set(value) = prefs.edit { putString(KEY_THEME_MODE, value.name) }

    var style: AppStyle
        get() = enumOrDefault(prefs.getString(KEY_STYLE, null), AppStyle.MINIMAL)
        set(value) = prefs.edit { putString(KEY_STYLE, value.name) }

    var effectsEnabled: Boolean
        get() = prefs.getBoolean(KEY_EFFECTS, true)
        set(value) = prefs.edit { putBoolean(KEY_EFFECTS, value) }

    var translateTitles: Boolean
        get() = prefs.getBoolean(KEY_TRANSLATE_TITLES, true)
        set(value) = prefs.edit { putBoolean(KEY_TRANSLATE_TITLES, value) }

    var songGrid: Boolean
        get() = prefs.getBoolean(KEY_SONG_GRID, false)
        set(value) = prefs.edit { putBoolean(KEY_SONG_GRID, value) }

    var gridSize: GridSize
        get() = enumOrDefault(prefs.getString(KEY_GRID_SIZE, null), GridSize.MEDIUM)
        set(value) = prefs.edit { putString(KEY_GRID_SIZE, value.name) }

    var player: PlayerLook
        get() = PlayerLook(
            cover = enumOrDefault(prefs.getString(KEY_COVER_SHAPE, null), CoverShape.AUTO),
            background = enumOrDefault(prefs.getString(KEY_PLAYER_BACKGROUND, null), PlayerBackground.THEME),
            mini = enumOrDefault(prefs.getString(KEY_MINI_PLAYER, null), MiniPlayerStyle.CARD),
        )
        set(value) = prefs.edit {
            putString(KEY_COVER_SHAPE, value.cover.name)
            putString(KEY_PLAYER_BACKGROUND, value.background.name)
            putString(KEY_MINI_PLAYER, value.mini.name)
        }

    val femmeAnimations: Map<String, String>
        get() = prefs.all.entries
            .filter { it.key.startsWith(KEY_FEMME_PREFIX) }
            .associate { it.key.removePrefix(KEY_FEMME_PREFIX) to it.value.toString() }

    /** [animationIds] null = trở về mặc định, rỗng = không dùng. */
    fun setFemmeAnimations(slotKey: String, animationIds: List<String>?) = prefs.edit {
        val key = KEY_FEMME_PREFIX + slotKey
        if (animationIds == null) remove(key) else putString(key, animationIds.joinToString(","))
    }

    fun current() = AppearanceState(themeMode, style, effectsEnabled, translateTitles, femmeAnimations, songGrid, gridSize, player)

    /** Giá trị hiện tại, rồi giá trị mới mỗi khi có thay đổi. */
    fun stateFlow(): Flow<AppearanceState> = callbackFlow {
        trySend(current())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(current()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default

    private companion object {
        const val FILE_NAME = "appearance_settings"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_STYLE = "style"
        const val KEY_EFFECTS = "effects"
        const val KEY_TRANSLATE_TITLES = "translate_titles"
        const val KEY_SONG_GRID = "song_grid"
        const val KEY_GRID_SIZE = "grid_size"
        const val KEY_COVER_SHAPE = "cover_shape"
        const val KEY_PLAYER_BACKGROUND = "player_background"
        const val KEY_MINI_PLAYER = "mini_player"
        const val KEY_FEMME_PREFIX = "femme_"
        const val KEY_FEMME_VERSION = "animation_list_version"
        const val FEMME_VERSION = 2
    }
}
