package com.sleetweather.core.designsystem

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.sleetweather.core.model.HourlyIconKind
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private data class IconKey(val rows: List<String>, val palette: Map<Char, Color>, val width: Int, val height: Int)

private val iconImages = LruCache<IconKey, ImageBitmap>(192)

/**
 * Draws a string grid centred in the canvas. Cell edges sit on whole pixels and neighbours share
 * them, so filled shapes have no anti-aliased seams and translucent colours never overlap.
 *
 * The cells are painted once into a shared bitmap. An icon has over a hundred of them, and as
 * separate rectangles they took the renderer most of a frame on a screen full of icons.
 */
private fun Modifier.pixelMatrix(rows: List<String>, palette: Map<Char, Color>): Modifier = pixelMatrix(rows, listOf(palette)) { 0 }

/** One grid in several colorings, of which [shown] says the present one. It is read only while drawing. */
private fun Modifier.pixelMatrix(rows: List<String>, palettes: List<Map<Char, Color>>, shown: () -> Int): Modifier = drawWithCache {
    val h = rows.size
    val w = rows.firstOrNull()?.length ?: 0
    val fit = if (w == 0) 0f else minOf(size.width / w, size.height / h)
    // Use whole-pixel cells, which all come out equal, when that barely changes the icon size.
    val whole = fit.roundToInt()
    val cell = if (whole > 0 && abs(whole - fit) <= fit * 0.05f) whole.toFloat() else fit
    val spanX = (cell * w * 0.5f).roundToInt() * 2
    val spanY = (cell * h * 0.5f).roundToInt() * 2
    if (spanX <= 0 || spanY <= 0) return@drawWithCache onDrawBehind { }
    val images = palettes.map { palette ->
        iconImages[IconKey(rows, palette, spanX, spanY)]
            ?: paintMatrix(rows, palette, spanX, spanY).also { iconImages.put(IconKey(rows, palette, spanX, spanY), it) }
    }
    val start = Offset(floor((size.width - spanX) * 0.5f), floor((size.height - spanY) * 0.5f))
    onDrawBehind { drawImage(images[shown()], topLeft = start) }
}

private fun paintMatrix(rows: List<String>, palette: Map<Char, Color>, spanX: Int, spanY: Int): ImageBitmap {
    val pixels = IntArray(spanX * spanY)
    val h = rows.size
    val w = rows.first().length
    for (y in 0 until h) {
        for (x in 0 until minOf(w, rows[y].length)) {
            val argb = palette[rows[y][x]]?.toArgb() ?: continue
            for (py in pixelEdge(y, h, spanY) until pixelEdge(y + 1, h, spanY)) {
                val at = py * spanX
                pixels.fill(argb, at + pixelEdge(x, w, spanX), at + pixelEdge(x + 1, w, spanX))
            }
        }
    }
    return Bitmap.createBitmap(pixels, spanX, spanY, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Pixel position of edge [i] of [n] cells across [span], mirrored so symmetric art stays symmetric. */
private fun pixelEdge(i: Int, n: Int, span: Int): Int =
    if (2 * i <= n) (2 * i * span + n) / (2 * n) else span - (2 * (n - i) * span + n) / (2 * n)

/** Colours of the [pixelWeatherIconGrid] cells, shared with renderers outside Compose. */
val PixelWeatherIconPalette = mapOf(
    'W' to Color(0xFFF6FAFF),
    'L' to Color(0xFFD2DFEC),
    'M' to Color(0xFF93A8BD),
    'D' to Color(0xFF566B7F),
    'S' to Color(0xFF3A4C5D),
    'B' to Color(0xFF64CBFF),
    'C' to Color(0xFFBDEEFF),
    'Y' to Color(0xFFFFDE6B),
    'O' to Color(0xFFF2AA4C)
)

/**
 * Upgraded high-DPI 20x18 pixel-art weather icons matching 32352.png / t6346346.png.
 *
 * The renderer centres the whole grid, so keep the empty rows above and below the art balanced.
 * Rain and storm clouds all start on row 1 so they stay level across the hourly strip. Grids are
 * 20 wide and at most 20 tall, which keeps the cell size identical between icons.
 */
@Composable
fun PixelWeatherIcon(
    kind: HourlyIconKind,
    modifier: Modifier = Modifier
) {
    val grid = pixelWeatherIconGrid(kind)
    Spacer(modifier.pixelMatrix(grid, PixelWeatherIconPalette))
}

/** The art behind [PixelWeatherIcon], one string per row. */
fun pixelWeatherIconGrid(kind: HourlyIconKind): List<String> {
    val grid = when (kind) {
        HourlyIconKind.SUN -> listOf(
            "....................",
            ".........Y..........",
            ".........Y..........",
            "....Y....O....Y.....",
            ".....O.......O......",
            ".......OYYYO........",
            "......OYYYYYO.......",
            "......YYYYYYY.......",
            "..YYO.YYYYYYY.OYY...",
            "......YYYYYYY.......",
            "......OYYYYYO.......",
            ".......OYYYO........",
            ".....O.......O......",
            "....Y....O....Y.....",
            ".........Y..........",
            ".........Y..........",
            "...................."
        )
        HourlyIconKind.CLEAR_NIGHT -> listOf(
            "....................",
            "....................",
            ".......OY...........",
            ".....OYY.......W....",
            "....OYYY......WWW...",
            "...OYYY........W....",
            "...YYYY.............",
            "..OYYYYY............",
            "..YYYYYY..........W.",
            "..YYYYYYY......Y....",
            "..OYYYYYYYY..YYO....",
            "...YYYYYYYYYYYY.....",
            "...OYYYYYYYYYYO.....",
            "....OYYYYYYYYO......",
            ".....OYYYYYYO.......",
            ".......OYYO.........",
            "....................",
            "...................."
        )
        HourlyIconKind.PARTLY_CLOUDY_NIGHT -> listOf(
            "....................",
            "...........OY.......",
            ".........OYY........",
            "........OYYY........",
            "........YYYY........",
            ".......OYYYY........",
            ".........YYY........",
            "....LLLL..YYY.....Y.",
            "...LWWWWL..YYYYYYYO.",
            "..LWWWWWWL.....YYY..",
            "..WWWWWWWWLLLL..YO..",
            ".LWWWWWWWWWWWWL.....",
            ".WWWWWWWWWWWWWWL....",
            ".WWWWWWWWWWWWWWW....",
            ".LWWWWWWWWWWWWWL....",
            "..LLLLLLLLLLLLL.....",
            "...MMMMMMMMMMM......",
            "...................."
        )
        HourlyIconKind.CLOUDY -> listOf(
            "....................",
            "....................",
            "....................",
            ".......LLLLLL.......",
            ".....LLWWWWWWL......",
            "....LWWWWWWWWWL.....",
            "...LWWWWWWWWWWWL....",
            "..LWWWWWWWWWWWWLL...",
            ".WWWWWWWWWWWWWWWWL..",
            ".WWWWWWWWWWWWWWWWW..",
            "WWWWWWWWWWWWWWWWWWW.",
            "LWWWWWWWWWWWWWWWWWL.",
            ".LLLLLLLLLLLLLLLLL..",
            "..MMMMMMMMMMMMMMM...",
            "....................",
            "....................",
            "...................."
        )
        HourlyIconKind.LIGHT_RAIN -> listOf(
            "....................",
            "......LLLLL.........",
            "....LLWWWWWWL.......",
            "...LWWWWWWWWWL......",
            "...WWWWWWWWWWLLL....",
            "..LWWWWWWWWWWWWWL...",
            ".LWWWWWWWWWWWWWWWL..",
            ".WWWWWWWWWWWWWWWWW..",
            ".LWWWWWWWWWWWWWWWL..",
            "..LLLLLLLLLLLLLLL...",
            "...MMMMMMMMMMMMM....",
            "....................",
            ".....B.........B....",
            "....C.........C.....",
            "....................",
            "..........B.........",
            ".........C..........",
            "...................."
        )
        HourlyIconKind.MOD_RAIN -> listOf(
            "....................",
            "......LLLLL.........",
            "....LLWWWWLL........",
            "...LWWWWLLLLL.......",
            "...LWWWWLLLLLLLL....",
            "..MLLLLLLLLLLLLLL...",
            ".MLLLLLLLLLLLLLLLM..",
            ".LLLLLLMMMMMMMMMMM..",
            ".MMMMMMMMMMMMMMMMM..",
            "..DDDDDDDDDDDDDDD...",
            "...DDDDDDDDDDDDD....",
            "....................",
            ".....B.......B......",
            "....B.......B.......",
            "...C.....B.C...B....",
            "........B......B....",
            ".......C......C.....",
            "...................."
        )
        HourlyIconKind.HEAVY_RAIN -> listOf(
            "....................",
            "......LLLLL.........",
            "....LLMMMMMM........",
            "...LMMMMMMMMM.......",
            "...LMMMMMMMMMLLL....",
            "..DMMMMMMMMMMMMMM...",
            ".DMMMMMMDDDDDDDDDM..",
            ".DDDDDDDDDDDDDDDDD..",
            ".DDDDDDDDDDDDDDDDD..",
            "..SSSSSSSSSSSSSSS...",
            "...SSSSSSSSSSSSS....",
            "....................",
            ".....B....B....B....",
            "....B....B....B.....",
            "...C....C....C......",
            "........B....B......",
            ".......C....C.......",
            "...................."
        )
        HourlyIconKind.THUNDERSTORM -> listOf(
            "....................",
            "......LLLLL.........",
            "....LLMMMMMM........",
            "...LMMMMMMMMM.......",
            "...LMMMMMMMMMLLL....",
            "..DMMMMMMMMMMMMMM...",
            ".DMMMMMMDDDDDDDDDM..",
            ".DDDDDDDDDDDDDDDDD..",
            "..SSSSSSSSSSSSSSS...",
            ".........YYY........",
            "........YYW.........",
            "....B..YYW..........",
            "...B..YYYYYY....B...",
            "..C......WY....B....",
            "........YY....C.....",
            ".......OY...........",
            "......OO............",
            "...................."
        )
        HourlyIconKind.SNOW -> listOf(
            "....................",
            ".........WW.........",
            "......W..WW..W......",
            ".......W.WW.W.......",
            "........WWWW........",
            "...W.....WW.....W...",
            "....W..C.WW.C..W....",
            ".....W..CWWC..W.....",
            "..WWWWWWWBBWWWWWWW..",
            "..LLLLLLLBBLLLLLLL..",
            ".....L..CLLC..L.....",
            "....L..C.LL.C..L....",
            "...L.....LL.....L...",
            "........LLLL........",
            ".......L.LL.L.......",
            "......L..LL..L......",
            ".........LL.........",
            "...................."
        )
        HourlyIconKind.FOG -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "...LLLLLLLLLLLLLL...",
            "..WWWWWWWWWWWWWWWW..",
            "....................",
            ".WWWWWWWWWWWWWWWWWW.",
            "....................",
            "...LLLLLLLLLLLLLL...",
            "....................",
            "..MMMMMMMMMMMMMMMM..",
            "....................",
            "....LLLLLLLLLLLL....",
            "....................",
            "....................",
            "....................",
            "...................."
        )
    }

    return grid
}

/**
 * The sign that something is being made: eight spokes round a free middle, numbered clockwise from the
 * top. The brightest one goes round in steps, and the others fade behind it. Shared with the widgets.
 */
val SpinnerGrid = listOf(
    "....................",
    ".........11.........",
    ".........11.........",
    "....8....11....2....",
    "...888...11...222...",
    "....888..11..222....",
    ".....888....222.....",
    "......8......2......",
    "....................",
    ".77777........33333.",
    ".77777........33333.",
    "....................",
    "......6......4......",
    ".....666....444.....",
    "....666..55..444....",
    "...666...55...444...",
    "....6....55....4....",
    ".........55.........",
    ".........55.........",
    "...................."
)

const val SPINNER_SPOKES = 8

/** One step of the spinner. A turn takes 0.8 seconds. */
const val SPINNER_STEP_MS = 100L

private val SpokeFade = floatArrayOf(1f, 0.80f, 0.64f, 0.51f, 0.41f, 0.33f, 0.27f, 0.22f)

/** How bright a [spoke] of the [SpinnerGrid] is after so many steps, or 0 for a cell without one. */
fun spinnerLight(spoke: Char, step: Int): Float =
    if (spoke in '1'..'8') SpokeFade[(step - (spoke - '1')).mod(SPINNER_SPOKES)] else 0f

/** Shared with the bitmap renderer used by home screen widgets. */
val WaveIconGrid = listOf(
    "................",
    "................",
    "........CCCC....",
    "......CCWWWWCC..",
    ".....CWWWWWWWWC.",
    "....CWWWBB..CWC.",
    "....CWWBB....C..",
    "...CWWWBB.......",
    "..CWWWWBBB......",
    ".CWWWWWWBBB..CC.",
    "CWWWCCWWWBBCCWWC",
    "WWCCWWCCCCCWWWWW",
    "WWWWWWWWWWWWWWBB",
    "BBBBBBBBBBBBBBBB",
    "................",
    "................"
)
val WaveIconPalette = mapOf('C' to Color(0xFFE2FAFF), 'W' to Color(0xFF5DCFFF), 'B' to Color(0xFF2688DA))

/** The grid of an interface icon, mostly 20x20: 'W' and 'Y' are its color, 'C' a softer one. */
fun pixelTinyIconGrid(type: String): List<String> {
    return when (type) {
        "map" -> listOf(
            "....................",
            "....................",
            "....................",
            ".....WWWW........WW.",
            "...WWWWWWWW....WWWW.",
            ".WWWW.WW.WWWWWWWWWW.",
            ".WW...WW...WWWW..WW.",
            ".WW...WW....WW...WW.",
            ".WW...WW....WW...WW.",
            ".WW...WW....WW...WW.",
            ".WW...WW....WW...WW.",
            ".WW...WW....WW...WW.",
            ".WW...WW....WW...WW.",
            ".WW..WWWW...WW...WW.",
            ".WWWWWWWWWW.WW.WWWW.",
            ".WWWW....WWWWWWWW...",
            ".WW........WWWW.....",
            "....................",
            "....................",
            "...................."
        )
        "nav" -> listOf(
            "....................",
            "....................",
            "....................",
            "..............WWW...",
            "............WWWWW...",
            "..........WWW..WW...",
            "........WWW....WW...",
            "......WWW.....WW....",
            "....WWW.......WW....",
            "..WWW........WW.....",
            "..WWWWWWWW...WW.....",
            "........WW..WW......",
            "........WW..WW......",
            "........WW.WW.......",
            "........WW.WW.......",
            ".........WWW........",
            ".........WWW........",
            "..........W.........",
            "....................",
            "...................."
        )
        "list" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            ".WW...WWWWWWWWWWWWW.",
            ".WW...WWWWWWWWWWWWW.",
            "....................",
            "....................",
            "....................",
            ".WW...WWWWWWWWWWWWW.",
            ".WW...WWWWWWWWWWWWW.",
            "....................",
            "....................",
            "....................",
            ".WW...WWWWWWWWWWWWW.",
            ".WW...WWWWWWWWWWWWW.",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        // A window with a pane on its left, for the cities beside the page
        "sidebar" -> listOf(
            "....................",
            "....................",
            "....................",
            "..WWWWWWWWWWWWWWWW..",
            ".WWWWWWWWWWWWWWWWWW.",
            ".WW....WW........WW.",
            ".WW....WW........WW.",
            ".WW.WW.WW........WW.",
            ".WW....WW........WW.",
            ".WW.WW.WW........WW.",
            ".WW....WW........WW.",
            ".WW.WW.WW........WW.",
            ".WW....WW........WW.",
            ".WW....WW........WW.",
            ".WW....WW........WW.",
            ".WWWWWWWWWWWWWWWWWW.",
            "..WWWWWWWWWWWWWWWW..",
            "....................",
            "....................",
            "...................."
        )
        // The sun stands clear of the cloud, so the pair still reads in one colour
        "cloud", "cloud_sun" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            ".............YYYY...",
            "............YYYYYY..",
            "...........YYYYYYYY.",
            ".....WWWWW..YYYYYYY.",
            "....WWWWWWW..YYYYYY.",
            "...WWWWWWWWW.YYYYYY.",
            "..WWWWWWWWWW...YYY..",
            ".WWWWWWWWWWWWW..Y...",
            "WWWWWWWWWWWWWWW.....",
            "WWWWWWWWWWWWWWWW....",
            "WWWWWWWWWWWWWWWW....",
            ".WWWWWWWWWWWWWW.....",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "wave", "wave_blue" -> WaveIconGrid
        "hanger" -> listOf(
            "....................",
            "....................",
            "....................",
            ".........WWW........",
            "........WW.WW.......",
            "...........WW.......",
            "..........WW........",
            ".........WW.........",
            ".........WW.........",
            ".......WWWWWW.......",
            "......WW....WW......",
            "....WWW......WWW....",
            "...WW..........WW...",
            ".WWW............WWW.",
            ".WW..............WW.",
            ".WWWWWWWWWWWWWWWWWW.",
            "..WWWWWWWWWWWWWWWW..",
            "....................",
            "....................",
            "...................."
        )
        "drop", "drop_blue" -> listOf(
            "....................",
            ".........WW.........",
            "........WWWW........",
            ".......WWWWWW.......",
            "......WWWWWWWW......",
            ".....WWWCWWWWWW.....",
            "....WWWCWWWWWWWW....",
            "...WWWCCWWWWWWWWW...",
            "...WWCCWWWWWWWWWW...",
            "..WWWCCWWWWWWWWWWW..",
            "..WWWCCWWWWWWWWWWW..",
            "..WWWWWWWWWWWWWWWW..",
            "..WWWWWWWWWWWWWWWW..",
            "...WWWWWWWWWWWWWW...",
            "...WWWWWWWWWWWWWW...",
            "....WWWWWWWWWWWW....",
            ".....WWWWWWWWWW.....",
            ".......WWWWWW.......",
            "....................",
            "...................."
        )
        "wind" -> listOf(
            "....................",
            "....................",
            "....................",
            "...........WWW......",
            "..........WW.WW.....",
            "............WW......",
            ".WWWWWWWWWWWW.......",
            "....................",
            "....................",
            ".WWWWWWWWWWWWWWWW...",
            "................WW..",
            "...............WW...",
            "....................",
            ".WWWWWWWWWWWWW......",
            ".............WW.....",
            ".............WW.....",
            "...........WWW......",
            "....................",
            "....................",
            "...................."
        )
        "calendar" -> listOf(
            "....................",
            "....................",
            "....WW........WW....",
            "..WWWWWWWWWWWWWWWW..",
            ".WW..WW......WW..WW.",
            ".WWWWWWWWWWWWWWWWWW.",
            ".WW..............WW.",
            ".WW..WW..WW..WW..WW.",
            ".WW..WW..WW..WW..WW.",
            ".WW..............WW.",
            ".WW..WW..WW..WW..WW.",
            ".WW..WW..WW..WW..WW.",
            ".WW..............WW.",
            ".WW..WW..WW..WW..WW.",
            ".WW..WW..WW..WW..WW.",
            ".WW..............WW.",
            ".WWWWWWWWWWWWWWWWWW.",
            "..WWWWWWWWWWWWWWWW..",
            "....................",
            "...................."
        )
        "snow" -> listOf(
            "............",
            ".....WW.....",
            "..W..WW..W..",
            "...W.WW.W...",
            "....CCCC....",
            ".WWWCBBCWWW.",
            ".WWWCBBCWWW.",
            "....CCCC....",
            "...W.WW.W...",
            "..W..WW..W..",
            ".....WW.....",
            "............"
        )
        "aqi" -> listOf(
            "....................",
            "....................",
            "....................",
            "..WW....WW....WW....",
            "..WW....WW....WW....",
            "....................",
            "....................",
            ".....WW....WW....WW.",
            ".....WW....WW....WW.",
            "....................",
            "....................",
            "..WW....WW....WW....",
            "..WW....WW....WW....",
            "....................",
            "....................",
            ".....WW....WW....WW.",
            ".....WW....WW....WW.",
            "....................",
            "....................",
            "...................."
        )
        "uv" -> listOf(
            "....................",
            ".........WW.........",
            ".........WW.........",
            "...WW..........WW...",
            "...W............W...",
            ".......WWWWWW.......",
            "......WWWWWWWW......",
            ".....WWWWWWWWWW.....",
            ".....WWWWWWWWWW.....",
            ".WW..WWWWWWWWWW..WW.",
            ".WW..WWWWWWWWWW..WW.",
            ".....WWWWWWWWWW.....",
            ".....WWWWWWWWWW.....",
            "......WWWWWWWW......",
            ".......WWWWWW.......",
            "...W............W...",
            "...WW..........WW...",
            ".........WW.........",
            ".........WW.........",
            "...................."
        )
        "sunrise" -> listOf(
            "....................",
            "....................",
            ".........WW.........",
            "........WWWW........",
            ".......WWWWWW.......",
            "......WWWWWWWW......",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            "....................",
            "....................",
            ".......WWWWWW.......",
            ".....WWWWWWWWWW.....",
            ".WW.WWWWWWWWWWWW.WW.",
            "....WWWWWWWWWWWW....",
            "....................",
            ".WWWWWWWWWWWWWWWWWW.",
            ".WWWWWWWWWWWWWWWWWW.",
            "....................",
            "...................."
        )
        "sunset" -> listOf(
            "....................",
            "....................",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            "......WWWWWWWW......",
            ".......WWWWWW.......",
            "........WWWW........",
            ".........WW.........",
            "....................",
            "....................",
            ".......WWWWWW.......",
            ".....WWWWWWWWWW.....",
            ".WW.WWWWWWWWWWWW.WW.",
            "....WWWWWWWWWWWW....",
            "....................",
            ".WWWWWWWWWWWWWWWWWW.",
            ".WWWWWWWWWWWWWWWWWW.",
            "....................",
            "...................."
        )
        "thermo" -> listOf(
            "....................",
            "........WWWW........",
            ".......WWWWWW.......",
            "......WW....WW......",
            "......WW....WW......",
            "......WW....WW......",
            "......WW.WW.WW......",
            "......WW.WW.WW......",
            "......WW.WW.WW......",
            "......WW.WW.WW......",
            "......WW.WW.WW......",
            "......WW.WW.WW......",
            ".....WW..WW..WW.....",
            "....WW..WWWW..WW....",
            "....WW.WWWWWW.WW....",
            "....WW.WWWWWW.WW....",
            "....WW..WWWW..WW....",
            ".....WW......WW.....",
            "......WWWWWWWW......",
            "...................."
        )
        "humidity" -> listOf(
            "....................",
            "....................",
            ".........WW.........",
            "........WWWW........",
            ".......WWWWWW.......",
            "......WW....WW......",
            ".....WW......WW.....",
            "....WW...CC...WW....",
            "....WW..CC....WW....",
            "...WW..CC......WW...",
            "...WW..CC......WW...",
            "...WW..........WW...",
            "...WW..........WW...",
            "....WW........WW....",
            "....WW........WW....",
            ".....WWWWWWWWWW.....",
            "......WWWWWWWW......",
            ".......WWWWWW.......",
            "....................",
            "...................."
        )
        "visibility" -> listOf(
            "....................",
            "....................",
            "....................",
            ".......WWWWWW.......",
            ".....WWWWWWWWWW.....",
            "...WWWWWWWWWWWWWW...",
            "..WWWWWW....WWWWWW..",
            ".WWWWWW......WWWWWW.",
            "WWWWWW...WW...WWWWWW",
            "WWWWWW..WWWW..WWWWWW",
            "WWWWWW..WWWW..WWWWWW",
            "WWWWWW...WW...WWWWWW",
            ".WWWWWW......WWWWWW.",
            "..WWWWWW....WWWWWW..",
            "...WWWWWWWWWWWWWW...",
            ".....WWWWWWWWWW.....",
            ".......WWWWWW.......",
            "....................",
            "....................",
            "...................."
        )
        "pressure" -> listOf(
            "....................",
            ".......WWWWWW.......",
            ".....WWWWWWWWWW.....",
            "....WWW......WWW....",
            "...WWW........WWW...",
            "..WWW..........WWW..",
            "..WW........WW..WW..",
            ".WW........WW....WW.",
            ".WW......WWW.....WW.",
            ".WW.....WWWW.....WW.",
            ".WW.....WWWW.....WW.",
            ".WW......WW......WW.",
            ".WW..............WW.",
            "..WW............WW..",
            "..WWW..........WWW..",
            "...WWW........WWW...",
            "....WWW......WWW....",
            ".....WWWWWWWWWW.....",
            ".......WWWWWW.......",
            "...................."
        )
        "moon" -> listOf(
            "....................",
            "....................",
            "........W...........",
            "......WWW...........",
            "....WWWW............",
            "....WWWW............",
            "...WWWWW............",
            "...WWWWW............",
            "..WWWWWW............",
            "..WWWWWWW...........",
            "..WWWWWWWW..........",
            "..WWWWWWWWW.....WW..",
            "...WWWWWWWWWWWWWW...",
            "...WWWWWWWWWWWWWW...",
            "....WWWWWWWWWWWW....",
            "....WWWWWWWWWWWW....",
            "......WWWWWWWW......",
            "........WWWW........",
            "....................",
            "...................."
        )
        "search" -> listOf(
            "....................",
            "....................",
            "......WWWW..........",
            "....WWWWWWWW........",
            "...WWW....WWW.......",
            "...WW......WW.......",
            "..WW........WW......",
            "..WW........WW......",
            "..WW........WW......",
            "..WW........WW......",
            "...WW......WW.......",
            "...WWW....WWW.......",
            "....WWWWWWWWWW......",
            "......WWWW..WWW.....",
            ".............WWW....",
            "..............WWW...",
            "...............WWW..",
            "................WW..",
            "....................",
            "...................."
        )
        "pencil" -> listOf(
            "....................",
            "....................",
            "....................",
            ".............WW.....",
            "............WWWW....",
            "...........W.WWW....",
            "..........WWW.W.....",
            ".........WWWWW......",
            "........WWWWW.......",
            ".......WWWWW........",
            "......WWWWW.........",
            ".....WWWWW..........",
            "....WWWWW...........",
            "...WWWWW............",
            "...WWWW.............",
            "...WWW..............",
            "...WW...............",
            "....................",
            "....................",
            "...................."
        )
        "units" -> listOf(
            "....................",
            "....................",
            "....................",
            "..............WWWW..",
            "..............W..W..",
            "..............W..W..",
            "........WWWW..W..W..",
            "........W..W..W..W..",
            "........W..W..W..W..",
            "..WWWW..W..W..W..W..",
            "..W..W..W..W..W..W..",
            "..W..W..W..W..W..W..",
            "..W..W..W..W..W..W..",
            "..W..W..W..W..W..W..",
            "..W..W..W..W..W..W..",
            "..W..W..W..W..W..W..",
            "..WWWW..WWWW..WWWW..",
            "....................",
            "....................",
            "...................."
        )
        "settings" -> listOf(
            "....................",
            "........WWWW........",
            "........W..W........",
            "....WW..W..W..WW....",
            "...W..WW....WW..W...",
            "...W............W...",
            "....W..........W....",
            "....W...WWWW...W....",
            ".WWW...WW..WW...WWW.",
            ".W.....W....W.....W.",
            ".W.....W....W.....W.",
            ".WWW...WW..WW...WWW.",
            "....W...WWWW...W....",
            "....W..........W....",
            "...W............W...",
            "...W..WW....WW..W...",
            "....WW..W..W..WW....",
            "........W..W........",
            "........WWWW........",
            "...................."
        )
        "sliders" -> listOf(
            "....................",
            "....................",
            "....................",
            ".....WWW............",
            "..WWWW.WWWWWWWWWWW..",
            ".....WWW............",
            "....................",
            "....................",
            "............WWW.....",
            "..WWWWWWWWWW.WWWWW..",
            "............WWW.....",
            "....................",
            "....................",
            ".......WWW..........",
            "..WWWWWW.WWWWWWWWW..",
            ".......WWW..........",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "plane" -> listOf(
            "....................",
            "....................",
            "....................",
            ".........WW.........",
            "........WWWW........",
            "........WWWW........",
            "........WWWW........",
            "......WWWWWWWW......",
            "....WWWWWWWWWWWW....",
            "..WWWWWWWWWWWWWWWW..",
            ".WWWWW..WWWW..WWWWW.",
            "........WWWW........",
            "........WWWW........",
            ".........WW.........",
            ".......WWWWWW.......",
            ".....WWWWWWWWWW.....",
            ".....WW..WW..WW.....",
            "....................",
            "....................",
            "...................."
        )
        "minus" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....WWWWWWWWWWWW....",
            "....WWWWWWWWWWWW....",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "drag" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "..WWWWWWWWWWWWWWWW..",
            "..WWWWWWWWWWWWWWWW..",
            "....................",
            "....................",
            "..WWWWWWWWWWWWWWWW..",
            "..WWWWWWWWWWWWWWWW..",
            "....................",
            "....................",
            "..WWWWWWWWWWWWWWWW..",
            "..WWWWWWWWWWWWWWWW..",
            "....................",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "more" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "...WW....WW....WW...",
            "..WWWW..WWWW..WWWW..",
            "..WWWW..WWWW..WWWW..",
            "...WW....WW....WW...",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "close" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "....WW........WW....",
            "....WWW......WWW....",
            ".....WWW....WWW.....",
            "......WWW..WWW......",
            ".......WWWWWW.......",
            "........WWWW........",
            "........WWWW........",
            ".......WWWWWW.......",
            "......WWW..WWW......",
            ".....WWW....WWW.....",
            "....WWW......WWW....",
            "....WW........WW....",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "plus" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            "....WWWWWWWWWWWW....",
            "....WWWWWWWWWWWW....",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "trash" -> listOf(
            "....................",
            "....................",
            "....................",
            ".......WWWWWW.......",
            "....WWWWWWWWWWWW....",
            "....WWWWWWWWWWWW....",
            ".....WW......WW.....",
            ".....WW..WW..WW.....",
            ".....WW..WW..WW.....",
            ".....WW..WW..WW.....",
            ".....WW..WW..WW.....",
            ".....WW..WW..WW.....",
            ".....WW..WW..WW.....",
            ".....WW..WW..WW.....",
            ".....WW......WW.....",
            "......WWWWWWWW......",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "layers" -> listOf(
            "....................",
            "....................",
            "........WWWW........",
            "......WWWWWWWW......",
            "....WWWWWWWWWWWW....",
            "..WWWWWWWWWWWWWWWW..",
            "....WWWWWWWWWWWW....",
            "......WWWWWWWW......",
            "..WW....WWWW....WW..",
            "....WW........WW....",
            "......WW....WW......",
            "........WWWW........",
            "..WW............WW..",
            "....WW........WW....",
            "......WW....WW......",
            "........WWWW........",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "play" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "......WW............",
            "......WWWW..........",
            "......WWWWWW........",
            "......WWWWWWWW......",
            "......WWWWWWWWWW....",
            "......WWWWWWWWWWWW..",
            "......WWWWWWWWWW....",
            "......WWWWWWWW......",
            "......WWWWWW........",
            "......WWWW..........",
            "......WW............",
            "....................",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "pause" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            ".....WWW....WWW.....",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "check" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "...............WW...",
            "..............WWW...",
            ".............WWW....",
            "............WWW.....",
            "...WW......WWW......",
            "...WWW....WWW.......",
            "....WWW..WWW........",
            ".....WWWWWW.........",
            "......WWWW..........",
            ".......WW...........",
            "....................",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "restore" -> listOf(
            "....................",
            "....................",
            "....................",
            "...WW...............",
            "...WW...WWWWW.......",
            "...WW.WWWWWWWWW.....",
            "...WW.WWW...WWWW....",
            "...WWWWW......WWW...",
            "...WWWW........WW...",
            "...WWWWWWW.....WWW..",
            "...WWWWWWW......WW..",
            "................WW..",
            "...WW..........WWW..",
            "...WWW.........WW...",
            "....WWW.......WWW...",
            ".....WWWW...WWWW....",
            "......WWWWWWWWW.....",
            "........WWWWW.......",
            "....................",
            "...................."
        )
        "clock" -> listOf(
            "....................",
            "....................",
            ".......WWWWWW.......",
            ".....WWWWWWWWWW.....",
            "....WWW......WWW....",
            "...WW....WW....WW...",
            "...WW....WW....WW...",
            "..WW.....WW.....WW..",
            "..WW.....WW.....WW..",
            "..WW.....WW.....WW..",
            "..WW.....WWWWW..WW..",
            "..WW.....WWWWW..WW..",
            "..WW............WW..",
            "...WW..........WW...",
            "...WW..........WW...",
            "....WWW......WWW....",
            ".....WWWWWWWWWW.....",
            ".......WWWWWW.......",
            "....................",
            "...................."
        )
        "chart" -> listOf(
            "....................",
            "....................",
            ".WW.................",
            ".WW.................",
            ".WW.........WWWWWWW.",
            ".WW............WWWW.",
            ".WW...........WWWWW.",
            ".WW...WW.....WWW.WW.",
            ".WW..WWWW...WWW..WW.",
            ".WW.WWWWWW.WWW......",
            ".WWWWW..WWWWW.......",
            ".WWWW....WWW........",
            ".WWW................",
            ".WW.................",
            ".WW.................",
            ".WWWWWWWWWWWWWWWWWW.",
            ".WWWWWWWWWWWWWWWWWW.",
            "....................",
            "....................",
            "...................."
        )
        "updown" -> listOf(
            "....................",
            ".........WW.........",
            "........WWWW........",
            ".......WWWWWW.......",
            "......WWW..WWW......",
            ".....WWW....WWW.....",
            "....WWW......WWW....",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....WWW......WWW....",
            ".....WWW....WWW.....",
            "......WWW..WWW......",
            ".......WWWWWW.......",
            "........WWWW........",
            ".........WW.........",
            "....................",
            "...................."
        )
        "chevron_down" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            ".WWW............WWW.",
            "..WWW..........WWW..",
            "...WWW........WWW...",
            "....WWW......WWW....",
            ".....WWW....WWW.....",
            "......WWW..WWW......",
            ".......WWWWWW.......",
            "........WWWW........",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "mic" -> listOf(
            "....................",
            "....................",
            "........WWWW........",
            ".......WWWWWW.......",
            ".......WWWWWW.......",
            ".......WWWWWW.......",
            ".......WWWWWW.......",
            ".......WWWWWW.......",
            "....WW.WWWWWW.WW....",
            "....WW.WWWWWW.WW....",
            "....WW..WWWW..WW....",
            "....WW........WW....",
            ".....WWW....WWW.....",
            "......WWWWWWWW......",
            ".........WW.........",
            ".........WW.........",
            "......WWWWWWWW......",
            "......WWWWWWWW......",
            "....................",
            "...................."
        )
        "bubble" -> listOf(
            "....................",
            "..WWWWWWWWWWWWWWWW..",
            ".WWWWWWWWWWWWWWWWWW.",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            ".WWWWWWWWWWWWWWWWWW.",
            "..WWWWWWWWWWWWWWWW..",
            "....WWWWWW..........",
            "....WWWW............",
            "....WW..............",
            "...................."
        )
        "bubble_mark" -> listOf(
            "....................",
            "....................",
            "....................",
            "....................",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            ".........WW.........",
            "....................",
            "....................",
            ".........WW.........",
            ".........WW.........",
            "....................",
            "....................",
            "....................",
            "....................",
            "....................",
            "...................."
        )
        "open_out" -> listOf(
            "..WWWWWWWWWWWWWWWW..",
            ".WWWWWWWWWWWWWWWWWW.",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWW........WWWWW",
            "WWWWWWW........WWWWW",
            "WWWWWWWWWWW....WWWWW",
            "WWWWWWWWWW.....WWWWW",
            "WWWWWWWWW...W..WWWWW",
            "WWWWWWWW...WW..WWWWW",
            "WWWWWWW...WWW..WWWWW",
            "WWWWWW...WWWW..WWWWW",
            "WWWWW...WWWWWWWWWWWW",
            "WWWWW..WWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            "WWWWWWWWWWWWWWWWWWWW",
            ".WWWWWWWWWWWWWWWWWW.",
            "..WWWWWWWWWWWWWWWW.."
        )
        // Out of the app: an arrow that leaves its box
        "share" -> listOf(
            "....................",
            ".........WW.........",
            "........WWWW........",
            ".......WWWWWW.......",
            "......WW.WW.WW......",
            ".....WW..WW..WW.....",
            ".........WW.........",
            ".........WW.........",
            "...WWWW..WW..WWWW...",
            "..WWWWW..WW..WWWWW..",
            "..WW.....WW.....WW..",
            "..WW.....WW.....WW..",
            "..WW............WW..",
            "..WW............WW..",
            "..WW............WW..",
            "..WW............WW..",
            "..WWWWWWWWWWWWWWWW..",
            "...WWWWWWWWWWWWWW...",
            "....................",
            "...................."
        )
        "issue" -> listOf(
            "....................",
            "....................",
            ".......WWWWWW.......",
            ".....WWWWWWWWWW.....",
            "....WWW......WWW....",
            "...WW..........WW...",
            "...WW....WW....WW...",
            "..WW.....WW.....WW..",
            "..WW.....WW.....WW..",
            "..WW.....WW.....WW..",
            "..WW.....WW.....WW..",
            "..WW.....WW.....WW..",
            "..WW............WW..",
            "...WW....WW....WW...",
            "...WW....WW....WW...",
            "....WWW......WWW....",
            ".....WWWWWWWWWW.....",
            ".......WWWWWW.......",
            "....................",
            "...................."
        )
        else -> listOf(
            "....WWWW....",
            "..WW....WW..",
            ".W..WWWW..W.",
            ".W.W....W.W.",
            ".W.W....W.W.",
            ".W..WWWW..W.",
            "..WW....WW..",
            "....WWWW...."
        )
    }
}

/**
 * Upgraded high-DPI 20x20 outline UI & dock icons matching 32352.png cleanly.
 */
@Composable
fun PixelTinyIcon(
    type: String,
    tint: Color = PixelWeatherPalette.TextPrimary,
    modifier: Modifier = Modifier
) {
    val grid = pixelTinyIconGrid(type)

    val palette = if (type == "wave_blue") {
        WaveIconPalette
    } else if (type == "wave") {
        mapOf(
            // The body has the color of every other icon, and nothing is brighter than it
            'W' to tint,
            'C' to tint.copy(alpha = tint.alpha * 0.72f),
            'B' to tint.copy(alpha = tint.alpha * 0.55f)
        )
    } else if (type == "drop_blue") {
        mapOf(
            'W' to Color(0xFF5DC4FF),
            'C' to Color(0xFFD8F5FF)
        )
    } else if (type == "snow") {
        mapOf(
            'W' to tint,
            'C' to Color(0xFFBDEEFF),
            'B' to Color(0xFF64CBFF)
        )
    } else {
        mapOf(
            'W' to tint,
            'Y' to if (type == "cloud_sun") Color(0xFFFFCC2E) else tint,
            'C' to tint.copy(alpha = 0.72f)
        )
    }

    Spacer(modifier.pixelMatrix(grid, palette))
}

/** Turns for as long as it is on screen. Under Reduce Motion leave it out: words have to do. */
@Composable
fun PixelSpinner(modifier: Modifier = Modifier, tint: Color = PixelWeatherPalette.TextPrimary) {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(SPINNER_STEP_MS)
            step = (step + 1) % SPINNER_SPOKES
        }
    }
    val palettes = remember(tint) {
        List(SPINNER_SPOKES) { at -> ('1'..'8').associateWith { tint.copy(alpha = tint.alpha * spinnerLight(it, at)) } }
    }
    Spacer(modifier.pixelMatrix(SpinnerGrid, palettes) { step })
}
