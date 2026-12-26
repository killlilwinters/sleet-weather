package com.sparkweather.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparkweather.app.cards.CardChart
import com.sparkweather.app.cards.CardFace
import com.sparkweather.app.cards.CardFigure
import com.sparkweather.app.cards.CardFigures
import com.sparkweather.app.cards.FaceArea
import com.sparkweather.app.cards.FaceTitle
import com.sparkweather.app.cards.NextHours
import com.sparkweather.app.cards.NoChart
import com.sparkweather.app.detail.NO_VALUE
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.core.designsystem.PixelTheme
import com.sparkweather.core.designsystem.PixelWeatherPalette
import com.sparkweather.core.model.CardSize
import com.sparkweather.core.model.ClimateNormals
import kotlin.math.abs

/**
 * How today's high compares with the usual one for the date.
 *
 * [onShown] is called once the card is actually scrolled into view, and again when [refreshKey]
 * changes: the history behind it is too expensive to download for a card nobody looks at.
 */
@Composable
internal fun AveragesBentoCard(
    normals: ClimateNormals?,
    todayHighC: Float?,
    units: UnitFormat,
    hours: Lazy<NextHours>,
    loading: Boolean,
    onShown: () -> Unit,
    refreshKey: Any,
    modifier: Modifier = Modifier
) {
    var seen by remember { mutableStateOf(false) }
    if (seen) LaunchedEffect(refreshKey) { onShown() }

    val delta = if (normals != null && todayHighC != null) units.tempDifference(todayHighC, normals.avgHighC) else null

    val visibility = modifier.onGloballyPositioned {
        // Zero while scrolled out of sight or on a neighbouring city's page
        val bounds = it.boundsInWindow()
        if (!seen && bounds.width > 0f && bounds.height > 0f) seen = true
    }
    val sentence = MetricText.note.copy(lineHeight = 20.sp)
    MetricCard(
        icon = "chart",
        title = stringResource(R.string.card_averages_title),
        modifier = visibility,
        faces = averageFaces(normals, hours, units, loading)
    ) {
        CardNumber(
            when {
                delta == null -> NO_VALUE
                delta > 0 -> "+$delta°"
                delta < 0 -> "−${abs(delta)}°"
                else -> "0°"
            }
        )
        Text(
            text = stringResource(
                when {
                    delta == null -> if (loading) R.string.card_averages_loading else R.string.card_averages_none
                    delta > 0 -> R.string.card_averages_above
                    delta < 0 -> R.string.card_averages_below
                    else -> R.string.card_averages_same
                }
            ),
            style = sentence,
            maxLines = 2,
            modifier = MetricCardStyle.Inset.snug(sentence)
        )
        Spacer(modifier = Modifier.weight(1f))
        AverageRow(stringResource(R.string.today), units.temp(todayHighC))
        AverageRow(stringResource(R.string.card_averages_row_average), units.temp(normals?.avgHighC))
    }
}

@Composable
private fun AverageRow(label: String, high: String) {
    Row(modifier = MetricCardStyle.Inset.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MetricText.note.copy(color = PixelWeatherPalette.TextFaint),
            maxLines = 1,
            modifier = Modifier.weight(1f).snug(MetricText.note)
        )
        Text(
            text = stringResource(R.string.card_averages_high, high),
            style = MetricText.note,
            maxLines = 1,
            modifier = Modifier.snug(MetricText.note)
        )
    }
}

/** The hours to come over the range that is normal for them, and on a large card how wet the last 30 days were. */
@Composable
private fun averageFaces(normals: ClimateNormals?, hours: Lazy<NextHours>, units: UnitFormat, loading: Boolean): List<CardFace> {
    val chart: @Composable () -> Unit = {
        val spec = remember(normals, hours) { normals?.let(hours.value::normalChart) }
        if (spec != null) {
            CardChart(spec)
        } else {
            NoChart(stringResource(if (loading) R.string.card_averages_loading else R.string.card_averages_none))
        }
    }
    return listOf(
        CardFace(CardSize.WIDE, FaceArea.BESIDE) {
            Column {
                FaceTitle(stringResource(R.string.precip_next_24h))
                Spacer(Modifier.height(6.dp))
                chart()
            }
        },
        CardFace(CardSize.LARGE, FaceArea.BESIDE) {
            CardFigures(
                listOf(
                    CardFigure(stringResource(R.string.averages_legend_last_30), units.precipAmount(normals?.last30DaysMm?.lastOrNull())),
                    CardFigure(stringResource(R.string.averages_legend_average), units.precipAmount(normals?.average30DaysMm?.lastOrNull()))
                ),
                stringResource(R.string.card_precip_title)
            )
        },
        CardFace(CardSize.LARGE, FaceArea.BELOW) {
            Column {
                Box(Modifier.weight(1f)) { chart() }
                if (normals != null) {
                    val legend = stringResource(
                        R.string.averages_legend_normal_range, units.temp(normals.normalLowC), units.temp(normals.normalHighC)
                    )
                    Text(legend, style = PixelTheme.typography.caption, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    )
}
