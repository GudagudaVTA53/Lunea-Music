package com.nghenhac.app.data.sorting

import java.text.Normalizer

/**
 * Thể loại AI ghi, đã dọn lại cho thống nhất.
 * "Anime", "Nhạc game", "Vocaloid"... thật ra là nguồn của bài nên chuyển sang mục Nguồn, [name] = null.
 */
internal class Genre private constructor(
    val name: String?,
    val source: SourceType? = null,
    val vocaloid: Boolean = false,
) {
    companion object {
        private val NONE = Genre(null)

        fun of(raw: String?): Genre {
            if (raw.isNullOrBlank()) return NONE
            val key = key(raw)
            // "Nhạc anime" cũng là "Anime".
            val short = key.removePrefix("nhac")
            if (VOCALOID.any { it in key }) return Genre(null, vocaloid = true)
            SOURCES[short]?.let { return Genre(null, source = it) }
            return Genre(NAMES[key] ?: NAMES[short] ?: titleCase(raw))
        }

        /** Bỏ dấu, dấu cách và ký hiệu: "Lo-fi", "LOFI" là một. */
        private fun key(text: String): String =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
                .replace('đ', 'd')
                .filter { it.isLetterOrDigit() }

        /** "city pop", "CITY POP" → "City Pop". */
        private fun titleCase(text: String): String =
            text.trim().split(Regex("\\s+")).joinToString(" ") { word ->
                word.lowercase().replaceFirstChar { it.uppercase() }
            }

        private val VOCALOID = listOf("vocaloid", "utau", "synthv")

        private val SOURCES: Map<String, SourceType> = listOf(
            SourceType.ANIME to "anime anison animesong animesongs animemusic animeost animesoundtrack animeop animeed",
            SourceType.GAME to "game games gamemusic gameost gamesoundtrack videogame videogames videogamemusic vgm",
            SourceType.VISUAL_NOVEL to "visualnovel visualnovels visualnovelost visualnovelmusic galgame eroge",
        ).flatMap { (type, keys) -> keys.split(' ').map { it to type } }.toMap()

        private val NAMES: Map<String, String> = listOf(
            "Lofi" to "lofi lofihiphop lofichill",
            "R&B" to "rb rnb randb",
            "EDM" to "edm electronic electronica electronicdancemusic dientu",
            "Rap" to "rap hiphop raphiphop hiphoprap",
            "J-Pop" to "jpop",
            "K-Pop" to "kpop",
            "V-Pop" to "vpop",
            "C-Pop" to "cpop",
            "J-Rock" to "jrock",
            "Cổ điển" to "codien classical classic classicalmusic",
            "Nhạc phim" to "nhacphim phim soundtrack movie moviesoundtrack filmmusic ost",
            "Thiếu nhi" to "thieunhi children childrens kids",
        ).flatMap { (name, keys) -> keys.split(' ').map { it to name } }.toMap()
    }
}
