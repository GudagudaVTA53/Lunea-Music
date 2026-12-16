package com.nghenhac.app.ui.theme

import android.content.res.Resources

/**
 * Từng lúc trong app mà Femme diễn, kèm các hoạt cảnh mặc định.
 * Đang phát thì ghép cả danh sách thành điệu nhảy ([DanceDirector]), lúc khác thì lấy ngẫu nhiên một cái.
 * Người dùng tự đổi ở Cài đặt, Hoạt cảnh Femme. [key] được lưu trong cài đặt nên không đổi.
 */
enum class FemmeSlot(
    val key: String,
    val label: String,
    /** null = trạng thái kéo dài, không phải sự kiện. */
    val event: CharacterEvent?,
    vararg val defaultIds: String,
) {
    IDLE("idle", "Chưa phát", null, "standby_aa_08", "old_sleep"),
    PLAYING(
        "playing", "Đang phát", null,
        "standby_ab_02", "standby_ab", "result_ac", "win_ab", "result_aa_02", "result_ab_02",
        "yes_ab", "yes_ac", "yes_aa", "shuffle_ab", "cheers_ab", "cheers_ac_02",
        "suggest_ab", "suggest_ac", "suggest_aa", "drink_aa_02", "standby_ac_04",
    ),
    PAUSED("paused", "Tạm dừng", null, "old_trick_card", "rule_cutin", "standby_aa_10", "old_result_a", "old_result_b"),

    TRACK_ENDED("track_ended", "Kết bài hát", CharacterEvent.TRACK_ENDED, "puke_a_04", "puke_a_03", "bow_a"),
    NEXT("next", "Qua bài", CharacterEvent.NEXT, "old_trick_bottle", "puke_a_05"),
    PREVIOUS("previous", "Lùi bài", CharacterEvent.PREVIOUS, "old_trick_rule", "old_win"),
    SHUFFLE("shuffle", "Trộn bài", CharacterEvent.SHUFFLE_ON, "standby_aa_07", "standby_aa_01"),
    REPEAT("repeat", "Bật lặp", CharacterEvent.REPEAT_ON, "standby_ac_06"),
    TAP("tap", "Chạm vào Femme", CharacterEvent.TAP, "standby_aa_12", "standby_aa_04"),
    ERROR(
        "error", "Lỗi", CharacterEvent.ERROR,
        "standby_aa_14", "standby_ac_01", "standby_aa_09", "standby_ac_03", "old_result_c", "old_puke2",
    ),
    QUEUE_ENDED("queue_ended", "Hết danh sách", CharacterEvent.QUEUE_ENDED, "old_puke2"),
    LIBRARY_UPDATED("library_updated", "Làm mới, có bài mới", CharacterEvent.LIBRARY_UPDATED, "drink_a_key", "drink_ac_02"),
    REFRESH_EMPTY("refresh_empty", "Làm mới, không có bài mới", CharacterEvent.REFRESH_EMPTY, "drink_ac_01"),
    APP_OPENED("app_opened", "Mở app", CharacterEvent.APP_OPENED),
    ;

    companion object {
        fun of(event: CharacterEvent): FemmeSlot? = entries.firstOrNull { it.event == event }
    }
}

/** Khung tranh thay vì Femme: ở trình phát lớn thì hiện đè lên ảnh bìa. */
val FemmeAnimation.isFrame: Boolean get() = group == FemmeGroup.FRAME

/**
 * Các hoạt cảnh đang gán cho [slot]. [assigned] là lựa chọn đã lưu theo [FemmeSlot.key]:
 * các id cách nhau bằng dấu phẩy, rỗng = không dùng, thiếu = mặc định.
 */
fun femmeAnimationsFor(slot: FemmeSlot, assigned: Map<String, String>): List<FemmeAnimation> =
    (assigned[slot.key]?.split(',') ?: slot.defaultIds.asList()).mapNotNull(FemmeAnimations::byId)

/** Lấy ngẫu nhiên, tránh đúng cái vừa hiện. Cùng [occurrence] thì ở đâu hỏi cũng ra cùng kết quả. */
object FemmePicker {
    private class Pick(val occurrence: Long, val animation: FemmeAnimation)

    private val picks = HashMap<String, Pick>()

    fun pick(key: String, occurrence: Long, from: List<FemmeAnimation>): FemmeAnimation? {
        if (from.isEmpty()) return null
        val last = picks[key]
        if (last != null && last.occurrence == occurrence && last.animation in from) return last.animation
        val chosen = from.filter { it !== last?.animation }.ifEmpty { from }.random()
        picks[key] = Pick(occurrence, chosen)
        return chosen
    }
}

/** Đọc danh sách khung và thời gian từ tài nguyên. */
fun FemmeAnimation.load(resources: Resources, small: Boolean): FrameAnimation {
    val array = resources.obtainTypedArray(if (small) smallFrames else frames)
    val ids = List(array.length()) { array.getResourceId(it, 0) }
    array.recycle()
    return FrameAnimation(ids, resources.getIntArray(durationsMs).toList())
}

/** Động tác tay: đưa ra rồi thu về, nối vòng không bị giật. */
private val BACK_AND_FORTH = setOf("yes_aa", "yes_ab", "yes_ac", "suggest_aa", "suggest_ab", "suggest_ac", "shuffle_ab")

/** Bản để ghép vào điệu nhảy. Động tác tay thì phát tới rồi phát lui. */
fun FemmeAnimation.loadForDance(resources: Resources, small: Boolean): FrameAnimation {
    val once = load(resources, small)
    if (id !in BACK_AND_FORTH) return once
    val order = once.frames.indices + (once.frames.size - 2 downTo 1)
    return FrameAnimation(order.map { once.frames[it] }, order.map { once.durationsMs[it] })
}

/** Diễn xong thì giữ khung cuối. Còn lại thì lặp. */
val FemmeAnimation.holdsLastFrame: Boolean
    get() = id != "puke_a_04" && when (group) {
        FemmeGroup.GESTURE, FemmeGroup.CHEERS, FemmeGroup.DRINK -> true
        FemmeGroup.DRUNK -> id.contains("puke") && id != "puke_a_05"
        else -> false
    }

/** Widget chỉ lật khung đều nhau, nên lấy mẫu lại theo một nhịp chung. [intervalMs]: nhịp lật. */
data class WidgetFrames(val frames: List<Int>, val intervalMs: Int)

/** Một hoạt cảnh cho widget, dài quá thì rút bớt khung. */
fun widgetFrames(animation: FemmeAnimation, resources: Resources, maxFrames: Int): WidgetFrames {
    val source = animation.load(resources, small = true)
    val total = source.durationsMs.sum()
    val interval = maxOf(MIN_WIDGET_INTERVAL_MS, source.durationsMs.min(), (total + maxFrames - 1) / maxFrames)
    return WidgetFrames(source.sampled(interval).take(maxFrames), interval)
}

/** Điệu nhảy ngắn cho widget: vài động tác nối nhau, mạnh dần lên rồi dịu xuống. */
fun widgetDance(animations: List<FemmeAnimation>, resources: Resources, maxFrames: Int): WidgetFrames {
    // Động tác dài quá thì một mình nó đã hết chỗ.
    val short = animations.filter { resources.getIntArray(it.durationsMs).sum() <= WIDGET_MOVE_MS }.shuffled()
    val ramp = listOf(1, 2, 3, 2).flatMap { level -> short.filter { it.level == level }.take(2) }.distinct()
    val climb = ramp.sortedBy { it.level }
    val frames = ArrayList<Int>()
    for (animation in climb.filterIndexed { i, _ -> i % 2 == 0 } + climb.filterIndexed { i, _ -> i % 2 == 1 }.reversed()) {
        val once = animation.loadForDance(resources, small = true).sampled(WIDGET_DANCE_INTERVAL_MS)
        val move = if (once.size < WIDGET_MOVE_FRAMES) once + once else once
        if (frames.size + move.size <= maxFrames) frames += move
    }
    if (frames.isEmpty()) return widgetFrames(animations.first(), resources, maxFrames)
    return WidgetFrames(frames, WIDGET_DANCE_INTERVAL_MS)
}

private fun FrameAnimation.sampled(intervalMs: Int): List<Int> {
    val count = Math.round(durationsMs.sum().toFloat() / intervalMs).coerceAtLeast(1)
    val ends = durationsMs.runningReduce(Int::plus)
    return List(count) { i ->
        val at = i * intervalMs + intervalMs / 2
        frames[ends.indexOfFirst { at < it }.let { if (it < 0) frames.lastIndex else it }]
    }
}

private const val MIN_WIDGET_INTERVAL_MS = 83
private const val WIDGET_DANCE_INTERVAL_MS = 125
private const val WIDGET_MOVE_MS = 1_300
private const val WIDGET_MOVE_FRAMES = 7
