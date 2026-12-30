package com.sleetweather.app.cards

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.sleetweather.app.R
import com.sleetweather.app.rememberAppStrings
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard

/**
 * Lets a screen reader move and resize the card this is on, without any dragging and without having to
 * begin to arrange them first. Put it on the card's title. What became of the card is said aloud.
 */
@Composable
internal fun Modifier.arrangedByActions(): Modifier {
    val item = LocalBoardCard.current?.takeIf { !it.isFixed } ?: return this
    val view = LocalView.current
    val strings = rememberAppStrings()
    val name = stringResource(item.card.nameRes())
    val up = stringResource(R.string.locations_move_up)
    val down = stringResource(R.string.locations_move_down)
    val sizes = CardSize.entries.associateWith { stringResource(it.nameRes()) }

    fun say(text: String): Boolean {
        // There is no element on the screen that this could be the state of
        @Suppress("DEPRECATION")
        view.announceForAccessibility(text)
        return true
    }
    fun move(by: Int): Boolean {
        val (place, count) = item.moveBy(by) ?: return false
        return say(strings.get(R.string.cards_spoken_place, name, place, count))
    }
    return semantics {
        customActions = buildList {
            add(CustomAccessibilityAction(up) { move(-1) })
            add(CustomAccessibilityAction(down) { move(1) })
            for (size in item.sizes) if (size != item.size) {
                val label = sizes.getValue(size)
                add(CustomAccessibilityAction(label) {
                    item.resizeTo(size)
                    say(strings.get(R.string.cards_spoken_size, name, label))
                })
            }
        }
    }
}

private fun CardSize.nameRes(): Int = when (this) {
    CardSize.SMALL -> R.string.cards_size_small
    CardSize.WIDE -> R.string.cards_size_wide
    CardSize.LARGE -> R.string.cards_size_large
    CardSize.TALL -> R.string.cards_size_tall
}

private fun PageCard.nameRes(): Int = when (this) {
    PageCard.HOURS -> R.string.hourly_title_pinned
    PageCard.DAYS -> R.string.ten_day_heading_cd
    PageCard.MAP -> R.string.dock_weather_map_cd
    PageCard.WAVES -> R.string.detail_metric_waves
    PageCard.AIR_QUALITY -> R.string.detail_metric_air_quality
    PageCard.FEELS_LIKE -> R.string.conditions_feels_like_caption
    PageCard.WIND -> R.string.detail_metric_wind
    PageCard.MOON -> R.string.detail_metric_moon
    PageCard.SUN -> R.string.detail_metric_sunrise
    PageCard.UV -> R.string.detail_metric_uv
    PageCard.AVERAGES -> R.string.detail_metric_averages
    PageCard.PRECIPITATION -> R.string.detail_metric_precipitation
    PageCard.VISIBILITY -> R.string.detail_metric_visibility
    PageCard.HUMIDITY -> R.string.detail_metric_humidity
    PageCard.PRESSURE -> R.string.detail_metric_pressure
    PageCard.WEAR -> R.string.card_wear
}
