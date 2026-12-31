package com.sleetweather.app.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sleetweather.app.R
import com.sleetweather.app.detail.ChartFill
import com.sleetweather.app.detail.ChartLine
import com.sleetweather.app.detail.ChartMarker
import com.sleetweather.app.detail.ChartSign
import com.sleetweather.app.detail.ChartSpec
import com.sleetweather.app.detail.ChartTick
import com.sleetweather.app.detail.ChartTitle
import com.sleetweather.app.detail.ChartTop
import com.sleetweather.app.detail.DayHead
import com.sleetweather.app.detail.DetailCard
import com.sleetweather.app.detail.DetailColors
import com.sleetweather.app.detail.Footnote
import com.sleetweather.app.detail.Headline
import com.sleetweather.app.detail.HeadlineStyle
import com.sleetweather.app.detail.NO_VALUE
import com.sleetweather.app.detail.NothingToShow
import com.sleetweather.app.detail.PixelChart
import com.sleetweather.app.detail.PixelDivider
import com.sleetweather.app.detail.ScrubReadout
import com.sleetweather.app.detail.ScrubState
import com.sleetweather.app.detail.SectionTitle
import com.sleetweather.app.detail.SheetMargin
import com.sleetweather.app.detail.SheetText
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.detail.chartHeight
import com.sleetweather.app.detail.curveAt
import com.sleetweather.app.detail.finiteRange
import com.sleetweather.app.detail.hourTick
import com.sleetweather.app.detail.temperatureAxis
import com.sleetweather.app.detail.temperatureColor
import com.sleetweather.app.detail.turnsPagesOf
import com.sleetweather.app.detail.withAlpha
import com.sleetweather.app.detail.withSmallPeriodsAlone
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette
import kotlin.math.roundToInt

/**
 * The sheet behind the card "What to Wear": what is worn on the chosen day, when it changes, and why. All of
 * it is from the [plans][DressedDay.plan], today's being the very one the card shows. The clothes are the icons,
 * also for whoever has real cloth in the card.
 */
@Composable
internal fun WearScreen(days: List<DressedDay>, units: UnitFormat, is24Hour: Boolean) {
    val shown = remember(days) { days.filter { it.plan.top != null } }
    if (shown.isEmpty()) return NothingToShow(stringResource(R.string.wear_note_none))
    val pager = rememberPagerState { shown.size }
    val scrub = remember { ScrubState() }
    val plan = (shown.getOrNull(pager.currentPage) ?: return).plan
    // One scale for all days, so that a mild one looks mild beside a cold one
    val range = remember(shown, units) {
        finiteRange(*shown.map { day -> day.plan.feltValues(units) }.toTypedArray()) ?: (0f to 10f)
    }
    val strips = remember(shown) { if (shown.any { it.plan.besidesStretches().isNotEmpty() }) 2 else 1 }

    DayHead(shown.map { it.day }, pager, units.strings, centered = shown.size < FEW_DAYS)
    Column(Modifier.turnsPagesOf(pager)) {
        Advice(plan)
        Pieces(plan)
    }
    Spacer(Modifier.height(14.dp))
    ChartTitle(
        stringResource(R.string.wear_chart_title),
        subtitle = if (plan.isAhead) plan.window else stringResource(R.string.wear_chart_now),
        reading = if (!scrub.isActive) null else {
            { ScrubReadout(plan.readingAt(scrub.position, units), scrub, AxisWidth) }
        }
    )
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxWidth().height(chartHeight(PlotHeight, strips)),
        beyondViewportPageCount = 1,
        key = { shown.getOrNull(it)?.day?.date ?: it },
        verticalAlignment = Alignment.Top
    ) { page ->
        val each = shown.getOrNull(page)?.plan ?: return@HorizontalPager
        val spec = remember(each, units, range, strips, is24Hour) { each.dayChart(units, range, is24Hour, each.signs(strips)) }
        Box(Modifier.fillMaxWidth().padding(horizontal = SheetMargin)) {
            PixelChart(spec, scrub, plotHeight = PlotHeight, description = each.spokenHours(stringResource(R.string.time_now)))
        }
    }
    Reasons(plan, units)
    Footnote(stringResource(R.string.wear_footnote))
}

/** The headline and the sentence of the card. */
@Composable
private fun Advice(plan: WearPlan) {
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 11.dp, bottom = 12.dp)
            // The names below are read out one by one, with their hours
            .semantics(mergeDescendants = true) {}
    ) {
        Text(plan.headline, style = HeadlineStyle, maxLines = 1)
        Text(withSmallPeriodsAlone(plan.note), style = SheetText.body.copy(color = PixelWeatherPalette.TextPrimary))
    }
}

/** Every piece as its icon with its name, and its hours if it is not for all of them. */
@Composable
private fun Pieces(plan: WearPlan) {
    val pieces = remember(plan) { plan.pieces() }
    DetailCard(padding = 8.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = piecesInARow(pieces.size, maxWidth)
            val wide = maxWidth / columns
            Column {
                for (row in pieces.chunked(columns)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for (piece in row) Piece(piece, Modifier.width(wide))
                }
            }
        }
    }
}

/** Four are two and two, and what does not fill a row stands in its middle. */
internal fun piecesInARow(count: Int, room: Dp): Int {
    val most = (room / PieceWidth).toInt().coerceAtLeast(1)
    return if (count <= most) count else if (count == 4 && most == 3) 2 else most
}

@Composable
private fun Piece(piece: WearPiece, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 3.dp, vertical = 8.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Garment(piece.grid, WearArt.HERO_DOT_DP, 42.dp)
        Spacer(Modifier.height(5.dp))
        Text(piece.label, style = SheetText.note.copy(color = PixelWeatherPalette.TextPrimary), textAlign = TextAlign.Center)
        if (piece.time != null) Text(withSmallPeriodsAlone(piece.time), style = SheetText.note, textAlign = TextAlign.Center)
    }
}

/** One row for each thing that the advice comes from, with its value and what is worn for it. */
@Composable
private fun Reasons(plan: WearPlan, units: UnitFormat) {
    val reasons = remember(plan) { plan.reasons() }
    SectionTitle(stringResource(R.string.wear_why))
    DetailCard {
        reasons.forEachIndexed { i, reason ->
            if (i > 0) PixelDivider()
            Row(
                Modifier.fillMaxWidth().padding(vertical = 7.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelTinyIcon(reason.cause.icon, tint = DetailColors.Muted, modifier = Modifier.size(18.dp).clearAndSetSemantics { })
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(reason.cause.label), style = SheetText.row)
                    plan.names(reason.worn)?.let { Text(it, style = SheetText.note) }
                }
                Spacer(Modifier.width(10.dp))
                Text(plan.valueOf(reason.cause, units), style = SheetText.row)
            }
        }
    }
}

internal val WearCause.icon: String get() = when (this) {
    WearCause.FELT -> "thermo"
    WearCause.RAIN -> "drop"
    WearCause.SNOW -> "snow"
    WearCause.WIND -> "wind"
    WearCause.UV -> "uv"
}

internal val WearCause.label: Int get() = when (this) {
    WearCause.FELT -> R.string.wear_feels_like
    WearCause.RAIN -> R.string.precip_row_rain
    // Rain and snow, in mm of water
    WearCause.SNOW -> R.string.detail_metric_precipitation
    WearCause.WIND -> R.string.detail_metric_wind
    WearCause.UV -> R.string.detail_metric_uv
}

/** What the forecast has of [cause] in these hours: from the coldest to the warmest, all of the rain, or the most of wind and sun. */
internal fun WearPlan.valueOf(cause: WearCause, units: UnitFormat): String = when (cause) {
    WearCause.FELT -> range
    // The last hour is only the end of the one before it
    WearCause.RAIN, WearCause.SNOW -> units.precipAmount(hours.dropLast(1).sumOf { it.mm.toDouble() }.toFloat())
    WearCause.WIND -> units.speed(windiest)
    WearCause.UV -> uvPeak.roundToInt().toString()
}

private fun WearPlan.feltValues(units: UnitFormat) = FloatArray(hours.size) { i -> hours[i].feltC?.let(units::tempValue) ?: Float.NaN }

/** What it feels like under the finger, and what is worn in that hour. */
private fun WearPlan.readingAt(position: Float, units: UnitFormat): Headline {
    val hour = position.toInt().coerceIn(0, hours.lastIndex)
    val value = curveAt(feltValues(units), position)
    return Headline(
        value = if (value.isNaN()) NO_VALUE else "${value.roundToInt()}°",
        caption = wornAt(hour).orEmpty(),
        time = clock(hour)
    )
}

/** Every few hours in words, for whoever cannot see the chart. */
private fun WearPlan.spokenHours(now: String): String = WearArt.HOURS.filter { it < hours.size }.joinToString(" ") { "${spokenAt(it, now)}." }

/** The tops and what is needed besides, each over the chart from where it begins. */
private fun WearPlan.signs(strips: Int) = ChartTop.Signs(
    listOf(topStretches(), besidesStretches()).take(strips).map { all ->
        all.map { ChartSign(it.from.toFloat(), it.until.toFloat(), it.grid.trimmed().toImage(), WearArt.SIGN_DOT_DP) }
    }
)

/** What it feels like from the first hour to the last, under [top]. */
internal fun WearPlan.dayChart(units: UnitFormat, range: Pair<Float, Float>, is24Hour: Boolean, top: ChartTop?): ChartSpec {
    val felt = feltValues(units)
    val axis = temperatureAxis(range.first, range.second, units.useFahrenheit)
    val color = { value: Float -> temperatureColor(if (units.useFahrenheit) (value - 32f) * 5f / 9f else value) }
    val stops = IntArray(9) { withAlpha(color(axis.max + (axis.min - axis.max) * it / 8f), 0x73) }
    return ChartSpec(
        slots = (hours.size - 1).coerceAtLeast(1),
        min = axis.min,
        max = axis.max,
        lines = listOf(ChartLine(felt, color, fill = ChartFill(stops, absolute = true))),
        yTicks = axis.ticks { "${it.roundToInt()}°" },
        xTicks = (0 until hours.size - 1 step 3).map { ChartTick(it.toFloat(), hourTick(hourOf(it), is24Hour)) },
        top = top,
        // The present is where the chart of today begins
        markers = if (isAhead || felt[0].isNaN()) emptyList() else listOf(ChartMarker(0f, felt[0], color = color(felt[0]))),
        axisWidth = AxisWidth
    )
}

private val PlotHeight = 183.dp
private val AxisWidth = 34.dp

/** Room for the longest names of clothes on two lines. */
private val PieceWidth = 98.dp

/** As many days as the strip has room for in its middle on every phone. */
private const val FEW_DAYS = 6
