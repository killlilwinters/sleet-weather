package com.sleetweather.app.postcard

import com.sleetweather.app.R
import com.sleetweather.app.mixColors
import com.sleetweather.app.widget.SeaFall
import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import com.sleetweather.core.shaders.bayer8
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The shapes people share, in cells. Times 4 no side is longer than 1280 px, which messengers leave alone, and
 * a cell then is a quarter of a JPEG block, so its edges fall together. Times 6 a story is 1080 x 1920.
 */
internal enum class Shape(val columns: Int, val rows: Int, val ratio: String) {
    PORTRAIT(256, 320, "4x5"), STORY(180, 320, "9x16"), LANDSCAPE(312, 208, "3x2")
}

internal object Paper {
    const val PAPER = 0xFFF4EDDC.toInt()
    const val SHADE = 0xFFE3D8C0.toInt()
    const val INK = 0xFF252547.toInt()
    const val SOFT_INK = 0xFF5B5474.toInt()
    const val MARK = 0xFFA99E8C.toInt()
    const val WHITE = 0xFFF6FAFF.toInt()
    const val PALE = 0xFFDDE7F2.toInt()
    const val DROP = 0x8C0A1118.toInt()
}

/** A small piece of the sky that an hour will have, for the ground of its stamp. [ahead] counts from now. */
internal fun PostcardScene.hourSky(ahead: Int, columns: Int, rows: Int): IntArray {
    // At the middle of the hour, and without what falls: the icon says that
    val scene = stateAt(ahead - local.minute / 60f + 0.5f).copy(precipIntensity = 0f)
    return StillSky.paint(scene, StillSkyView(columns, rows, rows * 2, hasDisc = false, discX = -1f, seed = ahead))
}

/** Direction A: a printed card, on which the coming hours are a strip of stamps. */
internal object StampCard {

    /**
     * The words on the paper and what is left for the picture. A long name or condition takes a second line,
     * and the picture gives way. A story keeps clear of what the apps lay over its top and bottom.
     */
    class Plan(scene: PostcardScene, val shape: Shape) {
        private val isStory = shape == Shape.STORY
        val isWide = shape == Shape.LANDSCAPE
        val art = if (shape == Shape.PORTRAIT) 3 else 2
        val foot = shape.rows - if (isStory) 36 else 18
        val stampsTop = if (isStory) 42 else EDGE + 7
        val temp = PostcardType.large(scene.tempText, if (isWide) 44 else 56, WidgetFace.LIGHT)
        private val width = shape.columns - 2 * EDGE
        private val besideTemp = width - temp.width - 9

        private val beside: List<PostcardCanvas.Line> = if (scene.isPlaceHidden) emptyList() else wrapped(scene.condition, besideTemp) { PostcardType.pixel(it) }

        /** One word that is too long to stand beside the temperature stands over it. */
        private val isOver = beside.any { it.width > besideTemp }
        val condition: List<PostcardCanvas.Line> = if (isOver) wrapped(scene.condition, width) { PostcardType.pixel(it) } else beside
        val conditionFoot = if (isOver) foot - temp.ascent - 9 else foot
        val name: List<PostcardCanvas.Line> = nameIn(scene.title, if (isStory || isOver) width else besideTemp, if (isWide) 28 else 32)
        val nameFoot = minOf(
            if (condition.isEmpty()) foot else conditionFoot - LINE * condition.size - 3,
            if (isStory) foot - temp.ascent - 10 else foot
        )
        val picture = Box(EDGE, EDGE, shape.columns - EDGE, minOf(nameFoot - (name.size - 1) * NAME_LINE - name.first().ascent, foot - temp.ascent) - 8)

        private companion object {
            const val EDGE = 9
            const val LINE = 17

            fun wrapped(text: String, room: Int, line: (String) -> PostcardCanvas.Line): List<PostcardCanvas.Line> {
                val whole = line(text)
                if (whole.width <= room || ' ' !in text) return listOf(whole)
                val words = text.split(' ')
                val (first, second) = (1 until words.size).map { words.take(it).joinToString(" ") to words.drop(it).joinToString(" ") }.minBy { (a, b) -> maxOf(line(a).width, line(b).width) }
                return listOf(line(first), line(second))
            }

            /** In one line where that is large enough, else in two. */
            fun nameIn(name: String, room: Int, em: Int): List<PostcardCanvas.Line> {
                if (!PostcardType.isInter(name)) return listOf(PostcardType.name(name, room, listOf(em)))
                for (size in em downTo 22) PostcardType.large(name, size).let { if (it.width <= room) return listOf(it) }
                for (size in 24 downTo 11) wrapped(name, room) { PostcardType.large(it, size) }.let { lines -> if (lines.all { it.width <= room }) return lines }
                return listOf(PostcardType.large(name, 11))
            }
        }
    }

    const val NAME_LINE = 24

    /** What is printed on the paper, with the picture that [picture] paints into its box. [lit] is a stamp that a film has come to. */
    fun paint(scene: PostcardScene, shape: Shape, hasMark: Boolean = true, lit: Int = -1, picture: (PostcardCanvas, Plan) -> Unit = { card, plan -> print(card, scene, plan) }): PostcardCanvas {
        val plan = Plan(scene, shape)
        val card = PostcardCanvas(shape.columns, shape.rows)
        val box = plan.picture
        picture(card, plan)
        // Paper all around it, so a picture may be painted larger than its box
        for (y in 0 until card.rows) for (x in 0 until card.columns) {
            if (x < box.left || x >= box.right || y < box.top || y >= box.bottom) card.put(x, y, Paper.PAPER)
        }
        for (x in box.left - 1..box.right) { card.put(x, box.top - 1, Paper.SHADE); card.put(x, box.bottom, Paper.SHADE) }
        for (y in box.top - 1..box.bottom) { card.put(box.left - 1, y, Paper.SHADE); card.put(box.right, y, Paper.SHADE) }

        card.draw(plan.temp, box.right - plan.temp.width, plan.foot, Paper.INK)
        plan.name.asReversed().forEachIndexed { up, line -> card.draw(line, box.left, plan.nameFoot - up * NAME_LINE, Paper.INK) }
        plan.condition.asReversed().forEachIndexed { up, line -> card.draw(line, box.left, plan.conditionFoot - up * 17, Paper.SOFT_INK) }
        // Small and pale, like the printer's line on a real card
        if (hasMark) card.draw(PostcardType.tiny("SLEET WEATHER"), box.left, plan.foot + 11, Paper.MARK)
        val strip = stamps(card, scene, box.right - 7, plan.stampsTop, 4, lit)
        postmark(card, scene, strip, box, building = scene.buildingAt(box.width, plan.art, plan.isWide))
        return card
    }

    /** The sky, the city before it, and what falls before both. */
    fun print(card: PostcardCanvas, scene: PostcardScene, plan: Plan) {
        val box = plan.picture
        card.blit(scene.sky(box.width, box.height, disc = scene.discAt(box.width, plan.art, plan.isWide, high = if (plan.shape == Shape.STORY) 0.78f else 0.42f)), box.width, box.left, box.top)
        val city = scene.city(box.width, plan.art, box.left, box.bottom, plan.isWide)
        card.blit(city.pixels, city.columns, city.left, city.top, box)
        fall(card, scene, box, 0.37f)
    }

    /** Rain or snow close by, at [t] of a loop. */
    fun fall(card: PostcardCanvas, scene: PostcardScene, box: Box, t: Float, state: WeatherSceneState = scene.state) {
        if (state.precipIntensity <= 0f) return
        val seen = IntArray(box.width * box.height) { card[box.left + it % box.width, box.top + it / box.width] }
        SeaFall(box.width, box.height, CELL_DP, state, scene.place.id.hashCode()).draw(seen, t, BooleanArray(seen.size))
        card.blit(seen, box.width, box.left, box.top)
    }

    /** A cell on a phone that shows the card from edge to edge. */
    private const val CELL_DP = 1.6f

    /**
     * The coming hours on a strip that has not been torn apart, its right upper corner at [right] and [top].
     * An hour without a temperature or an icon has no stamp. The value of a stamp is the temperature.
     */
    fun stamps(card: PostcardCanvas, scene: PostcardScene, right: Int, top: Int, count: Int, lit: Int = -1): Box {
        val hours = scene.hours.withIndex().drop(1).take(count).filter { it.value.tempC != null && it.value.icon != null }
        // "-10" and "102" need more room than "12"
        val stamp = if (hours.any { PostcardType.pixel("${it.value.tempC}").width > 17 }) 36 else 32
        val isWet = hours.any { (it.value.chancePct ?: 0) >= 10 }
        val field = if (isWet) 28 else 22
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
            if (isPaper(x, y)) card.put(x, y, Paper.PAPER) else if (isPaper(x - 1, y - 1) || isPaper(x - 2, y - 2)) card.put(x, y, 0x660A1118)
        }
        hours.forEachIndexed { i, (ahead, hour) ->
            val left = box.left + 1 + i * stamp
            val middle = left + 2 + (stamp - 5) / 2
            if (i == lit) card.rect(left + 1, top + 1, stamp - 3, height - 2, 0x99FFCB6C.toInt())
            val label = PostcardType.tiny(scene.hourLabel(ahead, hour.hour))
            card.draw(label, middle - label.width / 2, top + 7, if (i == lit) Paper.INK else Paper.SOFT_INK)
            card.blit(scene.hourSky(ahead, stamp - 5, field), stamp - 5, left + 2, top + 9)
            card.weatherIcon(hour.icon!!, left + 2 + (stamp - 5 - 20) / 2, top + 11)
            hour.chancePct?.takeIf { it >= 10 }?.let {
                val chance = PostcardType.tiny(scene.strings.get(R.string.percent, it))
                card.draw(chance, middle - chance.width / 2, top + 9 + field - 2, Paper.WHITE, 0xB00A1118.toInt())
            }
            val temp = PostcardType.pixel("${hour.tempC}°")
            // The degree sign hangs over, but stays on the stamp
            card.draw(temp, minOf(middle - PostcardType.pixel("${hour.tempC}").width / 2, left + stamp - 3 - temp.width), top + 9 + field + 15, Paper.INK)
        }
        return box
    }

    /** Day and time in the ring, all figures, so it is the same in every language. It is the moment that the weather is of. */
    fun postmark(card: PostcardCanvas, scene: PostcardScene, strip: Box, picture: Box, building: Float) {
        val isRight = building < 0.5f
        val radius = 22
        val isNarrow = strip.left - picture.left < 2 * radius
        // In a narrow picture it goes under the strip, on the side where no building stands
        val cx = if (isNarrow) { if (isRight) strip.right - 24 else strip.left + 21 } else strip.left - radius + 5
        val cy = if (isNarrow) strip.bottom + radius - 4 else strip.top + strip.height / 2 + 7
        // Dark ink or light, by how bright it is all around
        var brightness = 0.0
        for (y in cy - radius..cy + radius) for (x in cx - radius..cx + radius) card[x, y].let {
            brightness += 0.3 * (it ushr 16 and 0xFF) + 0.59 * (it ushr 8 and 0xFF) + 0.11 * (it and 0xFF)
        }
        val isDark = brightness / ((2 * radius + 1) * (2 * radius + 1)) < 122
        fun stamp(x: Int, y: Int, isFigure: Boolean = false) {
            // The rubber does not print evenly
            if (!isFigure && bayer8(x * 3 + y, y * 5 + x) > 0.9f) return
            if (x !in picture.left until picture.right) return
            val isOnStamp = x in strip.left until strip.right && y in strip.top until strip.bottom
            card.put(x, y, if (isOnStamp || !isDark) 0xE0252547.toInt() else 0xDDE9EEFF.toInt())
        }
        for (y in cy - radius..cy + radius) for (x in cx - radius..cx + radius) {
            val d = hypot(x - cx + 0f, y - cy + 0f)
            if (d in radius - 0.6f..radius + 0.5f || d in radius - 3.4f..radius - 2.5f) stamp(x, y)
        }
        // Waves that run out over the sky
        val (from, to) = if (isNarrow && !isRight) cx + radius + 3 to minOf(cx + radius + 44, picture.left + (building * picture.width).toInt() - 12) else cx - radius - 38 to cx - radius - 3
        for (line in 0 until 4) for (x in from..to) stamp(x, cy - 9 + line * 6 + (sin(x * 2 * PI / 14) * 1.6).roundToInt())
        val date = scene.local.toLocalDate()
        val day = date.format(DateTimeFormatter.ofPattern(dayPattern(scene.strings.locale)))
        val (time, period) = scene.clock().let { it.trimEnd('A', 'P', 'M') to it.takeLastWhile { c -> c.isLetter() } }
        val lines = when {
            scene.isPlaceHidden -> listOf("$day" to -1, "${date.year}" to 8)
            period.isEmpty() -> listOf(day to -6, time to 3, "${date.year}" to 12)
            else -> listOf("$day" to -6, time to 3, period to 12)
        }
        lines.forEach { (text, down) ->
            val line = PostcardType.tiny(text)
            line.cells(cx - line.width / 2, cy + down) { x, y -> stamp(x, y, isFigure = true) }
        }
    }

    /** Day and month in the order of the language, as "30.12" or "12/30". */
    private fun dayPattern(locale: Locale): String =
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
            .replace(Regex("[^dM./-]"), "").trim('.', '/', '-').replace(Regex("d+"), "d").replace(Regex("M+"), "M")
}

/** Direction B: nothing but the sky and the city, the temperature as large as the weather, the hours on glass. */
internal object GlassPoster {
    fun paint(scene: PostcardScene, shape: Shape, art: Int = if (shape == Shape.PORTRAIT) 3 else 2): PostcardCanvas {
        val card = PostcardCanvas(shape.columns, shape.rows)
        val ground = if (shape == Shape.LANDSCAPE) 46 else 66
        val horizon = shape.rows - ground
        val at = scene.buildingAt(card.columns, art, isWide = false)
        card.blit(scene.sky(card.columns, horizon, disc = (if (at > 0.5f) at + 0.2f else at - 0.2f) to if (scene.state.solarElevationDeg < 10f) 0.62f else 0.40f), card.columns, 0, 0)
        // In the open sky beside the landmark, over the roofs
        val temp = PostcardType.large(scene.tempText, 92, WidgetFace.LIGHT)
        card.draw(temp, if (at > 0.5f) 14 else card.columns - 14 - temp.width, horizon - 92, Paper.WHITE, Paper.DROP)
        val city = scene.city(card.columns, art, 0, horizon)
        card.blit(city.pixels, city.columns, city.left, city.top)
        // The ground goes on as in front of a stage
        val ink = city.look.light.ink
        val deep = mixColors(ink, 0xFF000000.toInt(), 0.35f)
        for (y in horizon until card.rows) for (x in 0 until card.columns) {
            val down = (y - horizon) / ground.toFloat()
            card.put(x, y, if (down * 1.2f - 0.1f > bayer8(x, y)) deep else ink)
        }
        val foot = card.rows - 14
        val name = PostcardType.name(scene.place.name, card.columns - 32, listOf(38, 34, 30, 26, 22), WidgetFace.REGULAR)
        card.draw(name, 16, foot - 19, Paper.WHITE)
        card.draw(PostcardType.pixel(scene.condition), 16, foot, Paper.PALE)
        hours(card, scene, card.columns - 10, 10)
        return card
    }

    private fun hours(card: PostcardCanvas, scene: PostcardScene, right: Int, top: Int) {
        val hours = scene.hours.withIndex().drop(1).take(4).filter { it.value.tempC != null && it.value.icon != null }
        val isWet = hours.any { (it.value.chancePct ?: 0) >= 10 }
        val pitch = 31
        val box = Box(right - hours.size * pitch - 8, top, right, top + if (isWet) 61 else 50)
        card.glass(box, 16f, frost = 3, most = 0.46f, tint = 0.12f)
        hours.forEachIndexed { i, (ahead, hour) ->
            val middle = box.left + 4 + pitch / 2 + i * pitch
            val label = PostcardType.tiny(scene.hourLabel(ahead, hour.hour))
            card.draw(label, middle - label.width / 2, top + 11, Paper.PALE)
            card.weatherIcon(hour.icon!!, middle - 10, top + 14)
            hour.chancePct?.takeIf { it >= 10 }?.let {
                val chance = PostcardType.tiny(scene.strings.get(R.string.percent, it))
                card.draw(chance, middle - chance.width / 2, top + 38, 0xFF8FD3F7.toInt())
            }
            val temp = PostcardType.pixel("${hour.tempC}°")
            card.draw(temp, middle - PostcardType.pixel("${hour.tempC}").width / 2, box.bottom - 6, Paper.WHITE)
        }
    }
}

/** Direction C: the picture itself is the forecast. From left to right the sky and the city are those of the coming hours. */
internal object HoursPanorama {
    /** Skies to an hour. With one, the change takes the whole way from one hour to the next. */
    private const val STEPS = 1

    fun paint(scene: PostcardScene, shape: Shape, count: Int, art: Int = 2): PostcardCanvas {
        val card = PostcardCanvas(shape.columns, shape.rows)
        val ground = if (shape == Shape.LANDSCAPE) 42 else 74
        val horizon = shape.rows - ground
        val pitch = card.columns / count.toFloat()
        val steps = (count - 1) * STEPS + 1
        val states = List(steps) { scene.stateAt(it / STEPS.toFloat()) }
        val isNight = states.map { it.solarElevationDeg < -0.8f }
        // The sun stands over the hours that have it, and the moon over those of the night
        val skies = states.mapIndexed { i, state ->
            scene.sky(card.columns, horizon, state, if (isNight[i]) 1f - 0.5f / count to 0.34f else (if (state.solarElevationDeg < 11f) 0.5f / count + 0.03f to 0.68f else 0.5f / count + 0.02f to 0.62f))
        }
        val cities = states.map { scene.city(card.columns, art, 0, horizon, state = it) }
        // Each moment goes over into the next through the grid of the dither
        fun stepAt(x: Int, y: Int): Int {
            val at = ((x + 0.5f) / pitch - 0.5f) * STEPS
            val low = floor(at).toInt()
            return (low + if (at - low > bayer8(x, y)) 1 else 0).coerceIn(0, steps - 1)
        }
        for (y in 0 until horizon) for (x in 0 until card.columns) card.put(x, y, skies[stepAt(x, y)][y * card.columns + x])
        val first = cities.first()
        for (i in first.pixels.indices) {
            val x = first.left + i % first.columns
            val y = first.top + i / first.columns
            card.put(x, y, cities[stepAt(x, y)].pixels[i])
        }
        for (y in horizon until card.rows) for (x in 0 until card.columns) {
            val ink = cities[stepAt(x, y)].look.light.ink
            card.put(x, y, if ((y - horizon) / ground.toFloat() > bayer8(x, y)) mixColors(ink, 0xFF000000.toInt(), 0.35f) else ink)
        }
        val base = if (shape == Shape.LANDSCAPE) card.rows - 20 else horizon + 26
        scene.hours.take(count).forEachIndexed { i, hour ->
            val middle = ((i + 0.5f) * pitch).roundToInt()
            card.draw(PostcardType.pixel("${hour.tempC}°"), middle - PostcardType.pixel("${hour.tempC}").width / 2, base, Paper.WHITE)
            val chance = hour.chancePct?.takeIf { it >= 10 }?.let { PostcardType.tiny(scene.strings.get(R.string.percent, it)) }
            val label = PostcardType.tiny(scene.hourLabel(i, hour.hour))
            card.draw(label, middle - label.width / 2, base + 10, Paper.PALE)
            chance?.let { card.draw(it, middle - it.width / 2, base - 16, 0xFF8FD3F7.toInt()) }
        }
        val name = PostcardType.name(scene.place.name, card.columns - 32, listOf(38, 32, 26))
        if (shape == Shape.LANDSCAPE) {
            card.draw(name, 14, 38, Paper.WHITE, Paper.DROP)
            card.draw(PostcardType.pixel(scene.condition), 14, 57, Paper.WHITE, Paper.DROP)
        } else {
            card.draw(PostcardType.name(scene.place.name, card.columns - 32, listOf(30, 26)), 14, card.rows - 11, Paper.WHITE)
        }
        return card
    }
}
