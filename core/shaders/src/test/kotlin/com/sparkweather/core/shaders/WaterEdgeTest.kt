package com.sparkweather.core.shaders

import com.sparkweather.core.model.WeatherCondition
import com.sparkweather.core.model.WeatherSceneState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the sea ends on the sand. It once lay there in pieces: a scrap of it at the wall, bare sand, and
 * then the rest of the sea. Then it ended in one straight line, as if it stood against a pane of glass. Waves
 * run up a beach in tongues, and their water gets thinner until there is none.
 */
class WaterEdgeTest {
    private class Case(
        val name: String,
        val meters: Float,
        val pull: (Float) -> Pair<Float, Float> = { 0f to 1f },
        val left: (Float) -> Float = { 0f },
        val width: (Float) -> Float = { FULL },
        val height: (Float) -> Float = { FULL }
    )

    private val heights = floatArrayOf(0.4f, 0.94f, 2.5f, 5f)
    private val atRest = heights.flatMap { m ->
        listOf(
            Case("small, $m m", m, width = { HALF }, height = { HALF }),
            Case("wide, $m m", m, height = { HALF }),
            Case("large, $m m", m)
        )
    }
    private val moved = listOf(
        Case("large, leaning to the left", 0.94f, leaning(-12f)),
        Case("large, leaning to the right", 0.94f, leaning(12f)),
        Case("small, leaning far to the left", 1.5f, leaning(-25f), width = { HALF }, height = { HALF }),
        Case("large, leaning far to the right", 1.5f, leaning(25f)),
        Case("large, swerving", 0.94f, ::swerve),
        Case("wide, swerving", 0.94f, ::swerve, height = { HALF }),
        Case("pulled at its right side", 0.94f, width = { HALF + (FULL - HALF) * toAndFro(it) }, height = { HALF }),
        Case("pulled at its left side", 0.94f, left = { (FULL - HALF) * toAndFro(it) }, width = { FULL - (FULL - HALF) * toAndFro(it) }, height = { HALF }),
        Case("pulled at its foot", 0.94f, height = { HALF + (FULL - HALF) * toAndFro(it) })
    )

    @Test
    fun `the sea leaves no scraps on the sand`() {
        val torn = (atRest + moved).parallelStream().map { case ->
            var scraps = 0
            var pictures = 0
            run(case) { colors, stride, columns, rows ->
                if (pictures++ % EVERY != 0) return@run
                val left = atWall(colors, stride, columns, rows) { it }
                val right = atWall(colors, stride, columns, rows) { columns - 1 - it }
                if (max(left, right) >= SCRAP || alone(colors, stride, columns, rows) >= SCRAP) scraps++
            }
            case.name to scraps * EVERY / pictures.toFloat()
        }.toList()
        // What is thrown over the sand is no scrap, but looks like one for a moment
        assertTrue("Torn for a share of the time: ${torn.filter { it.second > THROWN }}", torn.none { it.second > THROWN })
    }

    @Test
    fun `the edge of the sea is no straight line and no step`() {
        val seen = atRest.filter { it.meters <= 2.5f }.parallelStream().map { case ->
            var uneven = 0f
            var hard = 0
            var wide = 0
            var lines = 0
            var pictures = 0
            run(case) { colors, stride, columns, rows ->
                if (pictures++ % EVERY != 0) return@run
                val line = waterline(colors, stride, columns, rows)
                if (line.size < LEAST_ROWS) return@run
                lines++
                uneven += offALine(line)
                for ((row, column) in line) {
                    wide++
                    if (column >= 2 && colors[row * stride + column - 1] in SAND && colors[row * stride + column - 2] in SAND) hard++
                }
            }
            Triple(case.name, uneven / max(lines, 1), hard / max(wide, 1).toFloat())
        }.toList()
        assertTrue("How far the edge is off a straight line, cells, and how much of it is a step: $seen", seen.all { it.second > LEAST_UNEVEN && it.third < MOST_HARD })
    }

    /** Sheets thin out and do not vanish: from one picture to the next the beach gets no brighter or darker by a leap. */
    @Test
    fun `the edge of the sea runs and does not jump`() {
        val jumps = atRest.filter { it.meters <= 2.5f }.parallelStream().map { case ->
            var before = -1f
            var most = 0f
            run(case) { colors, stride, columns, rows ->
                var light = 0f
                for (y in 0 until rows) for (x in 0 until columns / 5) light += (colors[y * stride + x] ushr 8 and 0xFF) / 255f
                if (before >= 0f) most = max(most, abs(light - before))
                before = light
            }
            Triple(case.name, most, if (case.meters > 1f) MOST_WHERE_IT_BREAKS else MOST_AT_ONCE)
        }.toList()
        assertTrue("Cells that turn from black to white or back at once, and how many may: $jumps", jumps.all { it.second < it.third })
    }

    /** Paints every picture of a run after the waves have come up. */
    private fun run(case: Case, seen: (colors: IntArray, stride: Int, columns: Int, rows: Int) -> Unit) {
        val water = WaveTank(case.width(0f), case.height(0f), mostWidth = FULL, mostHeight = FULL).also { it.meters = case.meters }
        val most = ceil(FULL / CELL).toInt() + 4
        val painter = WaterPainter(water.tank, water.field, most, most, CELL)
        val lines = painter.Lines()
        val colors = IntArray(most * most)
        val place = WaterPlace()
        for (frame in 0 until SECONDS * 60) {
            val t = frame / 60f
            place.follow(case.left(t), 0f, case.width(t), case.height(t))
            water.walls.aim(place, 2)
            val (x, y) = case.pull(t)
            water.advance(2, x, y)
            if (frame < 60) continue
            val columns = ceil(case.width(t) / CELL - 0.01f).toInt()
            val rows = ceil(case.height(t) / CELL - 0.01f).toInt()
            painter.frame(water.walls.cardLeft, case.height(t), columns, rows)
            painter.prepare(LIGHT, 0.3f, water.seconds)
            painter.paint(colors, lines)
            seen(colors, most, columns, rows)
        }
    }

    /** Cells of the sea's surface that begin at a wall and end at bare sand, behind which there is more of it. */
    private fun atWall(colors: IntArray, stride: Int, columns: Int, rows: Int, from: (Int) -> Int): Int {
        var cells = 0
        for (y in 0 until rows) {
            fun at(i: Int) = colors[y * stride + from(i)]
            var wet = 0
            while (wet < columns && at(wet) in SURFACE) wet++
            if (wet == 0 || wet > columns / 3) continue
            var dry = 0
            var i = wet
            while (i < columns && at(i) !in SURFACE) if (at(i++) in SAND) dry++
            if (dry >= GAP && i < columns) cells += wet
        }
        return cells
    }

    /** Cells of the sea's surface with bare sand to both sides of them. */
    private fun alone(colors: IntArray, stride: Int, columns: Int, rows: Int): Int {
        var cells = 0
        for (y in 0 until rows) {
            var x = 0
            while (x < columns) {
                if (colors[y * stride + x] !in SURFACE) {
                    x++
                    continue
                }
                val from = x
                while (x < columns && colors[y * stride + x] in SURFACE) x++
                if (x - from < GAP || from < GAP || x + GAP > columns) continue
                if ((1..GAP).all { colors[y * stride + from - it] in SAND && colors[y * stride + x + it - 1] in SAND }) cells += x - from
            }
        }
        return cells
    }

    /** In each row of the beach the column where the water begins that is seen as such, from the left. */
    private fun waterline(colors: IntArray, stride: Int, columns: Int, rows: Int): List<Pair<Int, Int>> = (0 until rows).mapNotNull { row ->
        var isBeach = false
        for (x in 0 until columns / 2) {
            val color = colors[row * stride + x]
            if (color in SAND) isBeach = true
            if (color in WAVES) return@mapNotNull if (isBeach) row to x else null
        }
        null
    }

    /** How far the columns of a waterline are from the straight line through them, the mean of the squares. */
    private fun offALine(line: List<Pair<Int, Int>>): Float {
        val y = line.map { it.first.toFloat() }
        val x = line.map { it.second.toFloat() }
        val my = y.average().toFloat()
        val mx = x.average().toFloat()
        val slope = y.indices.sumOf { ((y[it] - my) * (x[it] - mx)).toDouble() } / y.sumOf { ((it - my) * (it - my)).toDouble() }
        return sqrt(y.indices.sumOf { val off = x[it] - mx - slope * (y[it] - my); off * off } / y.size).toFloat()
    }

    private companion object {
        const val FULL = 350f
        const val HALF = 169f
        const val CELL = 5f / 2.75f
        const val SECONDS = 16
        const val EVERY = 6
        const val GAP = 3
        const val SCRAP = 6
        const val THROWN = 0.04f

        const val MOST_AT_ONCE = 40f
        const val MOST_WHERE_IT_BREAKS = 60f
        const val LEAST_ROWS = 6
        const val LEAST_UNEVEN = 1.2f
        const val MOST_HARD = 0.2f
        val LIGHT = WaterLight(WeatherSceneState(WeatherCondition.CLEAR_DAY, 48f, 0.25f, 0f, 0.4f))
        val SURFACE = (LIGHT.mirror.toList() + LIGHT.glow + LIGHT.glowSoft + LIGHT.foam + LIGHT.foamShade).toSet()
        val WAVES = LIGHT.mirror.toSet()
        val SAND = (LIGHT.drySand + LIGHT.sand).toSet() - SURFACE

        fun leaning(degrees: Float): (Float) -> Pair<Float, Float> = { t ->
            val a = degrees * PI.toFloat() / 180f * min(max(t - 2f, 0f) / 0.4f, 1f) * (1f - min(max(t - 9f, 0f) / 0.4f, 1f))
            sin(a) to cos(a)
        }

        fun swerve(t: Float): Pair<Float, Float> {
            val at = t % 5f
            return (if (at in 3f..3.22f) 0.95f else if (at in 3.22f..3.44f) -0.95f else 0f) to 1f
        }

        /** From 0 to 1 and back, each within half a second. */
        fun toAndFro(t: Float): Float {
            val at = t % 5f
            return min(max(at - 1.5f, 0f) / 0.5f, 1f) - min(max(at - 4f, 0f) / 0.5f, 1f)
        }
    }
}
