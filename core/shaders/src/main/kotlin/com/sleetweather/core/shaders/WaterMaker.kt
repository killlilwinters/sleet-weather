package com.sleetweather.core.shaders

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SkyMath.mix
import java.nio.ShortBuffer
import kotlin.math.min

/** What the main thread wants from [WaterMaker]. Filled anew for every picture, and left alone until that is made. */
internal class WaterOrder {
    var steps = 0
    var pullX = 0f
    var pullY = 1f
    var meters = 0f

    /** Width and height of the largest card there can be, px, and the pixels of a dp. */
    var tankPx = 0
    var density = 1f
    var scene: WeatherSceneState? = null

    /** The water of the card: without its rim. */
    val place = WaterPlace()

    /** Left side and width of the card, and width of the screen, px. */
    var screenLeft = 0f
    var cardWidth = 1f
    var screenWidth = 1f
    var isPictured = true
}

/**
 * Moves the water of one card, on [WaterThread], and writes down for [WATER_AGSL] what is to be seen of
 * it. How fine the picture will be it does not know, and does not have to.
 */
internal class WaterMaker(private val seed: Int) {
    private var tank: WaveTank? = null
    private var atlas: WaterAtlas? = null
    private var buffer: ShortBuffer? = null
    private var tankPx = 0
    private var density = 0f

    // One is on the screen, the one before may still be read by the renderer, one may be on its way
    // there, and one is being made
    private var pictures = emptyArray<WaterPicture>()
    private var next = 0
    private var number = 0

    private var scene: WeatherSceneState? = null
    private var disc = 0f
    private var discFrom = 0f
    private var discTo = 0f
    private var from: WaterLight? = null
    private var to: WaterLight? = null
    private var light: WaterLight? = null
    private var turnedAt = 0f

    /** The last picture, until somebody takes it. */
    @Volatile
    var made: WaterPicture? = null

    fun make(order: WaterOrder) {
        if (order.tankPx != tankPx || order.density != density) setUp(order)
        val tank = tank ?: return
        tank.meters = order.meters
        tank.walls.aim(order.place, order.steps)
        tank.advance(order.steps, order.pullX, order.pullY)
        if (!order.isPictured) return
        turnLight(order.scene ?: return, tank.seconds, isAtOnce = order.steps == 0)
        val atlas = checkNotNull(atlas)
        val light = checkNotNull(light)
        val place = order.place
        tank.field.frame()
        // The tank can be a little narrower than a card that is being pulled
        val sunAt = ((disc * order.screenWidth - order.screenLeft) / order.cardWidth * place.width + tank.walls.cardLeft) / tank.tank.width
        tank.field.prepare(light, sunAt, tank.seconds)
        atlas.fill(light)
        val picture = pictures[next]
        next = (next + 1) % pictures.size
        picture.take(atlas, checkNotNull(buffer))
        picture.moment.take(tank.tank, tank.field, atlas, light, tank.walls.cardLeft)
        picture.left = place.left
        picture.number = ++number
        made = picture
    }

    private fun setUp(order: WaterOrder) {
        tankPx = order.tankPx
        density = order.density
        val most = tankPx / density
        val place = order.place
        val tank = WaveTank(min(place.width, most), min(place.height, most), seed, most, most).also { tank = it }
        val atlas = WaterAtlas(tank.tank, tank.field).also { atlas = it }
        buffer = ShortBuffer.wrap(atlas.halves)
        pictures = Array(PICTURES) { WaterPicture(atlas.columns, atlas.mostRows) }
        next = 0
    }

    /** The light of the city's sky. When its weather changes the water takes a moment to take it on. */
    private fun turnLight(scene: WeatherSceneState, seconds: Float, isAtOnce: Boolean) {
        if (scene != this.scene) {
            this.scene = scene
            from = light
            discFrom = disc
            to = WaterLight(scene)
            discTo = SkyFrame().apply { set(scene) }.discX
            turnedAt = seconds
        }
        val goal = checkNotNull(to)
        val start = from
        val t = (seconds - turnedAt) / LIGHT_TURNS_S
        // A new tank begins its time anew
        if (start == null || t !in 0f..1f || isAtOnce) {
            from = null
            light = goal
            disc = discTo
        } else {
            light = WaterLight(start, goal, t)
            disc = mix(discFrom, discTo, t)
        }
    }

    private companion object {
        const val PICTURES = 4
        const val LIGHT_TURNS_S = 1.6f
    }
}

/** The one thread all water is worked out on, started with the first of it. */
internal object WaterThread {
    private val handler: Handler by lazy {
        Handler(HandlerThread("water", Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper)
    }

    fun post(work: Runnable) {
        handler.post(work)
    }
}
