package com.sleetweather.app.postcard

import com.sleetweather.app.widget.SeaFall
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.shaders.bayer8
import kotlin.math.floor

/**
 * The moving postcard: its picture runs through the hours that the stamps stand for, each stamp lights up as its
 * hour comes, and then the picture is back at now. The words on the paper stay those of now.
 */
internal class PostcardFilm(private val scene: PostcardScene, private val shape: Shape, private val moments: List<Float>) {
    private val plan = StampCard.Plan(scene, shape)
    private val box = plan.picture
    private val states = moments.map(scene::stateAt)
    /** Then the second moment is dusk, and has neither sun nor moon. */
    private val isSunset = states.first().condition == WeatherCondition.SUNSET
    private val skies = HashMap<Pair<Int, Int>, IntArray>()
    private val cities = states.map { scene.city(box.width, plan.art, box.left, box.bottom, plan.isWide, state = it) }
    private val falls = states.map { if (it.precipIntensity > 0f) SeaFall(box.width, box.height, 1.6f, it, scene.place.id.hashCode()) else null }

    /** Whole frames of a loop of [LENGTH_S]. */
    val count = (LENGTH_S * FPS).toInt()

    fun frame(index: Int): PostcardCanvas {
        val t = index / FPS
        // Now, then through the hours, then the last of them, and home
        val ahead = ((t - HOLD_S) / RUN_S).coerceIn(0f, 1f) * moments.last()
        val home = ((t - HOLD_S - RUN_S - REST_S) / (LENGTH_S - HOLD_S - RUN_S - REST_S)).coerceIn(0f, 1f)
        val hour = floor(scene.local.minute / 60f + ahead + 0.01f).toInt()
        val later = moments.indexOfLast { it <= ahead }.coerceAtMost(moments.size - 2)
        val share = ((ahead - moments[later]) / (moments[later + 1] - moments[later])).coerceIn(0f, 1f)
        val fallen = index / count.toFloat()
        return StampCard.paint(scene, shape, lit = if (home > 0.5f) -1 else hour - 1) { card, _ ->
            var picture = picture(later, ahead, fallen)
            if (share > 0f) picture = dissolved(picture, picture(later + 1, ahead, fallen), share)
            if (home > 0f && isSunset) {
                // By way of dusk, so that the moon has gone before the sun is back
                val dusk = picture(1, 0f, fallen)
                picture = if (home < 0.5f) dissolved(picture, dusk, home * 2) else dissolved(dusk, picture(0, 0f, fallen), home * 2 - 1)
            } else if (home > 0f) {
                picture = dissolved(picture, picture(0, 0f, fallen), home)
            }
            card.blit(picture, box.width, box.left, box.top)
        }
    }

    /** One moment in its own light. Only the sun of a sunset moves in it: down behind the roofs. */
    private fun picture(moment: Int, ahead: Float, fallen: Float): IntArray {
        val state = states[moment]
        val (x, y) = scene.discAt(box.width, plan.art, plan.isWide, state, high = if (shape == Shape.STORY) 0.78f else 0.42f)
        val down = if (state.condition == WeatherCondition.SUNSET) (ahead * SINKS * box.height).toInt() else 0
        val sky = skies.getOrPut(moment to down) { scene.sky(box.width, box.height, state, if (isSunset && moment == 1) null else x to y + down / box.height.toFloat(), seenFrom = scene.state.seenFrom) }
        val picture = PostcardCanvas(box.width, box.height, sky.copyOf())
        val city = cities[moment]
        picture.blit(city.pixels, city.columns, city.left - box.left, city.top - box.top)
        falls[moment]?.draw(picture.cells, fallen, BooleanArray(picture.cells.size))
        return picture.cells
    }

    private fun dissolved(from: IntArray, to: IntArray, share: Float) =
        IntArray(from.size) { if (share > bayer8(it % box.width, it / box.width)) to[it] else from[it] }

    companion object {
        const val FPS = 12.5f
        const val LENGTH_S = 8f
        private const val HOLD_S = 1.2f
        private const val RUN_S = 4.6f
        private const val REST_S = 1f

        /** Of the picture's height in an hour. */
        private const val SINKS = 0.42f
    }
}
