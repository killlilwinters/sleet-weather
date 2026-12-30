package com.sleetweather.app.postcard

import com.sleetweather.app.widget.TextMask
import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.app.widget.WidgetGlyphs
import com.sleetweather.app.widget.WidgetOutlines
import java.lang.Character.UnicodeScript

/**
 * The app's three fonts, always one dot to a whole number of cells. A card looks the same whichever text the
 * sender reads the app in: its letters are a part of the picture, and somebody else is going to look at it.
 */
internal class PostcardType(outlines: WidgetOutlines) {
    private val glyphs = WidgetGlyphs(outlines)
    private val known = HashMap<Triple<String, WidgetFace, Int>, TextMask>()

    private fun mask(text: String, face: WidgetFace, em: Int): TextMask = synchronized(known) {
        known.getOrPut(Triple(text, face, em)) { glyphs.mask(text, face, em.toFloat(), isSmooth = false) }
    }

    /** DotGothic16, the app's pixel font. */
    fun pixel(text: String, dot: Int = 1) = PostcardCanvas.Line(mask(text, WidgetFace.PIXEL, 16), dot)

    /** Inter cut into cells, as the large header of the main screen. */
    fun large(text: String, em: Int, face: WidgetFace = WidgetFace.REGULAR) = PostcardCanvas.Line(mask(text, face, em), 1)

    /**
     * Silkscreen, as on the map, with figures five cells high. It has only basic Latin, so whatever else a
     * text holds puts all of it into the pixel font. Spaces that do not break are not in it either.
     */
    fun tiny(text: String): PostcardCanvas.Line {
        val plain = text.replace('\u00A0', ' ').replace('\u202F', ' ')
        return if (plain.all { it in ' '..'~' }) PostcardCanvas.Line(mask(plain.uppercase(), WidgetFace.TINY, 8), 1) else pixel(text)
    }

    /**
     * A title in as few lines, and as large, as it fits into [room] cells: one line of [em] down to [small],
     * else two, down to a size at which any name fits. Chinese, Japanese and Korean are in the pixel font,
     * whose dots only grow by whole numbers.
     */
    fun title(text: String, room: Int, em: Int, small: Int = 22, isSingle: Boolean = false): List<PostcardCanvas.Line> {
        if (isPixelScript(text)) {
            for (dot in listOf(3, 2)) if (dot * DOTS <= em + 8) pixel(text, dot).let { if (it.width <= room) return listOf(it) }
            return if (isSingle) listOf(pixel(text)) else wrapped(text, room) { pixel(it) }
        }
        for (size in em downTo small step 2) large(text, size).let { if (it.width <= room) return listOf(it) }
        if (!isSingle) for (size in TWO_LINES downTo LEAST) wrapped(text, room) { large(it, size) }.let { lines -> if (lines.all { it.width <= room }) return lines }
        for (size in small downTo LEAST) large(text, size).let { if (it.width <= room) return listOf(it) }
        return listOf(large(shortened(text, room), LEAST))
    }

    private fun shortened(text: String, room: Int): String =
        (text.length - 1 downTo 1).map { text.take(it).trimEnd() + "…" }.firstOrNull { large(it, LEAST).width <= room } ?: text.take(1)

    companion object {
        private const val DOTS = 16
        private const val TWO_LINES = 24
        private const val LEAST = 11

        /** Whether the pixel font has the letters of [text] and Inter has not. */
        fun isPixelScript(text: String): Boolean = text.codePoints().anyMatch { UnicodeScript.of(it) in PIXEL_SCRIPTS }

        private val PIXEL_SCRIPTS = setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HANGUL)

        /**
         * [text] in one line, or in two that are as even as they get. A language without spaces breaks between
         * any two letters, and only where it has to.
         */
        fun wrapped(text: String, room: Int, line: (String) -> PostcardCanvas.Line): List<PostcardCanvas.Line> {
            val whole = line(text)
            if (whole.width <= room) return listOf(whole)
            val words = text.split(' ')
            val parts = when {
                words.size > 1 -> (1 until words.size).map { words.take(it).joinToString(" ") to words.drop(it).joinToString(" ") }
                isPixelScript(text) -> (1 until text.length).map { text.take(it) to text.drop(it) }
                else -> return listOf(whole)
            }
            return parts.map { (a, b) -> line(a) to line(b) }.minBy { (a, b) -> maxOf(a.width, b.width) }.toList()
        }
    }
}
