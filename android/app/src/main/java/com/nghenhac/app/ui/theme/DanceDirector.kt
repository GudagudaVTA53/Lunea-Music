package com.nghenhac.app.ui.theme

import com.nghenhac.app.playback.audio.MusicMood
import kotlin.math.abs
import kotlin.random.Random

/** Một động tác có thể đưa vào điệu nhảy. [level]: 1 nhẹ, 2 vừa, 3 mạnh, 4 cao trào. [cycleMs]: độ dài một vòng. */
data class DanceMove(val id: String, val level: Int, val cycleMs: Int)

/** Động tác kế tiếp, lặp [loops] vòng, nhanh gấp [speed] lần bản gốc. */
data class DanceStep(val move: DanceMove, val loops: Int, val speed: Float)

/**
 * Ghép các động tác thành một điệu nhảy liền mạch theo độ mạnh của nhạc.
 * Mỗi lần chỉ lên hoặc xuống một mức, nên nhạc dồn lên thì động tác mạnh dần, nhạc lắng thì nhẹ dần.
 */
class DanceDirector(private val random: Random = Random.Default) {
    private var level = 0
    private val recent = ArrayDeque<String>()

    /** Đã nhảy bao lâu kể từ lần cao trào trước. */
    private var sincePeakMs = PEAK_GAP_MS / 2

    /** [mood] null = không biết nhạc mạnh hay nhẹ, coi như mức vừa. [bpm] null = giữ tốc độ gốc. */
    fun next(moves: List<DanceMove>, mood: MusicMood?, bpm: Float?): DanceStep? {
        if (moves.isEmpty()) return null
        val goal = when {
            mood == null -> 2
            mood.intensity < LIGHT_BELOW -> 1
            mood.intensity < STRONG_FROM -> 2
            else -> 3
        }
        val rising = mood != null && mood.trend > TREND_DB
        val falling = mood != null && mood.trend < -TREND_DB
        level = when {
            level == 0 -> goal
            rising -> level + 1
            falling -> level - 1
            level != goal -> level + (if (goal > level) 1 else -1)
            else -> level
        }.coerceIn(1, 3)

        // Nhạc đang đều thì thỉnh thoảng xen động tác mức bên cạnh cho đỡ lặp.
        val steady = !rising && !falling && level == goal
        val wanted = if (steady && random.nextFloat() < VARIETY) {
            if (level == 2) (if (random.nextBoolean()) 1 else 3) else 2
        } else {
            level
        }
        val (peaks, usual) = moves.partition { it.level >= PEAK_LEVEL }
        // Cao trào: nhạc ở đỉnh, hoặc đang dồn lên mà điệu nhảy đã mạnh hết cỡ. Để dành, không dùng liên tục.
        val peak = mood != null && sincePeakMs >= PEAK_GAP_MS &&
            (mood.intensity >= PEAK_FROM || (rising && goal == 3 && level == 3))
        val move = if (peaks.isNotEmpty() && (peak || usual.isEmpty())) choose(peaks, PEAK_LEVEL) else choose(usual, wanted)
        recent.remove(move.id)
        recent.addLast(move.id)
        while (recent.size > RECENT) recent.removeFirst()

        // Nhạc đang đổi thì đổi động tác nhanh hơn để theo kịp.
        val loops = when {
            move.cycleMs < 700 -> if (steady) 3 else 2
            move.cycleMs < 1_100 -> if (steady) 2 else 1
            else -> 1
        }
        val speed = speedFor(move.cycleMs, bpm)
        sincePeakMs = if (move.level >= PEAK_LEVEL) 0L else sincePeakMs + (move.cycleMs * loops / speed).toLong()
        return DanceStep(move, loops, speed)
    }

    private fun choose(moves: List<DanceMove>, wanted: Int): DanceMove {
        val last = recent.lastOrNull()
        val others = moves.filter { it.id != last }.ifEmpty { moves }
        val nearest = others.minOf { abs(it.level - wanted) }
        val candidates = others.filter { abs(it.level - wanted) == nearest }
        // Ưu tiên động tác lâu rồi chưa nhảy.
        return candidates.filter { it.id !in recent }.ifEmpty { candidates }.random(random)
    }

    /** Chỉnh tốc độ để một vòng dài đúng một số phách, trong khoảng ±25%. */
    private fun speedFor(cycleMs: Int, bpm: Float?): Float {
        if (bpm == null || bpm < 40f || cycleMs <= 0) return 1f
        val halfBeat = 30_000f / bpm
        val halfBeats = (cycleMs / halfBeat).let { Math.round(it) }.coerceAtLeast(1)
        return (cycleMs / (halfBeats * halfBeat)).coerceIn(0.75f, 1.25f)
    }

    private companion object {
        const val LIGHT_BELOW = 0.45f
        const val STRONG_FROM = 0.75f
        const val TREND_DB = 1.5f
        const val VARIETY = 0.3f
        const val RECENT = 6
        const val PEAK_LEVEL = 4
        const val PEAK_FROM = 0.92f
        const val PEAK_GAP_MS = 30_000L
    }
}
