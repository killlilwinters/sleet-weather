package com.sparkweather.app

import com.sparkweather.app.map.mapBayer
import java.util.Random
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A city in cells. First what stands where, then in every cell of the final picture its light, haze
 * and snow, so that the dither lies on the same grid as the sky's. Every wall is opaque: distance is
 * the color of the sky mixed into it, and the sun and the stars stay behind the houses.
 */
internal object SkylinePainter {
    const val WIDTH = 144
    const val HEIGHT = 40

    /** Distances: trees, the city's own building, two rows of roofs behind it, and nothing. */
    private const val TREES = 0
    private const val BUILDING = 1
    private const val ROOFS = 2
    private const val FAR = 3
    private const val SKY = 4

    private const val BARE_TIP_ROWS = 3

    // Houses in the background, in letters that the hand-drawn art does not use. The last five are lit after dark
    private const val FAR_WALL = 'F'
    private const val FAR_WINDOW = 'V'
    private const val ROOF_WALL = 'R'
    private const val ROOF_SHADE = 'S'
    private const val LAMP_ON_WALL = 'L'
    private const val LAMP_ON_SHADE = 'M'
    private const val GOLD_ON_WALL = 'N'
    private const val GOLD_ON_SHADE = 'Y'

    private class Cells(val columns: Int, val rows: Int) {
        val what = CharArray(columns * rows) { '.' }
        val depth = ByteArray(columns * rows) { SKY.toByte() }

        fun put(x: Int, y: Int, material: Char, distance: Int) {
            what[y * columns + x] = material
            depth[y * columns + x] = distance.toByte()
        }
    }

    /**
     * ARGB, 0 where the sky is. [isSnowy] draws the snow of [look]; without it the same city is bare.
     * [column] and [row] say where on the screen's grid the picture begins.
     */
    fun paint(
        skyline: CitySkyline, look: SkylineLook, grid: SkylineGrid,
        isSnowy: Boolean = look.isSnowy, column: Int = 0, row: Int = 0
    ): IntArray {
        val art = Scene(skyline, grid.artColumns)
        val cells = if (grid.isReduced) art.cells.reducedTo(grid, art.pivot, skyline.onRight) else art.cells
        val snow = if (isSnowy) cells.ledges() else null
        val scale = grid.scale
        val palette = Palette(look)
        val out = IntArray(grid.columns * grid.rows)
        fun haze(color: Int, depth: Int, x: Int, y: Int): Int {
            if (look.haze == LandmarkHaze.CLEAR) return color
            val lost = (look.haze.loss(depth, 1f - y.toFloat() / grid.rows) * 8 + mapBayer(x + column, y + row)).toInt()
            return mixColors(color, look.sky, lost / 8f)
        }
        for (y in 0 until grid.rows) for (x in 0 until grid.columns) {
            val at = y / scale * cells.columns + x / scale
            val material = cells.what[at]
            if (material == '.') continue
            val depth = cells.depth[at].toInt()
            val color = if (snow != null && snow[at]) palette.snow(depth) else palette.of(material, skyline.landmark)
            out[y * grid.columns + x] = haze(color, depth, x, y)
        }

        // A stepped, dithered tree line ties the miniature to the top of the glass
        val high = grid.rows.toFloat() / HEIGHT
        for (x in 0 until grid.columns) {
            val artX = if (grid.isReduced) sourceColumn(x, grid, art.pivot, skyline.onRight) else x / scale
            val height = (art.treesAt(artX) * high).roundToInt()
            for (up in 0 until height) {
                val y = grid.rows - 1 - up
                val color = when {
                    snow != null && up >= height - scale -> palette.snow(TREES)
                    mapBayer(x + column, y + row) >= (up + 1f) / height -> palette.of('d', null)
                    look.light.hasLamps -> palette.of('b', null)
                    else -> palette.of('t', null)
                }
                out[y * grid.columns + x] = haze(color, TREES, x, y)
            }
        }
        return out
    }

    /** The colors of one look, with the haze of the distance in them. */
    private class Palette(look: SkylineLook) {
        private val light = look.light
        private val sky = look.sky
        private val lamps = light.hasLamps
        private val far = hazy(light.far)
        private val roof = hazy(light.roof)
        private val shade = hazy(light.shade)
        private val snows = intArrayOf(light.snow, light.snow, mixColors(sky, light.snow, NEAR_SNOW), mixColors(sky, light.snow, FAR_SNOW))

        private fun hazy(color: Int) = mixColors(sky, color, (color ushr 24) / 255f)

        fun snow(depth: Int): Int = snows[depth]

        fun of(material: Char, landmark: Landmark?): Int = when (material) {
            'g' -> light.gold
            // Its iron is lit from below after dark
            'b' -> if (lamps && landmark == Landmark.EIFFEL_TOWER) light.gold else shade
            's' -> roof
            'd' -> light.ink
            'w' -> light.stone
            't' -> light.copper
            'r' -> light.red
            'o' -> if (lamps) light.lamp else shade
            '*' -> light.lamp
            ROOF_WALL -> roof
            ROOF_SHADE -> shade
            FAR_WALL -> far
            FAR_WINDOW -> if (lamps) light.stone else far
            LAMP_ON_WALL -> if (lamps) light.lamp else roof
            LAMP_ON_SHADE -> if (lamps) light.lamp else shade
            GOLD_ON_WALL -> if (lamps) light.gold else roof
            else -> if (lamps) light.gold else shade
        }

        private companion object {
            /** Snow on roofs further off is hazy as they are, or its lines float in the sky. */
            const val NEAR_SNOW = 0.82f
            const val FAR_SNOW = 0.5f
        }
    }

    /** What stands where, on the art's own grid. The city's building is a third of the way in, for the low sun. */
    private class Scene(private val skyline: CitySkyline, private val columns: Int) {
        val pivot = if (skyline.onRight) columns * 2 / 3 else columns / 3
        val cells = Cells(columns, HEIGHT)
        private val place = skyline.landmark
        private val isOnHill = place == Landmark.GRIFFITH_OBSERVATORY

        /** The first column of the [WIDTH] that the city was laid out for. Wider pictures get more houses at both ends. */
        private val start = pivot - if (skyline.onRight) WIDTH * 2 / 3 else WIDTH / 3

        init {
            val street = Random(skyline.seed.toLong())
            val suburbs = Random(skyline.seed.toLong() xor 0x5EED)
            for (row in 0..1) {
                val first = 2 + row * 3
                var left = first
                while (start + left < columns - 5) {
                    val seed = place?.let { (left * 37 + row * 13 + it.ordinal * 17) % 71 }
                        ?: (if (left < WIDTH - 5) street else suburbs).nextInt(71)
                    val width = minOf(4 + seed % 7, columns - 2 - start - left)
                    house(row, start + left, width, seed)
                    left += width + 1
                }
                var right = first - 2
                while (start + right >= 5) {
                    val seed = place?.let { Math.floorMod(right * 37 + row * 13 + it.ordinal * 17, 71) } ?: suburbs.nextInt(71)
                    val width = minOf(4 + seed % 7, start + right - 1)
                    house(row, start + right - width + 1, width, seed)
                    right -= width + 1
                }
            }
            val rows = place?.rows ?: skyline.townRows()
            val top = HEIGHT - (if (isOnHill) 11 else 1) - rows.size
            for ((y, line) in rows.withIndex()) for ((x, material) in line.withIndex()) {
                if (material != '.') cells.put(pivot - line.length / 2 + x, top + y, material, BUILDING)
            }
        }

        /** Two receding rows, lower towards the edges of the card. Every window has its place, also while it is dark. */
        private fun house(row: Int, left: Int, width: Int, seed: Int) {
            val edge = minOf(left, columns - left - width)
            if (edge < 2) return
            val isTall = skyline.highRise
            val height = if (row == 0) {
                if (isTall) 8 + seed % 16 else 5 + seed % 9
            } else {
                if (isTall) 5 + seed % 10 else 4 + seed % 6
            }
            val top = HEIGHT - minOf(edge, height)
            val depth = FAR - row
            val face = if (row == 0) FAR_WALL else ROOF_WALL
            if (width >= 6 && seed % 3 != 0) {
                for (u in 2 until width - 2) cells.put(left + u, top - 1, face, depth)
                if (isTall && seed % 2 == 0) for (up in 2..3) cells.put(left + 2, top - up, face, depth)
            }
            for (u in 0 until width) for (y in top until HEIGHT) {
                val isWindow = u % 2 == 1 && u < width - 1 && (y - top) % 3 == 1 && (seed + u * y) % 7 < 3
                val isShade = u >= width - 2
                cells.put(left + u, y, when {
                    row == 0 -> if (isWindow) FAR_WINDOW else FAR_WALL
                    isWindow && (left - start + u + y) % 4 == 0 -> if (isShade) LAMP_ON_SHADE else LAMP_ON_WALL
                    isWindow -> if (isShade) GOLD_ON_SHADE else GOLD_ON_WALL
                    isShade -> ROOF_SHADE
                    else -> ROOF_WALL
                }, depth)
            }
        }

        /** Height of the trees, and of the hill under the observatory. */
        fun treesAt(x: Int): Int {
            val distance = abs(pivot - x)
            val hump = if (isOnHill) (12 - (distance - 21).coerceAtLeast(0) / 4).coerceAtLeast(0) else 0
            val at = Math.floorMod(x - start, WIDTH)
            val crown = if (distance < 14) 2 else 4 - abs(at % 9 - 4) / 2 + (at / 9 * 7) % 3
            return minOf(x, columns - 1 - x, maxOf(hump, crown))
        }
    }

    /**
     * Where snow lies: on whatever has more distant things or the sky right above it. A roof's slope
     * and a dome count as well as a flat top, but not a mast or a lattice, which are too thin, and
     * never the tip of the city's building: a white cross or star would be lost in the sky.
     */
    private fun Cells.ledges(): BooleanArray {
        val out = BooleanArray(what.size)
        val tip = depth.indexOfFirst { it.toInt() == BUILDING } / columns + BARE_TIP_ROWS
        for (y in 0 until rows) {
            var x = 0
            while (x < columns) {
                val depth = depth[y * columns + x]
                var end = x + 1
                while (end < columns && this.depth[y * columns + end] == depth) end++
                val isWide = end - x >= if (depth.toInt() == BUILDING) 3 else 2
                if (depth < SKY && isWide && !(depth.toInt() == BUILDING && y < tip)) for (at in x until end) {
                    val isOpen = y == 0 || this.depth[(y - 1) * columns + at] > depth
                    out[y * columns + at] = isOpen && what[y * columns + at] != '*'
                }
                x = end
            }
        }
        return out
    }

    private fun Cells.reducedTo(grid: SkylineGrid, pivot: Int, onRight: Boolean): Cells {
        val out = Cells(grid.columns, grid.rows)
        for (y in 0 until grid.rows) for (x in 0 until grid.columns) {
            val at = ((y + 0.5f) * HEIGHT / grid.rows).toInt() * columns + sourceColumn(x, grid, pivot, onRight)
            out.put(x, y, what[at], depth[at].toInt())
        }
        return out
    }

    /** Counted from the spire and not from the left edge: even a mast one cell wide must survive at 4x. */
    private fun sourceColumn(x: Int, grid: SkylineGrid, pivot: Int, onRight: Boolean): Int {
        val column = ((if (onRight) WIDTH * 2 / 3 else WIDTH / 3).toFloat() * (grid.columns - 1) / (WIDTH - 1)).roundToInt()
        return when {
            // The Eiffel Tower's upper lattice is two thin rails with sky between them
            abs(x - column) <= 1 -> pivot + (x - column)
            x <= column -> (x.toFloat() * pivot / column).roundToInt()
            else -> pivot + ((x - column).toFloat() * (WIDTH - 1 - pivot) / (grid.columns - 1 - column)).roundToInt()
        }
    }
}
