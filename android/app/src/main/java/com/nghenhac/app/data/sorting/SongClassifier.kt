package com.nghenhac.app.data.sorting

import com.nghenhac.app.data.library.Track

/** Kết quả chia nhóm một bài. null = chưa đủ thông tin để đoán. */
data class Classification(
    val language: Language?,
    val mood: Mood?,
    val situation: Situation?,
    /** Bộ anime, visual novel, game. null = không có hoặc chưa biết. */
    val source: SongSource? = null,
    /** null = không phải nhạc Vocaloid. */
    val vocaloid: VocaloidInfo? = null,
    /** Thể loại đã gộp các cách viết, không tính anime, game, Vocaloid (nằm ở mục Nguồn). */
    val genre: String? = null,
)

/**
 * Đoán nhóm cho một bài dựa trên:
 * 1. Nhãn người dùng đã chọn (luôn ưu tiên).
 * 2. Nhóm do AI chọn (nếu đã bấm Phân loại bằng AI).
 * 3. Chữ trong tên bài, nghệ sĩ, album, tên file, thư mục (chữ Nhật, Hàn, dấu tiếng Việt, từ khóa...).
 * 4. Nhịp và độ mạnh đo được bằng [AudioAnalyzer].
 *
 * Phần 3 và 4 là đoán theo từ khóa và số đo. Sai thì người dùng sửa tay, lần sau giữ nguyên.
 */
object SongClassifier {

    fun classify(track: Track, label: TrackLabel?): Classification {
        val text = listOf(
            // Dùng tên gốc, vì tên phiên âm làm mất chữ Nhật, Hàn, Trung.
            track.originalTitle ?: track.title,
            track.originalArtist ?: track.artist,
            label?.albumFixed ?: track.album,
            track.fileName,
            track.folder,
        ).joinToString(" ")
        val lower = text.lowercase()

        val language = label?.languageFixed ?: label?.aiLanguage ?: guessLanguage(text, lower)
        val mood = label?.moodFixed ?: label?.aiMood ?: guessMood(lower, label)
        val situation = label?.situationFixed ?: label?.aiSituation ?: guessSituation(lower, label, language)
        val genre = Genre.of(label?.aiGenre)
        return Classification(language, mood, situation, SourceFinder.find(track, label, genre.source), VocaloidFinder.find(track, label, genre.vocaloid), genre.name)
    }

    private fun guessLanguage(text: String, lower: String): Language? {
        if (INSTRUMENTAL_WORDS.any { it in lower }) return Language.INSTRUMENTAL
        var kana = 0; var hangul = 0; var han = 0; var latin = 0
        for (ch in text) {
            when (Character.UnicodeBlock.of(ch)) {
                Character.UnicodeBlock.HIRAGANA, Character.UnicodeBlock.KATAKANA -> kana++
                Character.UnicodeBlock.HANGUL_SYLLABLES, Character.UnicodeBlock.HANGUL_JAMO -> hangul++
                Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS -> han++
                else -> if (ch in 'a'..'z' || ch in 'A'..'Z') latin++
            }
        }
        return when {
            kana > 0 -> Language.JAPANESE
            hangul > 0 -> Language.KOREAN
            // Toàn chữ Hán, không có kana: nhiều khả năng là tiếng Trung.
            han > 0 -> Language.CHINESE
            VOCALOID_WORDS.any { it in lower } -> Language.JAPANESE
            lower.any { it in VIET_CHARS } -> Language.VIETNAMESE
            latin > 0 -> Language.ENGLISH
            else -> null
        }
    }

    private fun guessMood(lower: String, label: TrackLabel?): Mood? {
        val sad = SAD_WORDS.count { it in lower }
        val happy = HAPPY_WORDS.count { it in lower }
        if (sad > happy) return Mood.SAD
        if (happy > sad) return Mood.HAPPY
        // Không có từ khóa: đoán theo độ mạnh. Nhạc nhẹ chậm hay là nhạc buồn, mạnh nhanh hay là nhạc vui.
        val energy = label?.energy ?: return null
        val bpm = label.bpm
        return when {
            energy >= 0.6f && (bpm == null || bpm >= 110f) -> Mood.HAPPY
            energy <= 0.4f && (bpm == null || bpm < 100f) -> Mood.SAD
            else -> null
        }
    }

    private fun guessSituation(lower: String, label: TrackLabel?, language: Language?): Situation? {
        if (SLEEP_WORDS.any { it in lower }) return Situation.SLEEP
        if (CHILL_WORDS.any { it in lower }) return Situation.CHILL
        if (HYPE_WORDS.any { it in lower }) return Situation.HYPE

        val energy = label?.energy ?: return null
        val bpm = label.bpm
        return when {
            energy >= 0.62f && (bpm == null || bpm >= 105f) -> Situation.HYPE
            energy <= 0.35f -> Situation.SLEEP
            energy <= 0.45f && language == Language.INSTRUMENTAL -> Situation.SLEEP
            else -> Situation.CHILL
        }
    }

    private const val VIET_CHARS = "ăâđêôơưáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ"

    private val INSTRUMENTAL_WORDS = listOf(
        "instrumental", "inst.", "(inst)", "off vocal", "off-vocal", "karaoke", "beat)", "(beat",
        "không lời", "khong loi", "piano ver", "music box", "オルゴール", "伴奏", "纯音乐", "bgm",
    )
    private val VOCALOID_WORDS = listOf(
        "miku", "初音", "teto", "kaito", "kagamine", "luka", "gumi", "vocaloid", "utau", "touhou", "東方",
    )
    private val SAD_WORDS = listOf(
        "buồn", "khóc", "chia tay", "cô đơn", "nhớ", "đau", "lệ", "mưa", "tạm biệt", "chia xa", "xa em", "xa anh",
        "sad", "cry", "tears", "lonely", "goodbye", "alone", "broken", "miss you", "pain", "rain",
        "泣", "涙", "さよなら", "サヨナラ", "雨", "孤独", "寂", "悲", "哀", "伤心", "眼泪", "离别", "슬픔", "눈물", "이별",
    )
    private val HAPPY_WORDS = listOf(
        "vui", "hạnh phúc", "yêu đời", "cười", "nắng", "tết", "happy", "smile", "sunshine", "party", "fun",
        "dance", "joy", "summer", "楽し", "嬉し", "笑", "幸せ", "快乐", "开心", "행복",
    )
    private val SLEEP_WORDS = listOf(
        "sleep", "lullaby", "ngủ", "ru con", "ru em", "à ơi", "relax", "meditation", "ambient", "rain sound",
        "子守唄", "睡眠", "摇篮曲", "자장가",
    )
    private val CHILL_WORDS = listOf(
        "lofi", "lo-fi", "lo fi", "chill", "acoustic", "slowed", "cafe", "café", "jazz", "bossa", "mộc",
    )
    private val HYPE_WORDS = listOf(
        "remix", "edm", "nightcore", "speed up", "sped up", "phonk", "rock", "metal", "hardstyle", "trap",
        "vinahouse", "bay phòng", "dubstep", "drum and bass", "dnb", "eurobeat", "bass boost",
    )
}
