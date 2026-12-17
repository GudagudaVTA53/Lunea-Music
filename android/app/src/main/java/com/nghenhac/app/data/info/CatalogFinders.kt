package com.nghenhac.app.data.info

import com.nghenhac.app.data.sorting.Language
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Base64
import kotlin.math.abs

/** Một trang biết trả lời về bài hát. Không thấy thì trả về null. */
internal fun interface Finder {
    suspend fun find(query: SongQuery): SourceFind?
}

internal fun enc(text: String): String = URLEncoder.encode(text, "UTF-8")

internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() && it != "null" }

internal fun JSONObject.str(name: String): String? =
    if (isNull(name)) null else optString(name).trim().takeIf { it.isNotEmpty() }

/** Chọn bài khớp nhất. null = không có bài nào đủ giống. */
internal fun <T> List<T>.bestFor(query: SongQuery, hit: (T) -> SongHit): T? =
    map { it to SongMatch.score(query, hit(it)) }.filter { it.second >= SongMatch.ENOUGH }.maxByOrNull { it.second }?.first

/** Thử lần lượt vài tên của bài (tên gốc, phiên âm...) tới khi có kết quả. */
internal suspend fun <T : Any> SongQuery.tryTitles(max: Int = 2, search: suspend (String) -> T?): T? {
    for (title in titles.take(max)) search(title)?.let { return it }
    return null
}

/** "tên bài nghệ sĩ" để gõ vào ô tìm kiếm của các trang. */
internal fun SongQuery.words(title: String): String = enc(listOfNotNull(title, artist).joinToString(" "))

/** Lỗi mạng ở phần phụ thì bỏ qua phần đó, vẫn giữ kết quả chính. */
internal suspend fun <T> orNull(block: suspend () -> T): T? = try {
    block()
} catch (_: IOException) {
    null
} catch (_: JSONException) {
    null
}

internal fun trackNumber(number: Int, total: Int): String? = when {
    number <= 0 -> null
    total > 0 -> "$number/$total"
    else -> "$number"
}

/** MusicBrainz: ca sĩ, người viết nhạc, viết lời, ngôn ngữ, năm. Ảnh bìa lấy từ Cover Art Archive. */
internal class MusicBrainz(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val found = query.isrc?.let { search(query, "isrc:${it.filter(Char::isLetterOrDigit)}") }
            ?: query.tryTitles { title ->
                val artist = query.artist?.let { " AND artist:\"${plain(it)}\"" }.orEmpty()
                search(query, "recording:\"${plain(title)}\"$artist")
            } ?: return null
        val (record, hit) = found
        val out = FindBuilder("MusicBrainz")
        out.add(InfoField.ORIGINAL_TITLE, record.str("title"))
        out.addAll(InfoField.SINGER, hit.artists.take(1))
        out.add(InfoField.YEAR, record.str("first-release-date")?.take(4))

        val release = pickRelease(record, query)
        if (release != null) {
            out.add(InfoField.ALBUM, release.str("title"))
            out.add(
                InfoField.TRACK_NUMBER,
                release.optJSONArray("media").objects().firstOrNull()?.optJSONArray("track").objects().firstOrNull()?.str("number"),
            )
            val group = release.optJSONObject("release-group")?.str("id")
            if (group != null) {
                val sure = SongMatch.coverIsSure(query, SongHit(hit.titles, hit.artists, release.str("title"), hit.durationMs))
                out.cover(frontCover(group), sure)
            }
        }
        val id = record.str("id")
        if (id != null) {
            out.link("MusicBrainz", "https://musicbrainz.org/recording/$id")
            orNull { credits(id, out) }
        }
        return out.build()
    }

    private suspend fun search(query: SongQuery, text: String): Pair<JSONObject, SongHit>? {
        val reply = JSONObject(net.text("https://musicbrainz.org/ws/2/recording?fmt=json&limit=15&query=${enc(text)}"))
        fun hit(r: JSONObject): SongHit {
            val credits = r.optJSONArray("artist-credit").objects()
            val joined = credits.joinToString("") { it.optString("name") + it.optString("joinphrase") }
            val names = credits.flatMap { c ->
                val artist = c.optJSONObject("artist")
                listOfNotNull(c.str("name"), artist?.str("name"), artist?.str("sort-name")) +
                    artist?.optJSONArray("aliases").objects().mapNotNull { it.str("name") }
            }
            return SongHit(
                titles = listOfNotNull(r.str("title")) + r.optJSONArray("aliases").objects().mapNotNull { it.str("name") },
                artists = listOf(joined) + names,
                durationMs = r.optLong("length").takeIf { it > 0 },
            )
        }
        val best = reply.optJSONArray("recordings").objects().bestFor(query, ::hit) ?: return null
        return best to hit(best)
    }

    /** Ưu tiên đúng album trong máy, rồi tới bản phát hành chính thức. */
    private fun pickRelease(record: JSONObject, query: SongQuery): JSONObject? {
        val releases = record.optJSONArray("releases").objects()
        query.album?.let { album ->
            releases.firstOrNull { SongMatch.similarity(album, it.optString("title")) >= 0.85 }?.let { return it }
        }
        fun isMix(r: JSONObject) = (r.optJSONObject("release-group")?.optJSONArray("secondary-types")?.length() ?: 0) > 0
        return releases.minByOrNull { (if (it.optString("status") == "Official") 0 else 2) + (if (isMix(it)) 1 else 0) }
    }

    private suspend fun frontCover(group: String): String? = orNull {
        val images = JSONObject(net.text("https://coverartarchive.org/release-group/$group")).optJSONArray("images").objects()
        val front = images.firstOrNull { it.optBoolean("front") } ?: images.firstOrNull()
        val sizes = front?.optJSONObject("thumbnails")
        sizes?.str("1200") ?: sizes?.str("500") ?: front?.str("image")
    }

    private suspend fun credits(id: String, out: FindBuilder) {
        val url = "https://musicbrainz.org/ws/2/recording/$id?fmt=json&inc=artist-rels+work-rels+work-level-rels+isrcs+genres"
        val record = JSONObject(net.text(url))
        val relations = record.optJSONArray("relations").objects()
        val works = relations.mapNotNull { it.optJSONObject("work") }
        val all = relations + works.flatMap { it.optJSONArray("relations").objects() }
        fun people(type: String) = all.filter { it.optString("type") == type }.mapNotNull { it.optJSONObject("artist")?.str("name") }
        val writers = people("writer")
        out.addAll(InfoField.COMPOSER, people("composer").ifEmpty { writers })
        out.addAll(InfoField.LYRICIST, people("lyricist").ifEmpty { writers })
        out.addAll(InfoField.ARRANGER, people("arranger"))
        out.add(InfoField.LANGUAGE, works.firstNotNullOfOrNull { languageName(it.str("language")) })
        out.add(InfoField.ISRC, record.optJSONArray("isrcs").strings().firstOrNull())
        out.addAll(
            InfoField.GENRE,
            record.optJSONArray("genres").objects().sortedByDescending { it.optInt("count") }.take(3).map { it.str("name") },
        )
    }

    private fun plain(text: String) = text.replace(Regex("[\"\\\\]"), " ").trim()
}

/** iTunes Search: album, năm, thể loại, ảnh bìa lớn. */
internal class ITunes(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val countries = when (query.language) {
            Language.JAPANESE -> listOf("JP")
            Language.CHINESE -> listOf("TW", "CN")
            Language.KOREAN -> listOf("KR")
            Language.VIETNAMESE -> listOf("VN")
            else -> listOf("US")
        }
        fun hit(r: JSONObject) = SongHit(
            listOfNotNull(r.str("trackName"), r.str("trackCensoredName")), listOfNotNull(r.str("artistName")),
            r.str("collectionName"), r.optLong("trackTimeMillis").takeIf { it > 0 },
        )
        for (country in countries) {
            val song = query.tryTitles { title ->
                val url = "https://itunes.apple.com/search?media=music&entity=song&limit=15&country=$country&term=${query.words(title)}"
                JSONObject(net.text(url)).optJSONArray("results").objects().bestFor(query, ::hit)
            } ?: continue
            val out = FindBuilder("iTunes")
            out.add(InfoField.ORIGINAL_TITLE, song.str("trackName"))
            out.add(InfoField.SINGER, song.str("artistName"))
            out.add(InfoField.ALBUM, song.str("collectionName"))
            out.add(InfoField.YEAR, song.str("releaseDate")?.take(4))
            out.add(InfoField.GENRE, song.str("primaryGenreName"))
            out.add(InfoField.TRACK_NUMBER, trackNumber(song.optInt("trackNumber"), song.optInt("trackCount")))
            out.cover(song.str("artworkUrl100")?.replace("100x100", "1000x1000"), SongMatch.coverIsSure(query, hit(song)))
            out.link("iTunes", song.str("trackViewUrl"))
            return out.build()
        }
        return null
    }
}

internal class Deezer(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        fun hit(r: JSONObject) = SongHit(
            listOfNotNull(r.str("title"), r.str("title_short")), listOfNotNull(r.optJSONObject("artist")?.str("name")),
            r.optJSONObject("album")?.str("title"), r.optLong("duration") * 1000,
        )
        val byCode = query.isrc?.let { code ->
            orNull { JSONObject(net.text("https://api.deezer.com/track/isrc:${enc(code)}")) }?.takeIf { it.has("id") }
        }
        val song = byCode ?: query.tryTitles { title ->
            JSONObject(net.text("https://api.deezer.com/search?limit=15&q=${query.words(title)}"))
                .optJSONArray("data").objects().bestFor(query, ::hit)
        } ?: return null
        val full = if (byCode != null) song
        else orNull { JSONObject(net.text("https://api.deezer.com/track/${song.optLong("id")}")) } ?: song
        val album = song.optJSONObject("album")
        val out = FindBuilder("Deezer")
        out.add(InfoField.ORIGINAL_TITLE, song.str("title"))
        out.addAll(
            InfoField.SINGER,
            full.optJSONArray("contributors").objects().map { it.str("name") }.ifEmpty { listOf(song.optJSONObject("artist")?.str("name")) },
        )
        out.add(InfoField.ALBUM, album?.str("title"))
        out.add(InfoField.YEAR, full.str("release_date")?.take(4))
        out.add(InfoField.TRACK_NUMBER, trackNumber(full.optInt("track_position"), 0))
        out.add(InfoField.ISRC, full.str("isrc"))
        out.cover(album?.str("cover_xl"), SongMatch.coverIsSure(query, hit(song)))
        out.link("Deezer", song.str("link"))
        return out.build()
    }
}

/** Spotify: chỉ lấy thông tin và ảnh bìa, không có lời. Cần Client ID và Client Secret của người dùng. */
internal class Spotify(private val net: Net, private val settings: SourceSettings) : Finder {
    private val lock = Mutex()
    private var token: String? = null
    private var tokenFor: String? = null
    private var expiresAt = 0L

    /** Mã tạm chỉ nằm trong bộ nhớ, hết hạn thì xin lại. */
    private suspend fun token(): String? = lock.withLock {
        val id = settings.key(SourceKey.SPOTIFY_ID) ?: return@withLock null
        val secret = settings.key(SourceKey.SPOTIFY_SECRET) ?: return@withLock null
        val pair = Base64.getEncoder().encodeToString("$id:$secret".toByteArray())
        if (token == null || tokenFor != pair || System.currentTimeMillis() >= expiresAt) {
            val reply = JSONObject(
                net.text(
                    "https://accounts.spotify.com/api/token",
                    mapOf("Authorization" to "Basic $pair"),
                    body = "grant_type=client_credentials",
                    type = "application/x-www-form-urlencoded",
                ),
            )
            token = reply.str("access_token")
            tokenFor = pair
            expiresAt = System.currentTimeMillis() + (reply.optLong("expires_in", 3600) - 60) * 1000
        }
        token
    }

    override suspend fun find(query: SongQuery): SourceFind? {
        val auth = mapOf("Authorization" to "Bearer ${token() ?: return null}")
        fun hit(r: JSONObject) = SongHit(
            listOfNotNull(r.str("name")), r.optJSONArray("artists").objects().mapNotNull { it.str("name") },
            r.optJSONObject("album")?.str("name"), r.optLong("duration_ms"),
        )
        val song = query.tryTitles { title ->
            JSONObject(net.text("https://api.spotify.com/v1/search?type=track&limit=10&q=${query.words(title)}", auth))
                .optJSONObject("tracks")?.optJSONArray("items").objects()
                .filter { query.durationMs <= 0 || abs(it.optLong("duration_ms") - query.durationMs) <= 3_000 }
                .bestFor(query, ::hit)
        } ?: return null
        val album = song.optJSONObject("album")
        val out = FindBuilder("Spotify")
        out.add(InfoField.ORIGINAL_TITLE, song.str("name"))
        out.addAll(InfoField.SINGER, hit(song).artists)
        out.add(InfoField.ALBUM, album?.str("name"))
        out.add(InfoField.YEAR, album?.str("release_date")?.take(4))
        out.add(InfoField.TRACK_NUMBER, trackNumber(song.optInt("track_number"), album?.optInt("total_tracks") ?: 0))
        out.add(InfoField.ISRC, song.optJSONObject("external_ids")?.str("isrc"))
        out.cover(
            album?.optJSONArray("images").objects().maxByOrNull { it.optInt("width") }?.str("url"),
            SongMatch.coverIsSure(query, hit(song)),
        )
        out.link("Spotify", song.optJSONObject("external_urls")?.str("spotify"))
        song.optJSONArray("artists").objects().firstOrNull()?.str("id")?.let { id ->
            val artist = orNull { JSONObject(net.text("https://api.spotify.com/v1/artists/$id", auth)) }
            out.addAll(InfoField.GENRE, artist?.optJSONArray("genres").strings().take(3))
        }
        return out.build()
    }
}

internal class LastFm(private val net: Net, private val settings: SourceSettings) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val key = settings.key(SourceKey.LASTFM) ?: return null
        val artist = query.artist ?: return null
        val song = query.tryTitles { title ->
            val url = "https://ws.audioscrobbler.com/2.0/?method=track.getInfo&format=json&autocorrect=1" +
                "&api_key=${enc(key)}&artist=${enc(artist)}&track=${enc(title)}"
            JSONObject(net.text(url)).optJSONObject("track")
        } ?: return null
        val name = song.optJSONObject("artist")?.str("name")
        val album = song.optJSONObject("album")
        val hit = SongHit(
            listOfNotNull(song.str("name")), listOfNotNull(name), album?.str("title"), song.optLong("duration").takeIf { it > 0 },
        )
        if (SongMatch.score(query, hit) < SongMatch.ENOUGH) return null
        val out = FindBuilder("Last.fm")
        out.add(InfoField.ORIGINAL_TITLE, song.str("name"))
        out.add(InfoField.SINGER, name)
        out.add(InfoField.ALBUM, album?.str("title"))
        out.addAll(InfoField.GENRE, song.optJSONObject("toptags")?.optJSONArray("tag").objects().take(3).map { it.str("name") })
        out.cover(album?.optJSONArray("image").objects().lastOrNull()?.str("#text"), sure = false)
        out.link("Last.fm", song.str("url"))
        return out.build()
    }
}

internal class Discogs(private val net: Net, private val settings: SourceSettings) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val key = settings.key(SourceKey.DISCOGS) ?: return null
        val artist = query.artist ?: return null
        val release = query.tryTitles { title ->
            val url = "https://api.discogs.com/database/search?type=release&per_page=10&artist=${enc(artist)}&track=${enc(title)}"
            JSONObject(net.text(url, mapOf("Authorization" to "Discogs token=$key"))).optJSONArray("results").objects()
                .firstOrNull { SongMatch.similarity(it.optString("title").substringBefore(" - "), artist) >= 0.7 }
        } ?: return null
        // Tên ghi dạng "Nghệ sĩ - Album".
        val album = release.optString("title").substringAfter(" - ", "").ifBlank { null }
        val out = FindBuilder("Discogs")
        out.add(InfoField.ALBUM, album)
        out.add(InfoField.YEAR, release.str("year"))
        out.addAll(InfoField.GENRE, (release.optJSONArray("genre").strings() + release.optJSONArray("style").strings()).take(3))
        out.add(InfoField.LABEL, release.optJSONArray("label").strings().firstOrNull())
        val sure = album != null && query.album != null && SongMatch.similarity(album, query.album) >= 0.85
        out.cover(release.str("cover_image")?.takeIf { "spacer" !in it }, sure)
        out.link("Discogs", release.str("uri")?.let { "https://www.discogs.com$it" })
        return out.build()
    }
}

/** Genius: người viết bài. Không lấy lời. */
internal class Genius(private val net: Net, private val settings: SourceSettings) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val key = settings.key(SourceKey.GENIUS) ?: return null
        val artist = query.artist ?: return null
        val auth = mapOf("Authorization" to "Bearer $key")
        // Genius không cho biết thời lượng nên tên và nghệ sĩ đều phải khớp.
        val noTime = query.copy(durationMs = 0)
        val found = query.tryTitles { title ->
            JSONObject(net.text("https://api.genius.com/search?q=${enc("$title $artist")}", auth))
                .optJSONObject("response")?.optJSONArray("hits").objects()
                .mapNotNull { it.optJSONObject("result") }
                .bestFor(noTime) { r ->
                    SongHit(listOfNotNull(r.str("title")), listOfNotNull(r.optJSONObject("primary_artist")?.str("name")))
                }
        } ?: return null
        val song = orNull { JSONObject(net.text("https://api.genius.com/songs/${found.optLong("id")}?text_format=plain", auth)) }
            ?.optJSONObject("response")?.optJSONObject("song") ?: found
        fun people(name: String) = song.optJSONArray(name).objects().map { it.str("name") }
        val album = song.optJSONObject("album")
        val out = FindBuilder("Genius")
        out.add(InfoField.ORIGINAL_TITLE, song.str("title"))
        out.add(InfoField.SINGER, song.optJSONObject("primary_artist")?.str("name"))
        out.addAll(InfoField.COMPOSER, people("writer_artists"))
        out.addAll(InfoField.LYRICIST, people("writer_artists"))
        out.addAll(InfoField.ARRANGER, people("producer_artists"))
        out.add(InfoField.ALBUM, album?.str("name"))
        out.add(InfoField.YEAR, song.str("release_date")?.take(4))
        out.add(InfoField.LANGUAGE, languageName(song.str("language")))
        out.cover(album?.str("cover_art_url"), sure = false)
        out.link("Genius", song.str("url"))
        return out.build()
    }
}
