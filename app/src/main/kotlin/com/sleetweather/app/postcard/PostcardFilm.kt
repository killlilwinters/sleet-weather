package com.sleetweather.app.postcard

import com.sleetweather.app.SkylineLook
import com.sleetweather.core.data.SUNRISE_ELEVATION_DEG
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.LivingStars
import com.sleetweather.core.shaders.bayer8
import java.util.concurrent.ConcurrentHashMap

/** Lets the stars of this film's sky fade: [cells] is that sky without them, [at] a share of the loop. */
internal fun LivingStars.light(cells: IntArray, at: Float) {
    for (k in 0 until size) cell(k).let { cells[it] = color(k, cells[it], at) }
}

/**
 * A postcard that moves: a loop of [LENGTH_S] seconds that stands at now for a moment, runs through the
 * hours that are on the card, stands there and dissolves into now again. The words stay those of now.
 *
 * No lightning: a film is looked at over and over, and flashes have rules of their own.
 */
internal abstract class PostcardFilm(private val design: PostcardDesign) {
    /** What is outside, worked out for one moment. Rain and stars go on by themselves, by the share of the loop. */
    fun interface Moment {
        fun picture(share: Float): PostcardCanvas
    }

    /** [t] in seconds from the start of the loop. Before it, it is now, and only the clouds are not there yet. */
    protected abstract fun momentAt(t: Float): Moment

    /** The hour of the card that it is then. */
    protected abstract fun litAt(t: Float): Int

    /**
     * The pictures of one step, [SKY_EVERY] of them: they share their sky, which is what takes long. Any
     * step can be made on any thread.
     */
    fun pictures(step: Int): List<PostcardCanvas> {
        val from = step * SKY_EVERY / FPS
        val there = momentAt(from)
        val isGoingHome = from + SKY_EVERY / FPS > LENGTH_S - HOME_S
        val now = if (isGoingHome) momentAt(from - LENGTH_S) else null
        return List(SKY_EVERY) { i ->
            val frame = step * SKY_EVERY + i
            val t = frame / FPS
            val share = frame / COUNT.toFloat()
            val home = (t - (LENGTH_S - HOME_S)) / HOME_S
            val picture = there.picture(share)
            if (now != null && home > 0f) dissolve(picture, now.picture(share), home)
            design.paint(picture, litAt(if (home > 0.5f) 0f else t))
        }
    }

    /** How many hours have passed, of [last]. */
    protected fun aheadAt(t: Float, last: Float): Float = ((t - HOLD_S) / RUN_S).coerceIn(0f, 1f) * last

    /** Of the clouds, in the measure of the sky's own in a second. Hours go by, so they race. */
    protected fun speedOf(state: WeatherSceneState): Float = 0.05f + 0.09f * state.windSpeed.coerceIn(0f, 1f)

    /** [to] comes up in [picture], in the grid's own pattern. */
    protected fun dissolve(picture: PostcardCanvas, to: PostcardCanvas, share: Float) {
        for (y in 0 until picture.rows) for (x in 0 until picture.columns) {
            if (share > bayer8(x, y)) picture.cells[y * picture.columns + x] = to.cells[y * picture.columns + x]
        }
    }

    companion object {
        /** That of the rain and the stars. */
        const val LENGTH_S = 8f
        const val FPS = 12.5f
        const val COUNT = (LENGTH_S * FPS).toInt()

        /** So many pictures have the same clouds. */
        const val SKY_EVERY = 2
        const val STEPS = COUNT / SKY_EVERY

        const val HOLD_S = 0.9f
        const val RUN_S = 5.1f
        const val HOME_S = 1.2f
    }
}

/**
 * The sky and the city of a card as the hours go by: the light sinks or comes up, clouds race, a sun that
 * sets goes down behind the houses, and the moon comes up from there. Where the weather or the light of the
 * city is another from one moment to the next, the two dissolve into each other.
 */
internal class TimeLapse(design: PostcardDesign, private val content: PostcardContent) : PostcardFilm(design) {
    private val view = design.view
    private val hours = content.hours(design.filmedHours)

    /** Into the middle of the last hour, or it would be over as its stamp lights up. */
    private val last = hours.lastOrNull()?.let { content.momentOf(it.ahead + 0.5f) } ?: 0f
    private val start = content.state

    /** All that makes another picture at once, and not little by little as the height of the sun does. */
    private data class Look(val weather: WeatherSceneState, val city: SkylineLook)

    private fun lookAt(ahead: Float): Look {
        val state = content.stateAt(ahead)
        val still = state.copy(
            solarElevationDeg = 0f, dayProgress = 0f, seenFrom = null, moonPhase = 0f, windSpeed = 0f,
            windMs = null, gustMs = null, windFromDeg = null, tempC = null, humidityPct = null
        )
        return Look(still, SkylineLook.of(state).copy(sky = 0))
    }

    /** When it changes, in hours from now. */
    private val changes: List<Float> = (1..(last / FINELY).toInt()).filter { lookAt(it * FINELY) != lookAt((it - 1) * FINELY) }.map { (it - 0.5f) * FINELY }

    private val cities = ConcurrentHashMap<SkylineLook, PostcardView.City>()

    override fun litAt(t: Float): Int = content.hourOf(aheadAt(t, last))

    override fun momentAt(t: Float): Moment {
        val ahead = aheadAt(t, last)
        val i = changes.indices.minByOrNull { kotlin.math.abs(changes[it] - ahead) } ?: return paint(ahead, t)
        val change = changes[i]
        // As long as it takes, or as there is time before the next one
        val half = listOfNotNull(CHANGE_S / 2 * last / RUN_S, changes.getOrNull(i - 1)?.let { (change - it) / 2 }, changes.getOrNull(i + 1)?.let { (it - change) / 2 }).min()
        val share = (ahead - change) / (2 * half) + 0.5f
        if (share <= 0f || share >= 1f) return paint(ahead, t)
        val before = paint(minOf(ahead, change - FINELY / 2), t)
        val after = paint(maxOf(ahead, change + FINELY / 2), t)
        return Moment { at -> before.picture(at).also { dissolve(it, after.picture(at), share) } }
    }

    private fun paint(ahead: Float, t: Float): Moment {
        // The stars are those of now: in steps of a quarter of an hour they would jump
        val state = content.stateAt(ahead).copy(seenFrom = start.seenFrom)
        val stars = LivingStars(LENGTH_S)
        val risen = risenAt(state)
        // A moon that is not up yet gives no light, or the roofs would glow for no reason
        val glow = if (isSun(state)) 1f else risen
        val sky = view.sky(state, discAt(state, risen), flow = view.flowOf(start) + t * speedOf(start), living = stars, glow = glow)
        val city = view.city(state, cities)
        val fall = view.fall(state)
        return Moment { share ->
            view.paint(state, sky.copyOf().also { stars.light(it, share) }, city).also { fall?.draw(it.cells, share, view.words) }
        }
    }

    private fun isSun(state: WeatherSceneState) = state.solarElevationDeg > SUNRISE_ELEVATION_DEG

    private val firstSun = states().firstOrNull(::isSun)
    private val firstMoon = states().firstOrNull { !isSun(it) }

    private fun states() = (0..STEPS).asSequence().map { content.stateAt(it / STEPS.toFloat() * last) }

    /**
     * How far up the sun or moon is, from behind the houses to its place on the still card. It is there now,
     * and as long as it is high: only what is near the horizon moves so that one sees it.
     */
    private fun risenAt(state: WeatherSceneState): Float {
        val isSun = isSun(state)
        val away = kotlin.math.abs(state.solarElevationDeg - SUNRISE_ELEVATION_DEG)
        val atFirst = if (isSun(start) == isSun) kotlin.math.abs(start.solarElevationDeg - SUNRISE_ELEVATION_DEG) else HIGH_DEG
        return (away / atFirst.coerceIn(LEAST_DEG, HIGH_DEG)).coerceIn(0f, 1f)
    }

    private fun discAt(state: WeatherSceneState, risen: Float): Disc {
        val high = view.discOf((if (isSun(state)) firstSun else firstMoon) ?: state)
        return Disc(high.x, BEHIND + (high.y - BEHIND) * risen)
    }

    private companion object {
        /** In hours: how finely changes are looked for. */
        const val FINELY = 0.05f

        /** Seconds that one weather takes to go over into the next. */
        const val CHANGE_S = 0.8f

        /** From this height on the sun or moon stands at its place. */
        const val HIGH_DEG = 10f
        const val LEAST_DEG = 1f

        /** Down the sky, where the houses hide it. */
        const val BEHIND = 0.97f
    }
}
