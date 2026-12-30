package com.sleetweather.core.shaders

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.sleetweather.core.model.WeatherSceneState

/**
 * The living sky of a city for a surface without Compose, as behind the home screen: the same shader, the same
 * changes of weather and the same rain and snow as on the city's page. It draws only when it is told to, and says
 * how long it may be left alone, see [WallpaperPace]. For one thread.
 */
class WallpaperSky : AutoCloseable {
    private val holder = WeatherSkyShaderHolder()
    private val director = SkyDirector()
    private val aim = SkyAim()
    private val frame = SkyFrame()
    private val atRest = SkyFrame()
    private val between = WaterBetween()
    private val picture = CellPicture()
    private val fall = PrecipitationSimulation(WeatherCardBoundsRegistry())
    private val batch = PixelQuadBatch()

    /** Cells stay cells. */
    private val enlarging = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }
    private val to = Rect()

    /** Seconds this sky has been seen for, and the frame it was last seen in. */
    private var time = 0f
    private var lastNanos = 0L
    private var columns = 0
    private var rows = 0
    private var cell = 1

    /** After a pause the weather has not changed in sight: it is simply there. */
    fun pause() {
        lastNanos = 0L
    }

    /** After a [pause], or never seen yet: whatever is asked for next is simply there. */
    val isPaused: Boolean get() = lastNanos == 0L

    /** The weather is on its way from one to another. */
    val isChanging: Boolean get() = director.isChanging

    /** How much of the light and the clouds is the new weather's, see [SkyStage]. */
    val look: Float get() = if (director.isChanging) director.stage.look else 1f

    /** How much of the light of its sun, or of its moon, the sky has just now, compared with what it has in [scene]. */
    fun discLight(isSun: Boolean, scene: WeatherSceneState): Float {
        val now = director.frame.run { if (discIsSun == isSun) discLight * discShown else 0f }
        val whole = atRest.apply { set(scene) }.run { discLight * discShown }
        return if (whole <= 0f) 0f else (now / whole).coerceIn(0f, 1f)
    }

    /** Rain or snow is in the air near by, and [drawFall] has something to draw. */
    val isFalling: Boolean get() = isWet || fall.isActive && fall.isFalling
    private val isWet get() = director.frame.precip > SkyDirector.PRECIP_SEEN

    /** Until the next picture of it is due. */
    val pauseMs: Long
        get() = when {
            holder.isLit || director.isChanging || holder.hasFallingStar -> WallpaperPace.EVENT_MS
            isFalling -> if (director.frame.isSnowing) WallpaperPace.SNOW_MS else WallpaperPace.RAIN_MS
            director.frame.hasLightning -> WallpaperPace.STORM_MS
            holder.hasFlare -> WallpaperPace.FLARE_MS
            else -> WallpaperPace.driftMs(rows, director.frame.wind, director.frame.cloudCover)
        }

    /** While this is true every picture needs a new sky, also in the rain. */
    val isEvent: Boolean get() = holder.isLit || director.isChanging || holder.hasFallingStar

    /** See [WaterBetween.light]: for the sky as it is now, on its way from [from] to [to]. */
    fun lightOnWater(from: WeatherSceneState, to: WeatherSceneState, share: Float, out: FloatArray) = between.light(director.frame, from, to, share, out)

    /** Goes on to the moment [frameNanos] with the sky of [scene]. [isStill] is one moment of it, with nothing on its way. */
    fun advance(scene: WeatherSceneState, frameNanos: Long, isStill: Boolean) {
        val isGoingOn = lastNanos != 0L && !isStill
        if (isGoingOn) time += ((frameNanos - lastNanos) / 1e9f).coerceIn(0f, LONGEST_STEP_S)
        lastNanos = if (isStill) 0L else frameNanos
        aim.rest(scene, place = this)
        if (isGoingOn) director.advance(aim, time) else if (!director.isAt(scene)) director.snapTo(scene, place = this)
        if (isWet && !isStill) fall.wake()
    }

    /** Where the sun or moon is between the places [from] and [to] have for it; null is where a page has it. */
    fun spotBetween(from: DiscSpot?, to: DiscSpot?, share: Float): DiscSpot? {
        if (from == null && to == null) return null
        val page = director.frame.run { DiscSpot(discX, discY, discIsSun, isSeen = true, elevationDeg = solarElevationDeg) }
        return DiscSpot.between(from ?: page, to ?: page, share, page.isSun, director.frame.solarElevationDeg)
    }

    /**
     * Paints the sky as it is after [advance], in [columns] by [rows] cells of [cell] pixels. [spot] puts the sun or
     * moon somewhere else than on a page.
     */
    fun paint(columns: Int, rows: Int, cell: Int, isStill: Boolean, spot: DiscSpot? = null): Boolean {
        this.columns = columns
        this.rows = rows
        this.cell = cell
        frame.copyFrom(director.frame)
        if (spot != null) {
            frame.discX = spot.x
            frame.discY = spot.y
            // On the way from the sun to the moon there is neither for a moment
            val isShown = spot.isSeen && spot.isSun == frame.discIsSun
            frame.discLight *= if (isShown) spot.light else 0f
            if (!isShown) frame.discShown = 0f
        }
        holder.prepare(
            gridW = columns.toFloat(),
            gridH = rows.toFloat(),
            frame = frame,
            // Time zero has no lightning, so a still sky never freezes in a flash
            timeSeconds = if (isStill) 0f else time,
            pixelSizePx = cell.toFloat(),
            isStill = isStill,
            jump = director.jumps
        )
        return picture.paint(columns, rows) { canvas -> holder.drawPrepared(canvas, columns.toFloat(), rows.toFloat()) }
    }

    /** The sky as last painted, with its upper left corner at ([left], [top]). */
    fun draw(canvas: Canvas, left: Int, top: Int) {
        val sky = picture.bitmap ?: return
        to.set(left, top, left + columns * cell, top + rows * cell)
        canvas.drawBitmap(sky, null, to, enlarging)
    }

    /** What falls near by, over a picture of [width] by [height] pixels. */
    fun drawFall(canvas: Canvas, width: Float, height: Float, density: Float, frameNanos: Long) {
        if (!isFalling) return
        val weather = director.frame
        fall.step(
            frameNanos = frameNanos,
            precip = weather.precip,
            isSnow = weather.isSnowing,
            windSpeed = weather.wind,
            rightPageFrom = 2f,
            snowsOnLeft = weather.isSnowing,
            snowsOnRight = false,
            viewportW = width,
            viewportH = height,
            pixelSizePx = cell.toFloat(),
            density = density,
            rootX = 0f,
            rootY = 0f
        )
        batch.begin(canvas)
        fall.draw(batch)
        batch.end()
    }

    /** Gives back what the GPU holds. The next [paint] makes it anew. */
    override fun close() {
        picture.close()
        pause()
    }

    private companion object {
        /** Whatever takes longer was a pause that nobody told of. */
        const val LONGEST_STEP_S = 0.5f
    }
}
