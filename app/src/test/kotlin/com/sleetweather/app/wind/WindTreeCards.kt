package com.sleetweather.app.wind

import com.sleetweather.app.R
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.WindCompass
import com.sleetweather.app.compassShortRes
import com.sleetweather.app.detail.ChartRaster
import com.sleetweather.app.wear.CardStudio
import com.sleetweather.app.wear.WearCards
import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.core.designsystem.pixelTinyIconGrid
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.windtree.Crown
import com.sleetweather.core.shaders.windtree.Foliage
import com.sleetweather.core.shaders.windtree.LivingTree
import com.sleetweather.core.shaders.windtree.SnowFall
import com.sleetweather.core.shaders.windtree.SnowLight
import com.sleetweather.core.shaders.windtree.TreePainter
import com.sleetweather.core.shaders.windtree.TreeView
import com.sleetweather.core.shaders.windtree.TreeWind
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A wind made up for a picture: [speed] and [gust] in m/s and where it comes from. */
internal class WindDay(
    val place: SavedLocation, at: LocalDateTime, val speed: Float, val gust: Float?, val fromDeg: Float,
    codes: List<Int> = listOf(1), tempC: Int = 18, mm: List<Float> = listOf(0f), cloud: Float? = null,
    private val snow: SnowFall = SnowFall.NONE, private val swing: Float = 1f
) {
    val snapshot: WeatherSnapshot = InventedWeather.snapshot(place, at, tempC, codes, mm).let { base ->
        base.copy(
            // The hours after now: it goes down towards the evening and comes back
            hourly = base.hourly.mapIndexed { i, hour ->
                val share = 0.72f + 0.28f * cos(i * PI.toFloat() / 11f) + 0.05f * sin(i * 1.9f)
                hour.copy(windExactMs = speed * share, windMs = (speed * share).roundToInt(), gustExactMs = (gust ?: speed) * share, windDirDeg = (fromDeg + i * 1.7f) % 360f)
            },
            current = base.current.copy(windSpeedMs = speed, windGustMs = gust, windDirDeg = fromDeg, cloudCoverFraction = cloud ?: base.current.cloudCoverFraction)
        )
    }
    val scene = snapshot.toSceneState()
    val foliage = Foliage.of(place.latitude.toFloat(), at.dayOfYear)
    fun wind() = TreeWind(speed, gust, fromDeg)
    fun tree(crown: Crown = Crown.FULL) = LivingTree(wind(), foliage, snow, swing, crown = crown)
}

/** The Wind card at 2x2 with the tree in it, on glass that is there already. In dp from the card's corner. */
internal class WindTreeCards(private val studio: CardStudio, private val day: WindDay, private val left: Int, private val top: Int) {
    private val strings = TestAppStrings.english()
    private fun x(dp: Float) = left + studio.px(dp)
    private fun y(dp: Float) = top + studio.px(dp)
    val columns = studio.px(WearCards.WIDTH) / studio.cell
    private val cells = IntArray(columns * columns)
    private val light = RoomLight.of(day.scene)
    private val snowLight = SnowLight.of(day.scene)

    /** The compass, the line of the gusts as long as it is, and the figures. */
    private val place = WindTreeStyle.place(WearCards.WIDTH, WearCards.CELL, min(studio.widthOf(gusts(), 15f) / studio.density, WearCards.CELL - 2 * SIDE), 91f)
    val clear = run {
        val dp = studio.density / studio.cell
        place.words.map { (it * dp).roundToInt() }.toIntArray()
    }

    /** Where a light behind the tree is held back: there, and along the hours. */
    val clearOfLight = clear + place.beside.map { (it * studio.density / studio.cell).roundToInt() }

    private fun gusts() = strings.get(R.string.card_wind_gusts_dir, "${speed(day.gust)} m/s", strings.get(compassShortRes(day.fromDeg)))

    private val view = TreeView(place.footX, place.footY, place.scale).inWind(day.wind(), studio.cell / studio.density)

    /** The cells of the tree alone, until the next picture. */
    fun paint(painter: TreePainter, isBlurred: Boolean = TreePainter.isBlurred(studio.cell.toFloat())): IntArray {
        painter.isShutterOpen = isBlurred
        painter.keepClear(clear)
        painter.paint(view, columns, columns, studio.cell / studio.density, if (studio.cell < 4) 1 else if (studio.cell < 7) 2 else 3, light, cells, snowLight, TreePainter.low(day.scene))
        return cells
    }

    fun tree(painter: TreePainter, isBlurred: Boolean = TreePainter.isBlurred(studio.cell.toFloat())) {
        paint(painter, isBlurred)
        for (r in 0 until columns) for (c in 0 until columns) {
            val argb = cells[r * columns + c]
            if (argb != 0) studio.rect(left + c * studio.cell, top + r * studio.cell, studio.cell, studio.cell, argb)
        }
    }

    private fun speed(ms: Float?) = ms?.let { "${it.roundToInt()}" } ?: "--"

    fun words() {
        studio.grid(pixelTinyIconGrid("wind"), x(SIDE), y(9f), (14f * studio.density / 20f).roundToInt(), one = CardStudio.Faint)
        studio.text(strings.get(R.string.card_wind_title), x(SIDE + 21f), y(23.3f), 13f, CardStudio.Faint, spacing = 1f, isHeading = true)
        compass()
        studio.fitted(gusts(), x(SIDE), y(158f), 15f, studio.px(WearCards.CELL - 2 * SIDE))
        val hours = day.snapshot.hourly.take(24)
        val figures = listOf(
            R.string.card_figure_highest to hours.maxOf { it.windExactMs!! },
            R.string.card_figure_gust to hours.maxOf { it.gustExactMs!! }
        )
        studio.text(strings.get(R.string.precip_next_24h), x(SIDE), y(195f), 11f, CardStudio.Faint, spacing = 0.6f, isHeading = true)
        figures.forEachIndexed { i, (name, value) ->
            val base = 213f + i * 37f
            studio.text(strings.get(name), x(SIDE), y(base), 12.5f, CardStudio.Muted)
            studio.text("${speed(value)} m/s", x(SIDE), y(base + 16f), 15f)
        }
        studio.rect(x(SIDE), y(304f), studio.px(WearCards.WIDTH - 2 * SIDE), min(studio.cell, 3), ChartRaster.GRID)
        val zone = ZoneId.of(day.place.timezoneId)
        val wide = (WearCards.WIDTH - 2 * SIDE) / STRIP.size
        STRIP.forEachIndexed { i, hour ->
            val h = day.snapshot.hourly[hour]
            val at = Instant.ofEpochSecond(h.epochSec).atZone(zone).hour
            val middle = SIDE + wide * (i + 0.5f)
            studio.textCentred(if (hour == 0) strings.get(R.string.time_now) else "${if (at % 12 == 0) 12 else at % 12}${if (at < 12) "AM" else "PM"}", x(middle), y(320f), 12f, CardStudio.Muted)
            val figure = speed(h.windExactMs)
            val half = (studio.widthOf(figure, 15f) + studio.px(15f)) / 2
            arrow(x(middle) - half + studio.px(5f), y(334f), h.windDirDeg)
            studio.text(figure, x(middle) - half + studio.px(15f), y(339.5f), 15f)
        }
    }

    /** One of eight ways, as over the chart of the wind. */
    private fun arrow(cx: Int, cy: Int, fromDeg: Float) {
        val eighth = (WindCompass.headDeg(fromDeg) / 45f).roundToInt() % 8
        var rows = if (eighth % 2 == 0) UP else UP_RIGHT
        repeat(eighth / 2) { rows = rows.indices.map { r -> rows.indices.map { c -> rows[rows.size - 1 - c][r] }.joinToString("") } }
        val dot = (1.45f * studio.density).roundToInt()
        rows.forEachIndexed { r, row -> row.forEachIndexed { c, s -> if (s == '#') studio.rect(cx + (c * 2 - rows.size) * dot / 2, cy + (r * 2 - rows.size) * dot / 2, dot, dot, CardStudio.Primary) } }
    }

    /** As `WindBentoCard` draws it. */
    private fun compass() {
        val card = studio.px(WearCards.CELL).toFloat()
        val cx = x(WearCards.CELL / 2)
        val cy = y(WearCards.CELL * (1f - WindCompass.CENTRE_ABOVE_BOTTOM))
        val cell = min(studio.cell, 3)
        val wide = card / cell
        val half = (wide * 0.27f).toInt() + 2
        val head = WindCompass.headDeg(day.fromDeg) * PI.toFloat() / 180f
        for (r in -half until half) for (c in -half until half) {
            val dx = c + 0.5f
            val dy = r + 0.5f
            val along = dx * sin(head) - dy * cos(head)
            val across = abs(dx * cos(head) + dy * sin(head))
            fun arrow(grow: Float): Boolean {
                val u = along / wide
                val onShaft = across <= max(wide * 0.0065f, 0.95f) + grow && (u in WindCompass.SHAFT_INNER..WindCompass.NOTCH || -u in WindCompass.SHAFT_INNER..WindCompass.DOT)
                val toTip = (WindCompass.TIP * wide + grow - along) / ((WindCompass.TIP - WindCompass.BARB) * wide)
                val barbs = WindCompass.NOTCH - (WindCompass.NOTCH - WindCompass.BARB) * across / (WindCompass.BARB_HALF * wide)
                return onShaft || (toTip >= 0f && across <= toTip * WindCompass.BARB_HALF * wide + grow && u >= barbs - grow / wide) || hypot(along + WindCompass.DOT * wide, across) <= WindCompass.DOT_RADIUS * wide + grow
            }
            val color = if (arrow(0f)) CardStudio.Primary else {
                val far = hypot(dx, dy) / wide
                if (far < WindCompass.INNER || far > WindCompass.OUTER || arrow(1.5f)) continue
                val deg = atan2(dx, -dy) * 180f / PI.toFloat()
                val tick = ((deg / WindCompass.TICK_STEP_DEG).roundToInt() * WindCompass.TICK_STEP_DEG + 360) % 360
                val isMajor = tick % WindCompass.MAJOR_STEP_DEG == 0
                if (!WindCompass.hasTick(tick) || abs(sin((deg - tick) * PI.toFloat() / 180f)) * far * wide > if (isMajor) max(wide * 0.0058f, 1f) else 0.55f) continue
                if (isMajor) 0x6BFFFFFF else 0x38FFFFFF
            }
            studio.rect(cx + c * cell, cy + r * cell, cell, cell, color)
        }
        listOf("N", "E", "S", "W").forEachIndexed { i, letter ->
            if (!WindCompass.showsLetter(i * 90f, day.fromDeg)) return@forEachIndexed
            val a = i * PI.toFloat() / 2f
            studio.textCentred(letter, (cx + card * WindCompass.LETTERS * sin(a)).roundToInt(), (cy - card * WindCompass.LETTERS * cos(a)).roundToInt() + studio.px(4.4f), 12f, CardStudio.Muted)
        }
        studio.textCentred(speed(day.speed), cx, (cy - card * 0.051f).roundToInt() + studio.px(7.5f), 21f)
        studio.textCentred("m/s", cx, (cy + card * 0.053f).roundToInt() + studio.px(4.4f), 12f)
    }

    companion object {
        private const val SIDE = 16f

        /** Where the tree stands: right of the compass and above the hours. */
        val VIEW = TreeView(238f, 287f, 11.0f)
        private val STRIP = listOf(0, 4, 8, 12, 16, 20)
        private val UP = listOf("...#...", "..###..", ".#####.", "...#...", "...#...", "...#...", "...#...")
        private val UP_RIGHT = listOf(".......", "..#####", "....###", "...####", "..###.#", ".###..#", "..#....")
    }
}
