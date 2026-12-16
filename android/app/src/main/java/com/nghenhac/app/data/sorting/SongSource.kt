package com.nghenhac.app.data.sorting

import com.nghenhac.app.data.library.Track

/** Bài lấy từ đâu. NONE = không thuộc anime, visual novel hay game nào. */
enum class SourceType(val label: String) {
    ANIME("Anime"),
    VISUAL_NOVEL("Visual Novel"),
    GAME("Game"),
    NONE("Không"),
}

/** Vai trò của bài trong bộ. Thứ tự ở đây cũng là thứ tự xếp bài. */
enum class SourceRole(val label: String) {
    OP("OP"),
    ED("ED"),
    INSERT("Insert"),
    OST("OST"),
    CHARACTER_SONG("Nhạc nhân vật"),
}

/** Bộ anime, visual novel hoặc game của một bài. */
data class SongSource(
    val type: SourceType,
    /** Tên bộ, null = chưa rõ. */
    val title: String?,
    val role: SourceRole?,
    /** Tên chung cho cả anime và visual novel của cùng một bộ. */
    val franchise: String?,
)

/**
 * Tìm bộ của bài: người dùng chọn > AI > đoán theo tên thư mục, album.
 * Tên để trống ("") trong nhãn người dùng sửa nghĩa là họ đã xóa tên đó đi.
 */
internal object SourceFinder {

    /** @param byGenre nguồn suy ra từ thể loại AI ghi ("Anime", "Nhạc game"). */
    fun find(track: Track, label: TrackLabel?, byGenre: SourceType?): SongSource? {
        val guess = guess(track)
        val type = label?.sourceTypeFixed ?: label?.sourceType.takeIf { it != SourceType.NONE } ?: byGenre
            ?: label?.sourceType ?: guess?.type ?: return null
        if (type == SourceType.NONE) return null
        // Đoán theo thư mục chỉ dùng tên khi AI chưa xem bài này.
        val guessedTitle = guess?.title.takeIf { label?.sourceType == null }
        return SongSource(
            type = type,
            title = (label?.sourceTitleFixed ?: label?.sourceTitle ?: guessedTitle)?.takeIf { it.isNotBlank() },
            role = label?.sourceRole ?: guessRole(track),
            franchise = (label?.franchiseFixed ?: label?.franchise)?.takeIf { it.isNotBlank() },
        )
    }

    private class Guess(val type: SourceType, val title: String?)

    /** "Music/Anime/Clannad/" → anime, bộ Clannad. */
    private fun guess(track: Track): Guess? {
        val folders = track.folder.split('/').filter { it.isNotBlank() }
        for (i in folders.indices.reversed()) {
            val type = typeIn(folders[i]) ?: continue
            return Guess(type, folders.getOrNull(i + 1)?.takeIf { !ROLE_FOLDER.matches(it.trim()) })
        }
        typeIn(track.album)?.let { return Guess(it, null) }
        val places = listOfNotNull(folders.lastOrNull(), track.album)
        return if (places.any { OP_ED.containsMatchIn(it) }) Guess(SourceType.ANIME, null) else null
    }

    private fun typeIn(name: String): SourceType? = when {
        VN_WORDS.containsMatchIn(name) -> SourceType.VISUAL_NOVEL
        ANIME_WORDS.containsMatchIn(name) -> SourceType.ANIME
        else -> null
    }

    private fun guessRole(track: Track): SourceRole? {
        val text = "${track.fileName} ${track.album} ${track.folder}"
        val opEd = OP_ED.find(text)?.groupValues?.get(1)
        return when {
            opEd != null -> if (opEd.startsWith("O")) SourceRole.OP else SourceRole.ED
            OST.containsMatchIn(text) -> SourceRole.OST
            else -> null
        }
    }

    // Không dùng chữ "VN" đứng một mình vì hay là "Nhạc VN" (Việt Nam).
    private val VN_WORDS = Regex("\\b(?:visual novels?|galgame|eroge)\\b|ギャルゲ|エロゲ|ビジュアルノベル", RegexOption.IGNORE_CASE)
    private val ANIME_WORDS = Regex("\\banime\\b|アニメ", RegexOption.IGNORE_CASE)

    // Chỉ nhận chữ hoa, và bỏ "OP. 9" của nhạc cổ điển.
    private val OP_ED = Regex("\\b(OP|ED|Opening|Ending)\\d{0,2}\\b(?!\\.?\\s*\\d)")
    private val OST = Regex("\\bOST\\b|original sound ?track", RegexOption.IGNORE_CASE)
    private val ROLE_FOLDER = Regex("(?:OP|ED|OST|Opening|Ending|Insert)s?", RegexOption.IGNORE_CASE)
}
