package com.sleetweather.app

import com.sleetweather.core.shaders.SkyRoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * What the app looks like in a window of any size. Only the size decides, never the device or its
 * hinge: a folded phone, half of a split screen and a small tablet with the same room look the same.
 * Everything that depends on it asks here, and nowhere else is a width compared with a number.
 */

/** The three forms of the app. */
internal enum class WindowKind {
    /** One column of cards from side to side and the dock below it. */
    PHONE,

    /** Not wide, but short, as the outer screen of a phone that is folded across: the dock's buttons stand beside the cards. */
    PASSPORT,

    /** Room for lanes of cards, and for the cities beside them. */
    WIDE
}

/** Where the cards of a page lie in its width. All in dp. */
internal data class PageRoom(
    /** Squares side by side. */
    val columns: Int,
    val start: Float,
    val end: Float,
    /** The side of a square card. */
    val cell: Float,
    /** The first card begins at this share of the window's height. */
    val cardTop: Float
) {
    /** A card two squares wide, which is as wide as a phone's page. */
    val cardWidth: Float get() = 2 * cell + WindowLayout.GAP

    /** The window's width on a phone whose cards are as wide as here. Whatever is fitted to phones goes by it. */
    val phoneWidth: Float get() = cardWidth + 2 * WindowLayout.PHONE_SIDE
}

internal data class WindowLayout(
    val kind: WindowKind,
    val width: Float,
    val height: Float,
    /** How wide the sidebar is when it is open, 0 where there is none. */
    val sidebar: Float,
    val isSidebarOpen: Boolean,
    val page: PageRoom,
    /** Null where a sheet reaches from side to side. */
    val sheetWidth: Float?
) {
    val isWide: Boolean get() = kind == WindowKind.WIDE

    /**
     * From the left end of the cards on a [page] to the middle of the gap between its lanes, null where
     * there is one lane. The left one is a square narrower where there are three.
     */
    fun laneGap(page: PageRoom): Float? = when (page.columns) {
        2 -> null
        else -> (page.columns - 2) * (page.cell + GAP) - GAP / 2
    }

    /** The page of a city that lies on a sheet, see [CityPreview]. */
    val sheetPage: PageRoom get() = sheetWidth?.let(::page) ?: page

    /** Where the page stands in the window's sky, with [pushed] of its width taken by the sidebar. */
    fun skyRoom(pushed: Float = 0f): SkyRoom {
        if (kind == WindowKind.PHONE) return SkyRoom.Whole
        // Beside a strip the header is in the middle of its column of cards
        val taken = if (kind == WindowKind.PASSPORT) (page.end - page.start) / width else pushed
        return SkyRoom(left = pushed, width = 1f - taken, depth = page.cardTop / CARD_TOP)
    }

    /** How much of the window's left side the page leaves to the sidebar. */
    val pageStart: Float get() = if (isSidebarOpen) sidebar else 0f

    companion object {
        /** The iPhone's margin beside the cards, and the gap between them. */
        const val PHONE_SIDE = 20f
        const val GAP = 10f

        /** The texts of the square cards are made for squares of this side and more. */
        private const val SMALLEST_CELL = 151f

        /** Above this a square is mostly empty, and the margins grow instead. */
        private const val LARGEST_CELL = 210f

        /** Side margins of the iPhone Duo's inner screen: 65 to 69 of 951 with four columns, 29 of 628 with three. */
        private const val SIDE_OF_FOUR = 0.07f
        private const val SIDE_OF_THREE = 0.047f

        /** Room beside the cards on the Duo's outer screen, for one round button. */
        const val STRIP = 101f

        /** Narrower than this, the strip would leave squares below [SMALLEST_CELL]. */
        private const val PASSPORT_FROM = 440f

        /** Height over width. Phones have 1.8 and more, the outer screens of passport-shaped ones about 1.45. */
        private const val PASSPORT_RATIO = 1.7f

        /** Measured from the Duo's sidebar: city cards of 294 with 14 on either side. */
        private const val SIDEBAR = 323f
        private const val SHEET = 640f
        private const val SHEET_SIDE = 40f

        const val CARD_TOP = 0.55f

        /** There a city has no room between the text and the card, so with skylines the card begins where it does on phones. */
        private const val PASSPORT_CARD_TOP = 0.47f

        private fun widthOf(columns: Int): Float = columns * SMALLEST_CELL + (columns - 1) * GAP + 2 * PHONE_SIDE

        /** [hasSkylines] is the user's setting for City Landmarks. */
        fun of(width: Float, height: Float, isSidebarOpen: Boolean = false, hasSkylines: Boolean = false): WindowLayout {
            val kind = when {
                width >= widthOf(4) -> WindowKind.WIDE
                width >= PASSPORT_FROM && width < widthOf(3) && height < width * PASSPORT_RATIO -> WindowKind.PASSPORT
                else -> WindowKind.PHONE
            }
            val isOpen = kind == WindowKind.WIDE && isSidebarOpen
            return WindowLayout(
                kind = kind,
                width = width,
                height = height,
                sidebar = if (kind == WindowKind.WIDE) SIDEBAR else 0f,
                isSidebarOpen = isOpen,
                page = if (kind == WindowKind.PASSPORT) passport(width, if (hasSkylines) CARD_TOP else PASSPORT_CARD_TOP) else page(if (isOpen) width - SIDEBAR else width),
                sheetWidth = if (kind == WindowKind.WIDE) minOf(SHEET, width - 2 * SHEET_SIDE) else null
            )
        }

        private fun passport(width: Float, cardTop: Float) =
            PageRoom(columns = 2, PHONE_SIDE, STRIP, cell = (width - PHONE_SIDE - STRIP - GAP) / 2, cardTop)

        private fun page(width: Float): PageRoom {
            val columns = (4 downTo 3).firstOrNull { width >= widthOf(it) } ?: 2
            val gaps = (columns - 1) * GAP
            val side = when (columns) {
                2 -> PHONE_SIDE
                else -> maxOf(
                    (width * (if (columns == 4) SIDE_OF_FOUR else SIDE_OF_THREE)).coerceAtMost((width - gaps - columns * SMALLEST_CELL) / 2),
                    (width - gaps - columns * LARGEST_CELL) / 2,
                    PHONE_SIDE
                )
            }
            return PageRoom(columns, side, side, cell = (width - 2 * side - gaps) / columns, CARD_TOP)
        }
    }
}

/** The layout of the window that something is in. */
internal val LocalWindowLayout = compositionLocalOf { WindowLayout.of(width = 393f, height = 852f) }

@Composable
internal fun rememberWindowLayout(isSidebarOpen: Boolean, hasSkylines: Boolean = false): WindowLayout {
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    return remember(window, density, isSidebarOpen, hasSkylines) {
        WindowLayout.of(window.width / density, window.height / density, isSidebarOpen, hasSkylines)
    }
}

/** From the window's right edge to a round button in the strip beside the cards, null where there is none. */
internal val WindowLayout.stripButtonEnd: Dp?
    get() = if (kind == WindowKind.PASSPORT) ((WindowLayout.STRIP - Dock.Height.value) / 2).dp else null

/** The width of a phone whose cards are as wide as those around, see [PageRoom.phoneWidth]. */
internal val WindowLayout.phoneWidth: Dp
    get() = if (kind == WindowKind.PHONE && page.columns == 2) width.dp else page.phoneWidth.dp
