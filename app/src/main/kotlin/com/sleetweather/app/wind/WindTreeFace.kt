package com.sleetweather.app.wind

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sleetweather.app.LocalWindowLayout
import com.sleetweather.app.MetricText
import com.sleetweather.app.R
import com.sleetweather.app.WindCompass
import com.sleetweather.app.WindowLayout
import com.sleetweather.app.cards.BoardCard
import com.sleetweather.app.cards.CardFaces
import com.sleetweather.app.cards.NextHours
import com.sleetweather.app.cards.ruledAbove
import com.sleetweather.app.detail.ChartGlyphs
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.detail.hourTick
import com.sleetweather.app.detail.withSmallPeriod
import com.sleetweather.app.fittedTo
import com.sleetweather.app.zoneOf
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.TreeInCard
import com.sleetweather.core.shaders.TreePlace
import com.sleetweather.core.shaders.TreeWeather
import java.time.Instant
import kotlin.math.roundToInt

/** What the large wind card shows beside its compass if it has a tree. */
internal class WindTree(
    val weather: TreeWeather,
    val scene: WeatherSceneState,
    val snapshot: WeatherSnapshot,
    val is24Hour: Boolean,
    /** See [LabTree.sent]. */
    val gusts: Int = 0
)

/** Where everything is on the large card, in dp. Measures are of the approved picture, whose card is 352.7 dp wide. */
internal object WindTreeStyle {
    private const val APPROVED = 352.7f
    const val SIDE = 16f

    /** From the lower edge up to the line above the hours, and to the foot of the trunk. */
    const val HOURS = 48.7f
    private const val FOOT = 65.7f
    const val HOUR_TIME = 16f
    const val HOUR_FIGURE = 35.5f

    /** From the lower edge of the small card down to the base lines of what is below it. */
    const val HEADING = 23.7f
    const val FIGURES = 41.7f
    const val FIGURE_EACH = 37f
    const val VALUE = 16f

    /** For those words, or they would run into the crown. */
    const val WORDS = 116f
    val STRIP = listOf(0, 4, 8, 12, 16, 20)

    /**
     * On a card [card] wide with squares of [cell]. The compass, the line of the gusts, which is [gusts] long,
     * and the [heading] below stand before the crown.
     */
    fun place(card: Float, cell: Float, gusts: Float, heading: Float): TreePlace {
        val size = card / APPROVED
        val middle = cell / 2
        val high = cell * (1f - WindCompass.CENTRE_ABOVE_BOTTOM)
        val round = cell * (WindCompass.OUTER + 0.03f)
        return TreePlace(
            side = card, cornerRadius = 28f, footX = 238f * size, footY = card - FOOT, scale = 11f * size,
            words = listOf(
                middle - round, high - round, middle + round, high + round,
                SIDE, cell - 25f, SIDE + gusts, cell - 11f,
                SIDE, cell + HEADING - 10f, SIDE + heading, cell + FIGURES + VALUE + 2f
            ),
            // The hours, from their line to the edges of the card
            beside = listOf(0f, card - HOURS, card, card)
        )
    }
}

/** The tree itself, to lie on the glass behind all words. It comes and goes with the size it belongs to. */
@Composable
internal fun BoxScope.TreeBehind(tree: WindTree, gustLine: String, item: BoardCard) {
    val card = LocalWindowLayout.current.page.cardWidth
    val cell = (card - WindowLayout.GAP) / 2
    val room = cell - 2 * WindTreeStyle.SIDE
    val gusts = widthOf(gustLine, MetricText.note).coerceAtMost(room)
    val heading = widthOf(stringResource(R.string.precip_next_24h), headingStyle()).coerceAtMost(WindTreeStyle.WORDS)
    TreeInCard(
        weather = tree.weather,
        scene = tree.scene,
        place = WindTreeStyle.place(card, cell, gusts, heading),
        gusts = tree.gusts,
        modifier = Modifier.matchParentSize().graphicsLayer {
            alpha = CardFaces.shown(CardSize.LARGE, item.wideness, item.tallness)
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    )
}

@Composable
private fun widthOf(text: String, style: TextStyle): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, density) { measurer.measure(text, style, maxLines = 1, softWrap = false).size.width / density.density }
}

@Composable
private fun headingStyle() = PixelTheme.typography.cardHeader.copy(fontSize = 11.sp)

/** The figures below the compass and six hours along the foot. The compass itself is the small card's. */
@Composable
internal fun WindTreeWords(tree: WindTree, next: NextHours, units: UnitFormat, item: BoardCard) {
    val cell = (LocalWindowLayout.current.page.cardWidth - WindowLayout.GAP) / 2
    Box(with(CardFaces) { Modifier.fillMaxSize().shownOn(item, CardSize.LARGE) }) {
        val heading = stringResource(R.string.precip_next_24h)
        WordAt(heading, headingStyle(), cell + WindTreeStyle.HEADING)
        val figures = listOf(
            stringResource(R.string.card_figure_highest) to units.speed(next.wind?.high),
            stringResource(R.string.card_figure_gust) to units.speed(next.gusts?.high)
        )
        figures.forEachIndexed { i, (name, value) ->
            val base = WindTreeStyle.FIGURES + i * WindTreeStyle.FIGURE_EACH
            // No higher than its two lines, as this is what a screen reader puts its frame around
            Box(Modifier.padding(top = (cell + base - WindTreeStyle.VALUE).dp).semantics(mergeDescendants = true) {}) {
                WordAt(name, MetricText.note.copy(fontSize = 12.5.sp, color = PixelWeatherPalette.TextMuted), WindTreeStyle.VALUE)
                WordAt(value, MetricText.note, 2 * WindTreeStyle.VALUE)
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = WindTreeStyle.SIDE.dp).height(WindTreeStyle.HOURS.dp).ruledAbove()
        ) {
            for (hour in WindTreeStyle.STRIP) HourAt(tree, hour, units, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Its base line [at] dp below the upper edge of what it is in. */
@Composable
private fun WordAt(text: String, style: TextStyle, at: Float) = Text(
    text,
    style = style.fittedTo(text, WindTreeStyle.WORDS.dp),
    maxLines = 1,
    softWrap = false,
    modifier = Modifier.padding(start = WindTreeStyle.SIDE.dp).paddingFromBaseline(top = at.dp)
)

@Composable
private fun HourAt(tree: WindTree, hour: Int, units: UnitFormat, modifier: Modifier) {
    val item = tree.snapshot.hourly.getOrNull(hour) ?: return Spacer(modifier)
    Box(modifier.semantics(mergeDescendants = true) {}, contentAlignment = Alignment.TopCenter) {
        Text(
            withSmallPeriod(if (hour == 0) stringResource(R.string.time_now) else tree.clock(item)),
            style = MetricText.note.copy(fontSize = 12.sp, color = PixelWeatherPalette.TextMuted),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.paddingFromBaseline(top = WindTreeStyle.HOUR_TIME.dp)
        )
        Row(Modifier.paddingFromBaseline(top = WindTreeStyle.HOUR_FIGURE.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val from = if (hour == 0) tree.snapshot.current.windDirDeg else item.windDirDeg
            if (from != null) Arrow(from, Modifier.align(Alignment.CenterVertically))
            Text(units.speedNumber(tree.speedAt(hour, item)), style = MetricText.note, maxLines = 1, softWrap = false)
        }
    }
}

/** The first hour is the reading that the compass shows. */
private fun WindTree.speedAt(hour: Int, item: HourlyForecastItem): Float? =
    if (hour == 0) snapshot.current.windSpeedMs else item.windExactMs ?: item.windMs.toFloat()

/** Nothing for hours without a time, as in samples. */
private fun WindTree.clock(item: HourlyForecastItem): String =
    if (item.epochSec <= 0L) "" else hourTick(Instant.ofEpochSecond(item.epochSec).atZone(zoneOf(snapshot.location.timezoneId)).hour, is24Hour)

private val ARROW = 10.dp

/** One of eight ways, chunkier than over a chart, as it stands beside a large figure. */
@Composable
private fun Arrow(fromDeg: Float, modifier: Modifier) {
    val eighth = ChartGlyphs.eighth(fromDeg)
    val cells = remember(eighth) { WindArrow.cells(eighth) }
    val color = PixelWeatherPalette.TextPrimary
    Spacer(
        modifier.size(ARROW).offset(y = (-0.5).dp).drawBehind {
            val dot = (size.width / WindArrow.SIZE).roundToInt().coerceAtLeast(1).toFloat()
            for ((x, y) in cells) drawRect(
                color,
                Offset(((size.width - WindArrow.SIZE * dot) / 2).roundToInt() + x * dot, ((size.height - WindArrow.SIZE * dot) / 2).roundToInt() + y * dot),
                Size(dot, dot)
            )
        }
    )
}

internal object WindArrow {
    const val SIZE = 7
    private val UP = listOf("...#...", "..###..", ".#####.", "...#...", "...#...", "...#...", "...#...")
    private val UP_RIGHT = listOf(".......", "..#####", "....###", "...####", "..###.#", ".###..#", "..#....")

    /** The dots of an arrow that points away from where the wind comes from, which is an [eighth] of the way round from north. */
    fun cells(eighth: Int): List<Pair<Int, Int>> {
        val to = (eighth + 4) % 8
        var rows = if (to % 2 == 0) UP else UP_RIGHT
        repeat(to / 2) { rows = rows.indices.map { r -> rows.indices.map { c -> rows[rows.size - 1 - c][r] }.joinToString("") } }
        return rows.flatMapIndexed { y, row -> row.indices.filter { row[it] == '#' }.map { it to y } }
    }
}
