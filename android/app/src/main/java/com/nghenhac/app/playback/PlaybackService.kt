package com.nghenhac.app.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.artwork.ArtworkLoader
import com.nghenhac.app.data.library.PlayLog
import com.nghenhac.app.data.library.PlayedSong
import com.nghenhac.app.data.library.Track
import com.nghenhac.app.data.settings.AudioPrefs
import com.nghenhac.app.data.settings.AudioSettings
import com.nghenhac.app.data.settings.OtherAppAudioMode
import com.nghenhac.app.data.settings.PlaybackSettings
import com.nghenhac.app.playback.audio.AppAudioOutputProvider
import com.nghenhac.app.playback.audio.Ears
import com.nghenhac.app.playback.audio.GainAudioSink
import com.nghenhac.app.playback.audio.ONLY_NEAR_BIT_PERFECT
import com.nghenhac.app.playback.audio.OrbitClock
import com.nghenhac.app.playback.audio.SpatialEffect
import com.nghenhac.app.playback.audio.ToneEffect
import com.nghenhac.app.playback.audio.Tune
import com.nghenhac.app.playback.audio.isUsb
import com.nghenhac.app.playback.audio.toSourceInfo
import com.nghenhac.app.playback.audio.usbDac
import com.nghenhac.app.ui.MainActivity
import com.nghenhac.app.widget.PlayerWidget
import com.nghenhac.app.widget.WidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import android.net.Uri
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Service phát nhạc nền. Media3 tự lo:
 * - chạy foreground service loại mediaPlayback khi đang phát (khóa máy vẫn phát),
 * - thông báo có phát/dừng, bài trước/sau, thanh tua; màn hình khóa; nút tai nghe Bluetooth.
 *
 * Phần app tự lo:
 * - KHÔNG giữ audio focus (mặc định) để game, thông báo, app khác không làm nhạc dừng,
 * - vì vậy phải tự dừng khi có cuộc gọi và phát tiếp khi gọi xong ([CallMonitor]),
 * - dừng khi rút tai nghe hoặc ngắt Bluetooth (ExoPlayer xử lý qua "audio becoming noisy"),
 * - chế độ "Khi app khác phát tiếng" ([OtherAppAudioMode]).
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var deck: Deck
    private val player: ExoPlayer get() = deck.player
    private lateinit var crossfade: Crossfade
    private var audioSession = C.AUDIO_SESSION_ID_UNSET
    private var baseVolume = 1f
    private lateinit var settings: PlaybackSettings
    private lateinit var audioSettings: AudioSettings
    private val ears by lazy { Ears(assets.open("ears.bin").use { it.readBytes() }) }
    private val builder = Dispatchers.Default.limitedParallelism(1).asExecutor()
    private lateinit var callMonitor: CallMonitor
    private lateinit var otherAppMonitor: OtherAppAudioMonitor

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    /** true khi nhạc đang dừng VÌ cuộc gọi, để gọi xong thì phát tiếp. */
    private var pausedByCall = false
    private val resumeAfterCall = Runnable {
        if (pausedByCall) {
            pausedByCall = false
            player.play()
        }
    }

    override fun onCreate() {
        super.onCreate()
        settings = appContainer.playbackSettings

        audioSettings = appContainer.audioSettings
        audioSession = getSystemService(AudioManager::class.java)?.generateAudioSessionId()?.takeIf { it > 0 } ?: C.AUDIO_SESSION_ID_UNSET
        appContainer.audioState.session = audioSession
        tellSystemEffects(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
        deck = createDeck()
        crossfade = Crossfade(
            scope = serviceScope,
            seconds = { audioSettings.prefs.value.crossfadeActive },
            current = { deck },
            create = { createDeck(standby = true) },
            swap = ::fadeTo,
            volumeChanged = ::applyVolume,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setSessionActivity(openAppIntent())
            .build()

        callMonitor = CallMonitor(this, ::onCallStateChanged)
        callMonitor.start()

        otherAppMonitor = OtherAppAudioMonitor(
            context = this,
            ownStreams = { listOfNotNull(player, crossfade.tailPlayer).count { it.isPlaying } },
            onOthersPlayingChanged = { othersPlaying ->
                baseVolume = if (othersPlaying) LOWERED_VOLUME else 1f
                applyVolume()
            },
        )
        applyOtherAppAudioMode()

        settings.changes()
            .onEach { key ->
                when (key) {
                    PlaybackSettings.KEY_OTHER_APP_MODE -> applyOtherAppAudioMode()
                    PlaybackSettings.KEY_PAUSE_FOR_APP_CALLS -> onCallStateChanged(callMonitor.current)
                }
            }
            .launchIn(serviceScope)

        var applied = audioSettings.prefs.value
        audioSettings.prefs
            .onEach { prefs ->
                // Hai mục này chốt lúc tạo trình phát nên phải tạo lại, nhạc chỉ khựng một chút.
                val rebuild = prefs.bitPerfect != applied.bitPerfect || prefs.floatActive != applied.floatActive ||
                    prefs.systemSpatialActive != applied.systemSpatialActive
                applied = prefs
                if (rebuild) replacePlayer()
                listOfNotNull(player, crossfade.tailPlayer).forEach { it.playbackParameters = prefs.playbackParameters }
            }
            .launchIn(serviceScope)
        getSystemService(AudioManager::class.java)?.registerAudioDeviceCallback(usbCallback, mainHandler)

        // Duyệt tên mới hoặc bật/tắt tựa Việt: đổi tên ngay trên thông báo, widget, trình phát.
        appContainer.libraryRepository.tracks
            .onEach(::refreshNames)
            .launchIn(serviceScope)

        // Vừa có ảnh bìa mới thì đổi ngay trên thông báo, màn hình khóa, widget.
        appContainer.artworkStore.all
            .onEach { refreshItems { it.withOwnArtwork() } }
            .launchIn(serviceScope)
    }

    private val AudioPrefs.playbackParameters get() = PlaybackParameters(speedActive, pitchActive)

    private fun applyVolume() {
        player.volume = baseVolume * crossfade.fadeIn
        crossfade.tailPlayer?.volume = baseVolume * crossfade.fadeOut
    }

    private fun fadeTo(new: Deck) {
        val old = player
        old.removeListener(playerListener)
        old.setAudioAttributes(MUSIC_ATTRIBUTES, false)
        deck = new
        applyVolume()
        new.player.playbackParameters = audioSettings.prefs.value.playbackParameters
        new.player.addListener(playerListener)
        new.player.play()
        mediaSession?.player = new.player
        playerListener.onTracksChanged(new.player.currentTracks)
        playerListener.onIsPlayingChanged(new.player.isPlaying)
        updateWidget()
    }

    private fun createDeck(standby: Boolean = false): Deck {
        val clock = OrbitClock()
        val live = AtomicBoolean(true)
        val prefs = audioSettings.prefs.value
        val state = appContainer.audioState
        val auto = appContainer.autoSpatial
        val phones = appContainer.phoneTuner
        val curve = { if (audioSettings.prefs.value.autoEqActive) phones.state.value.curve?.bands.orEmpty() else emptyList() }
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean,
            ): AudioSink {
                val outputs = AppAudioOutputProvider(
                    context = context,
                    bitPerfect = { prefs.bitPerfect },
                    onOpened = { track, config, exact -> state.setOutput(track, config.encoding, config.sampleRate, exact) },
                )
                val sink = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .setAudioOutputProvider(outputs)
                    .build()
                return GainAudioSink(
                    sink = sink,
                    meter = { appContainer.musicMeter.takeIf { live.get() } },
                    mode = { audioSettings.prefs.value.replayGainActive },
                    tone = ToneEffect { audioSettings.prefs.value.let { if (state.original.value && it.eqOn) it.copy(eqOn = false) else it } },
                    spatial = SpatialEffect(
                        clock, { ears }, builder, { audioSettings.prefs.value }, { auto.mode.value }, { state.original.value },
                        body = { if (curve().isEmpty()) 1.0 else WITH_CURVE },
                    ) { state.spatial.value = it },
                    tune = {
                        val now = audioSettings.prefs.value
                        Tune(smart = now.smartActive, level = now.levelerActive, punch = now.punchActive, phones = curve(), quiet = phones.quiet)
                    },
                    memory = appContainer.songMemory,
                    original = { state.original.value },
                    untouched = { prefs.bitPerfect },
                    surround = { if (prefs.systemSpatialActive) audioSettings.prefs.value.spatialDepth / 100f else null },
                )
            }
        }.setEnableAudioFloatOutput(prefs.floatActive).setEnableAudioOutputPlaybackParameters(prefs.floatActive)

        val new = ExoPlayer.Builder(this, renderers)
            // Chế độ "tạm dừng khi app khác phát" mới giữ audio focus.
            .setAudioAttributes(MUSIC_ATTRIBUTES, settings.otherAppAudioMode == OtherAppAudioMode.PAUSE)
            .setHandleAudioBecomingNoisy(true) // rút tai nghe / ngắt Bluetooth thì dừng
            .setWakeMode(C.WAKE_MODE_NETWORK) // giữ CPU và Wi-Fi chạy khi tắt màn hình
            .setMediaSourceFactory(DefaultMediaSourceFactory(AppDataSourceFactory(this) { appContainer.youTubeStreams }))
            .build()
        // Nạp sẵn đầu bài kế, bấm qua bài là phát ngay.
        new.preloadConfiguration = ExoPlayer.PreloadConfiguration(PRELOAD_US)
        if (prefs.bitPerfect && ONLY_NEAR_BIT_PERFECT) new.setPreferredAudioDevice(usbDac(this))
        if (audioSession != C.AUDIO_SESSION_ID_UNSET) new.audioSessionId = audioSession
        new.playbackParameters = prefs.playbackParameters
        if (!standby) new.addListener(playerListener)
        new.addListener(FullShuffle(new))
        new.addListener(
            PlayCounter(new, serviceScope, onListened = logger(new)) { mediaId ->
                val trackId = mediaId.toLongOrNull() ?: return@PlayCounter
                serviceScope.launch { appContainer.libraryRepository.addPlay(trackId) }
            },
        )
        // Danh sách Đã nghe: bấm qua bài khác ngay thì không ghi.
        new.addListener(PlayCounter(new, serviceScope, HISTORY_MS) { id -> new.currentMediaItem?.takeIf { it.mediaId == id }?.let(::remember) })
        return Deck(new, clock, live::set)
    }

    private fun logger(player: Player): (Long, Long) -> Unit {
        val dao = appContainer.database.playLogDao()
        var logged = 0L
        return log@{ at, listenedMs ->
            if (at == logged) {
                serviceScope.launch { dao.listened(at, listenedMs) }
                return@log
            }
            val item = player.currentMediaItem ?: return@log
            val youTube = youTubeId(item.mediaId) != null
            if (!youTube && item.mediaId.toLongOrNull() == null) return@log
            logged = at
            val entry = PlayLog(
                at = at,
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                artwork = if (youTube) item.mediaMetadata.artworkUri?.toString() else null,
                listenedMs = listenedMs,
            )
            serviceScope.launch { dao.upsert(listOf(entry)) }
        }
    }

    private fun remember(item: MediaItem) {
        val youTube = youTubeId(item.mediaId) != null
        if (!youTube && item.mediaId.toLongOrNull() == null) return
        appContainer.playHistory.add(
            PlayedSong(
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                artwork = if (youTube) item.mediaMetadata.artworkUri?.toString() else null,
                video = item.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_VIDEO,
            ),
        )
    }

    /** Tạo lại trình phát với cài đặt âm thanh mới, giữ nguyên hàng chờ và chỗ đang phát. */
    private fun replacePlayer() {
        crossfade.release()
        val old = player
        val fresh = createDeck()
        val new = fresh.player
        old.removeListener(playerListener)
        new.volume = old.volume
        new.repeatMode = old.repeatMode
        new.shuffleModeEnabled = old.shuffleModeEnabled
        if (old.mediaItemCount > 0) {
            new.setMediaItems(
                List(old.mediaItemCount) { old.getMediaItemAt(it) },
                old.currentMediaItemIndex,
                old.currentPosition,
            )
        }
        val play = old.playWhenReady
        val prepared = old.playbackState != Player.STATE_IDLE
        deck = fresh
        applyVolume()
        mediaSession?.player = new
        old.pause() // để bộ đếm lượt nghe của trình phát cũ dừng lại
        old.release() // nhả DAC trước khi trình phát mới mở
        if (prepared) new.prepare()
        new.playWhenReady = play
    }

    /** Cắm hoặc rút DAC khi bật bit-perfect: mở lại đường xuất cho hợp với DAC. */
    private val usbCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(devices: Array<out AudioDeviceInfo>) = reopen(devices)

        override fun onAudioDevicesRemoved(devices: Array<out AudioDeviceInfo>) = reopen(devices)

        private fun reopen(devices: Array<out AudioDeviceInfo>) {
            if (!audioSettings.prefs.value.bitPerfect || devices.none { it.isUsb() }) return
            if (ONLY_NEAR_BIT_PERFECT) {
                player.setPreferredAudioDevice(usbDac(this@PlaybackService))
                return
            }
            if (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) {
                player.seekTo(player.currentPosition)
            }
        }
    }

    /** Thay tên các bài trong hàng chờ. File và vị trí phát giữ nguyên nên nhạc không ngắt. */
    private fun refreshNames(tracks: List<Track>) {
        if (player.mediaItemCount == 0) return
        val byId = tracks.associateBy { it.id.toString() }
        refreshItems { item ->
            val track = byId[item.mediaId]
            val old = item.mediaMetadata
            if (track == null || (old.title?.toString() == track.title && old.artist?.toString() == track.artist)) {
                item
            } else {
                item.buildUpon()
                    .setMediaMetadata(old.buildUpon().setTitle(track.title).setArtist(track.artist).build())
                    .build()
            }
        }
    }

    private fun refreshItems(change: (MediaItem) -> MediaItem) {
        val old = List(player.mediaItemCount) { player.getMediaItemAt(it) }
        val new = old.map(change)
        if (new.indices.any { new[it] !== old[it] }) player.replaceMediaItems(0, old.size, new)
    }

    /** Gắn ảnh bìa app tự lưu. Bài không có thì để trình phát tự đọc ảnh trong file. */
    private fun MediaItem.withOwnArtwork(): MediaItem {
        if (youTubeId(mediaId) != null) return this
        val uri = requestMetadata.mediaUri?.toString()
        val art = appContainer.artworkStore.all.value[uri]?.path?.let { Uri.fromFile(File(it)) }
        if (mediaMetadata.artworkUri == art) return this
        return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setArtworkUri(art).build()).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** Vuốt app khỏi danh sách gần đây là tắt hẳn: dừng nhạc, bỏ thông báo, widget về chưa phát. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // Đang dừng vì cuộc gọi thì cũng thôi, không tự phát lại khi gọi xong.
        pausedByCall = false
        mainHandler.removeCallbacks(resumeAfterCall)
        // Còn ai đó đang kết nối thì service chưa tắt ngay, nên phải tự dừng và xóa hàng chờ trước.
        crossfade.release()
        player.pause()
        player.stop()
        player.clearMediaItems()
        pauseAllPlayersAndStopSelf()
    }

    /** Báo cho hiệu ứng âm thanh của máy biết phiên phát nhạc của app. */
    private fun tellSystemEffects(action: String) {
        if (audioSession == C.AUDIO_SESSION_ID_UNSET) return
        sendBroadcast(
            Intent(action)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSession)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
        )
    }

    override fun onDestroy() {
        tellSystemEffects(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        appContainer.audioState.session = 0
        // Service tắt thì hàng chờ cũng mất: đưa widget về trạng thái chưa phát.
        PlayerWidget.update(this, WidgetState(), artwork = null)
        mainHandler.removeCallbacks(resumeAfterCall)
        serviceScope.cancel()
        callMonitor.stop()
        otherAppMonitor.stop()
        crossfade.release()
        getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(usbCallback)
        appContainer.audioState.setSource(null)
        mediaSession?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- cuộc gọi

    private fun onCallStateChanged(state: CallState) {
        val shouldPause = when (state) {
            CallState.PHONE -> true
            CallState.APP -> settings.pauseForAppCalls
            CallState.NONE -> false
        }

        if (shouldPause) {
            mainHandler.removeCallbacks(resumeAfterCall)
            val activelyPlaying = player.playWhenReady &&
                player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
            if (activelyPlaying) {
                player.pause()
                pausedByCall = true
            }
        } else if (pausedByCall) {
            // Chờ một chút để hệ thống trả loa/tai nghe về bình thường rồi mới phát.
            mainHandler.postDelayed(resumeAfterCall, RESUME_DELAY_MS)
        }
    }

    // ---------------------------------------------------- khi app khác phát tiếng

    private fun applyOtherAppAudioMode() {
        val mode = settings.otherAppAudioMode
        // Chế độ PAUSE: bật audio focus chuẩn, Android sẽ tự dừng nhạc khi app khác phát.
        player.setAudioAttributes(MUSIC_ATTRIBUTES, mode == OtherAppAudioMode.PAUSE)
        crossfade.queueChanged()

        if (mode == OtherAppAudioMode.LOWER_VOLUME) {
            otherAppMonitor.start()
        } else {
            otherAppMonitor.stop()
            baseVolume = 1f
            applyVolume()
        }
    }

    private var failedInRow = 0
    private var retries = 0
    private var retriedId: String? = null
    private var retriedAt = 0L

    private val playerListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) crossfade.queueChanged()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = crossfade.queueChanged()

        override fun onRepeatModeChanged(repeatMode: Int) = crossfade.queueChanged()

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) = crossfade.jumped()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            crossfade.playingChanged()
            // Người dùng tự bấm phát trong lúc gọi: bỏ việc tự phát tiếp sau cuộc gọi.
            if (playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                pausedByCall = false
                mainHandler.removeCallbacks(resumeAfterCall)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) failedInRow = 0
            crossfade.playingChanged()
            otherAppMonitor.refresh()
        }

        /** Bài YouTube bị chặn hoặc đã gỡ thì qua bài sau. Hỏng liền mấy bài thì thôi. */
        override fun onPlayerError(error: PlaybackException) {
            val id = player.currentMediaItem?.mediaId
            if (youTubeId(id) == null || !error.isStreamFailure()) return
            if (id != retriedId || SystemClock.elapsedRealtime() - retriedAt > RETRY_GAP_MS) retries = 0
            if (!error.isUnavailable() && retries++ < MAX_RETRIES) {
                retriedId = id
                retriedAt = SystemClock.elapsedRealtime()
                player.prepare()
                return
            }
            val videoId = youTubeId(id)
            if (id != null && videoId != null && !error.isUnavailable()) {
                val title = player.mediaMetadata.title?.toString().orEmpty()
                if (appContainer.blockedSongs.offer(BlockedSong(id, videoId, title, player.currentPosition))) return
            }
            if (!player.hasNextMediaItem() || ++failedInRow > MAX_FAILED_IN_ROW) return
            player.seekToNextMediaItem()
            player.prepare()
        }


        override fun onTracksChanged(tracks: Tracks) {
            val format = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                ?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }
            // Đang chuyển bài thì danh sách tạm trống, giữ thông tin cũ cho khỏi nháy.
            if (format != null) appContainer.audioState.setSource(format.toSourceInfo())
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                )
            ) {
                updateWidget()
            }
        }
    }

    // ------------------------------------------------------------------ widget

    private var widgetArtworkKey: String? = null
    private var widgetArtwork: Bitmap? = null

    private fun updateWidget() {
        val item = player.currentMediaItem
        val metadata = player.mediaMetadata
        // Chỉ giải mã lại ảnh khi đổi bài hoặc ảnh vừa đọc xong.
        val artworkUri = item?.mediaMetadata?.artworkUri
        val webArtwork = artworkUri?.takeIf { it.scheme == "https" }?.toString()
        val ownArtwork = if (webArtwork == null) artworkUri?.path else null
        val artworkKey = "${item?.mediaId}:${webArtwork ?: ownArtwork ?: metadata.artworkData?.size}"
        if (artworkKey != widgetArtworkKey) {
            widgetArtworkKey = artworkKey
            val bytes = if (webArtwork != null) null else if (ownArtwork != null) runCatching { File(ownArtwork).readBytes() }.getOrNull() else metadata.artworkData
            widgetArtwork = bytes?.let { ArtworkLoader.decodeSampled(it, WIDGET_ART_PX) }
            if (webArtwork != null) {
                serviceScope.launch {
                    val bitmap = appContainer.artworkLoader.load(webArtwork, WIDGET_ART_PX) ?: return@launch
                    if (artworkKey != widgetArtworkKey) return@launch // đã qua bài khác
                    widgetArtwork = bitmap
                    updateWidget()
                }
            }
        }
        PlayerWidget.update(
            context = this,
            state = WidgetState(
                hasMedia = item != null,
                title = metadata.title?.toString() ?: item?.mediaMetadata?.title?.toString().orEmpty(),
                artist = metadata.artist?.toString() ?: item?.mediaMetadata?.artist?.toString().orEmpty(),
                isPlaying = player.isPlaying,
            ),
            artwork = widgetArtwork,
        )
    }

    // ------------------------------------------------------------------ tiện ích

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /**
     * Khi màn hình gửi danh sách bài sang, Media3 bỏ mất đường dẫn file (vì lý do bảo mật).
     * Đường dẫn được gửi kèm trong requestMetadata.mediaUri, ở đây gắn lại vào bài.
     */
    private inner class SessionCallback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { item ->
                val uri = item.requestMetadata.mediaUri
                if (uri != null) item.buildUpon().setUri(uri).build().withOwnArtwork() else item
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }
    }

    private companion object {
        val MUSIC_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        /** Đường AutoEQ đã lo tiếng trầm rồi, Panoramic Sound bớt lại cho khỏi ù. */
        const val WITH_CURVE = 0.4

        const val PRELOAD_US = 10_000_000L
        const val HISTORY_MS = 5_000L
        const val LOWERED_VOLUME = 0.25f
        const val RESUME_DELAY_MS = 1_500L
        const val WIDGET_ART_PX = 256
        const val MAX_FAILED_IN_ROW = 3
        const val MAX_RETRIES = 2
        const val RETRY_GAP_MS = 20_000L
    }
}
