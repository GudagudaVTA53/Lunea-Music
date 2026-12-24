package com.nghenhac.app

import android.content.Context
import com.nghenhac.app.data.ai.AiRepository
import com.nghenhac.app.data.ai.AiHub
import com.nghenhac.app.data.artwork.ArtworkLoader
import com.nghenhac.app.data.audio.AutoEq
import com.nghenhac.app.data.backup.Backup
import com.nghenhac.app.data.backup.PlaylistFiles
import com.nghenhac.app.data.db.AppDatabase
import com.nghenhac.app.data.library.BuiltinMusic
import com.nghenhac.app.data.library.LibraryRepository
import com.nghenhac.app.data.library.PlayHistory
import com.nghenhac.app.data.library.Waves
import com.nghenhac.app.data.tags.TagEditor
import com.nghenhac.app.data.ai.AiOrganizer
import com.nghenhac.app.playback.BlockedSongs
import com.nghenhac.app.data.library.UserLists
import com.nghenhac.app.data.library.MediaStoreScanner
import com.nghenhac.app.data.settings.AppearanceSettings
import com.nghenhac.app.data.settings.AudioSettings
import com.nghenhac.app.data.settings.LibrarySettings
import com.nghenhac.app.data.settings.PlaybackSettings
import com.nghenhac.app.data.sorting.AudioAnalyzer
import com.nghenhac.app.data.sorting.SortingRepository
import com.nghenhac.app.data.update.UpdateChecker
import com.nghenhac.app.data.video.VideoRepository
import com.nghenhac.app.playback.audio.AudioState
import com.nghenhac.app.playback.audio.AutoSpatial
import com.nghenhac.app.playback.audio.MusicMeter
import com.nghenhac.app.playback.audio.PhoneTuner
import com.nghenhac.app.playback.audio.SongMemory
import com.nghenhac.app.playback.audio.SystemSpatial
import com.nghenhac.app.data.youtube.YouTubeAccount
import com.nghenhac.app.data.youtube.YouTubeLyricsStore
import com.nghenhac.app.data.youtube.YouTubeRepository
import com.nghenhac.app.data.youtube.YouTubeStreams
import com.nghenhac.app.data.youtube.innerTube
import com.nghenhac.app.data.youtube.youTubeHttp
import kotlinx.coroutines.CoroutineScope
import java.io.File
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import android.icu.text.Transliterator
import android.os.Build
import com.nghenhac.app.data.artwork.ArtworkStore
import com.nghenhac.app.data.info.FileReader
import com.nghenhac.app.data.info.InfoRepository
import com.nghenhac.app.data.info.LyricsReader
import com.nghenhac.app.data.info.LyricsRepository
import com.nghenhac.app.data.info.LyricsSettings
import com.nghenhac.app.data.info.Net
import com.nghenhac.app.data.info.SongDecoder
import com.nghenhac.app.data.info.SongMatch
import com.nghenhac.app.data.info.SourceSettings

/**
 * Nơi tạo các đối tượng dùng chung (thay cho thư viện DI, app nhỏ nên tự làm cho gọn).
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Việc chạy nền sống cùng app (không bị hủy khi đổi màn hình). */
    private val appScope = CoroutineScope(SupervisorJob())

    init {
        // So chữ Hán phồn thể với giản thể khi tìm bài, và phiên âm lời khi không có mạng. Bộ đổi chữ có sẵn từ Android 10.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val simplified by lazy { Transliterator.getInstance("Traditional-Simplified") }
            SongMatch.foldHan = { text -> if (text.any { it.code >= 0x2E80 }) simplified.transliterate(text) else text }
            val latin by lazy { Transliterator.getInstance("Any-Latin") }
            LyricsReader.deviceLatin = { latin.transliterate(it) }
        }
    }

    val database: AppDatabase by lazy { AppDatabase.create(appContext) }

    val playbackSettings: PlaybackSettings by lazy { PlaybackSettings(appContext) }

    val audioSettings: AudioSettings by lazy { AudioSettings(appContext) }

    /** Định dạng bài và đường xuất đang dùng, trình phát ghi, màn hình đọc. */
    val audioState = AudioState()

    val autoSpatial: AutoSpatial by lazy { AutoSpatial(appContext, audioState, appScope) }

    val systemSpatial: SystemSpatial by lazy { SystemSpatial(appContext) }

    val autoEq: AutoEq by lazy { AutoEq(File(appContext.filesDir, "autoeq"), net) }

    val phoneTuner: PhoneTuner by lazy { PhoneTuner(appContext, audioSettings, autoSpatial, autoEq, appScope) }

    internal val songMemory: SongMemory by lazy { SongMemory(appContext) }

    /** Độ mạnh của nhạc đang phát, để Femme nhảy theo. */
    val musicMeter = MusicMeter()

    val appearanceSettings: AppearanceSettings by lazy { AppearanceSettings(appContext) }

    val artworkLoader: ArtworkLoader by lazy { ArtworkLoader(appContext, artworkStore, net) }

    /** Dùng chung một bản để khoảng cách giữa các lần hỏi một trang được tính chung. */
    val net = Net()

    val updateChecker: UpdateChecker by lazy { UpdateChecker(appContext, net, appScope) }

    val artworkStore: ArtworkStore by lazy { ArtworkStore(appContext, database.artworkDao(), net, appScope) }

    val sourceSettings: SourceSettings by lazy { SourceSettings(appContext) }

    val fileReader: FileReader by lazy { FileReader(appContext) }

    val infoRepository: InfoRepository by lazy {
        InfoRepository(database.infoDao(), aiHub, net, sourceSettings, artworkStore, artworkLoader, appScope)
    }

    val lyricsSettings: LyricsSettings by lazy { LyricsSettings(appContext) }

    val lyricsReader: LyricsReader by lazy { LyricsReader(net, aiHub) }

    val lyricsRepository: LyricsRepository by lazy {
        LyricsRepository(
            database.infoDao(), fileReader, infoRepository, aiHub, SongDecoder(appContext), sourceSettings, lyricsReader, net,
        )
    }

    val videoRepository: VideoRepository by lazy {
        VideoRepository(appContext, database.videoDao(), appScope)
    }

    val librarySettings: LibrarySettings by lazy { LibrarySettings(appContext) }

    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(
            trackDao = database.trackDao(),
            labelDao = database.trackLabelDao(),
            statsDao = database.playStatsDao(),
            infoDao = database.infoDao(),
            settings = librarySettings,
            scanner = MediaStoreScanner(appContext),
            builtin = BuiltinMusic(appContext),
            translateTitles = appearanceSettings.stateFlow().map { it.translateTitles }.distinctUntilChanged(),
            scope = appScope,
        )
    }

    val tagEditor: TagEditor by lazy {
        TagEditor(
            appContext, libraryRepository, database.trackDao(), database.trackLabelDao(), database.infoDao(), lyricsRepository, artworkStore,
        )
    }

    val playHistory: PlayHistory by lazy { PlayHistory(File(appContext.filesDir, "da-nghe.json"), appScope) }

    val waves: Waves by lazy { Waves(appContext, database.trackDao()) }

    val aiOrganizer: AiOrganizer by lazy { AiOrganizer(aiHub, userLists, appScope) }

    val blockedSongs = BlockedSongs()

    val userLists: UserLists by lazy { UserLists(File(appContext.filesDir, "playlist.json"), appScope) }

    val playlistFiles: PlaylistFiles by lazy { PlaylistFiles(appContext, database.trackDao(), userLists) }

    val backup: Backup by lazy {
        Backup(appContext, database, userLists, playHistory, artworkStore) {
            audioSettings.reload()
            librarySettings.reload()
            lyricsSettings.reload()
            sourceSettings.reload()
        }
    }

    val sortingRepository: SortingRepository by lazy {
        SortingRepository(
            tracks = libraryRepository.tracks,
            labelDao = database.trackLabelDao(),
            analyzer = AudioAnalyzer(appContext),
            appScope = appScope,
        )
    }

    // Tab YTB. Chỉ tạo khi mở tab hoặc phát bài YouTube, không dùng thì không tốn gì.
    private val youTubeHttp by lazy { youTubeHttp() }

    private val youTube by lazy { innerTube(youTubeHttp) }

    val youTubeRepository: YouTubeRepository by lazy { YouTubeRepository(youTube) }

    val youTubeLyricsStore: YouTubeLyricsStore by lazy { YouTubeLyricsStore(File(appContext.cacheDir, "lyrics")) }

    val youTubeAccount: YouTubeAccount by lazy { YouTubeAccount(appContext, youTube, appScope) }

    val youTubeStreams: YouTubeStreams by lazy { YouTubeStreams(youTubeHttp, innerTube(youTubeHttp)) }

    /** Dùng chung một bản để giới hạn lượt tính chung cho cả app. */
    val aiHub: AiHub by lazy { AiHub(appContext, appScope) }

    val aiRepository: AiRepository by lazy {
        AiRepository(
            hub = aiHub,
            labelDao = database.trackLabelDao(),
            appScope = appScope,
        )
    }
}

/** Lấy [AppContainer] từ bất kỳ Context nào trong app. */
val Context.appContainer: AppContainer
    get() = (applicationContext as LuneaApp).container
