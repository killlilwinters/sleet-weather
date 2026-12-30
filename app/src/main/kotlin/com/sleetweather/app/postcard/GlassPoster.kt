package com.sleetweather.app.postcard

import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.core.model.PostcardShape

/**
 * Nothing but the sky and the city: the name under the city, the temperature as large as the weather, and
 * the next hours on a strip of glass in the corner.
 */
internal class GlassPoster(content: PostcardContent, type: PostcardType, shape: PostcardShape) : PostcardDesign(content, type, shape) {
    private val isStory = shape == PostcardShape.STORY
    private val isWide = shape == PostcardShape.WIDE

    /** Clear of what the apps lay over the bottom and the top of a story. */
    private val foot = shape.rows - if (isStory) 40 else 14
    private val title = type.title(content.title, shape.columns - 2 * MARGIN, if (isWide) 30 else 38)
    private val condition = content.subtitle?.let { text -> PostcardType.wrapped(text, shape.columns - 2 * MARGIN) { type.pixel(it) } }.orEmpty()

    /** A wide card is low, so there the condition stands beside the name if it can, and the city gets the room. */
    private val isBeside = isWide && title.size == 1 && condition.size == 1 && title[0].width + condition[0].width + 2 * MARGIN + 12 <= shape.columns
    private val titleFoot = if (condition.isEmpty() || isBeside) foot - 2 else foot - condition.size * 17 - 2

    private val art = if (shape == PostcardShape.PORTRAIT) 3 else 2
    private val ground = maxOf(if (isWide) 46 else 66, shape.rows - titleFoot + (title.size - 1) * NAME_LINE + title.first().ascent + 8)
    private val horizon = shape.rows - ground

    override val view: PostcardView = run {
        // In a wide one the hours have the right upper corner, over the building, and the temperature the left
        val at = if (isWide) 0.68f else PostcardView.placeOf(content, shape.columns, art, 0.34f, 0.66f)
        PostcardView(content, shape.columns, horizon, ground, art, at, boltAt = if (at > 0.5f) 0.93f else 0.07f) { state ->
            Disc(if (isWide) 0.47f else if (at > 0.5f) at + 0.2f else at - 0.2f, if (state.solarElevationDeg < 10f || isWide) 0.62f else if (isStory) 0.60f else 0.40f)
        }
    }

    /** "-10°" and "102°" need more room than "12°", which a narrow card has for one hour less. */
    private val isRoomy = content.hours(HOURS).any { type.pixel(it.temp).width > 25 }
    private val pitch = if (isRoomy) 36 else 31
    private val hours = content.hours(if (isRoomy && isStory) HOURS - 1 else HOURS)
    override val filmedHours get() = hours.size
    private val isWet = hours.any { it.chance != null }
    private val strip: Box = run {
        val top = if (isStory) 42 else 10
        val width = hours.size * pitch + 8
        val right = if (isStory) (shape.columns + width) / 2 else shape.columns - 10
        Box(right - width, top, right, top + if (isWet) 61 else 50)
    }

    private val tempFoot = horizon - ROOFS * art - if (isWide) 6 else 14

    /** In the open sky beside the landmark, over the roofs: as large as it gets without standing behind it. */
    private val temp: Pair<PostcardCanvas.Line, Int> = run {
        val city = view.city(content.state)
        val baseline = tempFoot
        fun left(line: PostcardCanvas.Line) = if (view.at > 0.5f) 14 else shape.columns - 14 - line.width
        fun isFree(line: PostcardCanvas.Line): Boolean {
            if (line.width > shape.columns - 28 || baseline - line.ascent < strip.bottom + 9 && left(line) + line.width > strip.left - 9) return false
            var hidden = 0
            line.cells(left(line), baseline) { x, y ->
                val cx = x - city.left
                val cy = y - city.top
                if (cy >= 0 && cx in 0 until city.columns && city.pixels[cy * city.columns + cx] ushr 24 != 0) hidden++
            }
            return hidden == 0
        }
        val sizes = ((if (isWide) 80 else LARGEST) downTo SMALLEST step 4).map { type.large(content.temp, it, WidgetFace.LIGHT) }
        val line = sizes.firstOrNull(::isFree) ?: sizes.last()
        line to left(line)
    }

    override fun paint(picture: PostcardCanvas, lit: Int): PostcardCanvas {
        val card = PostcardCanvas(shape.columns, shape.rows, picture.cells.copyOf())
        card.draw(temp.first, temp.second, tempFoot, WHITE, DROP)
        title.asReversed().forEachIndexed { up, line -> card.draw(line, MARGIN, titleFoot - up * NAME_LINE, WHITE) }
        condition.asReversed().forEachIndexed { up, line -> card.draw(line, if (isBeside) shape.columns - MARGIN - line.width else MARGIN, (if (isBeside) titleFoot else foot) - up * 17, PALE) }
        if (hours.isNotEmpty()) strip(card, lit)
        return card
    }

    private fun strip(card: PostcardCanvas, lit: Int) {
        card.glass(strip, 16f, frost = 3, most = 0.46f, tint = 0.12f)
        hours.forEachIndexed { i, hour ->
            val middle = strip.left + 4 + pitch / 2 + i * pitch
            val label = type.tiny(hour.label)
            card.draw(label, middle - label.width / 2, strip.top + 11, if (hour.ahead == lit) GOLD else PALE)
            card.weatherIcon(hour.icon, middle - 10, strip.top + 14)
            hour.chance?.let {
                val chance = type.tiny(it)
                card.draw(chance, middle - chance.width / 2, strip.top + 38, WET)
            }
            val temp = type.pixel(hour.temp)
            card.draw(temp, middle - type.pixel(hour.temp.trimEnd('°')).width / 2, strip.bottom - 6, if (hour.ahead == lit) GOLD else WHITE)
        }
    }

    private companion object {
        const val MARGIN = 16
        const val HOURS = 5

        /** Rows of the art that the houses beside the landmark reach at most. */
        const val ROOFS = 26
        const val LARGEST = 92
        const val SMALLEST = 44
    }
}
