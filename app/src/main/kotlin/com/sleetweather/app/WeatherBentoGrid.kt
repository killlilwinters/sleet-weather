package com.sleetweather.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sleetweather.app.cards.NextHours
import com.sleetweather.app.cards.arrangedByActions
import com.sleetweather.app.detail.DetailStore
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.wind.WindTree
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.DetailMetric
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.WindUnit

/** One of the cards that show a single measurement, in whatever size it has. */
@Composable
internal fun MetricPageCard(
    card: PageCard,
    snapshot: WeatherSnapshot,
    windUnit: WindUnit,
    units: UnitFormat,
    detailStore: DetailStore,
    isSouthernHemisphere: Boolean,
    onOpenDetail: (DetailMetric) -> Unit,
    /** Of the wind card, if it has one. */
    tree: WindTree? = null
) {
    fun opens(metric: DetailMetric) = Modifier.quietClickable { onOpenDetail(metric) }
    val metrics = snapshot.current
    val location = snapshot.location
    val is24Hour = rememberIs24Hour()
    // Only a larger card asks for them
    val hours = remember(snapshot, units, is24Hour) { lazy(LazyThreadSafetyMode.NONE) { NextHours(snapshot, units, is24Hour) } }
    when (card) {
        PageCard.AIR_QUALITY -> snapshot.airQuality?.let { AirQualityBentoCard(it, units, opens(DetailMetric.AIR_QUALITY)) } ?: Box(Modifier)
        PageCard.FEELS_LIKE -> FeelsLikeBentoCard(metrics, units, hours, opens(DetailMetric.CONDITIONS))
        PageCard.WIND -> WindBentoCard(metrics, windUnit, units, hours, opens(DetailMetric.WIND), tree)
        PageCard.MOON -> MoonPhaseBentoCard(snapshot.astronomy, location.timezoneId, isSouthernHemisphere, opens(DetailMetric.MOON))
        PageCard.SUN -> SunPathBentoCard(snapshot.astronomy, snapshot.sunEvents, location, opens(DetailMetric.SUN))
        PageCard.UV -> UvIndexBentoCard(
            metrics = metrics,
            tomorrow = snapshot.daily.getOrNull(1)?.uvMax,
            zone = zoneOf(location.timezoneId),
            hours = hours,
            modifier = opens(DetailMetric.UV)
        )
        PageCard.AVERAGES -> AveragesBentoCard(
            normals = detailStore.todaysNormals(snapshot.location),
            todayHighC = metrics.highC?.toFloat()?.takeIf { snapshot.fetchedAtEpochMs > 0L },
            units = units,
            hours = hours,
            loading = detailStore.isLoadingClimate(snapshot.location),
            onShown = { detailStore.requestClimate(snapshot.location) },
            refreshKey = remember(snapshot) { snapshot.location to snapshot.fetchedAtEpochMs },
            modifier = opens(DetailMetric.AVERAGES)
        )
        PageCard.PRECIPITATION -> PrecipitationBentoCard(
            todayMm = snapshot.daily.getOrNull(0)?.amountMm,
            tomorrowMm = snapshot.daily.getOrNull(1)?.amountMm,
            lastMm = metrics.precip24hMm,
            todaysChancePct = snapshot.daily.getOrNull(0)?.precipChancePct,
            units = units,
            hours = hours,
            modifier = opens(DetailMetric.PRECIPITATION)
        )
        PageCard.VISIBILITY -> VisibilityBentoCard(metrics, units, hours, opens(DetailMetric.VISIBILITY))
        PageCard.HUMIDITY -> HumidityBentoCard(metrics, units, hours, opens(DetailMetric.HUMIDITY))
        PageCard.PRESSURE -> PressureBentoCard(metrics, units, hours, opens(DetailMetric.PRESSURE))
        PageCard.HOURS, PageCard.DAYS, PageCard.MAP, PageCard.WAVES, PageCard.WEAR -> Unit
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
                modifier = Modifier.semantics { heading() }.arrangedByActions()
            )
        }
    }
}
