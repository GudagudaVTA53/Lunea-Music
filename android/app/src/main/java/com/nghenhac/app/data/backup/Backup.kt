package com.nghenhac.app.data.backup

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.core.content.edit
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nghenhac.app.data.artwork.ArtworkStore
import com.nghenhac.app.data.db.AppDatabase
import com.nghenhac.app.data.info.SavedLyrics
import com.nghenhac.app.data.info.YOUR_EDIT
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.PlayHistory
import com.nghenhac.app.data.library.PlayLog
import com.nghenhac.app.data.library.PlayStats
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.library.UserLists
import com.nghenhac.app.playback.youTubeId
import com.nghenhac.app.playback.youTubeMediaId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class BackupException(message: String) : Exception(message)

class Backup(
    private val context: Context,
    private val database: AppDatabase,
    private val lists: UserLists,
    private val history: PlayHistory,
    private val artwork: ArtworkStore,
    private val reloadSettings: () -> Unit,
) {
    class Opened internal constructor(
        internal val data: JSONObject,
        internal val covers: Map<String, File>,
        internal val tracks: Map<String, Track>,
        internal val online: Map<String, PlayedSong>,
        val fromPc: Boolean,
        val at: Long,
        val missing: Int,
    ) {
        val playlists = data.list("playlists").length()
        val favorites = data.list("favorites").length()
        val plays = data.list("log").length()
        val lyrics = data.dict("lyrics").length()
        val coverCount = covers.size
        val hasSettings = data.dict("android").dict("settings").length() > 0

        internal fun mediaId(id: String): String? = tracks[id]?.id?.toString() ?: onlineId(id)
    }

    private val temp = File(context.cacheDir, "khoi-phuc")

    suspend fun save(target: Uri) = withContext(NonCancellable + Dispatchers.IO) {
        val tracks = database.trackDao().getAll()
        val saved = lists.current()
        val recent = history.current()
        val known = tracks.mapTo(HashSet()) { it.id }
        val output = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("no file")
        JsonWriter(GZIPOutputStream(output).bufferedWriter()).use { json ->
            json.beginObject()
            json.name("app").value("lunea").name("version").value(VERSION).name("from").value("android").name("at").value(System.currentTimeMillis())
            json.name("songs").beginArray()
            tracks.forEach { json.any(songOf(it)) }
            (saved.online + recent).filter { youTubeId(it.mediaId) != null }.distinctBy { it.mediaId }.forEach { json.any(songOf(it)) }
            json.endArray()
            json.name("favorites").any(JSONArray(saved.favorites.asReversed().map(::sharedId)))
            json.name("playlists").any(
                JSONArray(saved.playlists.map { list -> JSONObject().put("name", list.name).put("songs", JSONArray(list.songs.map(::sharedId))) }),
            )
            json.name("recent").any(JSONArray(recent.map { sharedId(it.mediaId) }))
            json.name("plays").beginObject()
            database.playStatsDao().getAll().forEach { json.name(it.trackId.toString()).any(JSONObject().put("n", it.playCount).put("at", it.lastPlayedAt)) }
            json.endObject()
            json.name("log").beginArray()
            database.playLogDao().getAll().forEach {
                json.any(
                    JSONObject().put("at", it.at).put("id", sharedId(it.mediaId)).put("title", it.title).put("artist", it.artist)
                        .put("ms", it.listenedMs).put("cover", it.artwork?.takeIf(::onWeb)),
                )
            }
            json.endArray()
            val db = database.openHelper.writableDatabase
            json.name("lyrics").beginObject()
            db.rows("lyrics") { id, row ->
                val words = row.optString("content")
                if (words.isEmpty()) return@rows
                row.remove("content")
                json.name(id.toString()).any(row.put("raw", words).put("picked", row.optString("source") == YOUR_EDIT))
            }
            json.endObject()
            json.name("covers").beginObject()
            writeCovers(json, tracks)
            json.endObject()
            json.name("android").beginObject()
            for ((name, table) in TABLES) {
                json.name(name).beginObject()
                db.rows(table) { id, row -> if (id in known) json.name(id.toString()).any(row) }
                json.endObject()
            }
            json.name("settings").any(readSettings())
            json.endObject()
            json.endObject()
        }
    }

    private suspend fun writeCovers(json: JsonWriter, tracks: List<Track>) {
        val written = HashMap<String, Long>()
        for (track in tracks) {
            val path = database.artworkDao().get(track.contentUri)?.takeIf { it.picked }?.path ?: continue
            val first = written[path]
            if (first != null) {
                json.name(track.id.toString()).value("@$first")
                continue
            }
            val bytes = try {
                File(path).readBytes()
            } catch (_: IOException) {
                continue
            }
            json.name(track.id.toString()).value(Base64.encodeToString(bytes, Base64.NO_WRAP))
            written[path] = track.id
        }
    }

    suspend fun open(file: Uri): Opened = withContext(Dispatchers.IO) {
        temp.deleteRecursively()
        val data = JSONObject()
        val covers = HashMap<String, File>()
        try {
            val input = context.contentResolver.openInputStream(file) ?: throw IOException("no file")
            input.use {
                val json = JsonReader(GZIPInputStream(it.buffered()).bufferedReader())
                json.beginObject()
                while (json.hasNext()) {
                    when (val name = json.nextName()) {
                        "covers" -> readCovers(json, covers)
                        "pc" -> json.skipValue()
                        else -> json.any()?.let { data.put(name, it) }
                    }
                }
                json.endObject()
            }
        } catch (_: IOException) {
            throw BackupException(NOT_OURS)
        } catch (_: IllegalStateException) {
            throw BackupException(NOT_OURS)
        } catch (_: IllegalArgumentException) {
            throw BackupException(NOT_OURS)
        }
        if (data.optString("app") != "lunea") throw BackupException(NOT_OURS)
        if (data.optInt("version") > VERSION) throw BackupException("File này từ bản Lunéa mới hơn, cập nhật app rồi thử lại nha")

        val finder = SongFinder(database.trackDao().getAll())
        val tracks = HashMap<String, Track>()
        val online = HashMap<String, PlayedSong>()
        data.list("songs").objects().forEach { song ->
            val id = song.optString("id")
            val title = song.optString("title")
            val artist = song.optString("artist")
            val seconds = song.optDouble("duration", 0.0)
            val onlineId = onlineId(id)
            if (onlineId != null) {
                online[onlineId] = PlayedSong(onlineId, title, artist, song.optString("cover").takeIf(::onWeb), song.optBoolean("video"), (seconds * 1000).toLong())
            } else {
                finder.find(song.optString("path"), title, artist, seconds)?.let { tracks[id] = it }
            }
        }
        val listed = data.list("playlists").objects().flatMap { it.list("songs").texts() }
        val used = (listed + data.list("favorites").texts()).toSet()
        Opened(
            data = data,
            covers = covers,
            tracks = tracks,
            online = online,
            fromPc = data.optString("from") == "pc",
            at = data.optLong("at"),
            missing = used.count { it !in tracks && onlineId(it) == null },
        )
    }

    private fun readCovers(json: JsonReader, covers: MutableMap<String, File>) {
        temp.mkdirs()
        json.beginObject()
        while (json.hasNext()) {
            val id = json.nextName()
            val text = json.nextString()
            if (text.startsWith("@")) {
                covers[text.drop(1)]?.let { covers[id] = it }
            } else {
                val file = File(temp, "${covers.size}.jpg")
                file.writeBytes(Base64.decode(text, Base64.DEFAULT))
                covers[id] = file
            }
        }
        json.endObject()
    }

    suspend fun use(opened: Opened, withSettings: Boolean) = withContext(NonCancellable + Dispatchers.IO) {
        val data = opened.data
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            for ((name, table) in TABLES) {
                val columns = db.query("SELECT * FROM `$table` LIMIT 0").use { it.columnNames.toSet() }
                data.dict("android").dict(name).entries().forEach { (id, row) ->
                    opened.tracks[id]?.let { fill(db, table, columns, it.id, row) }
                }
            }
            restoreLyrics(opened)
            restorePlays(opened)
        }
        restoreCovers(opened)
        fun ids(from: JSONArray) = from.texts().mapNotNull(opened::mediaId).filter { youTubeId(it) == null || it in opened.online }
        lists.restore(
            favorites = ids(data.list("favorites")),
            online = opened.online,
            playlists = data.list("playlists").objects().map { list ->
                list.optString("name").ifBlank { "Playlist" }.take(200) to ids(list.list("songs")).distinct()
            },
        ).join()
        history.restore(
            data.list("recent").texts().mapNotNull { id ->
                opened.tracks[id]?.let { PlayedSong(it.id.toString(), it.title, it.artist, it.contentUri) } ?: opened.online[onlineId(id)]
            },
        ).join()
        if (withSettings) {
            writeSettings(data.dict("android").dict("settings"))
            reloadSettings()
        }
        temp.deleteRecursively()
    }

    private suspend fun restoreLyrics(opened: Opened) {
        val dao = database.infoDao()
        opened.data.dict("lyrics").entries().forEach { (id, words) ->
            val track = opened.tracks[id] ?: return@forEach
            val raw = words.optString("raw")
            if (raw.isBlank() || dao.lyrics(track.id)?.content?.isNotEmpty() == true) return@forEach
            fun text(name: String) = words.optString(name).ifEmpty { null }
            dao.saveLyrics(
                SavedLyrics(
                    trackId = track.id,
                    source = text("source") ?: if (words.optBoolean("picked")) YOUR_EDIT else "Lunéa PC",
                    content = raw,
                    translated = text("translated"),
                    translatedBy = text("translated_by"),
                    romanized = text("romanized"),
                    romanizedBy = text("romanized_by"),
                ),
            )
        }
    }

    private suspend fun restorePlays(opened: Opened) {
        val stats = database.playStatsDao()
        opened.data.dict("plays").entries().forEach { (id, plays) ->
            val track = opened.tracks[id] ?: return@forEach
            val old = stats.get(track.id)
            stats.upsert(PlayStats(track.id, maxOf(plays.optInt("n"), old?.playCount ?: 0), maxOf(plays.optLong("at"), old?.lastPlayedAt ?: 0)))
        }
        val log = database.playLogDao()
        val known = log.getAll().mapTo(HashSet()) { it.at }
        val added = opened.data.list("log").objects().mapNotNull { play ->
            val at = play.optLong("at")
            val id = play.optString("id")
            if (at <= 0 || id.isEmpty() || !known.add(at)) return@mapNotNull null
            PlayLog(
                at = at,
                mediaId = opened.mediaId(id) ?: (GONE + id.removePrefix(GONE)),
                title = play.optString("title"),
                artist = play.optString("artist"),
                artwork = opened.tracks[id]?.contentUri ?: play.optString("cover").takeIf(::onWeb),
                listenedMs = play.optLong("ms").coerceAtLeast(0),
            )
        }
        added.chunked(500).forEach { log.upsert(it) }
    }

    private suspend fun restoreCovers(opened: Opened) {
        opened.covers.entries.groupBy({ it.value }, { it.key }).forEach { (file, ids) ->
            val uris = ids.mapNotNull { opened.tracks[it]?.contentUri }.distinct().filter { database.artworkDao().get(it)?.picked != true }
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, size)
            if (uris.isNotEmpty() && size.outWidth > 0) artwork.useJpeg(uris, file.readBytes())
        }
    }

    private fun fill(db: SupportSQLiteDatabase, table: String, columns: Set<String>, id: Long, row: JSONObject) {
        val old = db.query("SELECT * FROM `$table` WHERE `$KEY` = ?", arrayOf<Any>(id)).use { if (it.moveToFirst()) it.row() else null }
        val values = ContentValues()
        for (name in row.keys()) {
            if (name !in columns || name == KEY || old != null && !old.emptyAt(name)) continue
            when (val value = row.get(name)) {
                is String -> values.put(name, value)
                is Long -> values.put(name, value)
                is Double -> values.put(name, value)
            }
        }
        if (old == null) {
            values.put(KEY, id)
            db.insert(table, SQLiteDatabase.CONFLICT_IGNORE, values)
        } else if (values.size() > 0) {
            db.update(table, SQLiteDatabase.CONFLICT_IGNORE, values, "`$KEY` = ?", arrayOf<Any>(id))
        }
    }

    private fun JSONObject.emptyAt(name: String) = !has(name) || optString(name) in EMPTY || name == "hidden" && optLong(name) == 0L

    private fun prefs(name: String): SharedPreferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun readSettings() = JSONObject().also { all ->
        SETTINGS.forEach { file ->
            val values = JSONObject()
            prefs(file).all.filterKeys { it !in THIS_DEVICE }.forEach { (name, value) ->
                val typed = when (value) {
                    is String -> JSONArray().put("text").put(value)
                    is Boolean -> JSONArray().put("bool").put(value)
                    is Int -> JSONArray().put("int").put(value)
                    is Long -> JSONArray().put("long").put(value)
                    is Float -> JSONArray().put("float").put(value.toDouble())
                    is Set<*> -> JSONArray().put("set").put(JSONArray(value))
                    else -> null
                }
                if (typed != null) values.put(name, typed)
            }
            all.put(file, values)
        }
    }

    private fun writeSettings(all: JSONObject) = SETTINGS.forEach { file ->
        val values = all.dict(file)
        prefs(file).edit {
            values.keys().asSequence().filter { it !in THIS_DEVICE }.forEach { name ->
                val value = values.optJSONArray(name) ?: return@forEach
                when (value.optString(0)) {
                    "text" -> putString(name, value.optString(1))
                    "bool" -> putBoolean(name, value.optBoolean(1))
                    "int" -> putInt(name, value.optInt(1))
                    "long" -> putLong(name, value.optLong(1))
                    "float" -> putFloat(name, value.optDouble(1, 0.0).toFloat())
                    "set" -> putStringSet(name, value.optJSONArray(1)?.texts().orEmpty().toSet())
                }
            }
        }
    }

    private fun songOf(track: Track) = JSONObject()
        .put("id", track.id.toString())
        .put("path", "${track.folder.trim('/')}/${track.fileName}".trimStart('/'))
        .put("title", track.title)
        .put("artist", track.artist.takeIf { it != MediaStoreScanner.UNKNOWN_ARTIST }.orEmpty())
        .put("album", track.album.takeIf { it != MediaStoreScanner.UNKNOWN_ALBUM }.orEmpty())
        .put("duration", track.durationMs / 1000.0)

    private fun songOf(song: PlayedSong) = JSONObject()
        .put("id", sharedId(song.mediaId))
        .put("title", song.title)
        .put("artist", song.artist)
        .put("duration", song.durationMs / 1000.0)
        .put("cover", song.artwork?.takeIf(::onWeb))
        .put("video", song.video)

    private companion object {
        const val VERSION = 1
        const val KEY = "track_id"
        const val GONE = "?"
        const val NOT_OURS = "File này không phải bản sao lưu của Lunéa"
        val TABLES = mapOf("labels" to "track_labels", "info" to "track_info")
        val SETTINGS = listOf("appearance_settings", "audio_settings", "library_settings", "playback_settings", "lyrics", "info_sources")
        val THIS_DEVICE = setOf("folders_include", "folders_exclude")
        val EMPTY = setOf("", "[]", "{}")
        val VIDEO_ID = Regex("yt-[\\w-]{6,20}")

        fun sharedId(mediaId: String) = youTubeId(mediaId)?.let { "yt-$it" } ?: mediaId

        fun onlineId(id: String) = if (VIDEO_ID.matches(id)) youTubeMediaId(id.removePrefix("yt-")) else null

        fun onWeb(address: String) = address.startsWith("https://")

        inline fun SupportSQLiteDatabase.rows(table: String, each: (Long, JSONObject) -> Unit) = query("SELECT * FROM `$table`").use { cursor ->
            val key = cursor.getColumnIndexOrThrow(KEY)
            while (cursor.moveToNext()) each(cursor.getLong(key), cursor.row().apply { remove(KEY) })
        }

        fun Cursor.row() = JSONObject().also { row ->
            for (i in 0 until columnCount) when (getType(i)) {
                Cursor.FIELD_TYPE_INTEGER -> row.put(getColumnName(i), getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> row.put(getColumnName(i), getDouble(i))
                Cursor.FIELD_TYPE_STRING -> row.put(getColumnName(i), getString(i))
            }
        }
    }
}

private fun JSONObject.list(name: String): JSONArray = optJSONArray(name) ?: JSONArray()

private fun JSONObject.dict(name: String): JSONObject = optJSONObject(name) ?: JSONObject()

private fun JSONObject.entries(): List<Pair<String, JSONObject>> = keys().asSequence().mapNotNull { name -> optJSONObject(name)?.let { name to it } }.toList()

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONArray.texts(): List<String> = (0 until length()).map { optString(it) }

private fun JsonWriter.any(value: Any?) {
    when (value) {
        is JSONObject -> {
            beginObject()
            value.keys().forEach { name(it).any(value.get(it)) }
            endObject()
        }
        is JSONArray -> {
            beginArray()
            for (i in 0 until value.length()) any(value.get(i))
            endArray()
        }
        is String -> value(value)
        is Boolean -> value(value)
        is Number -> value(value)
        else -> nullValue()
    }
}

private fun JsonReader.any(): Any? = when (peek()) {
    JsonToken.BEGIN_OBJECT -> JSONObject().also {
        beginObject()
        while (hasNext()) {
            val name = nextName()
            any()?.let { value -> it.put(name, value) }
        }
        endObject()
    }
    JsonToken.BEGIN_ARRAY -> JSONArray().also {
        beginArray()
        while (hasNext()) any()?.let(it::put)
        endArray()
    }
    JsonToken.STRING -> nextString()
    JsonToken.BOOLEAN -> nextBoolean()
    JsonToken.NUMBER -> nextString().let { it.toLongOrNull() ?: it.toDouble() }
    else -> {
        nextNull()
        null
    }
}
