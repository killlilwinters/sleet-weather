package com.sleetweather.core.shaders

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SkyMath.smoothstep
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import kotlin.math.ceil

/** Which stars and how they are drawn. [visible] rows of a window, see [StarView.window], or 0 for a page. */
internal data class StarMapKey(val place: SkyPlace, val columns: Int, val rows: Int, val visible: Int) {
    fun view(): StarView = if (visible == 0) StarView.page(columns, rows) else StarView.window(columns, rows, visible)
}

/** A [StarField] as the sky's shader reads it. */
internal class StarMap(val bitmap: Bitmap, val spots: StarSpots)

/**
 * The star maps of the skies on the screen, made on a thread of their own and kept for a while: the page of
 * a city and its card in flight have the same one, and a page that is swiped back to has its stars at once.
 */
internal object StarMaps {
    private val maps = LinkedHashMap<StarMapKey, FutureTask<StarMap>>(16, 0.75f, true)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "stars").apply { isDaemon = true } }

    /** The map for [key], which is there once the task is done. */
    @Synchronized
    fun of(key: StarMapKey): FutureTask<StarMap> {
        maps[key]?.let { return it }
        val task = FutureTask { make(key) }
        maps[key] = task
        while (maps.size > 1 && maps.keys.sumOf { it.columns * it.rows } > MOST_CELLS) maps.remove(maps.keys.first())
        worker.execute(task)
        return task
    }

    /** The map right now. Whoever needs it makes it, if nobody has begun with it yet. */
    fun finish(task: FutureTask<StarMap>): StarMap {
        task.run()
        return task.get()
    }

    private fun make(key: StarMapKey): StarMap {
        val field = StarField(key.place, key.view())
        // Down to an empty row, which goes on for ever
        val rows = (field.usedRows + 1).coerceAtMost(field.height)
        val bitmap = Bitmap.createBitmap(field.map, field.width, rows, Bitmap.Config.ARGB_8888).let { map ->
            // The renderer lets go of the pictures it uploaded when it runs short of room, and a
            // whole screen of stars uploaded again is a late frame. This one stays with the GPU
            if (field.width * rows < KEPT_WITH_GPU_FROM) map else map.copy(Bitmap.Config.HARDWARE, false) ?: map
        }
        return StarMap(bitmap, field.spots)
    }

    /** Cells of a star map from which on it is worth a buffer of its own. A card in the city list is not. */
    private const val KEPT_WITH_GPU_FROM = 50_000

    /** Four bytes each. Three pages at the finest pixels, and all the cities of a long list at the usual ones. */
    private const val MOST_CELLS = 2_000_000
}

/**
 * Has the stars of a whole screen of [width] by [height] pixels made ahead, on their own thread: the app's first
 * picture needs them, and until Android has compiled the app everything takes many times as long.
 */
fun prepareStars(scene: WeatherSceneState, width: Int, height: Int, pixelSizePx: Float) {
    if (scene.solarElevationDeg > STARLESS_FROM_DEG) return
    // As many cells as the main screen's sky has
    val cell = pixelSizePx.coerceAtLeast(2f)
    StarMaps.of(StarMapKey(scene.seenFrom ?: SkyPlace.NOWHERE, ceil(width / cell).toInt(), ceil(height / cell).toInt(), visible = 0))
}

/** With the sun this high the sky's shader looks for no stars. */
internal const val STARLESS_FROM_DEG = 16f

/** The stars that one sky shows, and the change to those of another place or hour. For the thread that draws. */
internal class StarSlot {
    private var place: SkyPlace? = null
    private var columns = 0
    private var rows = 0
    private var visible = 0
    private var coming: FutureTask<StarMap>? = null
    private var foreseen: SkyPlace? = null
    private var arrivedAt = Float.NaN

    /** For the shader. Null before the first ones are there. */
    var shader: BitmapShader? = null
        private set
    var spots = StarSpots(1, 1, IntArray(0))
        private set

    /** Has the stars of [place] made that will be wanted in this sky before long. */
    fun foresee(place: SkyPlace?) {
        if (place == foreseen) return
        foreseen = place
        if (place != null && columns > 0) StarMaps.of(StarMapKey(place, columns, rows, visible))
    }

    /**
     * Turns to the stars of [place] in a sky of so many cells. Returns how much of their light is there at [t]
     * seconds: none until they have been made, and then it grows. [waits] for them where nothing may be missing.
     */
    fun turnTo(place: SkyPlace, columns: Int, rows: Int, visible: Int, t: Float, waits: Boolean): Float {
        val isOtherSize = columns != this.columns || rows != this.rows || visible != this.visible
        if (isOtherSize || place != this.place) {
            this.place = place
            this.columns = columns
            this.rows = rows
            this.visible = visible
            val task = StarMaps.of(StarMapKey(place, columns, rows, visible))
            coming = task
            if (waits || isOtherSize || task.isDone) show(StarMaps.finish(task), Float.NaN)
        }
        coming?.let { if (waits || it.isDone) show(StarMaps.finish(it), if (waits) Float.NaN else t) }
        if (coming != null) return 0f
        val since = t - arrivedAt
        return if (since.isNaN() || since < 0f) 1f else smoothstep(0f, ARRIVES_S, since)
    }

    private fun show(map: StarMap, at: Float) {
        // A buffer, not a picture: raw values, one per cell. Beyond its last row and column there is nothing
        shader = BitmapShader(map.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        spots = map.spots
        arrivedAt = at
        coming = null
    }

    private companion object {
        const val ARRIVES_S = 0.4f
    }
}
