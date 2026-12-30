package com.sleetweather.app.wear

import com.sleetweather.app.widget.PreviewOutlines
import com.sleetweather.app.widget.WidgetCanvas
import com.sleetweather.app.widget.WidgetFace
import java.awt.Color
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Contact sheets of the study. */
internal object WearSheets {
    private val Paper = Color(0x10161F)
    private val Skies = listOf(Color(0x3E71A3), Color(0x1A1E30), Color(0x8D4A30))

    private val named = Top.entries.map { it.label to it.grid }.toMutableList().apply { add(3, "Rain jacket" to GarmentIcons.RainJacket) } +
        listOf(Extra.TROUSERS, Extra.SHORTS, Extra.UMBRELLA, Extra.RAIN_BOOTS, Extra.SNOW_BOOTS, Extra.HAT, Extra.GLOVES, Extra.SCARF, Extra.SUN_HAT, Extra.SUNGLASSES).map { it.label to it.grid }

    private fun write(image: BufferedImage, text: String, left: Int, baseline: Int, px: Float, argb: Int = 0xFFF6FAFF.toInt()) {
        val mask = PreviewOutlines.fill(text, WidgetFace.REGULAR, px, 0f)
        for (y in 0 until mask.height) for (x in 0 until mask.width) {
            val at = mask.at(x, y)
            val px0 = left + x
            val py = baseline - mask.baseline + y
            if (at == 0 || px0 !in 0 until image.width || py !in 0 until image.height) continue
            image.setRGB(px0, py, WidgetCanvas.over(image.getRGB(px0, py), WidgetCanvas.faded(argb, at)))
        }
    }

    private fun Graphics2D.art(grid: List<String>, left: Int, top: Int, dot: Int, one: Int? = null) = grid.forEachIndexed { y, row ->
        row.forEachIndexed { x, c ->
            (if (one != null && c != '.') one else GarmentIcons.Palette[c])?.let { color = Color(it); fillRect(left + x * dot, top + y * dot, dot, dot) }
        }
    }

    fun icons(big: Int, perRow: Int): BufferedImage {
        val wide = 26 * big + 40
        val high = 23 * big + 230
        val all = named + ("Hanger (title)" to GarmentIcons.Hanger)
        val image = BufferedImage(wide * perRow, high * ((all.size + perRow - 1) / perRow), BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Paper
        g.fillRect(0, 0, image.width, image.height)
        all.forEachIndexed { i, (name, grid) ->
            val x = i % perRow * wide
            val y = i / perRow * high
            val art = grid.trimmed()
            val one = 0xFFF6FAFF.toInt().takeIf { grid === GarmentIcons.Hanger }
            g.color = Skies[0]
            g.fillRect(x + 6, y + 6, wide - 12, 23 * big + 24)
            g.art(art, x + (wide - art[0].length * big) / 2, y + 18 + (23 * big - art.size * big) / 2, big, one)
            // As on the small, the wide and the large card
            val part = (wide - 12) / 3
            Skies.forEachIndexed { k, sky ->
                g.color = sky
                g.fillRect(x + 6 + k * part, y + 23 * big + 30, part, 136)
                val dot = listOf(5, 3, 2)[k]
                val fitted = if (art[0].length * dot > part - 4) 4 else dot
                g.art(art, x + 6 + k * part + (part - art[0].length * fitted) / 2, y + 23 * big + 98 - art.size * fitted / 2, fitted, one)
            }
            write(image, name, x + 10, y + 23 * big + 200, 26f)
        }
        return image
    }

    fun overview(folder: File): BufferedImage {
        fun raw(name: String) = ImageIO.read(File(folder, "raw/$name.png"))
        fun page(name: String, top: Int, high: Int) = ImageIO.read(File(folder, "pages/$name.png")).getSubimage(0, top, 1080, high)
        val rows = ArrayList<Pair<String, List<Pair<String, BufferedImage>>>>()
        rows += "In its place: the card between real ones, in real screenshots. The forecast behind it is made up" to listOf(
            "Small, beside Feels Like (Tokyo)" to page("tokyo-small", 380, 1090), "Wide, below them (Tokyo)" to page("tokyo-wide", 850, 1090), "Small, on a bright sky (Honolulu)" to page("honolulu-small", 60, 1090)
        )
        rows += "Three directions, each on a day that warms up and in rain" to listOf(
            "A  Laid out (recommended)" to raw("laid_out-change"), "A" to raw("laid_out-rain"), "B  Somebody dressed for it" to raw("figure-change"), "B" to raw("figure-rain"), "C  A rail, in the order of the day" to raw("rail-change"), "C" to raw("rail-rain")
        )
        rows += "A in the weather" to listOf("hot", "mild", "windy", "rain", "snow", "frost").zip(listOf("Hot sun", "Mild", "Cool and windy", "Rain", "Snow", "Hard frost, night")).map { (n, l) -> l to raw("laid_out-$n") }
        rows += "More skies, and both ends of Pixel Size" to listOf(
            "Rain later" to raw("laid_out-later"), "Clear night" to raw("laid_out-night"), "Sunset" to raw("laid_out-dusk"), "Pixel Size 1x" to raw("laid_out-change-px2"), "Pixel Size 4x" to raw("laid_out-change-px8"), "No felt temperature" to raw("laid_out-empty")
        )
        rows += "A, wide: what is worn hour by hour, and what goes with it" to listOf("Cold to warm" to raw("wide-change"), "Rain" to raw("wide-rain"), "Snow" to raw("wide-snow"))
        rows += "A, large: each thing with its hours, and the felt temperature over the clothes that suit it" to listOf("Cold to warm" to raw("large-change"), "Rain" to raw("large-rain"), "Hard frost, night" to raw("large-frost"))
        val icons = icons(big = 14, perRow = 8)
        val width = 3400
        val side = 50
        val heights = rows.map { row -> 90 + row.second.maxOf { it.second.height } + 60 }
        val image = BufferedImage(width, 190 + heights.sum() + 100 + icons.height + 40, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Paper
        g.fillRect(0, 0, width, image.height)
        write(image, "What to Wear", side, 100, 76f)
        write(image, "Design study for Sleet. Drawn by the app's own sky, fonts and chart. Cards at the size of a phone 1080 pixels wide", side, 158, 36f, 0xFF93A8BD.toInt())
        var y = 190
        rows.forEachIndexed { r, (title, cards) ->
            write(image, title, side, y + 60, 46f)
            val gap = (width - 2 * side - cards.sumOf { it.second.width }) / (cards.size - 1).coerceAtLeast(1)
            var x = side
            for ((label, card) in cards) {
                g.drawImage(card, x, y + 90, null)
                write(image, label, x + 4, y + 90 + card.height + 40, 32f, 0xFFB5C7D9.toInt())
                x += card.width + gap
            }
            y += heights[r]
        }
        write(image, "The clothes, enlarged and as large as on the small, wide and large card", side, y + 60, 46f)
        g.drawImage(icons, side, y + 90, null)
        return image
    }
}
