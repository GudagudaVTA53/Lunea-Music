package com.nghenhac.app.data.info

import com.nghenhac.app.data.ai.AiException
import com.nghenhac.app.data.ai.AiHub
import com.nghenhac.app.data.ai.AiPrompts
import com.nghenhac.app.data.ai.AiRequest
import com.nghenhac.app.data.ai.AiTurn
import com.nghenhac.app.data.ai.cleanText
import com.nghenhac.app.data.ai.readNames
import com.nghenhac.app.data.artwork.ArtworkLoader
import com.nghenhac.app.data.artwork.ArtworkStore
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.sorting.Language
import com.nghenhac.app.data.sorting.SortedTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Việc tìm thông tin của một bài. [note] là kết quả hoặc lỗi của lần tìm gần nhất. */
data class InfoSearch(val running: Boolean = false, val note: String? = null)

/**
 * Tìm thông tin và ảnh bìa trên mạng. Chỉ chạy khi người dùng bấm, hoặc khi mở trang Thông tin nếu đã bật tự tìm.
 * Chỉ gửi đi tên bài, nghệ sĩ, album, thời lượng.
 */
class InfoRepository(
    private val dao: InfoDao,
    private val hub: AiHub,
    private val net: Net,
    private val settings: SourceSettings,
    private val artwork: ArtworkStore,
    private val loader: ArtworkLoader,
    private val appScope: CoroutineScope,
) {
    private val musicBrainz = MusicBrainz(net)
    private val deezer = Deezer(net)

    private val finders: Map<SourceId, Finder> = mapOf(
        SourceId.ANIMETHEMES to AnimeThemes(net),
        SourceId.VOCADB to VocaDb(net),
        SourceId.NETEASE to NetEase(net),
        SourceId.QQ to QqMusic(net),
        SourceId.MUSICBRAINZ to musicBrainz,
        SourceId.ITUNES to ITunes(net),
        SourceId.SPOTIFY to Spotify(net, settings),
        SourceId.DEEZER to deezer,
        SourceId.LASTFM to LastFm(net, settings),
        SourceId.DISCOGS to Discogs(net, settings),
        SourceId.GENIUS to Genius(net, settings),
        SourceId.ANILIST to AniList(net),
        SourceId.VNDB to Vndb(net),
        SourceId.BANGUMI to Bangumi(net),
        SourceId.WIKIDATA to Wikidata(net),
    )

    fun observe(trackId: Long): Flow<TrackInfo?> = dao.observeInfo(trackId)

    private val _searches = MutableStateFlow<Map<Long, InfoSearch>>(emptyMap())
    val searches: StateFlow<Map<Long, InfoSearch>> = _searches.asStateFlow()

    private val jobs = ConcurrentHashMap<Long, Job>()

    fun edit(trackId: Long, field: InfoField, value: String?) {
        appScope.launch(Dispatchers.IO) {
            dao.editInfo(trackId) { old ->
                val text = value?.trim()
                old.copy(edited = if (text.isNullOrEmpty()) old.edited - field else old.edited + (field to text))
            }
        }
    }

    /** Tìm lại từ đầu. Rời màn hình vẫn chạy tiếp, xong thì lưu lại. */
    fun search(item: SortedTrack) {
        val id = item.track.id
        if (jobs[id]?.isActive == true) return
        jobs[id] = appScope.launch(Dispatchers.IO) {
            report(id, InfoSearch(running = true))
            var note: String? = null
            try {
                note = searchNow(item)
            } finally {
                report(id, InfoSearch(note = note))
            }
        }
    }

    private fun report(id: Long, state: InfoSearch) {
        _searches.value = _searches.value + (id to state)
    }

    private suspend fun searchNow(item: SortedTrack): String? {
        val track = item.track
        val failures = Failures()
        var aiNote: String? = null
        val useAi = settings.isOn(SourceId.AI) && hub.ready.value

        val guess = if (!useAi) null else try {
            guess(track)
        } catch (e: AiException) {
            aiNote = e.message
            null
        }
        var query = query(item, dao.info(track.id), guess)
        val found = LinkedHashMap<SourceId, SourceFind>()
        found += ask(songSources(query), query, failures)
        fun first(field: InfoField) = found.values.flatMap { it.findings }.firstOrNull { it.field == field }?.value

        // Vòng hai: trang bài hát cho biết tên bộ thì tra thêm về bộ đó.
        val kind = query.kind ?: first(InfoField.KIND)?.let { label -> SongKind.entries.firstOrNull { it.label == label } }
        query = query.copy(work = query.work ?: first(InfoField.WORK), kind = kind, isrc = query.isrc ?: first(InfoField.ISRC))
        if (query.work != null) found += ask(workSources(query), query, failures)
        // Có mã ISRC thì hỏi thẳng MusicBrainz và Deezer, chắc hơn tìm theo tên.
        if (query.isrc != null) {
            found += ask(listOf(SourceId.MUSICBRAINZ, SourceId.DEEZER).filter { it !in found }, query, failures)
        }

        val results = found.values.toMutableList()
        guess?.let { results += it.find }
        if (useAi && aiNote == null) {
            val have = results.flatMap { it.findings }.mapTo(HashSet()) { it.field }
            val missing = WANTED.filter { it !in have && !(it in WORK_FIELDS && kind == SongKind.OTHER) }
            if (missing.isNotEmpty()) {
                try {
                    results += fill(query, missing)
                } catch (e: AiException) {
                    aiNote = e.message
                }
            }
        }

        val covers = results.flatMap { it.covers }.distinctBy { it.url }.sortedByDescending { it.sure }
        dao.editInfo(track.id) { old ->
            old.copy(
                found = results.flatMap { it.findings },
                covers = covers,
                links = results.flatMap { it.links }.distinctBy { it.url }.take(MAX_LINKS),
                searchedAt = System.currentTimeMillis(),
            )
        }
        giveCover(track, covers)
        return when {
            results.any { !it.isEmpty } -> aiNote
            failures.onlyNetwork -> "Không có mạng"
            else -> aiNote ?: "Không tìm thấy"
        }
    }

    /** Bài chưa có ảnh thì dùng luôn ảnh khớp đúng album. Không chắc thì để người dùng chọn. */
    private suspend fun giveCover(track: Track, covers: List<CoverFound>) {
        if (artwork.all.value[track.contentUri]?.picked == true || loader.load(track.contentUri, CHECK_PX) != null) return
        for (cover in covers.filter { it.sure }) {
            try {
                return artwork.useUrl(listOf(track.contentUri), cover.url, cover.source, picked = false)
            } catch (_: IOException) {
                // Ảnh này không tải được thì thử ảnh kế tiếp.
            }
        }
    }

    /** Tìm ảnh chắc chắn đúng cho một bài, dùng khi tìm hàng loạt. Không hỏi AI. Mất mạng thì báo [IOException]. */
    internal suspend fun sureCover(item: SortedTrack): CoverFound? {
        val query = query(item, dao.info(item.track.id), null)
        val sources = COVER_SOURCES.filter { settings.isOn(it) && (it !in CHINESE_ONLY || query.language == Language.CHINESE) }
        val failures = Failures()
        for (id in sources) {
            ask(listOf(id), query, failures)[id]?.covers?.firstOrNull { it.sure }?.let { return it }
        }
        if (sources.isNotEmpty() && failures.network.get() == sources.size) throw IOException("offline")
        return null
    }

    // -------------------------------------------------------------- chọn trang để hỏi

    /** Trang tra theo bài, trang chuyên đứng trước. */
    private fun songSources(q: SongQuery): List<SourceId> {
        val special = when (q.kind) {
            SongKind.ANIME -> listOf(SourceId.ANIMETHEMES, SourceId.VOCADB)
            SongKind.VOCALOID, SongKind.GAME, SongKind.VISUAL_NOVEL -> listOf(SourceId.VOCADB, SourceId.ANIMETHEMES)
            null -> if (q.language == null || q.language == Language.JAPANESE) listOf(SourceId.ANIMETHEMES, SourceId.VOCADB) else emptyList()
            else -> if (q.language == Language.JAPANESE) listOf(SourceId.VOCADB) else emptyList()
        }
        val chinese = if (q.language == Language.CHINESE || q.kind in CHINESE_KINDS) listOf(SourceId.NETEASE, SourceId.QQ) else emptyList()
        val general = listOf(SourceId.MUSICBRAINZ, SourceId.ITUNES, SourceId.SPOTIFY, SourceId.DEEZER, SourceId.LASTFM, SourceId.DISCOGS, SourceId.GENIUS)
        return special + chinese + general
    }

    private fun workSources(q: SongQuery): List<SourceId> = when (q.kind) {
        SongKind.ANIME -> listOf(SourceId.ANILIST, SourceId.BANGUMI, SourceId.WIKIDATA)
        SongKind.VISUAL_NOVEL -> listOf(SourceId.VNDB, SourceId.BANGUMI, SourceId.WIKIDATA)
        else -> listOf(SourceId.BANGUMI, SourceId.WIKIDATA)
    }

    private class Failures {
        val network = AtomicInteger()
        val answered = AtomicInteger()
        val onlyNetwork get() = network.get() > 0 && answered.get() == 0
    }

    /** Hỏi các trang cùng lúc. Trang nào lỗi hoặc quá lâu thì bỏ qua trang đó. Giữ đúng thứ tự [ids]. */
    private suspend fun ask(ids: List<SourceId>, query: SongQuery, failures: Failures): Map<SourceId, SourceFind> = supervisorScope {
        ids.filter(settings::isOn).map { id ->
            async {
                val result = try {
                    withTimeout(SOURCE_TIMEOUT_MS) { finders.getValue(id).find(query) }.also { failures.answered.incrementAndGet() }
                } catch (_: TimeoutCancellationException) {
                    null
                } catch (_: HttpFailure) {
                    // Trang có trả lời nhưng từ chối hoặc quá tải.
                    failures.answered.incrementAndGet()
                    null
                } catch (_: IOException) {
                    failures.network.incrementAndGet()
                    null
                } catch (_: JSONException) {
                    failures.answered.incrementAndGet()
                    null
                }
                result?.takeIf { !it.isEmpty }?.let { id to it }
            }
        }.awaitAll().filterNotNull().toMap()
    }

    /** Gom mọi tên đã biết của bài để tra. */
    internal fun query(item: SortedTrack, info: TrackInfo?, guess: Guess?): SongQuery {
        val track = item.track
        val edits = info?.edited.orEmpty()
        fun known(field: InfoField) = edits[field] ?: info?.found?.firstOrNull { it.field == field }?.value
        val fileArtist = (track.originalArtist ?: track.artist).takeIf { it != MediaStoreScanner.UNKNOWN_ARTIST }
        val titles = listOf(
            edits[InfoField.ORIGINAL_TITLE], guess?.title, SongMatch.cleanTitle(track.originalTitle ?: track.title),
            known(InfoField.ORIGINAL_TITLE), guess?.latin, item.label?.titleRomanized, known(InfoField.LATIN_TITLE),
        )
        val artists = listOfNotNull(edits[InfoField.SINGER], guess?.artist, fileArtist, known(InfoField.SINGER), item.label?.artistRomanized)
        return SongQuery(
            titles = titles.filterNotNull().filter { it.isNotBlank() }.distinctBy(SongMatch::key),
            artists = artists.flatMap { listOf(it) + SongMatch.splitArtists(it) }.filter { it.isNotBlank() }.distinctBy(SongMatch::key),
            album = track.album.takeIf { it != MediaStoreScanner.UNKNOWN_ALBUM && it.isNotBlank() },
            durationMs = track.durationMs,
            language = item.label?.languageFixed ?: guess?.language ?: item.groups.language,
            kind = edits[InfoField.KIND]?.let { label -> SongKind.entries.firstOrNull { it.label == label } }
                ?: kindOf(item.groups.source?.type) ?: guess?.kind ?: SongKind.VOCALOID.takeIf { item.groups.vocaloid != null },
            work = edits[InfoField.WORK] ?: item.groups.source?.title ?: guess?.work,
            isrc = edits[InfoField.ISRC],
        )
    }

    /** Các tên đã biết, dùng để tìm lời. */
    internal suspend fun lyricsQuery(item: SortedTrack): SongQuery = query(item, dao.info(item.track.id), null)

    // -------------------------------------------------------------------------- AI

    internal class Guess(
        val title: String?, val latin: String?, val artist: String?,
        val language: Language?, val kind: SongKind?, val work: String?, val find: SourceFind,
    )

    private suspend fun guess(track: Track): Guess {
        val song = AiPrompts.songBasics(
            track.originalTitle ?: track.title, track.originalArtist ?: track.artist, track.album, track.durationMs,
        )
        val reply = hub.ask(AiRequest(AiPrompts.GUESS, listOf(AiTurn(true, song.toString())), AiPrompts.guessSchema))
        val json = reply.json
        val language = json.cleanText("language")?.let { v -> Language.entries.firstOrNull { it.name == v } }
        val kind = json.cleanText("kind")?.let { v -> SongKind.entries.firstOrNull { it.name == v } }
        val work = json.cleanText("workOriginal") ?: json.cleanText("work")
        val out = FindBuilder("$FROM_AI · ${reply.by}")
        out.add(InfoField.ORIGINAL_TITLE, json.cleanText("title"))
        out.add(InfoField.LATIN_TITLE, json.cleanText("titleLatin"))
        out.add(InfoField.VIETNAMESE_TITLE, json.cleanText("titleVi"))
        out.addAll(InfoField.OTHER_TITLES, json.readNames("otherTitles"))
        out.add(InfoField.SINGER, json.cleanText("artist"))
        out.add(InfoField.LANGUAGE, language?.spoken)
        out.add(InfoField.KIND, kind?.label)
        if (kind != SongKind.OTHER) {
            out.add(InfoField.WORK, work)
            out.addAll(InfoField.WORK_NAMES, listOf(json.cleanText("work"), json.cleanText("workVi")).filter { it != work })
        }
        return Guess(
            json.cleanText("title"), json.cleanText("titleLatin"), json.cleanText("artist"),
            language, kind, work.takeIf { kind != SongKind.OTHER }, out.build(),
        )
    }

    /** Nhờ AI tra web các mục còn thiếu, kèm link. */
    private suspend fun fill(query: SongQuery, missing: List<InfoField>): SourceFind {
        val song = AiPrompts.songBasics(query.title, query.artist, query.album, query.durationMs)
            .put("otherTitles", query.titles.drop(1).joinToString(" / ").ifEmpty { null })
        val text = JSONObject().put("song", song).put("wanted", missing.joinToString { it.name })
        val reply = hub.ask(AiRequest(AiPrompts.FILL, listOf(AiTurn(true, text.toString())), AiPrompts.fillSchema(missing), web = true))
        val out = FindBuilder("$FROM_AI · ${reply.by}")
        missing.forEach { field ->
            val value = reply.json.cleanText(field.name)
            out.add(
                field,
                if (field == InfoField.KIND) SongKind.entries.firstOrNull { it.name == value }?.label else value,
            )
        }
        reply.links.forEach { out.link(it.title, it.url) }
        return out.build()
    }

    private companion object {
        const val SOURCE_TIMEOUT_MS = 45_000L
        const val MAX_LINKS = 14
        const val CHECK_PX = 128
        val CHINESE_KINDS = setOf(SongKind.XIANXIA, SongKind.WUXIA, SongKind.COSTUME)
        val WORK_FIELDS = setOf(InfoField.WORK)
        val WANTED = listOf(
            InfoField.SINGER, InfoField.COMPOSER, InfoField.LYRICIST, InfoField.LANGUAGE, InfoField.KIND, InfoField.WORK, InfoField.YEAR,
        )
        val CHINESE_ONLY = setOf(SourceId.NETEASE, SourceId.QQ)
        val COVER_SOURCES = listOf(
            SourceId.NETEASE, SourceId.QQ, SourceId.ITUNES, SourceId.DEEZER, SourceId.SPOTIFY, SourceId.MUSICBRAINZ, SourceId.DISCOGS,
        )
    }
}
