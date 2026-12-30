package com.sleetweather.core.shaders.wardrobe

import kotlin.math.max

/**
 * What hangs and stands in the card: a top on its hanger, pants behind it and shoes on the floor. Meters,
 * with 0, 0 in the upper left corner of the card, 0 at the back wall and [DEEP] at the glass.
 */
internal class Wardrobe(val top: Top3D, val pants: Pants3D?, val loose: List<Loose>) {
    val tumble = Tumble(loose)
    var seconds = 0f
        private set
    private var quietFor = 0f

    /** Everything lies still and nothing has to be drawn. */
    var isAsleep = false
        private set
    private var lastX = 0f
    private var lastY = 1f
    private var lastZ = 0f

    /** The inside of the card, m. */
    fun walls(width: Float, height: Float) {
        if (width != tumble.right || height != tumble.bottom) wake()
        for (c in listOfNotNull(top.cloth, pants?.cloth)) {
            c.left = 0f
            c.right = width
            c.top = 0f
            c.bottom = height
        }
        top.cloth.back = BETWEEN
        top.cloth.front = DEEP
        pants?.cloth?.let { it.back = 0f; it.front = BETWEEN + 0.01f }
        tumble.left = 0f
        tumble.right = width
        tumble.top = 0f
        tumble.bottom = height
        tumble.back = 0f
        tumble.front = DEEP
    }

    fun wake() {
        isAsleep = false
        quietFor = 0f
    }

    /** [x], [y] and [z] are what pulls, in g: to the right, down and to the viewer. */
    fun advance(steps: Int, x: Float, y: Float, z: Float) {
        if (kotlin.math.abs(x - lastX) + kotlin.math.abs(y - lastY) + kotlin.math.abs(z - lastZ) > STIRS) {
            wake()
            lastX = x
            lastY = y
            lastZ = z
        }
        if (isAsleep) return
        for (c in listOfNotNull(top.cloth, pants?.cloth)) {
            c.pullX = x * G
            c.pullY = y * G
            c.pullZ = z * G
        }
        tumble.pullX = x * G
        tumble.pullY = y * G
        tumble.pullZ = z * G
        repeat(steps) {
            top.cloth.step()
            pants?.cloth?.step()
            tumble.step()
        }
        seconds += steps * Cloth.STEP_S
        val fast = max(max(top.cloth.fastest, pants?.cloth?.fastest ?: 0f).let { kotlin.math.sqrt(it) }, tumble.fastest)
        quietFor = if (fast < STILL) quietFor + steps * Cloth.STEP_S else 0f
        if (quietFor > SLEEPS_S) {
            isAsleep = true
            top.cloth.rest()
            pants?.cloth?.rest()
            tumble.rest()
        }
    }

    fun draw(on: LifeCanvas) {
        pants?.follow()
        pants?.draw(on)
        top.follow()
        top.draw(on)
        for (thing in loose) {
            thing.solid.turn(thing.turn, thing.x, thing.y, thing.z)
            thing.solid.draw(on)
        }
    }

    companion object {
        const val G = 9.81f

        /** How deep the wardrobe is, and where in it the top has its room before the pants, m. */
        const val DEEP = 0.34f
        const val BETWEEN = 0.075f
        private const val STIRS = 0.004f
        private const val STILL = 0.03f
        private const val SLEEPS_S = 0.6f
    }
}
