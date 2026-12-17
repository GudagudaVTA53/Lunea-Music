package com.nghenhac.app.data.info

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** AnimeThemes: bài mở đầu, kết thúc của anime. */
internal class AnimeThemes(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        fun artists(theme: JSONObject) = theme.optJSONObject("song")?.optJSONArray("artists").objects()
        // Trang này không cho biết thời lượng.
        val noTime = query.copy(durationMs = 0)
        val theme = query.tryTitles(max = 3) { title ->
            val url = "https://api.animethemes.moe/search?q=${enc(title)}&fields%5Bsearch%5D=animethemes&page%5Blimit%5D=10" +
                "&include%5Banimetheme%5D=anime.images,song.artists"
            JSONObject(net.text(url)).optJSONObject("search")?.optJSONArray("animethemes").objects().bestFor(noTime) {
                SongHit(
                    listOfNotNull(it.optJSONObject("song")?.str("title")),
                    artists(it).flatMap { a -> listOfNotNull(a.str("name"), a.optJSONObject("artistsong")?.str("as")) },
                )
            }
        } ?: return null
        val anime = theme.optJSONObject("anime")
        val images = anime?.optJSONArray("images").objects()
        val out = FindBuilder("AnimeThemes")
        out.add(InfoField.ORIGINAL_TITLE, theme.optJSONObject("song")?.str("title"))
        out.addAll(InfoField.SINGER, artists(theme).map { it.str("name") })
        out.add(InfoField.KIND, SongKind.ANIME.label)
        out.add(InfoField.WORK, anime?.str("name"))
        out.add(InfoField.ROLE, theme.str("slug") ?: theme.str("type"))
        out.add(InfoField.YEAR, anime?.optInt("year")?.takeIf { it > 0 }?.toString())
        out.cover((images.firstOrNull { "Large" in it.optString("facet") } ?: images.firstOrNull())?.str("link"), sure = false)
        out.link("AnimeThemes", anime?.str("slug")?.let { "https://animethemes.moe/anime/$it" })
        return out.build()
    }
}

/** AniList: tên các thứ tiếng và ảnh của anime. Chỉ dùng khi đã biết tên anime. */
internal class AniList(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val work = query.work ?: return null
        val body = JSONObject().put("query", QUERY).put("variables", JSONObject().put("s", work))
        val list = JSONObject(net.text("https://graphql.anilist.co", body = body.toString()))
            .optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media").objects()
        fun names(media: JSONObject): List<String> {
            val title = media.optJSONObject("title")
            return listOfNotNull(title?.str("romaji"), title?.str("native"), title?.str("english")) + media.optJSONArray("synonyms").strings()
        }
        val media = list.firstOrNull { m -> names(m).any { SongMatch.similarity(it, work) >= 0.7 } } ?: return null
        val out = FindBuilder("AniList")
        out.add(InfoField.WORK, names(media).first())
        out.addAll(InfoField.WORK_NAMES, names(media).drop(1).take(6))
        out.cover(media.optJSONObject("coverImage")?.str("extraLarge"), sure = false)
        out.link("AniList", media.str("siteUrl"))
        return out.build()
    }

    private companion object {
        const val QUERY = "query(\$s:String){Page(perPage:5){media(search:\$s,type:ANIME){" +
            "title{romaji native english} synonyms coverImage{extraLarge} siteUrl}}}"
    }
}

/** VocaDB: nhạc Vocaloid, có producer, giọng hát, tên các thứ tiếng. */
internal class VocaDb(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        fun artists(song: JSONObject) = song.optJSONArray("artists").objects()
        fun hit(song: JSONObject) = SongHit(
            (listOfNotNull(song.str("defaultName"), song.str("name")) +
                song.optJSONArray("names").objects().mapNotNull { it.str("value") }).distinct(),
            listOfNotNull(song.str("artistString")) + artists(song).flatMap { a ->
                listOfNotNull(a.str("name")) + a.optJSONObject("artist")?.str("additionalNames")?.split(", ").orEmpty()
            },
            durationMs = song.optLong("lengthSeconds").takeIf { it > 0 }?.times(1000),
        )
        val song = query.tryTitles(max = 3) { title ->
            val url = "https://vocadb.net/api/songs?maxResults=10&sort=FavoritedTimes&nameMatchMode=Auto" +
                "&fields=Names,Artists,Albums&lang=Default&query=${enc(title)}"
            JSONObject(net.text(url)).optJSONArray("items").objects().bestFor(query, ::hit)
        } ?: return null
        fun people(test: (JSONObject) -> Boolean) = artists(song).filter(test).map { it.str("name") }
        fun JSONObject.does(role: String) = role in optString("effectiveRoles") || role in optString("roles")
        val producers = people { "Producer" in it.optString("categories") }
        val out = FindBuilder("VocaDB")
        out.add(InfoField.ORIGINAL_TITLE, hit(song).titles.firstOrNull())
        out.addAll(InfoField.OTHER_TITLES, hit(song).titles.drop(1))
        out.addAll(InfoField.SINGER, people { "Vocalist" in it.optString("categories") })
        out.addAll(InfoField.COMPOSER, people { it.does("Composer") }.ifEmpty { producers })
        out.addAll(InfoField.LYRICIST, people { it.does("Lyricist") })
        out.addAll(InfoField.ARRANGER, people { it.does("Arranger") })
        // VocaDB có cả bài người thật hát, chỉ gọi là Vocaloid khi có giọng ảo.
        if (artists(song).any { it.optJSONObject("artist")?.optString("artistType") in SYNTHETIC }) {
            out.add(InfoField.KIND, SongKind.VOCALOID.label)
        }
        out.add(InfoField.YEAR, song.str("publishDate")?.take(4))
        out.add(
            InfoField.ALBUM,
            song.optJSONArray("albums").objects().map { it.optString("name") }
                .firstOrNull { query.album != null && SongMatch.similarity(query.album, it) >= 0.85 },
        )
        out.link("VocaDB", "https://vocadb.net/S/${song.optLong("id")}")
        return out.build()
    }

    private companion object {
        val SYNTHETIC = setOf(
            "Vocaloid", "UTAU", "CeVIO", "SynthesizerV", "OtherVoiceSynthesizer", "NEUTRINO", "VoiSona", "NewType", "Voiceroid",
            "VOICEVOX", "ACEVirtualSinger", "AIVOICE",
        )
    }
}

/** VNDB: tên và ảnh của visual novel. Chỉ dùng khi đã biết tên bộ. */
internal class Vndb(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val work = query.work ?: return null
        val body = JSONObject()
            .put("filters", JSONArray().put("search").put("=").put(work))
            .put("fields", "title,alttitle,titles.title,released,developers.name,image.url,image.sexual")
            .put("results", 5)
        val list = JSONObject(net.text("https://api.vndb.org/kana/vn", body = body.toString())).optJSONArray("results").objects()
        fun names(vn: JSONObject) =
            (listOfNotNull(vn.str("title"), vn.str("alttitle")) + vn.optJSONArray("titles").objects().mapNotNull { it.str("title") }).distinct()
        val vn = list.firstOrNull { v -> names(v).any { SongMatch.similarity(it, work) >= 0.7 } } ?: return null
        val image = vn.optJSONObject("image")
        val out = FindBuilder("VNDB")
        out.add(InfoField.WORK, names(vn).first())
        out.addAll(InfoField.WORK_NAMES, names(vn).drop(1).take(6))
        out.cover(image?.str("url")?.takeIf { image.optDouble("sexual", 2.0) < 1.0 }, sure = false)
        out.link("VNDB", "https://vndb.org/${vn.optString("id")}")
        return out.build()
    }
}

/** Bangumi: phim, anime, game của Trung và Nhật. Chỉ dùng khi đã biết tên bộ. */
internal class Bangumi(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val work = query.work ?: return null
        val types = when (query.kind) {
            SongKind.ANIME -> listOf(2)
            SongKind.GAME, SongKind.VISUAL_NOVEL -> listOf(4)
            SongKind.XIANXIA, SongKind.WUXIA, SongKind.COSTUME, SongKind.FILM -> listOf(6, 2)
            else -> listOf(2, 4, 6)
        }
        val body = JSONObject().put("keyword", work).put("filter", JSONObject().put("type", JSONArray(types)))
        val list = JSONObject(net.text("https://api.bgm.tv/v0/search/subjects?limit=5", body = body.toString())).optJSONArray("data").objects()
        // Giá trị là chữ, hoặc là danh sách {"v": chữ}.
        fun info(subject: JSONObject, key: String): List<String> =
            subject.optJSONArray("infobox").objects().filter { it.optString("key") == key }.flatMap { row ->
                row.optJSONArray("value")?.objects()?.mapNotNull { it.str("v") } ?: listOfNotNull(row.str("value"))
            }
        fun names(s: JSONObject) = (listOfNotNull(s.str("name"), s.str("name_cn")) + info(s, "中文名") + info(s, "别名")).distinct()
        val subject = list.firstOrNull { s -> names(s).any { SongMatch.similarity(it, work) >= 0.7 } } ?: return null
        val out = FindBuilder("Bangumi")
        out.add(InfoField.WORK, names(subject).first())
        out.addAll(InfoField.WORK_NAMES, names(subject).drop(1).take(8))
        if (query.kind == null) {
            val kind = when (subject.optInt("type")) {
                2 -> SongKind.ANIME
                4 -> SongKind.GAME
                else -> if (info(subject, "类型").any { "古装" in it }) SongKind.COSTUME else SongKind.FILM
            }
            out.add(InfoField.KIND, kind.label)
        }
        out.cover(subject.optJSONObject("images")?.str("large") ?: subject.str("image"), sure = false)
        out.link("Bangumi", "https://bgm.tv/subject/${subject.optLong("id")}")
        return out.build()
    }
}

/** Wikidata: tên Việt, Trung, Nhật, Anh của phim, anime, game. Tìm được bằng cả tên Việt. */
internal class Wikidata(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val work = query.work ?: return null
        val language = if (SongMatch.key(work).any { it.code >= 0x3040 }) "zh" else "vi"
        val found = JSONObject(
            net.text("$API?action=wbsearchentities&format=json&limit=7&language=$language&uselang=vi&search=${enc(work)}"),
        ).optJSONArray("search").objects()
        val ids = found.filter {
            SongMatch.similarity(it.optString("label"), work) >= 0.85 || it.optJSONObject("match")?.optString("type") == "alias"
        }.mapNotNull { it.str("id") }
        if (ids.isEmpty()) return null
        val entities = JSONObject(
            net.text(
                "$API?action=wbgetentities&format=json&props=labels%7Cdescriptions%7Caliases" +
                    "&languages=vi%7Czh%7Cja%7Cen&ids=${ids.joinToString("%7C")}",
            ),
        ).optJSONObject("entities") ?: return null
        fun text(e: JSONObject, part: String, lang: String) = e.optJSONObject(part)?.optJSONObject(lang)?.str("value")
        // Cùng một tên có thể là người, địa danh..., nên chỉ nhận mục được mô tả là phim, truyện, game.
        val entity = ids.mapNotNull(entities::optJSONObject).firstOrNull { e ->
            val about = LANGUAGES.mapNotNull { text(e, "descriptions", it) }.joinToString(" ").lowercase()
            WORKS.any { it in about }
        } ?: return null
        val labels = LANGUAGES.mapNotNull { text(entity, "labels", it) }
        val aliases = LANGUAGES.flatMap { l ->
            entity.optJSONObject("aliases")?.optJSONArray(l).objects().mapNotNull { it.str("value") }.take(3)
        }
        val names = (labels + aliases).distinct()
        val out = FindBuilder("Wikidata")
        out.add(InfoField.WORK, names.firstOrNull())
        out.addAll(InfoField.WORK_NAMES, names.drop(1).take(10))
        out.link("Wikidata", "https://www.wikidata.org/wiki/${entity.optString("id")}")
        return out.build()
    }

    private companion object {
        const val API = "https://www.wikidata.org/w/api.php"
        val LANGUAGES = listOf("vi", "zh", "ja", "en")
        val WORKS = listOf(
            "phim", "anime", "trò chơi", "tiểu thuyết", "manga", "film", "television", "tv series", "video game", "novel",
            "电视剧", "電視劇", "电影", "電影", "动画", "動畫", "小说", "小說", "游戏", "アニメ", "ゲーム", "映画", "漫画", "ドラマ",
        )
    }
}

/** NetEase (không chính thức, tắt sẵn). */
internal class NetEase(private val net: Net) : Finder {
    private fun hit(s: JSONObject) = SongHit(
        listOfNotNull(s.str("name")) + s.optJSONArray("alia").strings() + s.optJSONArray("tns").strings(),
        s.optJSONArray("ar").objects().flatMap {
            listOfNotNull(it.str("name")) + it.optJSONArray("tns").strings() + it.optJSONArray("alias").strings()
        },
        s.optJSONObject("al")?.str("name"), s.optLong("dt"),
    )

    private suspend fun search(query: SongQuery): JSONObject? = query.tryTitles { title ->
        JSONObject(net.text("https://music.163.com/api/cloudsearch/pc?type=1&limit=15&s=${query.words(title)}"))
            .optJSONObject("result")?.optJSONArray("songs").objects().bestFor(query, ::hit)
    }

    private suspend fun lyricsOf(id: Long): String? =
        JSONObject(net.text("https://music.163.com/api/song/lyric?id=$id&lv=1&tv=-1")).optJSONObject("lrc")?.str("lyric")

    suspend fun lyrics(query: SongQuery): List<LyricsFound> {
        val text = search(query)?.let { lyricsOf(it.optLong("id")) } ?: return emptyList()
        // Bài không lời thì trang này trả về một dòng thông báo.
        return if (Lrc.parse(text).size < 4) emptyList() else listOf(LyricsFound(text, "NetEase"))
    }

    override suspend fun find(query: SongQuery): SourceFind? {
        val song = search(query) ?: return null
        val hit = hit(song)
        val album = song.optJSONObject("al")
        val out = FindBuilder("NetEase")
        out.add(InfoField.ORIGINAL_TITLE, hit.titles.firstOrNull())
        out.addAll(InfoField.OTHER_TITLES, hit.titles.drop(1))
        out.addAll(InfoField.SINGER, song.optJSONArray("ar").objects().map { it.str("name") })
        out.add(InfoField.ALBUM, album?.str("name"))
        out.add(InfoField.YEAR, song.optLong("publishTime").takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).toString().take(4) })
        out.cover(album?.str("picUrl"), SongMatch.coverIsSure(query, hit))
        // Đầu lời bài hát ghi người viết nhạc, viết lời.
        orNull { lyricsOf(song.optLong("id")) }?.let { lyrics ->
            out.add(InfoField.COMPOSER, credit(lyrics, "作曲"))
            out.add(InfoField.LYRICIST, credit(lyrics, "作[词詞]"))
            out.add(InfoField.ARRANGER, credit(lyrics, "[编編]曲"))
        }
        out.link("NetEase", "https://music.163.com/song?id=${song.optLong("id")}")
        return out.build()
    }

    private fun credit(lyrics: String, word: String): String? =
        Regex("$word\\s*[:：]\\s*([^\"\\n\\[\\]{}]{1,60})").find(lyrics)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
}

/** QQ Music (không chính thức, tắt sẵn): tên, ca sĩ và ảnh album. Trang này không cho app ngoài lấy lời nên không lấy. */
internal class QqMusic(private val net: Net) : Finder {
    override suspend fun find(query: SongQuery): SourceFind? {
        val noTime = query.copy(durationMs = 0)
        return query.tryTitles { title ->
            val url = "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?format=json&key=${query.words(title)}"
            val data = JSONObject(net.text(url)).optJSONObject("data")
            val song = data?.optJSONObject("song")?.optJSONArray("itemlist").objects()
                .bestFor(noTime) { SongHit(listOfNotNull(it.str("name")), listOfNotNull(it.str("singer"))) } ?: return@tryTitles null
            val album = data?.optJSONObject("album")?.optJSONArray("itemlist").objects()
                .firstOrNull { query.album != null && SongMatch.similarity(it.optString("name"), query.album) >= 0.85 }
            val out = FindBuilder("QQ Music")
            out.add(InfoField.ORIGINAL_TITLE, song.str("name"))
            out.add(InfoField.SINGER, song.str("singer"))
            album?.str("mid")?.let { mid ->
                val sameSinger = SongMatch.similarity(album.optString("singer"), song.optString("singer")) >= 0.7
                out.cover("https://y.gtimg.cn/music/photo_new/T002R800x800M000$mid.jpg", sure = sameSinger)
            }
            out.link("QQ Music", song.str("mid")?.let { "https://y.qq.com/n/ryqq/songDetail/$it" })
            out.build()
        }
    }
}
