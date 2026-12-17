package com.nghenhac.app.ui.theme

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.sorting.TrackLabel
import com.nghenhac.app.playback.audio.MusicMeter
import com.nghenhac.app.playback.audio.MusicMood

/** Những việc trong app mà nhân vật phản ứng lại. */
enum class CharacterEvent {
    /** Bài phát hết tự nhiên, rồi sang bài sau hoặc lặp lại. */
    TRACK_ENDED,

    /** Bài cuối phát hết, không còn gì để phát. */
    QUEUE_ENDED,
    NEXT, PREVIOUS, SHUFFLE_ON, REPEAT_ON, ERROR, TAP, APP_OPENED,
    LIBRARY_UPDATED,

    /** Tự tay làm mới mà không có bài nào mới. */
    REFRESH_EMPTY,
}

/** Một lần xảy ra sự kiện. [id] là giờ xảy ra (ms), tăng dần để biết cái nào mới hơn. */
data class CharacterEventOccurrence(val event: CharacterEvent, val id: Long)

/** Trạng thái trình phát và sự kiện mới nhất, để nhân vật phản ứng. */
data class CharacterCue(
    val phase: Phase = Phase.IDLE,
    /** Đổi mỗi lần đổi trạng thái, để mỗi lần tạm dừng lấy một hoạt cảnh khác. */
    val phaseId: Long = 0,
    /** Dừng vì có người bấm dừng, không phải vì hết bài hay lỗi. */
    val pausedByUser: Boolean = false,
    val mediaId: String? = null,
    val latest: CharacterEventOccurrence? = null,
) {
    enum class Phase { IDLE, PLAYING, PAUSED }
}

val LocalCharacterCue = compositionLocalOf { CharacterCue() }

/** false khi nhân vật đang bị màn hình khác che, để khỏi nhảy phí pin. */
val LocalCharacterVisible = compositionLocalOf { true }

/** Lần mở app mà nhân vật đã diễn rồi, để không diễn lại mỗi khi nhân vật hiện ra. */
private var shownOpenId: Long? = null

/** Nhân vật đang được nhìn thấy: không bị che, app không chạy nền, màn hình không tắt. */
@Composable
private fun characterActive(): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return LocalCharacterVisible.current && state.isAtLeast(Lifecycle.State.STARTED)
}

/** Các hoạt cảnh diễn cho một sự kiện, lần lượt. Hết danh sách cũng là hết bài nên diễn cả hai. */
private fun StyleEnvironment.picksFor(occurrence: CharacterEventOccurrence): List<FemmeAnimation> {
    val events = if (occurrence.event == CharacterEvent.QUEUE_ENDED) {
        listOf(CharacterEvent.TRACK_ENDED, CharacterEvent.QUEUE_ENDED)
    } else {
        listOf(occurrence.event)
    }
    return events.mapNotNull { event ->
        FemmeSlot.of(event)?.let { FemmePicker.pick(it.key, occurrence.id, animations(it)) }
    }
}

private fun StyleEnvironment.pausePick(cue: CharacterCue): FemmeAnimation? =
    FemmePicker.pick(FemmeSlot.PAUSED.key, cue.phaseId, animations(FemmeSlot.PAUSED))

/**
 * Nhân vật hoạt hình của kiểu giao diện: nhảy theo nhạc khi đang phát,
 * làm động tác riêng cho từng sự kiện (qua bài, lỗi, quét xong...), chạm vào cũng phản ứng.
 * Tắt hiệu ứng thì đứng yên ở khung đầu.
 * [framesOnCover]: các khung tranh đã có [EventTransitionOverlay] hiện trên ảnh bìa.
 */
@Composable
fun AnimatedCharacter(modifier: Modifier = Modifier, animate: Boolean = true, framesOnCover: Boolean = false) {
    val env = LocalStyle.current
    if (!env.dances) return
    val cue = LocalCharacterCue.current
    val active = characterActive()
    val context = LocalContext.current

    /** Các động tác chờ diễn, xong hết thì về trạng thái nền. */
    var queue by remember { mutableStateOf(emptyList<FemmeAnimation>()) }
    var queueIsPause by remember { mutableStateOf(false) }
    // Chỉ phản ứng với sự kiện xảy ra sau khi nhân vật đã hiện lên, trừ lần mở app.
    var seenId by remember {
        mutableStateOf(
            cue.latest?.takeUnless { it.event == CharacterEvent.APP_OPENED && it.id != shownOpenId }?.id,
        )
    }
    LaunchedEffect(cue.latest, active) {
        val latest = cue.latest ?: return@LaunchedEffect
        if (latest.id == seenId) return@LaunchedEffect
        val opened = latest.event == CharacterEvent.APP_OPENED
        // Lúc app vừa mở, màn hình chưa kịp hiện: đợi hiện rồi mới diễn.
        if (!active && opened) return@LaunchedEffect
        seenId = latest.id
        if (!active || !animate) return@LaunchedEffect
        if (opened) shownOpenId = latest.id
        val picks = env.picksFor(latest).filterNot { framesOnCover && it.isFrame }
        if (picks.isNotEmpty()) {
            queue = picks
            queueIsPause = false
        }
    }

    var seenPhase by remember { mutableStateOf(cue.phaseId) }
    LaunchedEffect(cue.phaseId, active) {
        if (cue.phaseId == seenPhase) return@LaunchedEffect
        seenPhase = cue.phaseId
        if (queueIsPause) queue = emptyList()
        if (!active || !animate || cue.phase != CharacterCue.Phase.PAUSED || !cue.pausedByUser) return@LaunchedEffect
        val pick = env.pausePick(cue)
        if (pick != null && pick.isFrame && !framesOnCover) {
            queue = listOf(pick)
            queueIsPause = true
        }
    }

    val rest = remember(cue.phase, cue.phaseId, env.femme) { env.restFor(cue) }
    val label by produceState<TrackLabel?>(null, cue.mediaId) {
        value = cue.mediaId?.toLongOrNull()?.let { context.appContainer.database.trackLabelDao().get(it) }
    }
    val currentLabel by rememberUpdatedState(label)

    val stage = remember { Stage(context.resources, small = false) }
    val director = remember { DanceDirector() }
    val dancing = cue.phase == CharacterCue.Phase.PLAYING
    LaunchedEffect(rest, dancing, queue, animate, active) {
        if (!active) return@LaunchedEffect
        val shot = queue.firstOrNull()
        when {
            !animate -> rest.firstOrNull()?.let { stage.showStill(it) } ?: stage.clear()
            shot != null -> {
                stage.playOnce(shot)
                queue = queue.drop(1)
            }
            rest.isEmpty() -> stage.clear()
            dancing -> stage.dance(rest, director, context.appContainer.musicMeter) { currentLabel }
            rest.first().holdsLastFrame -> stage.playOnce(rest.first())
            else -> stage.loop(rest.first())
        }
    }

    StageCanvas(
        stage = stage,
        fit = false,
        modifier = modifier
            .aspectRatio(STAGE_RATIO, matchHeightConstraintsFirst = true)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = animate,
            ) {
                FemmePicker.pick(FemmeSlot.TAP.key, SystemClock.uptimeMillis(), env.animations(FemmeSlot.TAP))?.let {
                    queue = listOf(it)
                    queueIsPause = false
                }
            },
    )
}

/** Hoạt cảnh nền của trạng thái hiện tại. Đang phát thì là cả danh sách để ghép điệu nhảy. */
private fun StyleEnvironment.restFor(cue: CharacterCue): List<FemmeAnimation> = when (cue.phase) {
    CharacterCue.Phase.IDLE ->
        listOfNotNull(FemmePicker.pick(FemmeSlot.IDLE.key, cue.phaseId, animations(FemmeSlot.IDLE)))
    CharacterCue.Phase.PLAYING -> animations(FemmeSlot.PLAYING)
    CharacterCue.Phase.PAUSED -> {
        val pick = pausePick(cue)
        if (pick == null || !pick.isFrame) {
            listOfNotNull(pick)
        } else {
            // Khung tranh chỉ hiện một lần, sau đó Femme nghỉ bằng một hoạt cảnh khác trong danh sách.
            val people = animations(FemmeSlot.PAUSED).filterNot { it.isFrame }
            listOfNotNull(FemmePicker.pick("paused_rest", cue.phaseId, people) ?: FemmeAnimations.byId("old_sleep"))
        }
    }
}

/** Nhảy liên tục tới khi bị hủy, hết động tác này thì chọn động tác sau theo nhạc lúc đó. */
private suspend fun Stage.dance(
    animations: List<FemmeAnimation>,
    director: DanceDirector,
    meter: MusicMeter,
    label: () -> TrackLabel?,
) {
    val frames = animations.associate { it.id to loadDance(it) }
    val moves = animations.map { DanceMove(it.id, it.level, frames.getValue(it.id).durationsMs.sum()) }
    meter.startWatching()
    try {
        while (true) {
            // Không đo được nhạc thì dùng số đo sẵn của bài, không có nữa thì nhảy mức vừa.
            val mood = meter.read(SystemClock.uptimeMillis()) ?: label()?.energy?.let { MusicMood(it) }
            val step = director.next(moves, mood, label()?.bpm) ?: return
            val animation = animations.first { it.id == step.move.id }
            play(animation, frames.getValue(animation.id), step.loops, step.speed)
        }
    } finally {
        meter.stopWatching()
    }
}

/** Khung tranh phủ lên ảnh bìa khi có sự kiện hoặc khi bấm dừng. */
@Composable
fun EventTransitionOverlay(modifier: Modifier = Modifier) {
    val env = LocalStyle.current
    if (!env.dances || !env.effectsEnabled) return
    val cue = LocalCharacterCue.current
    val active = characterActive()
    val resources = LocalContext.current.resources
    val stage = remember { Stage(resources, small = false) }
    var queue by remember { mutableStateOf(emptyList<FemmeAnimation>()) }

    var seenId by remember { mutableStateOf(cue.latest?.id) }
    LaunchedEffect(cue.latest) {
        val latest = cue.latest ?: return@LaunchedEffect
        if (latest.id == seenId) return@LaunchedEffect
        seenId = latest.id
        val frames = env.picksFor(latest).filter { it.isFrame }
        if (active && frames.isNotEmpty()) queue = frames
    }
    var seenPhase by remember { mutableStateOf(cue.phaseId) }
    LaunchedEffect(cue.phaseId) {
        if (cue.phaseId == seenPhase) return@LaunchedEffect
        seenPhase = cue.phaseId
        if (!active || cue.phase != CharacterCue.Phase.PAUSED || !cue.pausedByUser) return@LaunchedEffect
        env.pausePick(cue)?.takeIf { it.isFrame }?.let { queue = listOf(it) }
    }
    LaunchedEffect(queue, active) {
        val shot = queue.firstOrNull()
        when {
            shot == null || !active -> stage.clear()
            else -> {
                stage.playOnce(shot)
                queue = queue.drop(1)
            }
        }
    }
    StageCanvas(stage, fit = true, modifier = modifier)
}

/** Hoạt cảnh chạy lặp trong ô xem trước. */
@Composable
internal fun AnimationPreview(animation: FemmeAnimation, modifier: Modifier = Modifier) {
    val resources = LocalContext.current.resources
    val active = characterActive()
    val stage = remember(animation) { Stage(resources, small = true) }
    LaunchedEffect(animation, active) { if (active) stage.loop(animation) }
    StageCanvas(stage, fit = true, modifier = modifier)
}

/** Khung sân khấu cố định để đổi động tác không làm xê dịch bố cục. Tay chân vươn ra ngoài vẫn vẽ. */
private const val STAGE_RATIO = 640f / 420f
