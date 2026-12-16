package com.nghenhac.app.data.youtube

import com.metrolist.innertubex.pages.AlbumItem
import com.metrolist.innertubex.pages.ArtistItem
import com.metrolist.innertubex.pages.ArtistRef
import com.metrolist.innertubex.pages.BrowseLink
import com.metrolist.innertubex.pages.PageContinuation
import com.metrolist.innertubex.pages.PlaylistItem
import com.metrolist.innertubex.pages.SearchFilter
import com.metrolist.innertubex.pages.Section
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.YTItem

/** Một nơi mở được trong tab YTB. */
sealed interface YouTubePlace {
    data class Home(val chip: BrowseLink? = null) : YouTubePlace
    data class Search(val query: String, val filter: YouTubeFilter) : YouTubePlace

    /** Album, nghệ sĩ, playlist, thể loại, "xem thêm". */
    data class Item(val item: YTItem) : YouTubePlace
    data class Library(val kind: YouTubeLibrary) : YouTubePlace
}

enum class YouTubeFilter(val label: String, val filter: SearchFilter?) {
    ALL("Tất cả", null),
    SONGS("Bài hát", SearchFilter.SONGS),
    VIDEOS("Video", SearchFilter.VIDEOS),
    ALBUMS("Album", SearchFilter.ALBUMS),
    ARTISTS("Nghệ sĩ", SearchFilter.ARTISTS),
    PLAYLISTS("Playlist", SearchFilter.COMMUNITY_PLAYLISTS),
}

/** Thư viện của tài khoản YouTube, cần đăng nhập. */
enum class YouTubeLibrary(val label: String, val browseId: String) {
    PLAYLISTS("Playlist", "FEmusic_liked_playlists"),
    LIKED("Đã thích", "VLLM"),
    ALBUMS("Album", "FEmusic_liked_albums"),
    ARTISTS("Nghệ sĩ", "FEmusic_library_corpus_artists"),
}

/** Nội dung một trang, mọi loại trang đều đưa về dạng này để giao diện chỉ cần vẽ một kiểu. */
data class YouTubePage(
    val title: String? = null,
    val subtitle: String? = null,
    val thumbnail: String? = null,
    val roundThumbnail: Boolean = false,
    val chips: List<BrowseLink> = emptyList(),
    val sections: List<Section> = emptyList(),
    /** Danh sách dọc (tìm kiếm, album, playlist) thay vì nhiều hàng ngang. */
    val vertical: Boolean = false,
    val next: NextPage? = null,
) {
    val songs: List<SongItem> get() = sections.flatMap { it.items }.filterIsInstance<SongItem>()
}

data class NextPage(val kind: Kind, val token: PageContinuation) {
    enum class Kind { SECTIONS, ITEMS, SEARCH }
}

/** YouTube đôi khi trả lượt nghe vào chỗ nghệ sĩ ("2,9 Tr lượt phát"), bỏ ra. */
fun List<ArtistRef>.names(): String =
    filterNot { it.id == null && it.name.firstOrNull()?.isDigit() == true && "lượt" in it.name }.joinToString(", ") { it.name }

/** Địa chỉ ảnh ở cỡ [px]. Ảnh khung hình video chỉ có cỡ sẵn nên giữ nguyên. */
fun String.thumbnailAt(px: Int): String = replace(Regex("=w\\d+-h\\d+"), "=w$px-h$px").replace(Regex("=s\\d+"), "=s$px")

/** Dòng chữ nhỏ dưới tên. */
val YTItem.caption: String
    get() = when (this) {
        is SongItem -> artists.names()
        is AlbumItem -> listOfNotNull(artists.names().ifBlank { null }, year?.toString()).joinToString(" · ")
        is ArtistItem -> subtitle.orEmpty()
        is PlaylistItem -> subtitle ?: author?.name.orEmpty()
        else -> ""
    }

/** Bài có hình thật, không phải ảnh bìa đứng yên. */
val SongItem.isVideo: Boolean get() = musicVideoType != null && musicVideoType != "MUSIC_VIDEO_TYPE_ATV"
