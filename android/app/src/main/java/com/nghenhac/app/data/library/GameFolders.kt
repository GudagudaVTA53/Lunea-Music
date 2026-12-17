package com.nghenhac.app.data.library

import java.io.File

/** Nhìn vào thư mục trong máy. Thư mục ghi dạng khóa của [FolderKey]. */
interface FolderPeek {
    fun has(folder: String, name: String): Boolean

    /** Tên các thứ nằm ngay trong thư mục, không đọc được thì rỗng. */
    fun names(folder: String): List<String>
}

/**
 * Android 11+ giấu file lạ khỏi danh sách nhưng thư mục con vẫn hiện, hỏi đúng tên thì phần lớn máy vẫn trả lời.
 * Vì vậy [GameFolders] hỏi đích danh là chính. Máy không cho xem thì coi như không có dấu hiệu.
 */
class DeviceFolderPeek(private val primaryRoot: File) : FolderPeek {
    private fun file(folder: String): File {
        val volume = folder.substringBefore(':')
        val root = if (volume == "external_primary") primaryRoot else File("/storage", volume.uppercase())
        return File(root, folder.substringAfter(':'))
    }

    override fun has(folder: String, name: String): Boolean = File(file(folder), name).exists()

    override fun names(folder: String): List<String> = file(folder).list()?.asList().orEmpty()
}

/**
 * Nhận ra nhạc nằm trong game và dữ liệu riêng của app khác, để không đưa vào thư viện.
 * Kết quả từng thư mục được nhớ lại, nên mỗi lần quét tạo một cái mới.
 */
class GameFolders(private val peek: FolderPeek) {

    private val roots = HashMap<String, String?>()
    private val marked = HashMap<String, Boolean>()

    /** Thư mục game trong cùng chứa [folder]. null = không phải game. */
    fun rootOf(folder: String): String? = roots.getOrPut(folder) {
        val volume = folder.substringBefore(':')
        val parts = folder.substringAfter(':').split('/').filter { it.isNotEmpty() }
        (parts.size downTo 1).firstOrNull { isRoot(volume, parts.take(it), parts.drop(it)) }
            ?.let { key(volume, parts.take(it)) }
    }

    private fun isRoot(volume: String, path: List<String>, below: List<String>): Boolean {
        val name = path.last().lowercase()
        if (name.startsWith('.') || "joiplay" in name || GAME_PACKAGES.any(name::startsWith) || UMA_MUSUME.matches(name)) return true
        val parent = path.getOrNull(path.size - 2)?.lowercase()
        // Dữ liệu tạm của app khác. Trong Music, Download thì có thể là tên người dùng tự đặt.
        if (path[0].lowercase() !in OWN_MUSIC &&
            (name == "cache" || name == "assets" || (parent == "files" && name in APP_SOUNDS))
        ) {
            return true
        }
        if (parent == "android" && (name == "data" || name == "obb")) return true

        // Thư mục chung của máy (Music, Download...) có lẫn file game thì cũng không phải là game.
        if (path.size == 1 && name in PUBLIC_FOLDERS) return false
        // RPG Maker: <game>/audio/bgm, <game>/www/audio/bgm.
        val inside = below.map { it.lowercase() }.let { if (it.firstOrNull() == "www") it.drop(1) else it }
        if (inside.size >= 2 && inside[0] == "audio" && inside[1] in RPG_MAKER_AUDIO) return true

        val folder = key(volume, path)
        return marked.getOrPut(folder) { hasGameFiles(folder) }
    }

    private fun hasGameFiles(folder: String): Boolean {
        fun has(name: String) = peek.has(folder, name)
        if (has(".nomedia")) return true
        if (GAME_FILES.any(::has)) return true
        if (has("Game.exe") && has("Game.ini")) return true // RPG Maker XP, VX
        if (has("renpy") && has("game")) return true
        return peek.names(folder).any { name ->
            val lower = name.lowercase()
            when {
                GAME_ARCHIVES.any(lower::endsWith) || ".rgss" in lower -> true
                // Unity: "Ten_Data" đi cùng "Ten.exe".
                lower.endsWith("_data") -> has("$name/StreamingAssets") || has("$name/Managed") || has(name.dropLast(5) + ".exe")
                else -> false
            }
        }
    }

    private fun key(volume: String, path: List<String>) = "$volume:${path.joinToString("/")}/"

    companion object {
        /** File âm thanh đóng gói của game, kể cả khi bị đổi đuôi như "BGM.cpk.mp3". */
        fun isGameFile(fileName: String): Boolean = GAME_FILE_NAME.containsMatchIn(fileName)

        /** Tên kiểu nhạc nền game: "Battle4", "bgm_012", "se_hit". "Battle Cry" thì không phải. */
        fun hasGameMusicName(fileName: String): Boolean = GAME_MUSIC_NAME.matches(fileName.substringBeforeLast('.'))

        fun isPublicFolder(folder: String): Boolean =
            folder.substringAfter(':').trim('/').lowercase().let { it.isEmpty() || it in PUBLIC_FOLDERS }

        private val GAME_MUSIC_NAME = Regex(
            """(bgm|bgs|se|me|vo|voice|battle|boss|field|map|title|event|quest|jingle|sound)([ _-]?\d+.*|_.*)?""",
            RegexOption.IGNORE_CASE,
        )
        private val UMA_MUSUME = Regex("""[a-z0-9_]+\.([a-z0-9_]+\.)*[a-z0-9_]*umamusume.*""")
        private val OWN_MUSIC = setOf("music", "download", "downloads")
        private val APP_SOUNDS = setOf("sound", "sounds", "audio")

        private val GAME_FILE_NAME =
            Regex("""\.(acb|awb|usm|cpk|bank|wem|pck|rpgmvo)(\.bytes)?$|\.(acb|usm|cpk)\.\w+$""", RegexOption.IGNORE_CASE)

        /** Game để dữ liệu ngoài Android/data. So với đầu tên thư mục, chữ thường. */
        private val GAME_PACKAGES = listOf(
            "com.aniplex.", "com.bilibili.fatego", "com.xiaomeng.fategrandorder", "com.komoe.fgo", "com.netmarble.fgo",
            "com.mihoyo.", "com.hoyoverse.", "com.cognosphere.", "cyou.joiplay.",
            "jp.co.cygames.", "com.cygames.", "com.komoe.kmumamusume",
        )
        private val PUBLIC_FOLDERS = setOf(
            "music", "download", "downloads", "documents", "movies", "pictures", "dcim", "podcasts", "audiobooks",
            "ringtones", "alarms", "notifications", "recordings", "android",
        )
        private val RPG_MAKER_AUDIO = setOf("bgm", "bgs", "me", "se")
        private val GAME_FILES = listOf(
            "js/rpg_core.js", "www/js/rpg_core.js", "js/rmmz_core.js", "www/js/rmmz_core.js", // RPG Maker MV, MZ
            "Game.rgssad", "Game.rgss2a", "Game.rgss3a", "RPG_RT.ldb", // RPG Maker XP, VX, 2000
            "game/script.rpy", "game/script.rpyc", "game/archive.rpa", // Ren'Py
            "UnityPlayer.dll", "data.xp3", // Unity, Kirikiri
        )
        private val GAME_ARCHIVES = listOf(".rpa", ".rpy", ".rpyc", ".pck", ".xp3")
    }
}
