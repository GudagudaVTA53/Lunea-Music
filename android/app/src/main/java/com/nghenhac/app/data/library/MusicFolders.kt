package com.nghenhac.app.data.library

/**
 * Thư mục ghi dạng "external_primary:Music/Anime/" (tên ổ, rồi đường dẫn trong ổ).
 * Dùng chung cho mọi đời Android và cho cả bộ nhớ máy lẫn thẻ nhớ.
 */
object FolderKey {
    private const val PRIMARY = "external_primary"
    private val STORAGE_PATH = Regex("^/storage/(emulated/\\d+|[^/]+)(?:/(.*))?$")

    fun of(volume: String?, relativePath: String): String {
        val path = relativePath.trim('/')
        return "${volume?.lowercase() ?: PRIMARY}:" + if (path.isEmpty()) "" else "$path/"
    }

    /** Từ đường dẫn đầy đủ (Android 8-9): "/storage/emulated/0/Music" → "external_primary:Music/". */
    fun fromPath(path: String): String {
        val match = STORAGE_PATH.find(path) ?: return of(PRIMARY, path)
        val (volume, rest) = match.destructured
        return of(if (volume.startsWith("emulated/")) PRIMARY else volume, rest)
    }

    /** Từ trình chọn thư mục của máy. null = không phải thư mục trong bộ nhớ máy hay thẻ nhớ. */
    fun fromPicker(authority: String?, documentId: String): String? = when (authority) {
        "com.android.externalstorage.documents" -> {
            val volume = documentId.substringBefore(':', "")
            val path = documentId.substringAfter(':')
            when (volume) {
                "" -> null
                "primary" -> of(PRIMARY, path)
                "home" -> of(PRIMARY, "Documents/$path")
                else -> of(volume, path)
            }
        }
        "com.android.providers.downloads.documents" -> when {
            documentId == "downloads" -> of(PRIMARY, "Download")
            documentId.startsWith("raw:/") -> fromPath(documentId.removePrefix("raw:"))
            else -> null
        }
        else -> null
    }

    /** Tên để hiện ra: "Music/Anime", "Thẻ nhớ/Music". */
    fun label(key: String): String {
        val path = key.substringAfter(':').trimEnd('/')
        return when {
            !key.startsWith("$PRIMARY:") -> "Thẻ nhớ" + if (path.isEmpty()) "" else "/$path"
            path.isEmpty() -> "Bộ nhớ máy"
            else -> path
        }
    }
}

/** Thư mục chứa bài, để hiện cho người dùng. Android 8-9 lưu đường dẫn đầy đủ nên cắt bớt phần đầu. */
val Track.folderLabel: String
    get() = FolderKey.label(if (folder.startsWith('/')) FolderKey.fromPath(folder) else FolderKey.of(null, folder))

/** Những gì MediaStore cho biết về một file âm thanh, đủ để quyết định có lấy hay không. */
class AudioFacts(
    val folder: String,
    val durationMs: Long,
    val isMusic: Boolean,
    /** Máy đánh dấu là nhạc chuông, báo thức hoặc tiếng thông báo. */
    val isTone: Boolean,
    val isRecording: Boolean,
    val fileName: String = "",
    /** Có thẻ nghệ sĩ hoặc album. */
    val tagged: Boolean = true,
)

/** Luật chọn file khi quét: bỏ nhạc chuông, báo thức, ghi âm, nhạc trong game và theo thư mục người dùng chọn. */
class ScanRules(
    /** Trống = quét cả máy. */
    private val include: Set<String> = emptySet(),
    private val exclude: Set<String> = emptySet(),
    /** null = lấy cả nhạc trong game. */
    private val games: GameFolders? = null,
) {
    fun keeps(file: AudioFacts): Boolean {
        if (file.durationMs < MIN_DURATION_MS) return false
        val included = include.longestMatch(file.folder)
        val excluded = exclude.longestMatch(file.folder)
        // Thư mục nằm sâu hơn thắng: bỏ qua "Music" nhưng vẫn chọn được "Music/Anime".
        if (excluded != null && excluded.length >= (included?.length ?: 0)) return false

        if (games != null) {
            if (GameFolders.isGameFile(file.fileName)) return false
            // Tự chọn thư mục game (hoặc thư mục trong đó) thì vẫn lấy, chỉ bỏ game nằm sâu hơn chỗ đã chọn.
            val game = games.rootOf(file.folder)
            if (game != null && game.length > (included?.length ?: 0)) return false
        }

        if (included != null) {
            // Người dùng đã chọn đích danh thì tin họ, chỉ bỏ thư mục nhạc chuông nằm bên trong.
            return !hasToneFolder(file.folder.substring(included.length))
        }
        if (include.isNotEmpty()) return false
        // Bài hát dài từng được đặt làm nhạc chuông vẫn là bài hát.
        val tone = file.isTone && file.durationMs < REAL_SONG_MS
        return file.isMusic && !tone && !file.isRecording && !hasToneFolder(file.folder.substringAfter(':'))
    }

    /**
     * Bỏ thư mục toàn nhạc nền game đã bị chép ra ngoài: từ 5 bài, không bài nào có thẻ, quá nửa mang tên kiểu "Battle4".
     * Thư mục người dùng tự chọn thì không xét.
     */
    fun <T> dropGameMusic(files: List<T>, facts: (T) -> AudioFacts): List<T> {
        if (games == null) return files
        val suspects = files.groupBy { facts(it).folder }.filter { (folder, inside) ->
            inside.size >= GAME_MUSIC_MIN && include.longestMatch(folder) == null &&
                !folder.startsWith(OWN_ALBUM, ignoreCase = true) && inside.none { facts(it).tagged } &&
                inside.count { GameFolders.hasGameMusicName(facts(it).fileName) } * 2 > inside.size
        }.keys
        return files.filterNot {
            val file = facts(it)
            // Thư mục chung như Download có thể lẫn nhạc khác nên chỉ bỏ đúng bài có tên kiểu game.
            file.folder in suspects &&
                (!GameFolders.isPublicFolder(file.folder) || GameFolders.hasGameMusicName(file.fileName))
        }
    }

    private fun Set<String>.longestMatch(folder: String): String? =
        filter { folder.startsWith(it, ignoreCase = true) }.maxByOrNull { it.length }

    private fun hasToneFolder(path: String): Boolean =
        path.split('/').any { it.trim().trimStart('.').lowercase().replace('_', ' ') in TONE_FOLDERS }

    companion object {
        /** File ngắn hơn mức này thường là tiếng báo, không phải bài hát. */
        const val MIN_DURATION_MS = 30_000L
        private const val REAL_SONG_MS = 90_000L
        private const val GAME_MUSIC_MIN = 5

        /** Thư mục album chép từ máy tính sang, luôn được giữ. */
        private const val OWN_ALBUM = "external_primary:Music/Album/"

        private val TONE_FOLDERS = setOf(
            "ringtone", "ringtones", "alarm", "alarms", "notification", "notifications", "ui", "sounds", "nhạc chuông", "nhac chuong",
            "recording", "recordings", "record", "records", "sound recorder", "soundrecorder", "voice recorder", "voice recordings",
            "voicerecorder", "call", "calls", "call rec", "call record", "call recorder", "call recording", "call recordings", "callrecord", "callrecordings",
            "whatsapp voice notes", "ghi âm", "ghi am",
        )
    }
}
