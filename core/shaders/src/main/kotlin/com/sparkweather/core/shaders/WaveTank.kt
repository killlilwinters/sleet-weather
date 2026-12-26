package com.sparkweather.core.shaders

import kotlin.math.roundToInt

/**
 * The sea behind the glass of the wave card: [WaterTank] with its bank of sand, the [WaterWaves] that
 * come in, the [WaterFroth] on them and the [WaterSurface] over all. Its [painter] makes the picture.
 *
 * The card can become as large as [mostWidth] and [mostHeight], dp, and everything is made for that
 * once. Where the card is and how large, [walls] is told.
 *
 * Knows nothing of Android and is for one thread at a time.
 */
class WaveTank(width: Float, height: Float, seed: Int = 5, mostWidth: Float = width, mostHeight: Float = height) {
    val tank = WaterTank(
        mostWidth, mostHeight, WaterBed.shoal(USUAL_DP, 1f - LEVEL, SHALLOW_DP),
        // On a wide screen the cells are larger and not more: the work stays the same
        h = mostWidth / (WaterTank.COLUMNS * mostWidth / USUAL_DP).roundToInt().coerceIn(FEWEST_COLUMNS, MOST_COLUMNS),
        width = width, height = height
    )
    internal val surface = WaterSurface(tank)
    internal val froth = WaterFroth(tank, surface, seed)
    internal val waves = WaterWaves(tank, seed)
    val walls: WaterWalls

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
        tank.fill(tank.top + tank.height * LEVEL)
        tank.stir = waves::drive
        walls = WaterWalls(tank, LEVEL)
        surface.update()
    }

    /** So many steps of [WaterTank.STEP_S] each, under one pull in units of gravity, see [WaterPull]. */
    fun advance(steps: Int, pullX: Float = 0f, pullY: Float = 1f) {
        for (step in 1..steps) {
            walls.step()
            tank.pullX = pullX + walls.pushX
            tank.pullY = pullY + walls.pushY
            tank.step()
            // Foam goes by the surface of the step before: nobody sees 1/120 s
            if (step == steps || step % SURFACE_EVERY == 0) surface.update()
            froth.step(WaterTank.STEP_S)
            seconds += WaterTank.STEP_S
        }
    }

    /** What draws this water in cells of [cellDp], in pictures of up to so many. */
    fun painter(mostColumns: Int, mostRows: Int, cellDp: Float) = WaterPainter(tank, surface, froth, mostColumns, mostRows, cellDp)

    companion object {
        /** Where still water stands, as a share of the height from the top: words have room above it. */
        const val LEVEL = 0.58f

        /** How deep the water still is over the highest sand: waves break there in a tank of any height, dp. */
        private const val SHALLOW_DP = 39.5f

        /** The width everything was tuned at, that of a card on most phones. */
        private const val USUAL_DP = 352f
        private const val FEWEST_COLUMNS = 80
        private const val MOST_COLUMNS = 112
        private const val SURFACE_EVERY = 2
    }
}
