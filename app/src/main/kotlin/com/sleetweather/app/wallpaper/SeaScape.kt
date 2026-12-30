package com.sleetweather.app.wallpaper

import com.sleetweather.app.widget.SeaLoop
import com.sleetweather.app.widget.SeaWindow
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.DiscSpot
import com.sleetweather.core.shaders.SeaView
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The sea of the Waves widget across the foot of a screen: the same water, seen through the same lens, with the sun
 * or moon at its real height over it. All of it is geometry; the water is painted by [open].
 */
internal class SeaScape(layout: WallpaperLayout, private val reading: SeaReading, private val scene: WeatherSceneState) {
    val columns = layout.columns
    val rows = layout.rows
    private val perDp = layout.density / layout.cell

    private val view = SeaView(
        columns = columns,
        rows = rows,
        horizon = (rows * HORIZON).roundToInt().toFloat(),
        focal = FOCAL_DP * perDp,
        lightX = columns * LIGHT_X,
        light = reading.light
    )

    /**
     * Where the sun or moon is to be seen. The sun leaves the screen at its upper edge as it climbs. The moon stays
     * on it for as long as it is up, or its light on the water would come from nowhere. Below the horizon it has none.
     */
    val disc: DiscSpot = run {
        val light = reading.light
        val y = if (light.isMoon) max(view.lightY, rows * MOON_TOP) else view.lightY
        DiscSpot(
            x = LIGHT_X,
            y = y / rows,
            isSun = !light.isMoon,
            isSeen = if (light.isMoon) light.elevationDeg > MOON_GONE_DEG else y > -DISC_DP * perDp,
            light = if (light.isMoon) ((light.elevationDeg - MOON_GONE_DEG) / -MOON_GONE_DEG).coerceIn(0f, 1f) else 1f,
            elevationDeg = light.elevationDeg,
            horizon = HORIZON
        )
    }

    /** The first row that a wave may reach. High ones stand before the sky. */
    val top: Int = (view.horizon - (CREST_DP + CREST_DP_PER_M * reading.heightM).coerceAtMost(MOST_CREST_DP) * perDp).toInt().coerceIn(0, rows - 1)

    /** The water from its picture [from] on. */
    fun open(seed: Int, from: Int): SeaLoop {
        val calm = IntArray(columns * rows)
        StillSky.paint(scene, StillSkyView(columns, rows, discX = disc.x, discY = disc.y, hasDisc = false, discLight = disc.light), calm)
        return SeaLoop(view, reading.heightM, seed, scene, calm, top, from)
    }

    companion object {
        /** Lower than the middle, so that the sky stays the larger part and the water is behind the lowest icons. */
        const val HORIZON = 0.64f

        /** That of the widget, see [SeaWindow]. */
        private const val FOCAL_DP = 324f
        private const val LIGHT_X = 0.72f
        private const val DISC_DP = 15f

        /** Under the status bar and the date, as a share of the height. */
        private const val MOON_TOP = 0.13f
        private const val MOON_GONE_DEG = -3f

        /** The eye is higher when the waves are, so they hardly stand out over the horizon. */
        private const val CREST_DP = 6f
        private const val CREST_DP_PER_M = 9f
        private const val MOST_CREST_DP = 110f
    }
}
