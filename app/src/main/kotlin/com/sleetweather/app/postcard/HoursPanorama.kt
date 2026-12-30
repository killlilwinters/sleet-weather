package com.sleetweather.app.postcard

import com.sleetweather.core.data.SUNRISE_ELEVATION_DEG
import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.LivingStars
import com.sleetweather.core.shaders.bayer8
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The picture itself is the forecast: from left to right the sky and the city are those of the coming hours,
 * each of which goes over into the next through the grid of the dither.
 *
 * It has something to say on a quiet day too. The sun stands over this hour as high as it really is, a line
 * of dots goes on along its way, and the light of each hour comes from where it will be then. After dark
 * there is the way of the moon while it is up, and every hour has the stars that it will have.
 */
internal class HoursPanorama(content: PostcardContent, type: PostcardType, shape: PostcardShape) : PostcardDesign(content, type, shape) {
    private val isStory = shape == PostcardShape.STORY
    private val isWide = shape == PostcardShape.WIDE

    val hours = content.hoursFromNow(if (isWide) 6 else if (isStory) 4 else 5)
    private val pitch = shape.columns / hours.size.toFloat()
    private val isWet = hours.any { it.chance != null }

    /** Clear of what the apps lay over the bottom of a story. */
    private val foot = shape.rows - if (isStory) 40 else 14
    private val title = type.title(content.title, shape.columns - 2 * MARGIN, if (isWide) 36 else 32)
    private val condition = content.subtitle?.let { text -> PostcardType.wrapped(text, shape.columns - 2 * MARGIN) { type.pixel(it) } }.orEmpty()
    private val titleFoot = if (isWide) 14 + title.first().ascent + (title.size - 1) * NAME_LINE else foot - condition.size * 17 - 2

    /** The feet of the temperatures. */
    private val base = if (isWide) shape.rows - 20 else titleFoot - (title.size - 1) * NAME_LINE - title.first().ascent - 23
    private val horizon = base - 17 - (if (isWet) 9 else 0) - 5

    override val view: PostcardView = run {
        val art = if (isStory) 2 else if (isWide) 2 else 3
        PostcardView(content, shape.columns, horizon, shape.rows - horizon, art, PostcardView.placeOf(content, shape.columns, art, 0.34f, 0.66f)) { Disc(0.5f, 0.5f) }
    }

    val states: List<WeatherSceneState> = hours.map { content.stateOfHour(it.ahead) }
    private val isNight = states.map { it.solarElevationDeg < SUNRISE_ELEVATION_DEG }

    private fun middle(i: Int) = (i + 0.5f) / hours.size

    /** The hour that the sun stands over, -1 where this one is dark: it is where it is now, and not where it will be. */
    private val sunHour = if (isNight[0]) -1 else 0

    /** How high the moon really is, for each hour of the night. */
    private val moonHeights = hours.mapIndexed { i, hour -> content.moonAltitude(hour.ahead.toFloat())?.takeIf { isNight[i] && it > LOWEST_MOON_DEG } }

    /** The first hour that has the moon in it. If it is not up at all it has the place that the app always gives it, in the last. */
    private val moonHour = moonHeights.indexOfFirst { it != null }.takeIf { it >= 0 } ?: isNight.lastIndexOf(true)

    /** Where each hour has its light from. The night has one moon and so one light. */
    val discs: List<Disc> = run {
        val moon = if (moonHour < 0) null else moonHeights[moonHour].let { altitude ->
            val isUnderWords = isWide && middle(moonHour) * shape.columns - 24 < MARGIN + (title + condition).maxOf { it.width }
            val high = altitude?.let(::height) ?: 0.3f
            Disc(middle(moonHour), if (isWide) maxOf(high, if (isUnderWords) 0.58f else 0.40f) else high)
        }
        List(hours.size) { i -> if (isNight[i]) moon!! else Disc(middle(if (content.isPlaceHidden) 0 else i), height(states[i].solarElevationDeg)) }
    }

    /** How far down the sky a height in degrees is: the horizon behind the houses, and high noon below the name. */
    private fun height(degrees: Float): Float {
        val top = if (isWide) 0.50f else if (isStory) 0.42f else 0.30f
        val risen = sin(degrees.coerceIn(-8f, 65f) * PI.toFloat() / 180f) / sin(65f * PI.toFloat() / 180f)
        return HORIZON - (HORIZON - top) * risen
    }

    /** Which hour a cell shows: more and more of the next one, the further on it is. */
    private fun hourAt(x: Int, y: Int): Int {
        val at = (x + 0.5f) / pitch - 0.5f
        val low = floor(at).toInt()
        return (low + if (at - low > bayer8(x, y)) 1 else 0).coerceIn(0, hours.lastIndex)
    }

    private val hourOf = IntArray(view.width * view.height) { hourAt(it % view.width, it / view.width) }

    /**
     * A part of the sky that is painted at once, as it is the same weather in the same light. The light of the
     * day moves on with the sun in steps of half an hour, [step], and that of the night is where the moon is.
     */
    private inner class Piece(val hour: Int, val step: Int?, val cells: BooleanArray) {
        fun light(moon: Disc?): Disc = when {
            isNight[hour] -> moon ?: discs[hour]
            step == null -> discs[hour]
            else -> Disc(step * pitch / 2f / view.width, heightAlong(step / 2f - 0.5f, isNight = false))
        }
    }

    private val storm = states.indexOfFirst { it.condition == WeatherCondition.THUNDERSTORM }

    private val pieces: List<Piece> = run {
        val found = LinkedHashMap<Pair<Int, Int?>, BooleanArray>()
        for (cell in 0 until view.width * horizon) {
            val x = cell % view.width
            val y = cell / view.width
            val hour = hourOf[cell]
            val step = if (hour == storm || isNight[hour] || content.isPlaceHidden) null else {
                val at = (x + 0.5f) / (pitch / 2f)
                val low = floor(at).toInt()
                low + if (at - low > bayer8(x + 3, y + 5)) 1 else 0
            }
            found.getOrPut(hour to step) { BooleanArray(view.width * horizon) }[cell] = true
        }
        found.map { (key, cells) -> Piece(key.first, key.second, cells) }
    }

    /** City and ground, which nothing moves: 0 where the sky is. */
    private val front: IntArray = run {
        val fronts = states.map { state ->
            val city = view.city(state)
            PostcardCanvas(view.width, view.height).also { front ->
                front.blit(city.pixels, city.columns, city.left, city.top)
                for (y in horizon until view.height) for (x in 0 until view.width) front.put(x, y, view.groundAt(x, y, city.look))
            }
        }
        IntArray(hourOf.size) { fronts[hourOf[it]].cells[it] }
    }

    /** What falls in each hour, and where it may not. */
    private val falls = states.mapIndexedNotNull { i, state ->
        view.fall(state)?.let { it to BooleanArray(hourOf.size) { cell -> view.words[cell] || hourOf[cell] != i } }
    }

    /** The hours beside each other, with the sun or the moon over the first that has it. */
    private fun picture(): PostcardCanvas {
        val sky = IntArray(view.width * horizon)
        pieces.forEach { view.sky(states[it.hour], it.light(null), hasDisc = false, strikes = if (it.hour == storm) middle(storm) else null, only = it.cells, into = sky) }
        for (hour in setOf(sunHour, moonHour)) if (hour >= 0) {
            // All of it in its own weather: one that the next hour eats into has lost its shape
            view.sky(states[hour], discs[hour], only = BooleanArray(sky.size) { isOn(discs[hour], it) }, into = sky)
        }
        return finished(sky, discs.getOrNull(sunHour), discs.getOrNull(moonHour), PostcardView.STILL_AT)
    }

    private fun finished(sky: IntArray, sun: Disc?, moon: Disc?, fallen: Float): PostcardCanvas {
        trails(sky, sun, moon)
        val picture = PostcardCanvas(view.width, view.height)
        for (cell in picture.cells.indices) picture.cells[cell] = if (front[cell] != 0) front[cell] else sky[cell]
        falls.forEach { (fall, isCalm) -> fall.draw(picture.cells, fallen, isCalm) }
        return picture
    }

    /**
     * The same moving: the sun or the moon goes on along its way through the hours, clouds drift, stars fade
     * out and in, and it rains and snows where it is going to. A hidden place has a sun that stands still.
     */
    override fun film(): PostcardFilm = object : PostcardFilm(this@HoursPanorama) {
        private val last = hours.last().ahead.toFloat()
        private val index = hours.map { it.ahead.toFloat() }

        /** Where on the card it is [ahead] hours from now. Hours that the forecast lacks have no room on it. */
        private fun placeOf(ahead: Float): Float {
            val i = index.indexOfLast { it <= ahead }.coerceIn(0, maxOf(0, index.size - 2))
            return if (index.size < 2) 0f else i + (ahead - index[i]) / (index[i + 1] - index[i])
        }

        override fun litAt(t: Float): Int = hours[placeOf(aheadAt(t, last)).roundToInt()].ahead

        override fun momentAt(t: Float): Moment {
            val at = placeOf(aheadAt(t, last))
            val sun = if (sunHour < 0) null else if (content.isPlaceHidden || at == 0f) discs[sunHour] else Disc((at + 0.5f) / hours.size, heightAlong(at, isNight = false))
            val moon = if (moonHour < 0) null else if (moonHeights[moonHour] == null || at <= moonHour) discs[moonHour] else Disc((at + 0.5f) / hours.size, heightAlong(at, isNight = true))
            val sky = IntArray(view.width * horizon)
            val stars = ArrayList<LivingStars>()
            fun paint(hour: Int, disc: Disc, hasDisc: Boolean, cells: BooleanArray) {
                val living = LivingStars(LENGTH_S)
                val state = states[hour]
                view.sky(state, disc, hasDisc, only = cells, into = sky, flow = view.flowOf(state) + t * speedOf(state), living = living)
                if (living.size > 0) stars += living
            }
            pieces.forEach { paint(it.hour, it.light(moon), hasDisc = false, it.cells) }
            fun disc(disc: Disc, isMoon: Boolean) = hours.indices.filter { isNight[it] == isMoon }.forEach { hour ->
                val cells = BooleanArray(sky.size) { isOn(disc, it) && (hourOf[it] == hour || at == 0f && hour == (if (isMoon) moonHour else sunHour)) }
                if (cells.any { it }) paint(hour, disc, hasDisc = true, cells)
            }
            sun?.let { disc(it, isMoon = false) }
            moon?.let { disc(it, isMoon = true) }
            return Moment { share -> finished(sky.copyOf().also { lit -> stars.forEach { it.light(lit, share) } }, sun, moon, share) }
        }
    }

    private fun isOn(disc: Disc, cell: Int): Boolean =
        hypot(cell % view.width + 0.5f - disc.x * view.width, cell / view.width + 0.5f - disc.y * horizon) < DISC * horizon

    /** The way that the sun or moon goes from its hour on, where the sky is open enough to see it. */
    private fun trails(sky: IntArray, sun: Disc?, moon: Disc?) {
        if (content.isPlaceHidden) return
        val picture = PostcardCanvas(view.width, horizon, sky)
        fun way(from: Int, isNight: Boolean, now: Disc) {
            val last = (from..hours.lastIndex).takeWhile { known(it, isNight) != null }.last()
            if (last == from) return
            // On to where it is at the edge of the picture, or behind the houses
            val end = if (last == hours.lastIndex) shape.columns.toFloat() else (last + 1.5f) * pitch
            var x = discs[from].x * shape.columns
            while (x < end) {
                val y = heightAlong(x / pitch - 0.5f, isNight) * horizon
                val away = hypot(x - now.x * shape.columns, y - now.y * horizon)
                if (away > DISC * horizon + 4f && y > 8) {
                    for (row in 0 until 2) for (column in 0 until 2) {
                        val cx = x.roundToInt() - 1 + column
                        val cy = y.roundToInt() - 1 + row
                        if (cx in 0 until view.width && cy in 0 until horizon && isOpen[hourOf[cy * view.width + cx]]) picture.put(cx, cy, if (isNight) MOON_WAY else SUN_WAY)
                    }
                }
                x += STEP
            }
        }
        if (sun != null) way(sunHour, isNight = false, sun)
        if (moon != null && moonHeights[moonHour] != null) way(moonHour, isNight = true, moon)
    }

    private val isOpen = states.map { it.cloudCover <= MOST_CLOUDS && it.precipIntensity <= 0f && it.condition != WeatherCondition.FOG }

    /** How far down the sun or moon is in that hour, null while it is not up. */
    private fun known(hour: Int, isNight: Boolean): Float? = when {
        hour !in hours.indices || this.isNight[hour] != isNight -> null
        isNight -> moonHeights[hour]?.let { maxOf(height(it), discs[moonHour].y - height(checkNotNull(moonHeights[moonHour])) + height(it)) }
        else -> discs[hour].y
    }

    /** Between the hours, and beyond the first and last of them, on a smooth line. */
    private fun heightAlong(at: Float, isNight: Boolean): Float {
        val up = hours.indices.filter { known(it, isNight) != null }
        fun y(i: Int): Float {
            known(i, isNight)?.let { return it }
            // Where the next one would be, by the two before it
            val (a, b) = if (up.size < 2) up.first() to up.first() else if (i > up.last()) up[up.size - 2] to up.last() else up[1] to up.first()
            val from = checkNotNull(known(b, isNight))
            return from + (from - checkNotNull(known(a, isNight))) * abs(i - b)
        }
        val i = floor(at).toInt()
        val t = at - i
        val (a, b, c, d) = listOf(y(i - 1), y(i), y(i + 1), y(i + 2))
        return b + 0.5f * t * (c - a + t * (2f * a - 5f * b + 4f * c - d + t * (3f * (b - c) + d - a)))
    }

    override fun still(): PostcardCanvas = paint(picture())

    override fun paint(picture: PostcardCanvas, lit: Int): PostcardCanvas {
        val card = PostcardCanvas(shape.columns, shape.rows, picture.cells.copyOf())
        hours.forEachIndexed { i, hour ->
            val middle = ((i + 0.5f) * pitch).roundToInt()
            val isLit = hour.ahead == lit
            card.draw(type.pixel(hour.temp), middle - type.pixel(hour.temp.trimEnd('°')).width / 2, base, if (isLit) GOLD else WHITE)
            val label = type.tiny(hour.label)
            card.draw(label, middle - label.width / 2, base + 10, if (isLit) GOLD else PALE)
            hour.chance?.let { type.tiny(it) }?.let { card.draw(it, middle - it.width / 2, base - 16, WET) }
        }
        val drop = if (isWide) DROP else 0
        title.asReversed().forEachIndexed { up, line -> card.draw(line, MARGIN, titleFoot - up * NAME_LINE, WHITE, drop) }
        condition.forEachIndexed { down, line ->
            if (isWide) card.draw(line, MARGIN, titleFoot + 18 + down * 17, WHITE, drop) else card.draw(line, MARGIN, foot - (condition.lastIndex - down) * 17, PALE)
        }
        return card
    }

    private companion object {
        const val MARGIN = 14

        /** Where the horizon is behind the houses, and how wide the sun is, as shares of the sky. */
        const val HORIZON = 0.86f
        const val DISC = 0.084f

        /** Between two dots of the way, in cells. */
        const val STEP = 7f
        const val MOST_CLOUDS = 0.7f
        const val LOWEST_MOON_DEG = 3f
        const val SUN_WAY = 0xB0FFF3C4.toInt()
        const val MOON_WAY = 0x80DDE7F2.toInt()
    }
}
