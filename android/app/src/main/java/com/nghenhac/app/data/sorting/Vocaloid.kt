package com.nghenhac.app.data.sorting

import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.Track

/** Bài hát bằng giọng ảo (Vocaloid, UTAU, CeVIO, Synthesizer V). */
data class VocaloidInfo(
    /** Các giọng trong bài, trống = chưa rõ. */
    val voices: List<String>,
    val producer: String?,
)

/**
 * Một giọng ảo.
 * @param full tên đủ dài để tìm ở bất cứ đâu trong tên bài.
 * @param short tên ngắn dễ trùng từ thường, chỉ nhận khi đứng riêng ở chỗ nghệ sĩ hoặc sau "feat.".
 * @param loose tên quá chung, chỉ dùng để gộp các cách AI và người dùng viết.
 */
private class Voice(
    val name: String,
    val full: List<String>,
    val short: List<String> = emptyList(),
    val loose: List<String> = emptyList(),
)

private val VOICES = listOf(
    Voice("Hatsune Miku", listOf("hatsune miku", "miku hatsune", "初音ミク", "初音未来", "初音未來"), listOf("Miku", "MIKU", "miku", "ミク")),
    Voice("Kasane Teto", listOf("kasane teto", "teto kasane", "重音テト"), listOf("Teto", "TETO", "teto", "テト")),
    Voice("Kagamine Rin", listOf("kagamine rin", "rin kagamine", "鏡音リン"), loose = listOf("rin")),
    Voice("Kagamine Len", listOf("kagamine len", "len kagamine", "鏡音レン"), loose = listOf("len")),
    Voice("Megurine Luka", listOf("megurine luka", "luka megurine", "巡音ルカ"), loose = listOf("luka")),
    Voice("KAITO", emptyList(), listOf("KAITO")),
    Voice("MEIKO", emptyList(), listOf("MEIKO")),
    Voice("GUMI", listOf("megpoid", "メグッポイド"), listOf("GUMI", "Gumi")),
    Voice("IA", emptyList(), listOf("IA")),
    Voice("flower", listOf("v flower", "ci flower"), listOf("flower")),
    Voice("KAFU", emptyList(), listOf("可不", "KAFU", "Kafu")),
    Voice("Yuzuki Yukari", listOf("yuzuki yukari", "結月ゆかり")),
    Voice("Otomachi Una", listOf("otomachi una", "音街ウナ")),
    Voice("Kizuna Akari", listOf("kizuna akari", "紲星あかり")),
    Voice("Zundamon", listOf("zundamon", "ずんだもん")),
    Voice("Adachi Rei", listOf("adachi rei", "足立レイ")),
    Voice("Luo Tianyi", listOf("luo tianyi", "洛天依")),
)

/** Giọng có sẵn để gợi ý khi sửa tay. */
val KNOWN_VOICES: List<String> = VOICES.map { it.name }

/** Nhận ra bài Vocaloid: người dùng chọn > AI > đoán theo tên. */
internal object VocaloidFinder {

    /** @param byGenre AI ghi thể loại của bài là Vocaloid. */
    fun find(track: Track, label: TrackLabel?, byGenre: Boolean): VocaloidInfo? {
        val title = track.originalTitle ?: track.title
        val artist = track.originalArtist ?: track.artist
        val known = label?.vocaloidFixed ?: if (byGenre) true else label?.isVocaloid
        if (known == false) return null

        val guessed = guessVoices(title, artist, track.fileName)
        if (known == null && guessed.isEmpty() && !WORDS.containsMatchIn("$title $artist ${track.album} ${track.folder}")) {
            return null
        }
        val voices = label?.voicebanksFixed ?: label?.voicebanks?.takeIf { it.isNotEmpty() } ?: guessed
        return VocaloidInfo(
            voices = voices.map(::canonical).filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
            // Chuỗi trống = người dùng đã xóa tên producer.
            producer = (label?.producerFixed ?: label?.producer ?: guessProducer(artist))?.takeIf { it.isNotBlank() },
        )
    }

    /** "初音ミク", "Miku" → "Hatsune Miku". Giọng lạ thì giữ nguyên. */
    fun canonical(name: String): String = CANONICAL[key(name)] ?: name.trim()

    private fun guessVoices(title: String, artist: String, fileName: String): List<String> {
        val text = "$title $artist $fileName".lowercase()
        val names = (listOf(artist) + FEAT.findAll("$title\n$artist\n${fileName.substringBeforeLast('.')}").map { it.groupValues[1] })
            .flatMap { it.split(SEPARATORS) }
            .mapTo(HashSet()) { it.trim() }
        val found = VOICES.filter { v -> v.full.any { it in text } || v.short.any { it in names } }.map { it.name }
        // "鏡音リン・レン", "Kagamine Rin & Len" là cả hai.
        return if (RIN_LEN.containsMatchIn(text)) (found + "Kagamine Rin" + "Kagamine Len").distinct() else found
    }

    /** "DECO*27 feat. 初音ミク" → "DECO*27". */
    private fun guessProducer(artist: String): String? {
        val first = artist.split(FEAT_WORD).first().trim().trimEnd('(', '[').trim()
        val isVoice = first.split(SEPARATORS).any { canonical(it) in KNOWN_VOICES }
        return first.takeIf { it.isNotEmpty() && !isVoice && it != MediaStoreScanner.UNKNOWN_ARTIST }
    }

    private fun key(name: String) = name.lowercase().filterNot { it.isWhitespace() }

    private val CANONICAL: Map<String, String> =
        VOICES.flatMap { v -> (v.full + v.short + v.loose + v.name).map { key(it) to v.name } }.toMap()

    private val WORDS = Regex("\\b(?:vocaloid|utau|cevio|synthesizer v|synthv)\\b|ボカロ|ボーカロイド", RegexOption.IGNORE_CASE)
    private val FEAT_WORD = Regex("\\b(?:feat|ft|featuring)\\b\\.?", RegexOption.IGNORE_CASE)
    private val FEAT = Regex("\\b(?:feat|ft|featuring)\\b\\.?\\s*([^)\\]】\\n]+)", RegexOption.IGNORE_CASE)
    private val SEPARATORS = Regex("\\s*[,、/&×・;+]\\s*|\\s+(?:x|and|và)\\s+", RegexOption.IGNORE_CASE)
    private val RIN_LEN = Regex("鏡音リン[・&/、, ]*(?:鏡音)?レン|kagamine rin\\s*(?:&|/|,|and|x)\\s*len|rin\\s*(?:&|/|,|and|x)\\s*len kagamine")
}
