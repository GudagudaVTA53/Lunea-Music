package com.nghenhac.app.data.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import com.metrolist.innertubex.pages.AlbumItem
import com.metrolist.innertubex.pages.ArtistItem
import com.metrolist.innertubex.pages.BrowseLink
import com.metrolist.innertubex.pages.EpisodeItem
import com.metrolist.innertubex.pages.PageContinuation
import com.metrolist.innertubex.pages.PlaylistItem
import com.metrolist.innertubex.pages.PodcastItem
import com.metrolist.innertubex.pages.Section
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.YTItem
import com.metrolist.innertubex.pages.albumPage
import com.metrolist.innertubex.pages.artistPage
import com.metrolist.innertubex.pages.browsePage
import com.metrolist.innertubex.pages.home
import com.metrolist.innertubex.pages.lyrics
import com.metrolist.innertubex.pages.moreItems
import com.metrolist.innertubex.pages.moreSearchResults
import com.metrolist.innertubex.pages.moreSections
import com.metrolist.innertubex.pages.playlistPage
import com.metrolist.innertubex.pages.searchPage
import com.metrolist.innertubex.pages.syncedLyrics
import com.metrolist.innertubex.pages.watchQueue
import com.nghenhac.app.data.info.Lrc
import com.nghenhac.app.data.info.LyricLine
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException

/** Tạo phần gọi mạng cho InnerTubeX. */
fun youTubeHttp() = HttpClient(OkHttp) {
    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        })
    }
    install(ContentEncoding) {
        gzip()
        deflate()
    }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 30_000
    }
}

fun innerTube(http: HttpClient) = InnerTube(http).also { it.locale = YouTubeLocale("VN", "vi") }

/**
 * Trang chủ, tìm kiếm, album, nghệ sĩ, playlist, thư viện của YouTube Music.
 * Dùng thư viện InnerTubeX của dự án Metrolist (GPL-3.0), xem docs/giay-phep/metrolist.md.
 */
class YouTubeRepository(private val tube: InnerTube) {

    private val captions = YouTubeCaptions(tube)

    suspend fun open(place: YouTubePlace): YouTubePage = when (place) {
        is YouTubePlace.Home -> tube.home(place.chip?.params).let { page ->
            YouTubePage(
                chips = page.chips,
                sections = page.sections.usable(),
                next = page.continuation.next(NextPage.Kind.SECTIONS),
            )
        }
        is YouTubePlace.Search -> tube.searchPage(place.query, place.filter.filter).let { page ->
            YouTubePage(
                sections = page.sections.usable(),
                vertical = true,
                next = page.continuation.next(NextPage.Kind.SEARCH),
            )
        }
        is YouTubePlace.Library -> when (place.kind) {
            YouTubeLibrary.LIKED -> playlist(place.kind.browseId)
            else -> browse(place.kind.browseId, null, login = true).copy(title = null, vertical = true)
        }
        is YouTubePlace.Item -> when (val item = place.item) {
            is AlbumItem -> album(item)
            is ArtistItem -> artist(item.id)
            is PlaylistItem -> playlist(item.id)
            is BrowseLink -> when {
                item.id.startsWith("VL") -> playlist(item.id)
                item.id.startsWith("MPREb") -> album(AlbumItem(item.id, item.title, item.thumbnail, emptyList()))
                item.id.startsWith("UC") && item.params == null -> artist(item.id)
                else -> browse(item.id, item.params).let { if (it.title == null) it.copy(title = item.title) else it }
            }
            is SongItem, is EpisodeItem, is PodcastItem -> throw IOException("not a page")
        }
    }

    /** Tải trang kế rồi nối vào [page]. */
    suspend fun more(page: YouTubePage): YouTubePage {
        val next = page.next ?: return page
        if (next.kind == NextPage.Kind.SECTIONS) {
            val more = tube.moreSections(next.token)
            return page.copy(sections = page.sections + more.sections.usable(), next = more.continuation.next(next.kind, next.token))
        }
        val more = if (next.kind == NextPage.Kind.SEARCH) tube.moreSearchResults(next.token) else tube.moreItems(next.token)
        val last = page.sections.lastOrNull() ?: Section(null, emptyList())
        return page.copy(
            sections = page.sections.dropLast(1) + last.copy(items = last.items + more.items.filter(::isUsable)),
            next = more.continuation.next(next.kind, next.token),
        )
    }

    /** Các bài nên nghe tiếp sau bài [videoId], bỏ chính nó ra. */
    suspend fun radio(videoId: String): List<SongItem> =
        tube.watchQueue(videoId, "RDAMVM$videoId").items.items.filter { it.id != videoId }.distinctBy { it.id }

    suspend fun suggestions(query: String): List<String> {
        val root = Json.parseToJsonElement(tube.getSearchSuggestions(YouTubeClient.WEB_REMIX, query).bodyAsText())
        return root["contents"][0]["searchSuggestionsSectionRenderer"]["contents"].list().mapNotNull { row ->
            row["searchSuggestionRenderer"]["suggestion"]["runs"].list()
                .joinToString("") { (it["text"] as? JsonPrimitive)?.contentOrNull.orEmpty() }.ifBlank { null }
        }
    }

    /** Lời của bài, kèm Vietsub nếu video có sẵn phụ đề tiếng Việt. null = YouTube không có lời. */
    suspend fun lyrics(videoId: String): YouTubeLyrics? = coroutineScope {
        val captions = async { quietly { captions.read(videoId) } }
        val text = quietly { musicLyrics(videoId) }
        combineLyrics(text.getOrNull(), captions.await().getOrNull()) ?: text.exceptionOrNull()?.let { throw it }
    }

    private inline fun <T> quietly(block: () -> T): Result<T> =
        runCatching(block).onFailure { if (it is CancellationException) throw it }

    /** Lời dạng LRC nếu có giờ, không thì chữ thường. */
    private suspend fun musicLyrics(videoId: String): String? {
        val id = tube.watchQueue(videoId).lyricsBrowseId ?: return null
        val synced = runCatching { tube.syncedLyrics(id) }.getOrNull()?.lines.orEmpty()
        if (synced.isNotEmpty()) {
            return Lrc.write(synced.map { LyricLine(it.startMillis.toLong(), it.text) })
        }
        return tube.lyrics(id)?.text
    }

    /** Video hợp nhất với một bài chỉ có tiếng. */
    suspend fun findVideo(title: String, artist: String): String? =
        tube.searchPage("$title $artist", YouTubeFilter.VIDEOS.filter).items.filterIsInstance<SongItem>().firstOrNull()?.id

    /** Cần đăng nhập. */
    suspend fun setLiked(videoId: String, liked: Boolean) {
        val reply: HttpResponse =
            if (liked) tube.likeVideo(YouTubeClient.WEB_REMIX, videoId) else tube.unlikeVideo(YouTubeClient.WEB_REMIX, videoId)
        if (reply.status.value !in 200..299) throw IOException("HTTP ${reply.status.value}")
    }

    private suspend fun browse(id: String, params: String?, login: Boolean = false): YouTubePage {
        val page = tube.browsePage(id, params, setLogin = login)
        val sections = page.sections.usable()
        // Trang chỉ có một khối thì phần nối tiếp nằm trong khối đó.
        val inner = sections.singleOrNull()?.continuation
        return YouTubePage(
            title = page.title,
            chips = page.chips,
            sections = sections,
            vertical = sections.size == 1,
            next = inner.next(NextPage.Kind.ITEMS) ?: page.continuation.next(NextPage.Kind.SECTIONS),
        )
    }

    private suspend fun album(item: AlbumItem): YouTubePage {
        val page = tube.albumPage(item.id) ?: throw IOException("no album")
        val album = page.album
        // Bài trong album thường thiếu tên nghệ sĩ và ảnh, lấy theo album.
        val songs = page.songs.map { song ->
            song.copy(
                artists = song.artists.filter { it.id != null }.ifEmpty { album.artists.ifEmpty { item.artists } },
                thumbnail = song.thumbnail ?: album.thumbnail ?: item.thumbnail,
            )
        }
        return YouTubePage(
            title = album.title,
            subtitle = listOfNotNull(page.type, album.caption.ifBlank { null }).joinToString(" · "),
            thumbnail = album.thumbnail ?: item.thumbnail,
            sections = listOf(Section(null, songs)),
            vertical = true,
            next = page.songsContinuation.next(NextPage.Kind.ITEMS),
        )
    }

    private suspend fun artist(id: String): YouTubePage {
        val page = tube.artistPage(id) ?: throw IOException("no artist")
        return YouTubePage(
            title = page.artist.title,
            subtitle = page.subscriberCountText?.let { "$it người đăng ký" },
            thumbnail = page.artist.thumbnail,
            roundThumbnail = true,
            sections = page.sections.usable(),
        )
    }

    private suspend fun playlist(id: String): YouTubePage {
        val page = tube.playlistPage(id, setLogin = tube.hasSapCookieAuth()) ?: throw IOException("no playlist")
        return YouTubePage(
            title = page.playlist.title,
            subtitle = listOfNotNull(page.playlist.author?.name, page.countText).joinToString(" · "),
            thumbnail = page.playlist.thumbnail,
            sections = listOf(Section(null, page.items.items.filter(::isUsable))),
            vertical = true,
            next = page.items.continuation.next(NextPage.Kind.ITEMS),
        )
    }

    /** YouTube đôi khi lặp lại mã trang cuối thay vì báo hết. */
    private fun PageContinuation?.next(kind: NextPage.Kind, previous: PageContinuation? = null): NextPage? =
        this?.takeIf { it.token != previous?.token }?.let { NextPage(kind, it) }

    /** App chỉ phát nhạc và video nên bỏ podcast. */
    private fun isUsable(item: YTItem) = item !is PodcastItem && item !is EpisodeItem

    private fun List<Section>.usable() =
        map { it.copy(items = it.items.filter(::isUsable)) }.filter { it.items.isNotEmpty() }

    private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

    private operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

    private fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray).orEmpty()
}
