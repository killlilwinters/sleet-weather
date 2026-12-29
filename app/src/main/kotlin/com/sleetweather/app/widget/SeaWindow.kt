package com.sleetweather.app.widget

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import com.sleetweather.core.shaders.SeaSurface
import com.sleetweather.core.shaders.SeaView
import com.sleetweather.core.shaders.StillSea
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How the sea is seen through a widget: where its horizon is and how near it seems. All in cells. */
internal class SeaWindow(
    private val canvas: WidgetCanvas,
    layout: TileLayout,
    private val heightM: Float,
    private val scene: WeatherSceneState,
    light: SeaLight,
    private val seed: Int
) {
    val columns = (canvas.width + canvas.cell - 1) / canvas.cell
    val rows = (canvas.height + canvas.cell - 1) / canvas.cell

    /** The window always looks towards the sun or moon, which stands beside the text; how high, is real. */
    private val view = SeaView(
        columns = columns,
        rows = rows,
        horizon = (rows * horizonOf(layout)).roundToInt().toFloat(),
        focal = FOCAL_DP * nearnessOf(layout) * canvas.density / canvas.cell,
        lightX = columns * when {
            layout == TileLayout.BEAD -> 0.5f
            layout == TileLayout.CARD && light.isMoon -> MOON_X_IN_CARD
            else -> LIGHT_X
        },
        light = light
    )

    /** So many rows of sky there are over a calm sea. */
    val openRows: Int = view.horizon.toInt()

    /** Rain or snow in front of everything. It falls through the whole window. */
    val fall = SeaFall(columns, rows, canvas.cell / canvas.density, scene, seed)

    /**
     * Where the sky shows it. The sun only if it is low enough for that. The moon as long as it is up: one that
     * stands higher than the window stays right under the name of the city, or its light would come from
     * nowhere. Below the horizon it has no light either. A bead has only the light, as the figure is there.
     */
    val disc: DiscPlace = run {
        val toDp = canvas.cell / canvas.density
        val yDp = view.lightY * toDp
        val highest = min(MOON_TOP_DP, view.horizon * toDp - DISC_DP - MOON_OVER_WATER_DP)
        DiscPlace(
            x = view.lightX / columns,
            y = (if (light.isMoon && layout != TileLayout.BEAD) max(yDp, highest) else yDp) / WidgetGround.SKY_DP,
            isSeen = layout != TileLayout.BEAD && if (light.isMoon) light.elevationDeg > MOON_GONE_DEG else light.strength > 0f && yDp > -DISC_DP,
            light = if (light.isMoon) smoothstep(MOON_GONE_DEG, MOON_UP_DEG, light.elevationDeg) else 1f
        )
    }

    /** The first row that a wave may reach. High ones stand before the sky. */
    val top: Int = if (!fall.isDry) 0 else (view.horizon - rows * (0.02f + 0.035f * heightM).coerceAtMost(0.2f)).toInt().coerceAtLeast(0)

    /** The water at its first moment, over [sky]; 0 where the sky is seen. */
    fun still(sky: IntArray): IntArray = open(sky).next(1).copyOf()

    /** The water in motion: the same first moment, then on through a loop. [from] a later moment, it is as if all before had been painted. */
    fun open(sky: IntArray, from: Int = 0): Water = Water(sky, from)

    inner class Water(private val sky: IntArray, from: Int) {
        // Waves that differ by less than this look the same, and the picture need not be made again
        private val surface = SeaSurface((heightM * 10f).roundToInt().coerceAtLeast(1) / 10f, seed, LOOP_S)
        private val painting = ArrayList<StillSea>()
        private val nextColumn = AtomicInteger()
        private val out = IntArray(columns * rows)
        private var frame = from

        init {
            // Foam that is already there when the loop begins
            for (i in FRAMES - WARM_UP until FRAMES + from) surface.passBy(i % FRAMES / FRAMES.toFloat(), LOOP_S / FRAMES)
        }

        /** Painted by this many [painters] at once. Overwritten by the next one. */
        fun next(painters: Int): IntArray {
            surface.moveTo(frame++ % FRAMES / FRAMES.toFloat(), atOnce = painters > 1)
            surface.foamAfter(LOOP_S / FRAMES)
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
    }

    companion object {
        /** Long enough for the largest waves to pass once, and to forget where it began. */
        const val LOOP_S = 8f

        /** Ten pictures a second. */
        const val FRAMES = 80
        const val FRAME_MS = 100
        private const val WARM_UP = 30
        private const val COLUMNS_AT_ONCE = 8

        /** Like a photo taken with a normal lens. */
        private const val FOCAL_DP = 324f
        private const val LIGHT_X = 0.72f

        /** Half of the sun. */
        private const val DISC_DP = 15f

        /** In a square window the figures reach further towards the middle. */
        private const val MOON_X_IN_CARD = 0.80f

        /** The highest that the middle of the moon stands, and in a low window how far it stays over the water. */
        private const val MOON_TOP_DP = 48f
        private const val MOON_OVER_WATER_DP = 3f

        /** Heights at which nothing of the moon is seen any more, and at which it has all its light. */
        private const val MOON_GONE_DEG = -3f
        private const val MOON_UP_DEG = 0f

        private fun smoothstep(from: Float, to: Float, x: Float): Float = ((x - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

        /** The share of the height that is sky. */
        fun horizonOf(layout: TileLayout): Float = when (layout) {
            TileLayout.BEAD -> 0.56f
            TileLayout.PILL -> 0.46f
            else -> 0.50f
        }

        /** Small windows show a wider piece, so that it is still a sea. */
        private fun nearnessOf(layout: TileLayout): Float = when (layout) {
            TileLayout.BEAD -> 0.45f
            TileLayout.PILL -> 0.7f
            TileLayout.CARD -> 0.85f
            TileLayout.WIDE -> 1f
        }
    }
}
