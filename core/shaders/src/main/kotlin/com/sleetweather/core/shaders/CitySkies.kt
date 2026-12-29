package com.sleetweather.core.shaders

import android.graphics.RuntimeShader
import android.os.SystemClock
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sleetweather.core.model.WeatherSceneState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * The living skies of the city list: each card is a window onto the top of that city's own sky, drawn by
 * the same shader as the main screen's and just as alive, with its clouds, stars, rain and lightning.
 *
 * All cards in view have together fewer cells than the one sky of the main screen, which stands
 * still meanwhile, so the list costs no more than that does. They share the compiled shaders and
 * one clock. At rest they are painted in one frame per tick, like the big sky; while something
 * moves they take turns, so that no frame has to paint them all.
 */
@Stable
class CitySkies internal constructor(private val graphics: GraphicsContext, private val handover: SkyHandover?) : RememberObserver {
    private val skies = LinkedHashMap<String, CitySky>()
    internal val programs = SkyPrograms(isCard = true)
    internal val upscale = RuntimeShader(NEAREST_UPSCALE_AGSL)

    /** Seconds the skies have been seen for. Stands still while they are not. */
    internal var time = 0f
        private set

    private val turns = ArrayList<CitySky>()
    private var isTouched = false
    private var touchedAtMs = Long.MIN_VALUE / 2

    /** A finger is on the list, or has left it: what it sets in motion runs on for a while. */
    fun onTouch(isDown: Boolean) {
        isTouched = isDown
        touchedAtMs = SystemClock.uptimeMillis()
    }

    private fun isAfterTouch(): Boolean = isTouched || SystemClock.uptimeMillis() - touchedAtMs < TOUCH_LASTS_MS

    internal fun of(id: String): CitySky = skies.getOrPut(id) { CitySky(id, programs, graphics) }

    /** Where the page stands in its sky, for a card on its way there. */
    var pageRoom: SkyRoom = SkyRoom.Whole

    /** The page of [id] is about to be opened, and has the clouds of its card. */
    fun giveToPage(id: String) {
        val sky = skies[id] ?: return
        if (sky.hasClouds) handover?.giveToPage(sky.clouds)
    }

    /** The page of [id] is about to go back into its card, which has the page's clouds from now on. */
    fun takeFromPage(id: String) {
        val clouds = handover?.pageClouds ?: return
        if (!clouds.isNaN()) of(id).takeClouds(clouds)
    }

    /**
     * The sky of the city [id] on its way between its card and its page, as a layer to be drawn into a
     * container of the shape of [container]. [share] is how far it is: 0 is what the card shows, 1 what
     * the page shows, and between them the same sky comes closer, with its clouds and its sun or moon.
     */
    fun DrawScope.inFlight(
        id: String, scene: WeatherSceneState, share: Float, card: Size, page: Size, container: Size, pixelSizePx: Float, isStill: Boolean, hdr: HdrLight,
        /** False for a city whose page has gone to another one. */
        hasPage: Boolean
    ): GraphicsLayer {
        val sky = of(id)
        sky.pageRoom = pageRoom
        return with(sky) {
            drawFlight(scene, time, share, card, page, container, pixelSizePx.coerceAtLeast(2f), CardSky.Height.toPx(), isStill, hdr, upscale, handover, hasPage)
        }
    }

    internal fun leave(sky: CitySky) {
        if (--sky.places > 0) return
        // Its clock and its clouds go on where they were if it is scrolled back in
        sky.release()
        while (skies.size > MOST_KEPT) {
            val oldest = skies.values.firstOrNull { it.places == 0 } ?: return
            skies.remove(oldest.id)
        }
    }

    /** Time of the frame in which [time] was 0. */
    private var startNanos = -1L
    private var isRunning = false
    private var asksMoving: () -> Boolean = { false }

    /** When a sky beside these ones was last painted, and whether in bands. */
    private var alongAtMs = Long.MIN_VALUE / 2
    private var isBesideBands = false

    /**
     * Beside the page of a city, whose sky ticks as well: at rest all are painted in its frames, or there
     * would be twice as many frames. While that one is painted in bands, these take turns.
     */
    fun tickAlong(frameNanos: Long, isInBands: Boolean) {
        alongAtMs = SystemClock.uptimeMillis()
        isBesideBands = isInBands
        if (!isRunning || isInBands || asksMoving() || isAfterTouch()) return
        begin(frameNanos)
        show(frameNanos, group = 0, groups = 1)
    }

    private fun isBeside(): Boolean = SystemClock.uptimeMillis() - alongAtMs < ALONG_LASTS_MS

    private fun begin(frameNanos: Long) {
        // Carries on from the time it was paused at
        if (startNanos < 0L) startNanos = frameNanos - (time * 1e9).toLong()
        turns.clear()
        skies.values.forEach { if (it.places > 0) turns.add(it) }
    }

    private fun show(frameNanos: Long, group: Int, groups: Int) {
        time = (frameNanos - startNanos) / 1_000_000_000f
        var i = group
        while (i < turns.size) {
            turns[i].tick.longValue = frameNanos
            i += groups
        }
    }

    /** Ticks until cancelled. [isMoving] is asked on every tick, [refreshRate] is the display's. */
    internal suspend fun run(isMoving: () -> Boolean, refreshRate: () -> Float) {
        startNanos = -1L
        asksMoving = isMoving
        isRunning = true
        try {
            while (true) {
                if (isBeside() && !isBesideBands && !isMoving() && !isAfterTouch()) {
                    delay(SKY_TICK_MS)
                    continue
                }
                var began = 0L
                var groups = 1
                withFrameNanos { frameNanos ->
                    began = frameNanos
                    begin(frameNanos)
                    if (isMoving() || isAfterTouch() || isBeside() && isBesideBands) {
                        groups = min(SkyBands.countFor(refreshRate()), turns.size).coerceAtLeast(1)
                    }
                    show(frameNanos, group = 0, groups)
                }
                for (group in 1 until groups) withFrameNanos { show(it, group, groups) }
                val spent = if (groups > 1) (System.nanoTime() - began) / 1_000_000L else 0L
                delay((SKY_TICK_MS - spent).coerceAtLeast(0L))
            }
        } finally {
            isRunning = false
        }
    }

    override fun onRemembered() = Unit
    override fun onAbandoned() = Unit
    override fun onForgotten() = skies.values.forEach { it.release() }

    private companion object {
        /** Skies of cities that are scrolled out or gone are kept up to here. */
        const val MOST_KEPT = 24

        /** Cards that change size, slide back or close up are at rest again by then. */
        const val TOUCH_LASTS_MS = 700L

        /** A sky beside these that has not ticked for so long stands still, and they go on by themselves. */
        const val ALONG_LASTS_MS = 3 * SKY_TICK_MS
    }
}

/** The sky of one city, and its picture at one pixel per cell. Two places may show it: a list card and its flying twin. */
internal class CitySky(val id: String, programs: SkyPrograms, private val graphics: GraphicsContext) {
    val tick = mutableLongStateOf(0L)
    var places = 0

    /** 0 to 1, the same for a city every time: how its sky differs from its neighbours' of the same weather. */
    private val chance = Random(id.hashCode()).nextFloat()
    private val holder = WeatherSkyShaderHolder(
        hasLightning = true,
        programs = programs,
        // Only the light of a storm: a bolt would come down through the card's text
        hasBolts = false,
        isCard = true
    )
    private val director = SkyDirector()
    private val aim = SkyAim()
    private val frame = SkyFrame()
    private val view = SkyView()

    /** What the card in the list shows, and what is on its way between it and the page. */
    private val resting = Picture()
    private val flying = Picture()

    /** Enlarges [flying] to the screen's pixels. */
    private var enlarged: GraphicsLayer? = null
    private val enlarging = UpscaleEffectCache()

    /** False before its first picture. */
    var hasClouds = false
        private set
    val clouds: Float get() = holder.clouds

    fun takeClouds(clouds: Float) {
        holder.takeClouds(clouds)
        revision++
    }

    /** See [CitySkies.pageRoom]. */
    var pageRoom = SkyRoom.Whole

    // When the weather was last looked at, and how often the sky has changed since
    private var isDirected = false
    private var directedTick = 0L
    private var directedAt = 0f
    private var revision = 0

    /** A picture of this sky, and what it was painted for. */
    private class Picture {
        var layer: GraphicsLayer? = null
        var revision = -1
        var epoch = -1
        var pixelSizePx = 0f
        var size = Size.Zero
        var headroom = 0f
        var intensity = 0f
        var share = 0f
        var rows = 0
    }

    fun DrawScope.draw(scene: WeatherSceneState, time: Float, pixelSizePx: Float, skyHeightPx: Float, isStill: Boolean, hdr: HdrLight) {
        direct(scene, time, isStill)
        if (resting.isOld(pixelSizePx, size, hdr)) {
            resting.isPaintedFor(pixelSizePx, size, hdr)
            val columns = ceil(size.width / pixelSizePx).toInt().coerceAtLeast(1)
            val rows = ceil(size.height / pixelSizePx).toInt().coerceAtLeast(1)
            paint(resting, columns, rows, columns.toFloat(), pixelSizePx, skyHeightPx, isStill, hdr, null)
        }
        resting.layer?.let { drawLayer(it) }
    }

    /** See [CitySkies.inFlight]. */
    fun DrawScope.drawFlight(
        scene: WeatherSceneState, time: Float, share: Float, card: Size, page: Size, container: Size,
        pixelSizePx: Float, skyHeightPx: Float, isStill: Boolean, hdr: HdrLight, upscale: RuntimeShader, handover: SkyHandover?, hasPage: Boolean
    ): GraphicsLayer {
        direct(scene, time, isStill)
        // Drawn as wide as the card or the page and then made as wide as the container, as they are
        val width = SkyMath.mix(card.width, page.width, share)
        val height = width * container.height / container.width.coerceAtLeast(1f)
        val columns = ceil(width / pixelSizePx).toInt().coerceAtLeast(1)
        val rows = ceil(height / pixelSizePx).toInt().coerceAtLeast(1)
        val shown = Size(width, height)
        val layer = enlarged ?: graphics.createGraphicsLayer().also { enlarged = it }
        val enlargedTo = IntSize(ceil(width).toInt().coerceAtLeast(1), ceil(height).toInt().coerceAtLeast(1))
        // For all of the page, so that it stays the same effect while the picture grows
        layer.renderEffect = enlarging.getOrCreate(upscale, pixelSizePx, ceil(page.width / pixelSizePx), ceil(page.height / pixelSizePx))
        // From here on it is the page's sky cell for cell. That has been painted already
        val pagePicture = handover?.takeIf { hasPage && share >= 1f && it.isAt(scene) }?.picture
        if (pagePicture != null) {
            layer.record(this, layoutDirection, enlargedTo) { drawLayer(pagePicture) }
            flying.revision = -1
            return layer
        }
        val isOther = flying.isOld(pixelSizePx, shown, hdr) || flying.share != share || flying.rows != rows
        if (isOther) {
            flying.isPaintedFor(pixelSizePx, shown, hdr)
            flying.share = share
            flying.rows = rows
            val cardColumns = ceil(card.width / pixelSizePx)
            val cardRows = ceil(skyHeightPx / pixelSizePx)
            view.share = share
            view.gridW = SkyMath.mix(cardColumns, ceil(page.width / pixelSizePx), share)
            // By the same factor for each part of the way, or the clouds would rush at its start
            view.gridH = cardRows * (ceil(page.height / pixelSizePx) / cardRows).pow(share)
            view.pageColumns = ceil(page.width / pixelSizePx).toInt().coerceAtLeast(1)
            view.pageRows = ceil(page.height / pixelSizePx).toInt().coerceAtLeast(1)
            paint(flying, columns, rows, cardColumns, pixelSizePx, skyHeightPx, isStill, hdr, view)
        }
        if (isOther) layer.record(this, layoutDirection, enlargedTo) { flying.layer?.let { drawLayer(it) } }
        return layer
    }

    /** The weather of this tick, the same for both places that show it. */
    private fun direct(scene: WeatherSceneState, time: Float, isStill: Boolean) {
        val tickNow = tick.longValue
        val isNextTick = !isDirected || tickNow != directedTick
        if (!isNextTick && (director.isAt(scene) || director.isChanging)) return
        // Weather that changes in sight goes through the same stages as on the main screen.
        // Anything else, such as a city that has just come into view, is simply there.
        if (isDirected && isNextTick && !isStill && time - directedAt < LONGEST_STEP_S) {
            aim.rest(scene, place = this)
            director.advance(aim, time)
        } else if (!director.isAt(scene)) {
            director.snapTo(scene, place = this)
        }
        isDirected = true
        directedTick = tickNow
        directedAt = time
        revision++
    }

    private fun Picture.isOld(pixelSizePx: Float, size: Size, hdr: HdrLight): Boolean =
        revision != this@CitySky.revision || hdr.layerEpoch != epoch || pixelSizePx != this.pixelSizePx ||
            size != this.size || hdr.headroom != headroom || hdr.intensity != intensity

    private fun Picture.isPaintedFor(pixelSizePx: Float, size: Size, hdr: HdrLight) {
        if (hdr.layerEpoch != epoch) release(this)
        revision = this@CitySky.revision
        epoch = hdr.layerEpoch
        this.pixelSizePx = pixelSizePx
        this.size = size
        headroom = hdr.headroom
        intensity = hdr.intensity
    }

    /** [columns] by [rows] cells from the top left of this sky, as the card has it or as [view] says. */
    private fun DrawScope.paint(
        picture: Picture, columns: Int, rows: Int, gridW: Float, pixelSizePx: Float, skyHeightPx: Float, isStill: Boolean, hdr: HdrLight, view: SkyView?
    ) {
        val layer = picture.layer ?: graphics.createGraphicsLayer().also { picture.layer = it }
        frame.copyFrom(director.frame)
        val pageX = pageRoom.x(frame.discX)
        val pageY = pageRoom.y(frame.discY)
        CardSky.fit(frame, chance)
        if (view != null) {
            frame.discX = SkyMath.mix(frame.discX, pageX, view.share)
            frame.discY = SkyMath.mix(frame.discY, pageY, view.share)
        }
        holder.intensity = hdr.intensity
        holder.prepare(
            gridW = gridW,
            gridH = ceil(skyHeightPx / pixelSizePx),
            frame = frame,
            // Each at another time, or every overcast city would have the same clouds
            timeSeconds = chance * CardSky.LARGEST_HEAD_START_S + if (isStill) 0f else directedAt,
            // Everything that falls is as much smaller as the card is than the screen
            pixelSizePx = pixelSizePx * CardSky.FALL_SCALE,
            isStill = isStill,
            headroom = min(hdr.headroom, LightLevel.atIntensity(ownRoom(), hdr.intensity)),
            view = view,
            jump = director.jumps
        )
        hasClouds = true
        layer.record(this, layoutDirection, IntSize(columns, rows)) { holder.drawPrepared(this) }
    }

    /** A storm further down the list asks the display for more room than the sun of this city should take. */
    private fun ownRoom(): Float = when {
        frame.hasLightning -> LightLevel.STORM_HEADROOM
        frame.discIsSun -> LightLevel.BRIGHT_HEADROOM
        else -> LightLevel.NIGHT_HEADROOM
    }

    fun release() {
        release(resting)
        release(flying)
        enlarged?.let(graphics::releaseGraphicsLayer)
        enlarged = null
        isDirected = false
    }

    private fun release(picture: Picture) {
        picture.layer?.let(graphics::releaseGraphicsLayer)
        picture.layer = null
        picture.revision = -1
    }

    private companion object {
        /** After a longer pause the weather is not seen to change: it has. */
        const val LONGEST_STEP_S = 1f
    }
}

/** How the main screen's sky is fitted behind a card. */
internal object CardSky {
    /** The sky is this high, and the card shows its top: the clouds are as large as on the iPhone's cards. */
    val Height = 266.dp

    /** The share of it that a card of 121 dp shows, for the stars to be fitted into. */
    const val SHOWN = 121f / 266f

    /** Rain and snow fall this many times smaller and slower than on the whole screen. */
    const val FALL_SCALE = 1.6f

    /** The moon stands between the name and the temperature. */
    const val MOON_X = 0.56f
    const val MOON_Y = 0.17f

    // The sun goes the same way as on the main screen, but along the card's upper edge, which cuts it
    // as on the iPhone. Lower down it would shine through the name or the temperature: a rising or setting
    // sun stands between the two
    private const val ARC_TOP = 0.03f
    private const val EDGE_Y = -0.015f
    private const val ARC_SHARE = 0.3f
    private const val LOW_FROM = 0.2f
    private const val LOW_TO = 0.45f
    private const val LOW_X_SHARE = 0.3f
    private const val LOW_DROP = 0.06f

    /** The hidden lights of two overcast cities are up to this much of the width apart. */
    private const val SPREAD = 0.4f

    /** Minutes of drifting clouds, for cities to be anywhere in. */
    const val LARGEST_HEAD_START_S = 900f

    /** Moves the sun or moon of the main screen's sky to its place in a card. */
    fun fit(frame: SkyFrame, chance: Float = 0.5f) {
        // A sun or moon in sight is where it is, and only its light behind closed clouds is anywhere
        val aside = (chance - 0.5f) * SPREAD * (1f - frame.discShown)
        if (frame.discIsSun) {
            val low = SkyMath.smoothstep(LOW_FROM, LOW_TO, frame.discY)
            frame.discX = SkyMath.mix(frame.discX, 0.5f + (frame.discX - 0.5f) * LOW_X_SHARE, low) + aside
            frame.discY = EDGE_Y + (frame.discY - ARC_TOP) * ARC_SHARE + LOW_DROP * low
        } else {
            frame.discX = MOON_X + aside
            frame.discY = MOON_Y
        }
    }
}

/**
 * The main sky leaves near rain to a simulation of its own. A card has only what its shader draws,
 * so there the far rain is denser and brighter. And a card is wide and low: under a closed sky the
 * hidden light reaches the clouds on all of it, not only one of them in the middle. On the way to
 * the page that is lost again, by uLit.
 */
internal fun asCardSky(agsl: String): String = agsl
    .replace("float2(46.0, 120.0), 0.14 * uPrecip", "float2(15.0, 62.0), 0.08 + 0.42 * uPrecip")
    .replace("float2(58.0, 148.0), 0.15 * uPrecip", "float2(21.0, 84.0), 0.08 + 0.42 * uPrecip")
    .replace("rFar * 0.15 + rMid * 0.26, 0.0, 0.26)", "rFar * 0.38 + rMid * 0.66, 0.0, 0.66) * uFallLight")
    // Flakes as large as the letters would cover them
    .replace("(i == 2) ? 0.13 : 0.085", "(i == 2) ? 0.08 : 0.07")
    .replace("exp(-distCel * 3.2)", "exp(-distCel * mix(1.1, 3.2, uLit))")
    .replace("1.0 - distCel * 1.85", "1.0 - distCel * mix(0.75, 1.85, uLit)")
    .replace(AMBIENT, "($AMBIENT + (1.0 - uLit) * 0.26 * (1.0 - d1))")
    .replace("clamp(snowHit, 0.0, 0.94)", "clamp(snowHit, 0.0, 0.94) * uFallLight")
    .replace("//@strike:uniforms\n", "uniform float uLit;          // As uDiscShown in a card, 1 on the page\nuniform float uFallLight;    // 1 in a card, 0 on the page\n//@strike:uniforms\n")

/**
 * The skies of a list of cities, moving while [isRunning]. They stand still under Reduce Motion.
 * [isMoving] says that something moves over the screen, whose frames must not wait for them.
 */
@Composable
fun rememberCitySkies(isRunning: () -> Boolean, isMoving: () -> Boolean, handover: SkyHandover? = null): CitySkies {
    val graphics = LocalGraphicsContext.current
    val skies = remember(graphics, handover) { CitySkies(graphics, handover) }
    val view = LocalView.current
    val isStill = LocalAccessibilityStyle.current.reduceMotion
    val currentRunning by rememberUpdatedState(isRunning)
    val currentMoving by rememberUpdatedState(isMoving)
    LaunchedEffect(skies, isStill) {
        if (isStill) return@LaunchedEffect
        snapshotFlow { currentRunning() }.collectLatest { runs ->
            if (runs) skies.run({ currentMoving() }) { view.display?.refreshRate ?: 60f }
        }
    }
    return skies
}

/** Keeps the sky of the city [id] ticking while this is composed, for whoever draws it with [CitySkies.inFlight]. */
@Composable
fun KeepCitySky(skies: CitySkies, id: String) {
    rememberCitySky(skies, id)
}

@Composable
private fun rememberCitySky(skies: CitySkies, id: String): CitySky {
    val sky = remember(skies, id) { skies.of(id) }
    DisposableEffect(sky) {
        sky.places++
        onDispose { skies.leave(sky) }
    }
    return sky
}

/** The sky of the city [id] with the weather [scene]. Its ticks redraw this one node and nothing else. */
@Composable
fun CitySkyPicture(skies: CitySkies, id: String, scene: WeatherSceneState, pixelSizePx: Float, modifier: Modifier = Modifier) {
    val sky = rememberCitySky(skies, id)
    val hdr = LocalHdrLight.current
    val isStill = LocalAccessibilityStyle.current.reduceMotion
    val skyHeightPx = with(LocalDensity.current) { CardSky.Height.toPx() }
    val cell = pixelSizePx.coerceAtLeast(2f)
    val effect = remember { UpscaleEffectCache() }
    key(hdr.layerEpoch) {
        Spacer(
            modifier
                .graphicsLayer {
                    renderEffect = effect.getOrCreate(
                        shader = skies.upscale,
                        pixelSizePx = cell,
                        gridW = ceil(size.width / cell).coerceAtLeast(1f),
                        gridH = ceil(size.height / cell).coerceAtLeast(1f)
                    )
                    clip = true
                }
                .drawBehind { with(sky) { draw(scene, skies.time, cell, skyHeightPx, isStill, hdr) } }
        )
    }
}

/** The light in the clouds that comes from everywhere. */
private const val AMBIENT = "mix(0.11, 0.36, isDay * (1.0 - stormFactor * 0.68))"
