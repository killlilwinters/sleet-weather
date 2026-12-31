package com.sleetweather.app.wear

import androidx.compose.ui.unit.dp
import com.sleetweather.app.detail.ChartFill
import com.sleetweather.app.detail.ChartLine
import com.sleetweather.app.detail.ChartMarker
import com.sleetweather.app.detail.ChartSpec
import com.sleetweather.app.detail.ChartTick
import com.sleetweather.app.detail.temperatureColor
import com.sleetweather.app.detail.withAlpha
import kotlin.math.max
import kotlin.math.min

/*
 * What the card and its offline pictures have in common, so that they cannot say or measure different things.
 */

/** A grid without its empty rows and columns, so that things line up by what is seen of them. */
internal fun List<String>.trimmed(): List<String> {
    val rows = filter { row -> row.any { it != '.' } }
    val left = rows.minOf { row -> row.indexOfFirst { it != '.' } }
    val right = rows.maxOf { row -> row.indexOfLast { it != '.' } }
    return rows.map { it.substring(left, right + 1) }
}

/** What to have besides the top at [hour]. */
internal fun WearPlan.besidesAt(hour: Int): Extra? {
    val h = hours[hour]
    return when {
        // What the sentence says: no umbrella in a strong wind, and a coat does without
        h.mm >= WearPlan.WET_MM && !h.isSnow -> if (Extra.UMBRELLA in extras) Extra.UMBRELLA else Extra.RAIN_JACKET.takeIf { top != null && top < Top.COAT }
        h.mm >= WearPlan.WET_MM -> Extra.SNOW_BOOTS
        (h.uv ?: 0f) >= WearPlan.UV_STRONG && h.isOpenSky -> Extra.SUN_HAT
        (h.uv ?: 0f) >= WearPlan.UV_PROTECT && h.isOpenSky -> Extra.SUNGLASSES
        (h.degree ?: 99f) < WearPlan.HAT_C -> Extra.HAT
        else -> null
    }
}

internal fun WearPlan.topGridAt(hour: Int): List<String>? = if (isInRainJacket(hour)) GarmentIcons.RainJacket else topAt(hour)?.grid

/** How an icon of the row is colored: as it is, or as a sign. */
internal enum class LaidOut { COLORS, MUTED, FAINT }

/** The row of icons: what is worn now, an arrow and what comes after it, or up to three things. Without a temperature a bare hanger. */
internal fun WearPlan.laidOut(): List<Pair<List<String>, LaidOut>> {
    val worn = topGrid ?: return listOf(GarmentIcons.Hanger to LaidOut.FAINT)
    val next = next ?: return outfit(WearArt.MOST).map { it to LaidOut.COLORS }
    return listOf(worn to LaidOut.COLORS, WearArt.Arrow to LaidOut.MUTED, next.grid to LaidOut.COLORS)
}

/** The felt temperature of the next hours in °C, or null where the forecast lacks it. It has no figures: see [scaleOf]. */
internal fun WearPlan.feltChart(): ChartSpec? {
    val felt = FloatArray(hours.size) { hours[it].feltC ?: Float.NaN }
    val known = felt.filterNot { it.isNaN() }
    if (known.size < 2) return null
    // At least as much room as a change of clothes takes
    val low = min(known.min() - 2f, known.max() - 9f)
    val high = max(known.max() + 2f, known.min() + 9f)
    val stops = IntArray(9) { withAlpha(temperatureColor(high + (low - high) * it / 8f), 0x59) }
    return ChartSpec(
        slots = hours.size - 1, min = low, max = high,
        lines = listOf(ChartLine(felt, ::temperatureColor, width = 4f, fill = ChartFill(stops, absolute = true))),
        yTicks = WearPlan.Bands.map { it.first }.filter { it > low && it < high }.map { ChartTick(it, "") },
        xTicks = (3 until hours.size - 1 step 3).map { ChartTick(it.toFloat(), clock(it)) },
        markers = if (felt[0].isNaN()) emptyList() else listOf(ChartMarker(0f, felt[0], color = temperatureColor(felt[0]))),
        axisWidth = WearArt.AXIS.dp
    )
}

/** Each piece of clothing with the temperatures it is for, as far as [spec] shows them. */
internal fun WearPlan.scaleOf(spec: ChartSpec): List<Triple<Float, Float, List<String>>> =
    (listOf(spec.min) + spec.yTicks.map { it.at } + spec.max).zipWithNext { from, to -> Triple(from, to, WearPlan.Bands.last { it.first <= (from + to) / 2f }.second) }

/** Measures of the card, in dp. */
internal object WearArt {
    /** A dot of the clothes icons: 5, 4, 3 and 2 pixels on most phones. They keep one size at every Pixel Size, as the weather icons do. */
    const val HERO_DOT_DP = 1.82f
    const val LOW_DOT_DP = 1.45f
    const val STRIP_DOT_DP = 1.1f
    const val TINY_DOT_DP = 0.73f

    /** Over the hours of the sheet's chart, where one hour is some 24 dp wide. */
    const val SIGN_DOT_DP = STRIP_DOT_DP

    /** Three things say what to wear. More of them would be a list. */
    const val MOST = 3

    /** The middle of the icons where the sentence is below them, and on a tall card, where it is above. */
    const val MIDDLE = 92f
    const val MIDDLE_BELOW = 130f

    /** A square this large has room for all of it. The cards of small phones and of some foldables are smaller. */
    private const val WHOLE = 171f

    /** On a square of [cell] dp the icons are a little smaller and stand higher, half way between the headline and the sentence. */
    fun heroDot(cell: Float) = HERO_DOT_DP * min(1f, cell / WHOLE)
    fun middle(cell: Float) = MIDDLE - max(0f, WHOLE - cell) / 2f

    /** Where the hours have their parts, in dp from the upper edge of the card or of the space below: the lines that words stand on and the middles of icons. */
    class HourPlaces(val dot: Float, val time: Float, val top: Float, val degrees: Float, val besides: Float) {
        /** The same closer together below [TITLE], for a square of [cell] dp. */
        fun within(cell: Float): HourPlaces {
            val s = min(1f, (cell - TITLE - FOOT) / (WHOLE - TITLE - FOOT))
            fun at(y: Float) = TITLE + (y - TITLE) * s
            return if (s == 1f) this else HourPlaces(dot, at(time), at(top), at(degrees), at(besides))
        }

        private companion object {
            const val TITLE = 28f
            const val FOOT = 17f
        }
    }

    val WideHours = HourPlaces(STRIP_DOT_DP, time = 50f, top = 78f, degrees = 118f, besides = 143f)
    val LowHours = HourPlaces(LOW_DOT_DP, time = 14f, top = 41f, degrees = 78.5f, besides = 104f)

    /** The rows beside the small card of a large one, and the hours of a tall one. */
    const val LINES_FROM = 28f
    const val LINES = 3

    /** Letters of those rows: 15 at most. Below this a long name rather stands on two lines, a little closer together. */
    const val LINES_ALONE = 11f
    val LinesInTwo = listOf(11f, 10.5f, 10f, 9.5f, 9f)
    const val LINES_CLOSE = 1.15f
    const val ROWS_FROM = 163f
    const val ROW_TIME = 38f
    const val ROW_ART = 33f
    private const val ROW_DEGREES = 30f

    /** The width of each of the two icons in a row of a card [cell] dp wide: three digits and their degree sign need the rest. */
    fun rowArt(cell: Float) = min(ROW_ART, (cell - 32f - ROW_TIME - ROW_DEGREES) / 2f)
    const val AXIS = 28f
    val HOURS = listOf(0, 4, 8, 12)

    /** Between icons that take [taken] of [room] px. */
    fun gap(room: Float, taken: Int, count: Int, density: Float): Float = min(11f * density, (room - taken) / max(1, count - 1))

    val Arrow = listOf(
        "....W...",
        "....WW..",
        "WWWWWWW.",
        "WWWWWWWW",
        "WWWWWWW.",
        "....WW..",
        "....W..."
    )
}
