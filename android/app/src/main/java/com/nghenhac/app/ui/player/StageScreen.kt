package com.nghenhac.app.ui.player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.BatteryManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.info.LyricLine
import com.nghenhac.app.data.info.Lrc
import com.nghenhac.app.data.info.LyricsExtra
import com.nghenhac.app.data.info.SavedLyrics
import com.nghenhac.app.data.info.usefulExtras
import com.nghenhac.app.data.settings.AppStyle
import com.nghenhac.app.data.settings.PlayerFace
import com.nghenhac.app.ui.theme.Ambient
import com.nghenhac.app.ui.theme.AnimatedCharacter
import com.nghenhac.app.ui.theme.LocalStyle
import com.nghenhac.app.ui.theme.rememberMotion
import com.nghenhac.app.ui.theme.specFor
import kotlinx.coroutines.delay

@Composable
internal fun StageScreen(
    state: PlayerUiState,
    actions: PlayerActions,
    favorite: Boolean,
    onClose: () -> Unit,
    viewModel: SongViewModel = viewModel(factory = SongViewModel.Factory),
) {
    val appearance = LocalContext.current.appContainer.appearanceSettings
    val chosen = LocalPlayerLook.current
    val face = if (chosen.face == PlayerFace.PLAIN) PlayerFace.GLASS else chosen.face
    val look = rememberFace(face, state.artworkUri)
    val style = LocalStyle.current
    val motion = rememberMotion() && style.effectsEnabled
    var femme by remember { mutableStateOf(appearance.stageFemme) }
    var barShown by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }

    BackHandler(onBack = onClose)
    StageWindow(playing = state.isActive)
    LaunchedEffect(barShown, touches) {
        if (barShown) {
            delay(BAR_MS)
            barShown = false
        }
    }

    FaceTheme(look) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures {
                    barShown = !barShown
                    touches++
                }
            },
        ) {
            FaceWall(look, state.artworkUri)
            if (style.effectsEnabled && (face == PlayerFace.DARK || face == PlayerFace.RING)) {
                Ambient(night = look.dark, running = state.isActive)
            }
            BoxWithConstraints(Modifier.fillMaxSize().displayCutoutPadding().padding(horizontal = 20.dp)) {
                val wide = maxWidth > maxHeight
                val lyricSpace = 62.dp
                val tallSide = min(maxWidth, maxHeight * 0.42f)
                val side = min(maxHeight - lyricSpace - 56.dp, maxWidth * 0.34f)
                val femmeSide = if (femme && wide) min(maxHeight * 0.52f, maxWidth * 0.24f) else 0.dp
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(end = femmeSide), contentAlignment = Alignment.Center) {
                        if (wide) {
                            WideFace(look, state, favorite, actions, side)
                        } else {
                            Column(Modifier.widthIn(max = 460.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                FaceArt(look, state, tallSide, state.fraction)
                                Spacer(Modifier.height(24.dp))
                                FacePanel(look, Modifier.fillMaxWidth()) { FaceBody(look, state, favorite, actions) }
                            }
                        }
                    }
                    Box(Modifier.height(lyricSpace).fillMaxWidth().padding(end = femmeSide), contentAlignment = Alignment.TopCenter) {
                        StageLyrics(state, viewModel)
                    }
                }
                if (femmeSide > 0.dp) {
                    CompositionLocalProvider(LocalStyle provides style.copy(spec = specFor(AppStyle.FEMME))) {
                        AnimatedCharacter(
                            modifier = Modifier.align(Alignment.BottomEnd).height(maxHeight * 0.52f),
                            animate = motion,
                        )
                    }
                }
            }
            AnimatedVisibility(barShown, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(look.wall.first().copy(alpha = 0.88f))
                        .displayCutoutPadding()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        (PlayerFace.entries - PlayerFace.PLAIN).forEach { option ->
                            StageChip(option.label, option == face, look) {
                                touches++
                                appearance.player = chosen.copy(face = option)
                            }
                        }
                        StageAgain(state, viewModel, look) { touches++ }
                        StageChip("Femme", femme, look) {
                            touches++
                            femme = !femme
                            appearance.stageFemme = femme
                        }
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.FullscreenExit, contentDescription = "Thoát toàn màn hình") }
                }
            }
        }
    }
}

@Composable
private fun WideFace(look: FaceLook, state: PlayerUiState, favorite: Boolean, actions: PlayerActions, side: androidx.compose.ui.unit.Dp) {
    if (look.face == PlayerFace.GLASS || look.face == PlayerFace.RING) {
        FacePanel(look, Modifier.widthIn(max = 780.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FaceArt(look, state, side - 8.dp, state.fraction)
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) { FaceBody(look, state, favorite, actions) }
            }
        }
        return
    }
    Row(Modifier.widthIn(max = 820.dp), verticalAlignment = Alignment.CenterVertically) {
        FaceArt(look, state, side, state.fraction)
        Spacer(Modifier.width(32.dp))
        FacePanel(look, Modifier.weight(1f)) { FaceBody(look, state, favorite, actions, large = look.face == PlayerFace.DARK) }
    }
}

@Composable
private fun StageChip(label: String, on: Boolean, look: FaceLook, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (on) look.scheme.onPrimary else look.text,
        modifier = Modifier
            .padding(vertical = 4.dp)
            .clip(CircleShape)
            .background(if (on) look.accent else look.text.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun StageAgain(state: PlayerUiState, viewModel: SongViewModel, look: FaceLook, onTouch: () -> Unit) {
    val lyrics: SavedLyrics?
    val work: LyricsWork
    val again: () -> Unit
    if (state.youTubeId != null) {
        val online: YouTubeLyricsViewModel = viewModel(factory = YouTubeLyricsViewModel.Factory)
        val page by online.state.collectAsStateWithLifecycle()
        lyrics = page.lyrics
        work = page.work
        again = online::translateAgain
    } else {
        val saved by viewModel.lyrics.collectAsStateWithLifecycle()
        val now by viewModel.work.collectAsStateWithLifecycle()
        lyrics = saved
        work = now
        again = viewModel::translateAgain
    }
    val useful = remember(lyrics?.content) { LyricsExtra.TRANSLATE in usefulExtras(Lrc.parse(lyrics?.content.orEmpty()).map { it.text }) }
    if (!useful) return
    StageChip(work.busy ?: work.message ?: "Dịch lại", work.busy != null, look) {
        onTouch()
        if (work.busy == null) again()
    }
}

@Composable
private fun StageLyrics(state: PlayerUiState, viewModel: SongViewModel) {
    val youTube = state.youTubeId
    if (youTube != null) {
        val online: YouTubeLyricsViewModel = viewModel(factory = YouTubeLyricsViewModel.Factory)
        val page by online.state.collectAsStateWithLifecycle()
        val extras by online.extras.collectAsStateWithLifecycle()
        LaunchedEffect(youTube) { online.open(youTube, "${state.title} - ${state.artist}") }
        StageLine(state, page.lyrics, extras)
    } else {
        val saved by viewModel.lyrics.collectAsStateWithLifecycle()
        val extras by viewModel.extras.collectAsStateWithLifecycle()
        LaunchedEffect(state.currentMediaId) {
            viewModel.show(state.currentMediaId?.toLongOrNull())
            if (state.currentMediaId != null) viewModel.openLyrics()
        }
        StageLine(state, saved, extras)
    }
}

@Composable
private fun StageLine(state: PlayerUiState, lyrics: SavedLyrics?, extras: Set<LyricsExtra>) {
    val lines = remember(lyrics?.content) { Lrc.parse(lyrics?.content.orEmpty()) }
    if (lines.firstOrNull()?.timeMs == null) return
    val translated = remember(lyrics?.translated) { lyrics?.translated?.split('\n') }.takeIf { LyricsExtra.TRANSLATE in extras }
    val romanized = remember(lyrics?.romanized) { lyrics?.romanized?.split('\n') }.takeIf { LyricsExtra.ROMANIZE in extras }
    val index = currentLine(lines, state.positionMs, state.isPlaying)
    val line = lines.getOrNull(index) ?: return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = line.text,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val extra = (translated ?: romanized)?.getOrNull(index)
        if (!extra.isNullOrBlank()) {
            Text(
                text = extra,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun currentLine(lines: List<LyricLine>, positionMs: Long, playing: Boolean): Int {
    var index by remember(lines) { mutableIntStateOf(Lrc.current(lines, positionMs)) }
    LaunchedEffect(lines, positionMs, playing) {
        index = Lrc.current(lines, positionMs)
        val next = lines.getOrNull(index + 1)?.timeMs ?: return@LaunchedEffect
        if (playing && next - positionMs in 1..600) {
            delay(next - positionMs)
            index++
        }
    }
    return index
}

@Composable
private fun StageWindow(playing: Boolean) {
    val activity = LocalActivity.current ?: return
    val charging = rememberCharging()
    DisposableEffect(activity) {
        val window = activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val before = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = before
        }
    }
    DisposableEffect(activity, playing && charging) {
        if (playing && charging) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

@Composable
private fun rememberCharging(): Boolean {
    val context = LocalContext.current
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return charging
}

internal val PlayerUiState.fraction: Float
    get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

private const val BAR_MS = 4_000L
