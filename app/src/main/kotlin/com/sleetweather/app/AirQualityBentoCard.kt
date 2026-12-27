package com.sleetweather.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sleetweather.app.cards.BoardCard
import com.sleetweather.app.cards.CardCorner
import com.sleetweather.app.cards.CardFace
import com.sleetweather.app.cards.CardFaces
import com.sleetweather.app.cards.FaceArea
import com.sleetweather.app.cards.FaceTitle
import com.sleetweather.app.cards.LocalBoardCard
import com.sleetweather.app.cards.SquareCardColumn
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.detail.aqiAdviceRes
import com.sleetweather.app.detail.aqiColor
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.AirQualityInfo
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.shaders.PinnedCardColumn
import com.sleetweather.core.shaders.PixelLiquidGlassCard
import kotlin.math.roundToInt

/**
 * As wide as the page this card has a form and a height of its own. On its way to another size the two
 * forms fade into each other with their titles on one spot.
 */
@Composable
internal fun AirQualityBentoCard(aqi: AirQualityInfo, units: UnitFormat, modifier: Modifier = Modifier) {
    val item = LocalBoardCard.current
    val isWide = item == null || CardSize.WIDE in item.faces
    val isSquare = item != null && (item.faces.size > 1 || !isWide)
    PixelLiquidGlassCard(cornerRadius = (if (isSquare && !isWide) CardCorner.SQUARE else CardCorner.WIDE).dp, modifier = modifier.fillMaxWidth()) {
        if (isSquare) {
            Box(Modifier.fillMaxSize().formOf(item, isWide = false)) { SquareAirQuality(aqi, units) }
        }
        if (isWide) {
            WideAirQuality(aqi, units, if (isSquare) Modifier.formOf(item, isWide = true).asHighAsItIs(item) else Modifier)
        }
    }
}

private object AqiStyle {
    /** Where the title stands on the wide card and on a square one. */
    val WideSide = 18.dp
    val WideTop = 16.dp
}

/** How much of the wide form there is, from 0 to 1. */
private fun wideForm(item: BoardCard): Float = CardFaces.shown(CardSize.WIDE, item.wideness, item.tallness)

/** Fades one of the two forms and moves it, so that the title of both is on the way from one place to the other. */
private fun Modifier.formOf(item: BoardCard?, isWide: Boolean): Modifier = if (item == null) this else graphicsLayer {
    val wide = wideForm(item)
    // The one below stays until the other covers it, or both would be faint half way
    alpha = if (isWide) wide else CardFaces.rise(1f - wide, 0f, 0.6f)
    val away = if (isWide) wide - 1f else wide
    translationX = (AqiStyle.WideSide - MetricCardStyle.Side).toPx() * away
    translationY = (AqiStyle.WideTop - MetricCardStyle.Top).toPx() * away
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** Lays the wide form out as wide as the page while the card has another size, and says how high it is. */
private fun Modifier.asHighAsItIs(item: BoardCard?): Modifier = if (item == null) this else layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints(minWidth = item.fullPx, maxWidth = item.fullPx))
    item.hasOwnHeight(placeable.height)
    layout(constraints.maxWidth, if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height) { placeable.place(0, 0) }
}

@Composable
private fun WideAirQuality(aqi: AirQualityInfo, units: UnitFormat, modifier: Modifier) {
    val typo = PixelTheme.typography
    val category = stringResource(aqiCategoryRes(aqi.europeanAqi, hazardousTop = true))
    val detail = stringResource(
        when {
            aqi.europeanAqi <= 20 -> R.string.card_aqi_detail_good
            aqi.europeanAqi <= 40 -> R.string.card_aqi_detail_fair
            aqi.europeanAqi <= 60 -> R.string.card_aqi_detail_moderate
            else -> R.string.card_aqi_detail_poor
        }
    )
    PinnedCardColumn(
        header = { BentoHeader(iconType = "aqi", title = stringResource(R.string.card_air_quality_title)) },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AqiStyle.WideSide, vertical = AqiStyle.WideTop)
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${aqi.europeanAqi} · $category",
            style = typo.metricValueLarge.copy(fontSize = 24.sp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = detail, style = MetricText.note)
        Spacer(modifier = Modifier.height(12.dp))
        SpectrumBar(fraction = aqi.europeanAqi / 100f, colors = AqiGradientColors)
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = particles(aqi, units), style = typo.caption.copy(color = PixelWeatherPalette.TextSecondary))
            Text(
                text = stringResource(R.string.card_aqi_us, aqi.usAqi),
                style = typo.caption.copy(color = PixelWeatherPalette.TextMuted)
            )
        }
    }
}

@Composable
private fun particles(aqi: AirQualityInfo, units: UnitFormat): String =
    stringResource(R.string.card_aqi_particles, units.decimals(aqi.pm25, 1), units.decimals(aqi.pm10, 1), units.ugM3Label)

@Composable
private fun SquareAirQuality(aqi: AirQualityInfo, units: UnitFormat) {
    val faces = listOf(
        CardFace(CardSize.LARGE, FaceArea.BESIDE) {
            Column {
                FaceTitle(stringResource(R.string.aqi_health_advice_title).uppercase(units.locale))
                Spacer(Modifier.height(10.dp))
                Text(stringResource(aqiAdviceRes(aqi.europeanAqi)), style = MetricText.note, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.card_aqi_us, aqi.usAqi), style = MetricText.note.copy(color = PixelWeatherPalette.TextMuted), maxLines = 1)
            }
        },
        CardFace(CardSize.LARGE, FaceArea.BELOW) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                for (pollutant in Pollutant.entries) PollutantRow(pollutant, pollutant.of(aqi), units)
            }
        }
    )
    SquareCardColumn(
        padding = MetricCardStyle.Padding,
        headerPadding = MetricCardStyle.FoldedPadding,
        faces = faces,
        header = {
            Box(Modifier.padding(PaddingValues(horizontal = MetricCardStyle.Side))) {
                BentoHeader(iconType = "aqi", title = stringResource(R.string.card_air_quality_title))
            }
        }
    ) {
        CardNumber("${aqi.europeanAqi}")
        val category = stringResource(aqiCategoryRes(aqi.europeanAqi, hazardousTop = true))
        BoxWithConstraints(MetricCardStyle.Inset) {
            Text(category, style = MetricText.second.fittedTo(category, maxWidth), maxLines = 1, softWrap = false, modifier = Modifier.snug(MetricText.second))
        }
        Spacer(Modifier.height(MetricCardStyle.gap(10.dp)))
        SpectrumBar(fraction = aqi.europeanAqi / 100f, colors = AqiGradientColors, modifier = MetricCardStyle.Inset)
        Spacer(Modifier.weight(1f))
        CardNote(particles(aqi, units))
    }
}

/**
 * The upper limits, in µg/m³, of the five levels from good to very poor in the European Air Quality
 * Index, for each of what it is made of.
 */
internal enum class Pollutant(private val limits: FloatArray) {
    PM25(floatArrayOf(10f, 20f, 25f, 50f, 75f)),
    PM10(floatArrayOf(20f, 40f, 50f, 100f, 150f)),
    NO2(floatArrayOf(40f, 90f, 120f, 230f, 340f)),
    O3(floatArrayOf(50f, 100f, 130f, 240f, 380f));

    fun of(aqi: AirQualityInfo): Float = when (this) {
        PM25 -> aqi.pm25
        PM10 -> aqi.pm10
        NO2 -> aqi.no2
        O3 -> aqi.o3
    }

    /** What an amount counts for in the index: 20 for every level, and even steps in between. */
    fun index(amount: Float): Float {
        var from = 0f
        limits.forEachIndexed { level, limit ->
            if (amount <= limit) return (level + (amount - from) / (limit - from)) * 20f
            from = limit
        }
        return 100f
    }
}

private fun Pollutant.nameRes(): Int = when (this) {
    Pollutant.PM25 -> R.string.aqi_pm25
    Pollutant.PM10 -> R.string.aqi_pm10
    Pollutant.NO2 -> R.string.aqi_no2
    Pollutant.O3 -> R.string.aqi_o3
}

/** A pollutant with its amount, over a bar as long as its share of the index and in the colour of its level. */
@Composable
private fun PollutantRow(pollutant: Pollutant, amount: Float, units: UnitFormat) {
    val index = pollutant.index(amount)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(pollutant.nameRes()), style = MetricText.note.copy(color = PixelWeatherPalette.TextFaint), maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).snug(MetricText.note)
            )
            Text("${units.decimals(amount, 1)} ${units.ugM3Label}", style = MetricText.note, maxLines = 1, modifier = Modifier.snug(MetricText.note))
        }
        Spacer(Modifier.height(4.dp))
        CellPicture(Modifier.fillMaxWidth().height(5.dp), index) {
            bar(0, 0, width, height, height / 2, ForecastChartStyle.NIGHT)
            val filled = (index / 100f * width).roundToInt().coerceIn(height, width)
            bar(0, 0, filled, height, height / 2, aqiColor(index))
        }
    }
}

internal val AqiGradientColors = listOf(
    Color(0xFF4CE07A),
    Color(0xFFFFE055),
    Color(0xFFFF9640),
    Color(0xFFE84A5F),
    Color(0xFF9A55E8)
)
