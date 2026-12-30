package com.sleetweather.app.widget

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaSurface
import com.sleetweather.core.shaders.SeaView
import com.sleetweather.core.shaders.StillSea
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The approved sea in motion, picture by picture through a loop of [SeaWindow.LOOP_S], for widgets and for the
 * wallpaper. [from] a later moment, it is as if all before had been painted.
 *
 * @param sky what the water lies under and mirrors.
 * @param top the first row that a wave may reach.
 */
internal class SeaLoop(
    private val view: SeaView, heightM: Float, seed: Int, private val scene: WeatherSceneState,
    private val sky: IntArray, private val top: Int, from: Int = 0
) {
    private val columns = view.columns
    private val rows = view.rows

    private val surface = SeaSurface(steady(heightM), seed, SeaWindow.LOOP_S)
    private val painting = ArrayList<StillSea>()
    private val nextColumn = AtomicInteger()
    private val out = IntArray(columns * rows)
    private var frame = from

    init {
        // Foam that is already there when the loop begins
        for (i in SeaWindow.FRAMES - WARM_UP until SeaWindow.FRAMES + from) surface.passBy(i % SeaWindow.FRAMES / SeaWindow.FRAMES.toFloat(), SeaWindow.LOOP_S / SeaWindow.FRAMES)
    }

    /** See [StillSea.glints]. Known once there is a picture. */
    val glints: IntArray get() = painting.first().glints

    /** Painted by this many [painters] at once; 0 where the sky is seen. Overwritten by the next one. */
    fun next(painters: Int): IntArray {
        surface.moveTo(frame++ % SeaWindow.FRAMES / SeaWindow.FRAMES.toFloat(), atOnce = painters > 1)
        surface.foamAfter(SeaWindow.LOOP_S / SeaWindow.FRAMES)
        while (painting.size < painters) painting += StillSea(surface, view, scene, sky)
        if (painters == 1) return painting[0].paint(out).also(::cutAbove)
        // A few columns at a time: a phone has fast and slow cores, and nobody is to wait for the slow ones
        nextColumn.set(0)
        painting.take(painters).parallelStream().forEach { painter ->
            while (true) {
                val from = nextColumn.getAndAdd(COLUMNS_AT_ONCE)
                if (from >= columns) break
                painter.paint(out, from until min(columns, from + COLUMNS_AT_ONCE))
            }
        }
        cutAbove(out)
        return out
    }

    private fun cutAbove(water: IntArray) = water.fill(0, 0, top * columns)

    companion object {
        private const val WARM_UP = 30
        private const val COLUMNS_AT_ONCE = 8

        /** Waves that differ by less than this look the same, and the picture need not be made again. */
        fun steady(heightM: Float): Float = (heightM * 10f).roundToInt().coerceAtLeast(1) / 10f
    }
}
