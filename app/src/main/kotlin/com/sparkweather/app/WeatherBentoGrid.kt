package com.sparkweather.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparkweather.app.detail.DetailStore
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.core.designsystem.PixelTheme
import com.sparkweather.core.designsystem.PixelTinyIcon
import com.sparkweather.core.designsystem.PixelWeatherPalette
import com.sparkweather.core.model.AirQualityInfo
import com.sparkweather.core.model.DetailMetric
import com.sparkweather.core.model.PageCard
import com.sparkweather.core.model.WeatherSnapshot
import com.sparkweather.core.model.WindUnit
import com.sparkweather.core.shaders.PinnedCardColumn
import com.sparkweather.core.shaders.PixelLiquidGlassCard

/** One of the cards that show a single measurement, in whatever size it has. */
@Composable
internal fun MetricPageCard(
    card: PageCard,
    snapshot: WeatherSnapshot,
    windUnit: WindUnit,
    units: UnitFormat,
    detailStore: DetailStore,
    isSouthernHemisphere: Boolean,
    onOpenDetail: (DetailMetric) -> Unit
) {
    fun opens(metric: DetailMetric) = Modifier.quietClickable { onOpenDetail(metric) }
    val metrics = snapshot.current
    val zone = snapshot.location.timezoneId
    when (card) {
        PageCard.AIR_QUALITY -> snapshot.airQuality?.let { AirQualityBentoCard(it, units, opens(DetailMetric.AIR_QUALITY)) } ?: Box(Modifier)
        PageCard.FEELS_LIKE -> FeelsLikeBentoCard(metrics, units, opens(DetailMetric.CONDITIONS))
        PageCard.WIND -> WindBentoCard(metrics, windUnit, opens(DetailMetric.WIND))
        PageCard.MOON -> MoonPhaseBentoCard(snapshot.astronomy, zone, isSouthernHemisphere, opens(DetailMetric.MOON))
        PageCard.SUN -> SunPathBentoCard(snapshot.astronomy, snapshot.sunEvents, zone, opens(DetailMetric.SUN))
        PageCard.UV -> UvIndexBentoCard(metrics, opens(DetailMetric.UV))
        PageCard.AVERAGES -> AveragesBentoCard(
            normals = detailStore.todaysNormals(snapshot.location),
            todayHighC = metrics.highC?.toFloat()?.takeIf { snapshot.fetchedAtEpochMs > 0L },
            units = units,
            loading = detailStore.isLoadingClimate(snapshot.location),
            onShown = { detailStore.requestClimate(snapshot.location) },
            refreshKey = remember(snapshot) { snapshot.location to snapshot.fetchedAtEpochMs },
            modifier = opens(DetailMetric.AVERAGES)
        )
        PageCard.PRECIPITATION -> PrecipitationBentoCard(
            todayMm = snapshot.daily.getOrNull(0)?.amountMm,
            tomorrowMm = snapshot.daily.getOrNull(1)?.amountMm,
            units = units,
            modifier = opens(DetailMetric.PRECIPITATION)
        )
        PageCard.VISIBILITY -> VisibilityBentoCard(metrics, units, opens(DetailMetric.VISIBILITY))
        PageCard.HUMIDITY -> HumidityBentoCard(metrics, units, opens(DetailMetric.HUMIDITY))
        PageCard.PRESSURE -> PressureBentoCard(metrics, units, opens(DetailMetric.PRESSURE))
        PageCard.HOURS, PageCard.DAYS, PageCard.MAP, PageCard.WAVES -> Unit
    }
}

/** Clickable without a ripple, which would cut across the pixel-art glass. */
internal fun Modifier.quietClickable(onClick: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = null, onClick = onClick)

@Composable
internal fun BentoHeader(iconType: String, title: String) {
    val style = PixelTheme.typography.cardHeader
    BoxWithConstraints {
        val room = maxWidth - 20.dp
        Row(verticalAlignment = Alignment.CenterVertically) {
            PixelTinyIcon(type = iconType, tint = PixelWeatherPalette.TextFaint, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                style = style.fittedTo(title, room),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.semantics { heading() }
            )
        }
    }
}

@Composable
private fun AirQualityBentoCard(aqi: AirQualityInfo, units: UnitFormat, modifier: Modifier = Modifier) {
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

    PixelLiquidGlassCard(
        cornerRadius = 30.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        PinnedCardColumn(
            header = { BentoHeader(iconType = "aqi", title = stringResource(R.string.card_air_quality_title)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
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
                Text(
                    text = stringResource(
                        R.string.card_aqi_particles,
                        units.decimals(aqi.pm25, 1),
                        units.decimals(aqi.pm10, 1),
                        units.ugM3Label
                    ),
                    style = typo.caption.copy(color = PixelWeatherPalette.TextSecondary)
                )
                Text(
                    text = stringResource(R.string.card_aqi_us, aqi.usAqi),
                    style = typo.caption.copy(color = PixelWeatherPalette.TextMuted)
                )
            }
        }
    }
}

private val AqiGradientColors = listOf(
    Color(0xFF4CE07A),
    Color(0xFFFFE055),
    Color(0xFFFF9640),
    Color(0xFFE84A5F),
    Color(0xFF9A55E8)
)
