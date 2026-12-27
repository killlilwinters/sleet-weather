package com.sparkweather.core.shaders

import com.sparkweather.core.model.FallRate
import com.sparkweather.core.model.WeatherCondition

/** One phone in one weather, without a phone: the rain and snow around the viewer as the app runs them, frame by frame. */
internal class FieldBench(
    val w: Float = 1080f,
    val h: Float = 2160f,
    val px: Float = 5f,
    val density: Float = 2.75f,
    isAround: Boolean = true
) {
    val simulation = PrecipitationSimulation(WeatherCardBoundsRegistry())
    val around = if (isAround) FallAround() else null
    val batch = PixelQuadBatch()
    val sky = SkyFrame()
    val gravity = ScreenGravity(null).apply {
        isInFront = true
        isCompassOn = isAround
    }
    var pitch = 0f
    var heading = 0f
    var walk = 0f
    var nanos = 0L
        private set

    /** Everything that came at the glass, one entry each: size in mm, and speed straight on. */
    val drops = ArrayList<Pair<Float, Float>>()
    val flakes = ArrayList<Float>()
    var grazes = 0
        private set
    var room = 1f

    private val landing = object : GlassLanding {
        override val room get() = this@FieldBench.room
        override fun drop(x: Float, y: Float, mm: Float, speed: Float) { drops += mm to speed }
        override fun flake(x: Float, y: Float, mm: Float) { flakes += mm }
        override fun graze(x: Float, y: Float) { grazes++ }
    }

    fun weather(
        mm: Float, windKmh: Float = 0f, windFrom: Float = 0f, isSnow: Boolean = false, tempC: Float = -6f,
        gustKmh: Float = windKmh, isFog: Boolean = false
    ) = apply {
        val condition = if (isFog) WeatherCondition.FOG else if (isSnow) WeatherCondition.SNOW else WeatherCondition.HEAVY_RAIN
        sky.set(
            condition.toSceneState().copy(
                precipIntensity = FallRate.share(mm, isSnow), windMs = windKmh / 3.6f, gustMs = gustKmh / 3.6f,
                windFromDeg = windFrom, tempC = tempC, humidityPct = 90
            )
        )
    }

    fun hold(pitch: Float = this.pitch, heading: Float = this.heading, walk: Float = this.walk) = apply {
        this.pitch = pitch
        this.heading = heading
        this.walk = walk
    }

    /** A frame of the wind and the phone alone, without what is in the air. */
    fun air() {
        nanos += 16_666_667L
        gravity.override = ScreenGravity.Pose(0f, pitch, heading, walk)
        around?.advance(nanos, sky, gravity)
    }

    fun frame() {
        air()
        simulation.step(
            nanos, sky.precip, sky.isSnowing, sky.wind, 0f, sky.isSnowing, false, w, h, px, density, 0f, 0f,
            around = around, landing = if (around != null) landing else null
        )
    }

    fun field(): PrecipitationField = simulation.field!!
    fun area(): Float = (w / density * FallScales.M_PER_DP) * (h / density * FallScales.M_PER_DP)
    fun halfWidth(): Float = w / density * FallScales.M_PER_DP * 0.5f

    fun run(seconds: Float) = apply { repeat((seconds * 60).toInt()) { frame() } }

    /** Light on the screen: how much of it is covered, a full white one counting whole. */
    fun light(): Float {
        batch.begin(null)
        simulation.draw(batch)
        var sum = 0f
        for (q in 0 until batch.quadCount) {
            val v = batch.verts
            sum += (v[q * 8 + 6] - v[q * 8]) * (v[q * 8 + 7] - v[q * 8 + 1]) * (batch.colors[q * 4] ushr 24) / 255f
        }
        return sum / (w * h)
    }

    /** The average of [light] over some seconds. */
    fun lightOver(seconds: Float): Float {
        var sum = 0f
        val n = (seconds * 10).toInt()
        repeat(n) {
            repeat(6) { frame() }
            sum += light()
        }
        return sum / n
    }
}
