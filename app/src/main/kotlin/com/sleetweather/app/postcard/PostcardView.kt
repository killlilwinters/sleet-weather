package com.sleetweather.app.postcard

import com.sleetweather.app.SkylineGrid
import com.sleetweather.app.SkylineLook
import com.sleetweather.app.SkylinePainter
import com.sleetweather.app.mixColors
import com.sleetweather.app.rows
import com.sleetweather.app.widget.SeaFall
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.LivingStars
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import com.sleetweather.core.shaders.StillStrike
import com.sleetweather.core.shaders.bayer8

/** Where the sun or moon stands, as shares of the picture above the houses' feet. */
internal class Disc(val x: Float, val y: Float)

/** A cell on a phone that shows the card from edge to edge. */
internal const val CARD_CELL_DP = 1.6f

/**
 * A city under a sky, [width] cells wide, with [horizon] of them above the feet of its houses and [ground]
 * below. The same painters as in the app draw it. A cell of the skyline's art is [art] cells.
 *
 * @param at where the city's own building stands, as a share of the width.
 */
internal class PostcardView(
    private val content: PostcardContent,
    val width: Int,
    val horizon: Int,
    val ground: Int,
    private val art: Int,
    val at: Float,
    /** Where the bolt of a thunderstorm comes down: on the side where no building stands. */
    private val boltAt: Float = if (at > 0.5f) at - 0.42f else at + 0.36f,
    val discOf: (WeatherSceneState) -> Disc
) {
    val height get() = horizon + ground

    private val column = (at * width).toInt()

    class City(val pixels: IntArray, val columns: Int, val left: Int, val top: Int, val look: SkylineLook)

    /** ARGB, 0 where the sky is. [known] are those that a film has already: many moments have the same. */
    fun city(state: WeatherSceneState, known: MutableMap<SkylineLook, City>? = null): City {
        val look = SkylineLook.of(state, top = 0.35f, bottom = 0.6f)
        return known?.get(look) ?: city(look).also { known?.set(look, it) }
    }

    private fun city(look: SkylineLook): City {
        // Houses to beyond both edges, where they would run out
        val columns = 3 * ((maxOf(at, 1f - at) * width / art).toInt() + BLEED)
        val grid = SkylineGrid(columns * art, SkylinePainter.HEIGHT * art, cell = 1, scale = art, isLong = width / art > SkylinePainter.WIDTH)
        val left = column - grid.pivot(content.skyline.onRight) * art
        val top = horizon - grid.rows
        val pixels = SkylinePainter.paint(content.skyline, look, grid, column = Math.floorMod(left, 8), row = Math.floorMod(top, 8))
        return City(pixels, grid.columns, left, top, look)
    }

    /**
     * The sky down to the horizon, or [only] those cells of it, laid into [into]. Without [hasDisc] there is
     * only the light of the sun or moon at [disc]. [strikes] says where a bolt of a thunderstorm comes down.
     *
     * For a film the clouds have gone as far as [flow], and with [living] the sky has neither stars nor rain
     * in it: it is filled with the stars, which the film lets fade, and the rain is what falls close by. [glow] is how much light the
     * sun or moon gives.
     */
    fun sky(
        state: WeatherSceneState,
        disc: Disc = discOf(state),
        hasDisc: Boolean = true,
        strikes: Float? = null,
        only: BooleanArray? = null,
        into: IntArray = IntArray(width * horizon),
        flow: Float? = null,
        living: LivingStars? = null,
        glow: Float = 1f
    ): IntArray {
        // The picture ends at the horizon: what the main screen has under its cards is not seen
        val view = StillSkyView(
            width, horizon, skyRows = (horizon * SKY_BELOW).toInt(), hasDisc = hasDisc, discX = disc.x, discY = disc.y / SKY_BELOW,
            seed = content.seed, flow = flow, discLight = glow, starRows = horizon, starSkyRows = horizon
        )
        if (strikes == null || state.condition != WeatherCondition.THUNDERSTORM) {
            if (living == null) return StillSky.paint(state, view, only = only, into = into)
            StillSky.paint(state, view, calm = into, living = living, only = only)
            return into
        }
        val calm = IntArray(width * horizon)
        StillSky.paint(state, view, calm = calm, only = only, into = into)
        StillStrike.near(strikes, state, view).light(into, calm, only)
        return into
    }

    /** Sky, city and ground, without what falls close by. */
    fun paint(state: WeatherSceneState, sky: IntArray, city: City = city(state)): PostcardCanvas {
        val picture = PostcardCanvas(width, height)
        System.arraycopy(sky, 0, picture.cells, 0, sky.size)
        picture.blit(city.pixels, city.columns, city.left, city.top)
        for (y in horizon until height) for (x in 0 until width) picture.put(x, y, groundAt(x, y, city.look))
        return picture
    }

    /** The ground goes on below the city as in front of a stage. */
    fun groundAt(x: Int, y: Int, look: SkylineLook): Int {
        val ink = look.light.ink
        return if ((y - horizon) / ground.toFloat() * 1.2f - 0.1f > bayer8(x, y)) mixColors(ink, 0xFF000000.toInt(), 0.35f) else ink
    }

    /** How far the clouds have drifted in the still picture of that weather. */
    fun flowOf(state: WeatherSceneState): Float = StillSky.driftedBy(content.seed, state.windSpeed)

    /** The picture as it is sent when nothing moves. */
    fun still(state: WeatherSceneState = content.state): PostcardCanvas {
        val picture = paint(state, sky(state, strikes = boltAt))
        fall(state)?.draw(picture.cells, STILL_AT, words)
        return picture
    }

    /** Below the city stand words, and nothing falls over them. */
    val words = BooleanArray(width * height) { it / width >= horizon + 4 }

    /** Rain or snow close by, null where it is dry. */
    fun fall(state: WeatherSceneState): SeaFall? =
        if (state.precipIntensity > 0f) SeaFall(width, height, CARD_CELL_DP, state, content.seed) else null

    companion object {
        private const val SKY_BELOW = 1.45f
        private const val BLEED = 14

        /** The moment of the fall's loop that a still picture has. */
        const val STILL_AT = 0.37f

        /**
         * Where a picture of [width] cells has its building: about [left] of the way in or [right], on the side
         * that it has in the app, but whole.
         */
        fun placeOf(content: PostcardContent, width: Int, art: Int, left: Float, right: Float): Float {
            val half = (content.skyline.landmark?.rows?.maxOf { it.length } ?: TOWN_COLUMNS) / 2 + 3
            val least = half * art / width.toFloat()
            return if (content.skyline.onRight) minOf(right, 1f - least).coerceAtLeast(0.5f) else maxOf(left, least).coerceAtMost(0.5f)
        }

        private const val TOWN_COLUMNS = 24
    }
}
