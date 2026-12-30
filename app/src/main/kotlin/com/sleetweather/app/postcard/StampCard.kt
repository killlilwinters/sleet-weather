package com.sleetweather.app.postcard

import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import com.sleetweather.core.shaders.bayer8
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A printed card: the picture of the city on cream paper, the words below it, and in its corner the coming
 * hours as a strip of stamps with a postmark that says when.
 *
 * A long name or condition takes a second line, and the picture gives way. A story keeps clear of what the
 * apps lay over its top and bottom.
 */
internal class StampCard(content: PostcardContent, type: PostcardType, shape: PostcardShape) : PostcardDesign(content, type, shape) {
    private val isStory = shape == PostcardShape.STORY
    private val isWide = shape == PostcardShape.WIDE
    private val foot = shape.rows - if (isStory) 36 else 18
    private val width = shape.columns - 2 * EDGE

    private val temp = type.large(content.temp, if (isWide) 44 else 56, WidgetFace.LIGHT)
    private val besideTemp = width - temp.width - 9
    private val beside: List<PostcardCanvas.Line> = content.subtitle?.let { text -> PostcardType.wrapped(text, besideTemp) { type.pixel(it) } }.orEmpty()

    /** One word that is too long to stand beside the temperature stands over it. */
    private val isOver = beside.any { it.width > besideTemp }
    private val condition = if (isOver) PostcardType.wrapped(content.condition, width) { type.pixel(it) } else beside
    private val conditionFoot = if (isOver) foot - temp.ascent - 9 else foot
    private val title = type.title(content.title, if (isStory || isOver) width else besideTemp, if (isWide) 28 else 32)
    private val titleFoot = minOf(
        // Clear of the printer's line, as a "y" hangs down
        if (condition.isEmpty()) foot - 5 else conditionFoot - LINE * condition.size - 3,
        if (isStory) foot - temp.ascent - 10 else foot
    )

    /** What is left for the picture. */
    val box = Box(EDGE, EDGE, shape.columns - EDGE, minOf(titleFoot - (title.size - 1) * NAME_LINE - title.first().ascent, foot - temp.ascent) - 8)
    private val stampsTop = if (isStory) 42 else EDGE + 7

    override val view: PostcardView = run {
        val art = if (shape == PostcardShape.PORTRAIT) 3 else 2
        // In a wide one the stamps have the right
        val at = if (isWide) 0.26f.let { maxOf(it, PostcardView.placeOf(content, box.width, art, it, it)).coerceAtMost(0.4f) } else PostcardView.placeOf(content, box.width, art, 0.34f, 0.66f)
        val high = if (isStory) 0.78f else 0.42f
        PostcardView(content, box.width, box.height, ground = 0, art, at) { state ->
            // A low sun is down at the roofs
            val isLow = state.condition == WeatherCondition.SUNSET || state.condition == WeatherCondition.FOG
            val low = if (isLow) 0.66f else 0.54f
            Disc(x = when { isWide -> 0.60f; at > 0.5f -> 0.27f; else -> 0.75f }, y = if (isLow || isWide) maxOf(low, if (isWide) 0f else high) else high)
        }
    }

    private val hours = content.hours(STAMPS)
    override val filmedHours get() = STAMPS
    private val grounds = hours.associate { it.ahead to hourSky(it) }

    /** "-10" and "102" need more room than "12". */
    private val stamp = if (hours.any { type.pixel(it.temp.trimEnd('°')).width > 17 }) 36 else 32
    private val field = if (hours.any { it.chance != null }) 28 else 22

    /** A small piece of the sky that an hour will have, without what falls: the icon says that. */
    private fun hourSky(hour: PostcardHour): IntArray {
        val scene = content.stateOfHour(hour.ahead).copy(precipIntensity = 0f)
        return StillSky.paint(scene, StillSkyView(STAMP_SKY, STAMP_SKY, STAMP_SKY * 2, hasDisc = false, discX = -1f, seed = hour.ahead))
    }

    override fun paint(picture: PostcardCanvas, lit: Int): PostcardCanvas {
        val card = PostcardCanvas(shape.columns, shape.rows)
        card.rect(0, 0, card.columns, card.rows, PAPER)
        card.blit(picture.cells, picture.columns, box.left, box.top)
        for (x in box.left - 1..box.right) { card.put(x, box.top - 1, SHADE); card.put(x, box.bottom, SHADE) }
        for (y in box.top - 1..box.bottom) { card.put(box.left - 1, y, SHADE); card.put(box.right, y, SHADE) }

        card.draw(temp, box.right - temp.width, foot, INK)
        title.asReversed().forEachIndexed { up, line -> card.draw(line, box.left, titleFoot - up * NAME_LINE, INK) }
        condition.asReversed().forEachIndexed { up, line -> card.draw(line, box.left, conditionFoot - up * LINE, SOFT_INK) }
        // Small and pale, like the printer's line on a real card
        card.draw(type.tiny(PRINTER), box.left, foot + 11, MARK)
        postmark(card, stamps(card, box.right - 7, stampsTop, lit))
        return card
    }

    /**
     * The coming hours on a strip that has not been torn apart, its right upper corner at [right] and [top].
     * The value of a stamp is the temperature. [lit] is the hour that a film has come to.
     */
    private fun stamps(card: PostcardCanvas, right: Int, top: Int, lit: Int): Box {
        val height = 9 + field + 19
        val box = Box(right - hours.size * stamp - 1, top, right, top + height)
        if (hours.isEmpty()) return box
        fun isPaper(x: Int, y: Int): Boolean {
            val column = x - box.left
            val row = y - box.top
            if (column !in 0 until box.width || row !in 0 until box.height) return false
            if ((row == 0 || row == box.height - 1) && column % 3 == 1) return false
            return !(column % stamp == 0 && row % 3 == 1)
        }
        for (y in box.top - 1..box.bottom + 1) for (x in box.left - 1..box.right + 1) {
            if (isPaper(x, y)) card.put(x, y, PAPER) else if (isPaper(x - 1, y - 1) || isPaper(x - 2, y - 2)) card.put(x, y, SHADOW)
        }
        hours.forEachIndexed { i, hour ->
            val left = box.left + 1 + i * stamp
            val inside = stamp - 5
            val middle = left + 2 + inside / 2
            val isLit = hour.ahead == lit
            if (isLit) card.rect(left + 1, top + 1, stamp - 3, height - 2, LAMP)
            val label = type.tiny(hour.label)
            card.draw(label, middle - label.width / 2, top + 7, if (isLit) INK else SOFT_INK)
            card.blit(grounds.getValue(hour.ahead), STAMP_SKY, left + 2, top + 9, Box(left + 2, top + 9, left + 2 + inside, top + 9 + field))
            card.weatherIcon(hour.icon, left + 2 + (inside - 20) / 2, top + 11)
            hour.chance?.let {
                val chance = type.tiny(it)
                card.draw(chance, middle - chance.width / 2, top + 9 + field - 2, WHITE, 0xB00A1118.toInt())
            }
            val temp = type.pixel(hour.temp)
            // The degree sign hangs over, but stays on the stamp
            card.draw(temp, minOf(middle - type.pixel(hour.temp.trimEnd('°')).width / 2, left + stamp - 3 - temp.width), top + 9 + field + 15, INK)
        }
        return box
    }

    /** Day and time in the ring, all figures, in the order of the language. It is the moment that the weather is of. */
    private fun postmark(card: PostcardCanvas, strip: Box) {
        val isRight = view.at < 0.5f
        val isNarrow = strip.left - box.left < 2 * RADIUS
        // In a narrow picture it goes under the strip, on the side where no building stands
        val cx = if (isNarrow) { if (isRight) strip.right - 24 else strip.left + 21 } else strip.left - RADIUS + 5
        val cy = if (isNarrow) strip.bottom + RADIUS - 4 else strip.top + strip.height / 2 + 7
        // Dark ink or light, by how bright it is all around
        var brightness = 0.0
        for (y in cy - RADIUS..cy + RADIUS) for (x in cx - RADIUS..cx + RADIUS) card[x, y].let {
            brightness += 0.3 * (it ushr 16 and 0xFF) + 0.59 * (it ushr 8 and 0xFF) + 0.11 * (it and 0xFF)
        }
        val isDark = brightness / ((2 * RADIUS + 1) * (2 * RADIUS + 1)) < 122
        fun stamp(x: Int, y: Int, isFigure: Boolean = false) {
            // The rubber does not print evenly
            if (!isFigure && bayer8(x * 3 + y, y * 5 + x) > 0.9f) return
            if (x !in box.left until box.right) return
            val isOnStamp = x in strip.left until strip.right && y in strip.top until strip.bottom
            card.put(x, y, if (isOnStamp || !isDark) 0xE0252547.toInt() else 0xDDE9EEFF.toInt())
        }
        for (y in cy - RADIUS..cy + RADIUS) for (x in cx - RADIUS..cx + RADIUS) {
            val d = hypot(x - cx + 0f, y - cy + 0f)
            if (d in RADIUS - 0.6f..RADIUS + 0.5f || d in RADIUS - 3.4f..RADIUS - 2.5f) stamp(x, y)
        }
        // Waves that run out over the sky
        val (from, to) = if (isNarrow && !isRight) cx + RADIUS + 3 to minOf(cx + RADIUS + 44, box.left + (view.at * box.width).toInt() - 12) else cx - RADIUS - 38 to cx - RADIUS - 3
        for (line in 0 until 4) for (x in from..to) stamp(x, cy - 9 + line * 6 + (sin(x * 2 * PI / 14) * 1.6).roundToInt())

        val day = content.date.format(DateTimeFormatter.ofPattern(dayPattern(content.strings.locale), Locale.ROOT))
        val year = "${content.date.year}"
        val clock = content.clock
        val time = clock?.trimEnd('A', 'P', 'M')
        val lines = when {
            clock == null || time == null -> listOf(day to -1, year to 8)
            time == clock -> listOf(day to -6, time to 3, year to 12)
            else -> listOf(day to -6, time to 3, clock.removePrefix(time) to 12)
        }
        lines.forEach { (text, down) ->
            val line = type.tiny(text)
            line.cells(cx - line.width / 2, cy + down) { x, y -> stamp(x, y, isFigure = true) }
        }
    }

    companion object {
        private const val EDGE = 9
        private const val LINE = 17
        private const val STAMPS = 4

        /** Room for the ground of the largest stamp. */
        private const val STAMP_SKY = 31
        private const val RADIUS = 22

        /** The app's name is the same in every language. */
        private const val PRINTER = "SLEET WEATHER"

        private const val PAPER = 0xFFF4EDDC.toInt()
        private const val SHADE = 0xFFE3D8C0.toInt()
        private const val INK = 0xFF252547.toInt()
        private const val SOFT_INK = 0xFF5B5474.toInt()
        private const val MARK = 0xFFA99E8C.toInt()
        private const val SHADOW = 0x660A1118
        private const val LAMP = 0x99FFCB6C.toInt()

        /** Day and month in the order of the language, as "30.12" or "12/30". */
        fun dayPattern(locale: Locale): String =
            DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
                .replace(Regex("[^dM./-]"), "").trim('.', '/', '-').replace(Regex("d+"), "d").replace(Regex("M+"), "M")
    }
}
