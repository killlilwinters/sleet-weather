package com.sleetweather.app.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sleetweather.app.R
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette

/**
 * Prominent plain-language explanation of background approximate location for "My Location" widgets,
 * shown inline in widget setup so the check mark is never blocked.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BackgroundLocationDisclosureCard(
    optionLabel: String,
    onContinue: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
    isForWallpaper: Boolean = false
) {
    DetailCard(padding = 16.dp, margin = 12.dp, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PixelTinyIcon(type = "nav", tint = DetailColors.Accent, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(R.string.widget_bg_location_title),
                style = SheetText.row,
                modifier = Modifier.semantics { heading() }
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(bodyOf(isForWallpaper)),
            style = SheetText.note.copy(color = PixelWeatherPalette.TextPrimary)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.widget_bg_location_option_hint, optionLabel),
            style = SheetText.note
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .pixelBackground(DetailColors.CardRaised, 14.dp)
                    .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onContinue)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.widget_bg_location_continue),
                    style = SheetText.row.copy(color = DetailColors.Accent)
                )
            }
            Box(
                modifier = Modifier
                    .pixelBackground(DetailColors.Sheet, 14.dp)
                    .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onDecline)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.widget_bg_location_decline),
                    style = SheetText.row.copy(color = DetailColors.Muted)
                )
            }
        }
    }
}

/**
 * Full-sheet version of the background location disclosure, built on [PageSheet] / [DetailSheetShell].
 * Used once on app open for existing My Location widgets, from Settings > Location, and when
 * choosing My Location down in widget setup.
 */
@Composable
internal fun BackgroundLocationSheet(
    visible: Boolean,
    optionLabel: String,
    pixelSizePx: Float,
    tintAmount: Float,
    onContinue: () -> Unit,
    onDecline: () -> Unit,
    isForWallpaper: Boolean = false
) {
    PageSheet(
        visible = visible,
        title = stringResource(R.string.widget_bg_location_title),
        pixelSizePx = pixelSizePx,
        tintAmount = tintAmount,
        isCovered = false,
        onDismiss = onDecline
    ) {
        item {
            DetailCard(margin = 12.dp) {
                Text(
                    text = stringResource(bodyOf(isForWallpaper)),
                    style = SheetText.body.copy(color = PixelWeatherPalette.TextPrimary)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.widget_bg_location_option_hint, optionLabel),
                    style = SheetText.note
                )
            }
        }
        item {
            Spacer(Modifier.height(18.dp))
            DetailCard(padding = 0.dp, margin = 12.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onContinue)
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.widget_bg_location_continue),
                        style = PixelTheme.typography.metricValue.copy(color = DetailColors.Accent)
                    )
                }
                RowRule()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onDecline)
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.widget_bg_location_decline),
                        style = PixelTheme.typography.metricValue.copy(color = DetailColors.Muted)
                    )
                }
            }
        }
        item {
            Footnote(stringResource(if (isForWallpaper) R.string.wallpaper_bg_location_decline_note else R.string.widget_bg_location_decline_note))
        }
    }
}

/** It has to name what the location is for: Android and its store ask for that. */
@StringRes
private fun bodyOf(isForWallpaper: Boolean): Int = if (isForWallpaper) R.string.wallpaper_bg_location_body else R.string.widget_bg_location_body
