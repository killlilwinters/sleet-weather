package com.sparkweather.core.shaders

import kotlin.math.roundToInt

/**
 * The sea behind the glass of the wave card: [WaterTank] with its bank of sand, the [WaterWaves] that
 * come in, the [WaterFroth] on them and the [WaterSurface] over all. Its [painter] makes the picture.
 *
 * Knows nothing of Android and is for one thread at a time.
 */
class WaveTank(widthDp: Float, heightDp: Float, seed: Int = 5) {
    val tank = WaterTank(
        widthDp, heightDp, WaterBed.shoal(widthDp, heightDp * BANK),
        // On a wide screen the cells are larger and not more: the work stays the same
        columns = (WaterTank.COLUMNS * widthDp / USUAL_DP).roundToInt().coerceIn(FEWEST_COLUMNS, MOST_COLUMNS)
    )
    internal val surface = WaterSurface(tank)
    internal val froth = WaterFroth(tank, surface, seed)
    private val waves = WaterWaves(tank, seed)

    /** Seconds this water has been moving. */
    var seconds = 0f
        private set

    /** The significant wave height to show. */
    var meters = 0f
        set(value) {
            field = value
            waves.target = WaterWaves.heightOf(value)
        }

    /** Significant height of the waves in the tank now, dp, for tests. */
    internal val measured: Float get() = waves.measured

    init {
        tank.fill(tank.height * LEVEL)
        tank.stir = waves::drive
        surface.update()
    }

    /** So many steps of [WaterTank.STEP_S] each, under one pull in units of gravity, see [WaterPull]. */
    fun advance(steps: Int, pullX: Float = 0f, pullY: Float = 1f) {
        tank.pullX = pullX
        tank.pullY = pullY
        for (step in 1..steps) {
            tank.step()
            // Foam goes by the surface of the step before: nobody sees 1/120 s
            if (step == steps || step % SURFACE_EVERY == 0) surface.update()
            froth.step(WaterTank.STEP_S)
            seconds += WaterTank.STEP_S
        }
    }

    /** What draws this water in cells of [cellDp]. */
    fun painter(columns: Int, rows: Int, cellDp: Float) = WaterPainter(tank, surface, froth, columns, rows, cellDp)

    companion object {
        /** Where still water stands, as a share of the height from the top: words have room above it. */
        const val LEVEL = 0.58f

        /** How high the sand rises, as a share of the tank's height. */
        private const val BANK = 0.19f

        /** The width everything was tuned at, that of a card on most phones. */
        private const val USUAL_DP = 352f
        private const val FEWEST_COLUMNS = 80
        private const val MOST_COLUMNS = 112
        private const val SURFACE_EVERY = 2
    }
}
