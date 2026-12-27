package com.sparkweather.app.cards

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sparkweather.app.R
import com.sparkweather.app.detail.ChartSpec
import com.sparkweather.app.detail.hourTick
import com.sparkweather.core.model.CardSize
import java.time.Instant
import java.time.ZoneId

/**
 * What most cards show when they are larger: as wide as the page the next 24 hours beside the reading,
 * as a large card the [figures] there and the hours below, twice as wide.
 */
@Composable
internal fun hourFaces(
    hours: Lazy<NextHours>,
    chart: (NextHours) -> ChartSpec?,
    /** Whether all figures are of the next 24 hours, which is then written over them. */
    isAllOfNextHours: Boolean = true,
    figures: @Composable (NextHours) -> List<CardFigure>
): List<CardFace> = listOf(
    CardFace(CardSize.WIDE, FaceArea.BESIDE) {
        Column {
            FaceTitle(stringResource(R.string.precip_next_24h))
            Spacer(Modifier.height(6.dp))
            HourChart(hours, chart)
        }
    },
    CardFace(CardSize.LARGE, FaceArea.BESIDE) {
        CardFigures(figures(hours.value), stringResource(R.string.precip_next_24h).takeIf { isAllOfNextHours })
    },
    CardFace(CardSize.LARGE, FaceArea.BELOW) { HourChart(hours, chart) }
)

@Composable
private fun HourChart(hours: Lazy<NextHours>, chart: (NextHours) -> ChartSpec?) {
    val spec = remember(hours) { chart(hours.value) }
    if (spec != null) CardChart(spec) else NoChart(stringResource(R.string.note_not_saved))
}

@Composable
internal fun highest(value: String) = CardFigure(stringResource(R.string.card_figure_highest), value)

@Composable
internal fun lowest(value: String) = CardFigure(stringResource(R.string.card_figure_lowest), value)

@Composable
internal fun spanFigures(span: HourSpan?, text: (Float?) -> String): List<CardFigure> = listOf(
    highest(text(span?.high)),
    lowest(text(span?.low)),
    CardFigure(stringResource(R.string.card_averages_row_average), text(span?.mean))
)

/** The hour a time falls into: "3PM" or "15". */
internal fun hourLabel(epochSec: Long, zone: ZoneId, is24Hour: Boolean): String =
    hourTick(Instant.ofEpochSecond(epochSec).atZone(zone).hour, is24Hour)
