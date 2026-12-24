package com.nghenhac.app.playback.audio

import com.nghenhac.app.data.settings.AudioPrefs
import com.nghenhac.app.data.settings.SpatialMode
import java.util.concurrent.Executor

internal class OrbitClock {
    @Volatile var angle = 0.0
}

/** Âm thanh không gian: chọn bộ lọc theo cài đặt, dựng ở luồng riêng rồi đổi êm khi xong. */
internal class SpatialEffect(
    private val clock: OrbitClock,
    private val ears: () -> Ears,
    private val builder: Executor,
    private val prefs: () -> AudioPrefs,
    private val auto: () -> SpatialMode = { SpatialMode.WIDE },
    /** Đang giữ nút nghe tiếng gốc để so. */
    private val original: () -> Boolean = { false },
    private val body: () -> Double = { 1.0 },
    /** Báo chế độ thật sự đang áp lên nhạc. */
    private val onRunning: (SpatialMode) -> Unit = {},
) {
    private data class Wish(val rate: Int, val mode: SpatialMode, val depth: Int, val body: Double)

    private class Ready(val wish: Wish, val space: Space)

    private var engine: SpaceEngine? = null
    private var rate = 0
    @Volatile private var wish: Wish? = null
    @Volatile private var ready: Ready? = null

    val active: Boolean get() = engine != null || prefs().spatialActive != SpatialMode.OFF

    fun reset() {
        if (prefs().spatialActive == SpatialMode.OFF) drop() else engine?.reset()
    }

    fun process(data: FloatArray, frames: Int, sampleRate: Int) {
        val now = prefs()
        if (sampleRate != rate) {
            drop()
            rate = sampleRate
        }
        if (now.spatialActive == SpatialMode.OFF && engine == null) return
        val engine = engine ?: SpaceEngine(sampleRate, clock).also { engine = it }
        val mode = when {
            original() -> SpatialMode.OFF
            now.spatialActive == SpatialMode.AUTO -> auto()
            else -> now.spatialActive
        }
        val next = Wish(sampleRate, mode, now.spatialDepth, body())
        if (next != wish) {
            wish = next
            if (next.mode == SpatialMode.OFF) {
                engine.use(null)
                onRunning(SpatialMode.OFF)
            } else {
                builder.execute { build(next) }
            }
        }
        ready?.let {
            ready = null
            if (it.wish == next) {
                engine.use(it.space)
                onRunning(next.mode)
            }
        }
        engine.process(data, frames)
    }

    private fun build(next: Wish) {
        if (next == wish) ready = Ready(next, SpaceDesign.build(ears(), next.rate, next.mode, next.depth / 100.0, next.body))
    }

    private fun drop() {
        engine = null
        wish = null
        ready = null
    }
}
