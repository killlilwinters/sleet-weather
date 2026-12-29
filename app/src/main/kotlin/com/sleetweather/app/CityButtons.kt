package com.sleetweather.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sleetweather.app.map.MapOrigin
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.shaders.FreezableGlassCircleButton

/**
 * The glass buttons over a city's page. On a phone they are the dock: map, pages and list in a row. Beside
 * a narrow column of cards the two round ones stand in the strip, with the pages under the cards. A wide
 * window has only the button of its [sidebar]: the map is on its card, and the cities are in the sidebar.
 *
 * While the cards are arranged two of them are for that, see [DockIcons].
 */
@Composable
internal fun BoxScope.CityButtons(
    window: WindowLayout,
    sidebar: Sidebar,
    navigationBar: Dp,
    statusBar: Dp,
    locations: List<SavedLocation>,
    page: Int,
    /** False where there is nowhere to open the map on. */
    hasMap: Boolean,
    /** Whether the first page is the user's own place. */
    hasArrow: Boolean,
    cityName: String,
    frost: CityFrost?,
    scrub: PageScrub,
    mapOrigin: MapOrigin,
    isArranging: Boolean,
    /** Nothing to restore. */
    isStandard: Boolean,
    arranging: () -> Float,
    pinchProgress: () -> Float,
    onRestore: () -> Unit,
    onDone: () -> Unit,
    onMap: () -> Unit,
    onPages: () -> Unit,
    onList: () -> Unit
) {
    val restoreCd = stringResource(R.string.cards_restore_cd)
    val doneCd = stringResource(R.string.action_done)

    if (window.isWide) {
        val showCd = stringResource(R.string.sidebar_show_cd)
        val top = SidebarStyle.buttonTop(statusBar)
        FreezableGlassCircleButton(
            ice = frost?.of(FreezingButton.LIST),
            size = SidebarStyle.Button,
            onClick = { sidebar.goTo(open = true) },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = SidebarStyle.ButtonStart, top = top)
                // The sidebar comes over it, with a button of its own
                .graphicsLayer { alpha = (1f - 3f * sidebar.shown).coerceAtLeast(0f) }
                .then(if (sidebar.isOpen) Modifier.clearAndSetSemantics { } else Modifier.semantics { contentDescription = showCd })
        ) {
            PixelTinyIcon(type = "sidebar", modifier = Modifier.size(SidebarStyle.ButtonIcon))
        }
        if (isArranging) {
            FreezableGlassCircleButton(
                ice = frost?.of(FreezingButton.MAP),
                size = SidebarStyle.Button,
                onClick = onRestore,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = top, end = SidebarStyle.ButtonStart + SidebarStyle.Button + SidebarStyle.ButtonGap)
                    .graphicsLayer { alpha = arranging() }
                    .semantics {
                        contentDescription = restoreCd
                        if (isStandard) disabled()
                    }
            ) {
                DockIcons(usual = "restore", arranging = "restore", isFaint = isStandard) { 1f }
            }
            FreezableGlassCircleButton(
                ice = frost?.of(FreezingButton.PAGES),
                size = SidebarStyle.Button,
                onClick = onDone,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = top, end = SidebarStyle.ButtonStart)
                    .graphicsLayer { alpha = arranging() }
                    .semantics { contentDescription = doneCd }
            ) {
                PixelTinyIcon(type = "check", modifier = Modifier.size(SidebarStyle.ButtonIcon))
            }
        }
        return
    }

    val weatherMapCd = stringResource(R.string.dock_weather_map_cd)
    val pagesCd = stringResource(if (hasArrow) R.string.dock_pages_cd else R.string.dock_pages_no_location_cd, page + 1, locations.size, cityName)
    val yourCitiesCd = stringResource(R.string.dock_your_cities_cd)

    @Composable
    fun MapButton(modifier: Modifier) = FreezableGlassCircleButton(
        ice = frost?.of(FreezingButton.MAP),
        size = Dock.Height,
        onClick = { if (isArranging) onRestore() else if (hasMap) onMap() },
        modifier = mapOrigin.follow(Modifier)
            .then(modifier)
            .semantics {
                contentDescription = if (isArranging) restoreCd else weatherMapCd
                if (if (isArranging) isStandard else !hasMap) disabled()
            }
    ) {
        DockIcons(
            usual = "map",
            arranging = "restore",
            isFaint = isStandard,
            usualAlpha = if (hasMap) 1f else 0.4f,
            turned = arranging
        )
    }

    /** The middle one shows the pages, as on the iPhone. */
    @Composable
    fun PagesButton(modifier: Modifier) = FreezableGlassCircleButton(
        ice = frost?.of(FreezingButton.PAGES),
        size = Dock.Height,
        width = Dock.pagesWidth(locations, page),
        onClick = { if (!scrub.hasMoved && !isArranging) onPages() },
        modifier = modifier
            .graphicsLayer { alpha = 1f - arranging() }
            .then(if (isArranging) Modifier.clearAndSetSemantics { } else Modifier.scrubsPages(scrub).semantics { contentDescription = pagesCd })
    ) {
        // Under the finger the dots are ahead of the pages
        Dock.Pages(locations, (scrub.goal ?: page).coerceIn(0, locations.lastIndex.coerceAtLeast(0)))
    }

    @Composable
    fun ListButton(modifier: Modifier) = FreezableGlassCircleButton(
        ice = frost?.of(FreezingButton.LIST),
        size = Dock.Height,
        onClick = { if (isArranging) onDone() else onList() },
        modifier = modifier.semantics { contentDescription = if (isArranging) doneCd else yourCitiesCd }
    ) {
        DockIcons("list", "check", turned = arranging)
    }

    val stripEnd = window.stripButtonEnd
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .then(if (stripEnd == null) Modifier.padding(start = Dock.Side, end = Dock.Side) else Modifier)
            .padding(bottom = Dock.bottom(navigationBar))
            .graphicsLayer { alpha = (1f - pinchProgress() * 2.5f).coerceIn(0f, 1f) }
    ) {
        if (stripEnd == null) {
            Box(Modifier.fillMaxWidth().height(Dock.Height)) {
                MapButton(Modifier.align(Alignment.CenterStart))
                PagesButton(Modifier.align(Alignment.Center))
                ListButton(Modifier.align(Alignment.CenterEnd))
            }
        } else {
            Box(Modifier.fillMaxWidth().height(Dock.Height * 2 + StripGap)) {
                // Under the cards and in their middle
                Box(Modifier.align(Alignment.BottomStart).padding(start = window.page.start.dp).width(window.page.cardWidth.dp)) {
                    PagesButton(Modifier.align(Alignment.Center))
                }
                MapButton(Modifier.align(Alignment.TopEnd).padding(end = stripEnd))
                ListButton(Modifier.align(Alignment.BottomEnd).padding(end = stripEnd))
            }
        }
    }
}

/** Between two buttons one above the other: on the Duo their middles are 60 apart. */
private val StripGap = 12.dp
