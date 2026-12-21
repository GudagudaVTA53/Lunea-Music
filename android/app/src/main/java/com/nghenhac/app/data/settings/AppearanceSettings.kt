package com.nghenhac.app.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class ThemeMode { DARK, LIGHT, SYSTEM }

/** Kiểu giao diện. Tối giản là kiểu gọn, kiểu Femme có nhân vật hoạt hình và hiệu ứng. */
enum class AppStyle { LUNEA, MINIMAL, FEMME }

/**
 * Màu giao diện. [seed] là màu gốc để tính ra cả bảng màu, null là lấy từ nơi khác:
 * kiểu giao diện, hình nền điện thoại hoặc ảnh bìa bài đang phát.
 * Các màu gốc theo bảng màu của Metrolist.
 */
enum class ThemeColor(val label: String, val seed: Long? = null) {
    STYLE("Mặc định"),
    WALLPAPER("Theo hình nền"),
    COVER("Theo ảnh bìa"),
    CRIMSON("Đỏ", 0xFFEC5464),
    ROSE("Hồng", 0xFFD81B60),
    PURPLE("Tím", 0xFF8E24AA),
    DEEP_PURPLE("Tím đậm", 0xFF5E35B1),
    INDIGO("Chàm", 0xFF3949AB),
    BLUE("Xanh dương", 0xFF1E88E5),
    SKY_BLUE("Xanh da trời", 0xFF039BE5),
    CYAN("Xanh lơ", 0xFF00ACC1),
    TEAL("Xanh mòng két", 0xFF00897B),
    GREEN("Xanh lá", 0xFF43A047),
    LIGHT_GREEN("Xanh lá nhạt", 0xFF7CB342),
    LIME("Vàng chanh", 0xFFC0CA33),
    YELLOW("Vàng", 0xFFFDD835),
    AMBER("Hổ phách", 0xFFFFB300),
    ORANGE("Cam", 0xFFFB8C00),
    DEEP_ORANGE("Cam đậm", 0xFFF4511E),
    BROWN("Nâu", 0xFF6D4C41),
    GREY("Xám", 0xFF757575),
    BLUE_GREY("Xám xanh", 0xFF546E7A),
}

/** Cỡ ô khi danh sách hiện dạng lưới ảnh bìa. */
enum class GridSize(val label: String) { SMALL("Nhỏ"), MEDIUM("Vừa"), LARGE("Lớn") }

/** Hình bìa ở trình phát lớn. Mặc định: kiểu Femme hiện đĩa quay, Tối giản hiện ảnh vuông. */
enum class CoverShape(val label: String) { AUTO("Mặc định"), SQUARE("Vuông"), ROUND("Tròn"), DISC("Đĩa quay") }

enum class PlayerBackground(val label: String) { THEME("Mặc định"), COLOR("Màu ảnh bìa"), BLUR("Ảnh bìa mờ") }

enum class MiniPlayerStyle(val label: String) { CARD("Thẻ"), PILL("Viên tròn"), COLOR("Màu ảnh bìa") }

enum class PlayerFace(val label: String) {
    PLAIN("Mặc định"), GLASS("Kính mờ"), RING("Vòng tròn"), DARK("Đêm"), PHOTO("Polaroid"), SOFT("Kem")
}

data class PlayerLook(
    val cover: CoverShape = CoverShape.AUTO,
    val background: PlayerBackground = PlayerBackground.THEME,
    val mini: MiniPlayerStyle = MiniPlayerStyle.CARD,
    val face: PlayerFace = PlayerFace.PLAIN,
    val wave: Boolean = true,
)

data class AppearanceState(
    val themeMode: ThemeMode,
    val style: AppStyle,
    val color: ThemeColor,
    /** Giao diện tối dùng nền đen hẳn. */
    val pureBlack: Boolean,
    val effectsEnabled: Boolean,
    /** Bài nước ngoài hiện tên phiên âm và tựa Việt. */
    val translateTitles: Boolean,
    /** Hoạt cảnh Femme tự gán: lúc nào → các id cách nhau bằng dấu phẩy. Rỗng = không dùng, thiếu = mặc định. */
    val femmeAnimations: Map<String, String>,
    /** Danh sách bài hiện dạng lưới ảnh bìa. */
    val songGrid: Boolean,
    val gridSize: GridSize,
    val player: PlayerLook,
    val mascot: Boolean,
)

/** Cài đặt giao diện. */
class AppearanceSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    init {
        if (prefs.getInt(KEY_FEMME_VERSION, 1) < FEMME_VERSION) moveToAnimationLists()
        if (prefs.getInt(KEY_LOOK_VERSION, 1) < LOOK_VERSION) {
            prefs.edit {
                putInt(KEY_LOOK_VERSION, LOOK_VERSION)
                putString(KEY_STYLE, AppStyle.LUNEA.name)
                remove(KEY_COLOR)
            }
        }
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
        get() = enumOrDefault(prefs.getString(KEY_STYLE, null), AppStyle.LUNEA)
        set(value) = prefs.edit { putString(KEY_STYLE, value.name) }

    var color: ThemeColor
        get() = enumOrDefault(prefs.getString(KEY_COLOR, null), ThemeColor.STYLE)
        set(value) = prefs.edit { putString(KEY_COLOR, value.name) }

    var pureBlack: Boolean
        get() = prefs.getBoolean(KEY_PURE_BLACK, false)
        set(value) = prefs.edit { putBoolean(KEY_PURE_BLACK, value) }

    var effectsEnabled: Boolean
        get() = prefs.getBoolean(KEY_EFFECTS, true)
        set(value) = prefs.edit { putBoolean(KEY_EFFECTS, value) }

    var translateTitles: Boolean
        get() = prefs.getBoolean(KEY_TRANSLATE_TITLES, true)
        set(value) = prefs.edit { putBoolean(KEY_TRANSLATE_TITLES, value) }

    var mascot: Boolean
        get() = prefs.getBoolean(KEY_MASCOT, true)
        set(value) = prefs.edit { putBoolean(KEY_MASCOT, value) }

    var stageFemme: Boolean
        get() = prefs.getBoolean(KEY_STAGE_FEMME, true)
        set(value) = prefs.edit { putBoolean(KEY_STAGE_FEMME, value) }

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
            face = enumOrDefault(prefs.getString(KEY_PLAYER_FACE, null), PlayerFace.PLAIN),
            wave = prefs.getBoolean(KEY_SEEK_WAVE, true),
        )
        set(value) = prefs.edit {
            putString(KEY_COVER_SHAPE, value.cover.name)
            putString(KEY_PLAYER_BACKGROUND, value.background.name)
            putString(KEY_MINI_PLAYER, value.mini.name)
            putString(KEY_PLAYER_FACE, value.face.name)
            putBoolean(KEY_SEEK_WAVE, value.wave)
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

    fun current() = AppearanceState(
        themeMode, style, color, pureBlack, effectsEnabled, translateTitles, femmeAnimations, songGrid, gridSize, player, mascot,
    )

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
        const val KEY_COLOR = "theme_color"
        const val KEY_PURE_BLACK = "pure_black"
        const val KEY_EFFECTS = "effects"
        const val KEY_TRANSLATE_TITLES = "translate_titles"
        const val KEY_SONG_GRID = "song_grid"
        const val KEY_GRID_SIZE = "grid_size"
        const val KEY_COVER_SHAPE = "cover_shape"
        const val KEY_PLAYER_BACKGROUND = "player_background"
        const val KEY_MINI_PLAYER = "mini_player"
        const val KEY_PLAYER_FACE = "player_face"
        const val KEY_SEEK_WAVE = "seek_wave"
        const val KEY_MASCOT = "mascot"
        const val KEY_STAGE_FEMME = "stage_femme"
        const val KEY_LOOK_VERSION = "look_version"
        const val LOOK_VERSION = 2
        const val KEY_FEMME_PREFIX = "femme_"
        const val KEY_FEMME_VERSION = "animation_list_version"
        const val FEMME_VERSION = 2
    }
}
