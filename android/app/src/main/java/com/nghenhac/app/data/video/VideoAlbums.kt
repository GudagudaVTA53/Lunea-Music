package com.nghenhac.app.data.video

import com.nghenhac.app.data.library.sortedByText

/** Cách sắp xếp video trong một album. */
enum class VideoSort(val label: String) {
    EPISODE("Theo tập"),
    NAME("Tên"),
    NEWEST("Mới thêm"),
    DURATION("Thời lượng"),
    SIZE("Kích thước"),
}

/** Một video kèm số tập và chỗ đang xem dở. */
data class VideoEntry(
    val item: VideoItem,
    val episode: Episode?,
    val progress: VideoProgress?,
) {
    val watched: Boolean get() = progress?.watched == true

    /** Đang xem dở. */
    val inProgress: Boolean get() = (progress?.positionMs ?: 0) > 0
    val fraction: Float
        get() = if (item.durationMs > 0) ((progress?.positionMs ?: 0).toFloat() / item.durationMs).coerceIn(0f, 1f) else 0f
}

/** Một album video: cả bộ phim, hoặc một thư mục. */
class VideoAlbum(
    val key: String,
    val name: String,
    val videos: List<VideoEntry>,
) {
    val totalMs: Long = videos.sumOf { it.item.durationMs }
    val newest: Long = videos.maxOf { it.item.dateModified }
    val hasEpisodes: Boolean = videos.any { it.episode != null }

    /** Video lấy làm ảnh đại diện: tập đầu tiên. */
    val cover: VideoItem = sorted(VideoSort.EPISODE).first().item

    /** Video xem dở gần đây nhất. */
    val resume: VideoEntry? = videos.filter { it.inProgress }.maxByOrNull { it.progress?.updatedAt ?: 0 }

    fun sorted(sort: VideoSort): List<VideoEntry> = when (sort) {
        // Không rõ số tập thì xếp cuối, theo tên.
        VideoSort.EPISODE -> videos.sortedByText({ it.item.fileName }).sortedWith(
            compareBy({ it.episode == null }, { it.episode?.season ?: 1 }, { it.episode?.number ?: 0 }),
        )
        VideoSort.NAME -> videos.sortedByText({ it.item.title })
        VideoSort.NEWEST -> videos.sortedByDescending { it.item.dateModified }
        VideoSort.DURATION -> videos.sortedByDescending { it.item.durationMs }
        VideoSort.SIZE -> videos.sortedByDescending { it.item.sizeBytes }
    }
}

/**
 * Chia video thành album. Phim bộ (từ 2 tập cùng tên phim) gom theo tên phim dù nằm ở nhiều thư mục,
 * còn lại gom theo thư mục. Không đụng tới file.
 * @param names tên album người dùng tự đặt.
 */
fun List<VideoItem>.toAlbums(names: Map<String, String>, progress: Map<Long, VideoProgress>): List<VideoAlbum> {
    val entries = map { VideoEntry(it, VideoNames.parse(it.fileName), progress[it.id]) }
    fun seriesKey(entry: VideoEntry) = entry.episode?.series?.let(VideoNames::key)?.takeIf { it.isNotEmpty() }
    val episodeCount = entries.mapNotNull(::seriesKey).groupingBy { it }.eachCount()

    return entries
        .groupBy { entry ->
            seriesKey(entry)?.takeIf { episodeCount.getValue(it) >= 2 }?.let { "series:$it" }
                ?: "folder:${entry.item.bucketId}"
        }
        .map { (key, list) ->
            val isSeries = key.startsWith("series:")
            val name = names[key]
                ?: if (isSeries) list.mapNotNull { it.episode?.series }.groupingBy { it }.eachCount().maxBy { it.value }.key
                else list.first().item.bucketName.takeUnless { it.isBlank() || it == "0" } ?: "Bộ nhớ máy"
            VideoAlbum(key, name, if (isSeries) list else list.withTrailingNumbers())
        }
}

/** Thư mục có từ 3 file kiểu "Doraemon 1", "Doraemon 2"... thì coi số cuối là số tập. */
private fun List<VideoEntry>.withTrailingNumbers(): List<VideoEntry> {
    val found = filter { it.episode == null }
        .mapNotNull { entry -> VideoNames.trailingNumber(entry.item.fileName)?.let { entry.item.id to it } }
        .groupBy { VideoNames.key(it.second.first) }
        .values.filter { it.size >= 3 }.flatten().toMap()
    return map { entry ->
        val (series, number) = found[entry.item.id] ?: return@map entry
        entry.copy(episode = Episode(series, null, number))
    }
}
