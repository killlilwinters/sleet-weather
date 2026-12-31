package com.sleetweather.app.wear

import com.sleetweather.app.R
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.widget.PreviewOutlines
import com.sleetweather.app.widget.WidgetCanvas
import com.sleetweather.app.widget.WidgetFace
import java.awt.Color
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Contact sheets of the card, and of the directions there were. */
internal object WearSheets {
    private val Paper = Color(0x10161F)
    private val Skies = listOf(Color(0x3E71A3), Color(0x1A1E30), Color(0x8D4A30))

    private val english = TestAppStrings.english()
    private val SWITCH = english.get(R.string.settings_clothes_title)

    private val named = Top.entries.map { english.get(it.label) to it.grid }.toMutableList().apply { add(Top.JACKET.ordinal, "Rain jacket" to GarmentIcons.RainJacket) } +
        listOf(Extra.SHORTS, Extra.PANTS, Extra.WARM_PANTS, Extra.SANDALS, Extra.UMBRELLA, Extra.RAIN_BOOTS, Extra.SNOW_BOOTS, Extra.HAT, Extra.GLOVES, Extra.SCARF, Extra.SUN_HAT, Extra.SUNGLASSES).map { english.get(it.label) to it.grid }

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
        return sheet("What to Wear", "Design study for Sleet. Drawn by the app's own sky, fonts and chart. Cards at the size of a phone 1080 pixels wide", rows, icons(big = 14, perRow = 8))
    }

    /** The wardrobe on one sheet: its sizes and weathers, some moments of its films, and version A for comparison. */
    fun wardrobe(folder: File, versionA: File): BufferedImage {
        fun raw(name: String) = ImageIO.read(File(folder, "raw/$name.png"))
        fun frame(name: String) = ImageIO.read(File(folder, "frames/$name.png"))
        val days = listOf("hot" to "Hot sun", "mild" to "Mild", "windy" to "Cool and windy", "rain" to "Rain", "snow" to "Snow", "frost" to "Hard frost, night", "change" to "Cold to warm")
        val rows = ArrayList<Pair<String, List<Pair<String, BufferedImage>>>>()
        rows += "Tall, the new size: the top on a hanger, pants behind it, and what else the day needs" to days.map { (n, l) -> l to raw("tall-$n") }
        rows += "Small: the same clothes folded, seen from above" to days.map { (n, l) -> l to raw("small-$n") }
        rows += "For comparison, version A in the same weathers" to days.map { (n, l) -> l to ImageIO.read(File(versionA, "laid_out-$n.png")) }
        rows += "Large: the wardrobe, the clothes icons for the next 12 hours, and each thing with its hours" to listOf("Cold to warm" to raw("large-change"), "Rain" to raw("large-rain"), "Hard frost, night" to raw("large-frost"), "Easier to read type" to raw("large-change-easy"))
        rows += "Wide: folded clothes and the next 12 hours" to listOf("Cold to warm" to raw("wide-change"), "Rain" to raw("wide-rain"), "Snow" to raw("wide-snow"), "Sunset" to raw("wide-dusk"))
        rows += "Leaning the phone right, left and upright again: moments of a film" to listOf("0.5 s", "1.2 s", "2.0 s", "2.5 s", "3.4 s", "6.0 s").mapIndexed { i, l -> l to frame("tilt-$i") }.take(6)
        rows += "A shake: shoes tumble, sleeves fly, and all of it comes to rest" to listOf("0.5 s", "1.0 s", "1.4 s", "1.9 s", "3.0 s", "6.5 s").mapIndexed { i, l -> l to frame("shake-$i") }.take(6)
        rows += "Pulled by its corner from small to tall: the folded clothes open on their way to the rail" to listOf("1.0 s", "1.4 s", "1.5 s", "1.6 s", "1.8 s", "2.4 s").mapIndexed { i, l -> l to frame("resize-$i") }
        rows += "Both ends of Pixel Size, and other skies" to listOf("1x" to raw("tall-windy-px2"), "4x" to raw("tall-windy-px8"), "1x" to raw("tall-frost-px2"), "4x" to raw("tall-frost-px8"), "Clear night" to raw("tall-night"), "Sunset" to raw("tall-dusk"), "Rain later" to raw("tall-later"))
        return sheet("What to Wear: the wardrobe", "A working prototype for Sleet. Every picture is painted by the prototype's own code, offline, at the size of a phone 1080 pixels wide", rows, null)
    }

    /** Both forms of the card, one below the other in every size: only what is between the words changes. */
    fun forms(folder: File): BufferedImage {
        fun row(size: String, icons: String, days: List<Pair<String, String>>, isOn: Boolean) =
            days.map { (n, l) -> l to ImageIO.read(File(folder, if (isOn) "wardrobe/raw/$size-$n.png" else "raw/$icons-$n.png")) }
        val seven = listOf("hot" to "Hot sun", "mild" to "Mild", "windy" to "Cool and windy", "rain" to "Rain", "snow" to "Snow", "frost" to "Hard frost, night", "change" to "Cold to warm")
        val four = listOf("windy" to "Cool and windy", "rain" to "Rain", "frost" to "Hard frost, night", "change" to "Cold to warm")
        val rows = listOf(Triple("Tall, new for the icons", "tall" to "tall", seven), Triple("Small", "small" to "laid_out", seven), Triple("Wide", "wide" to "wide", four), Triple("Large", "large" to "large", four))
            .flatMap { (name, files, days) -> listOf("$name: ${SWITCH} off" to row(files.first, files.second, days, false), "$name: on" to row(files.first, files.second, days, true)) }
        return sheet("What to Wear: one card, and the switch \"${SWITCH}\"", "The same card, place, size and words. The switch changes only what is between them", rows, null)
    }

    private fun sheet(name: String, about: String, rows: List<Pair<String, List<Pair<String, BufferedImage>>>>, icons: BufferedImage?): BufferedImage {
        val side = 50
        val width = maxOf(3400, rows.maxOf { row -> row.second.sumOf { it.second.width } + 24 * (row.second.size - 1) } + 2 * side)
        val heights = rows.map { row -> 90 + row.second.maxOf { it.second.height } + 60 }
        val image = BufferedImage(width, 190 + heights.sum() + (icons?.let { 100 + it.height } ?: 0) + 40, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Paper
        g.fillRect(0, 0, width, image.height)
        write(image, name, side, 100, 76f)
        write(image, about, side, 158, 36f, 0xFF93A8BD.toInt())
        var y = 190
        rows.forEachIndexed { r, (title, cards) ->
            write(image, title, side, y + 60, 46f)
            val gap = ((width - 2 * side - cards.sumOf { it.second.width }) / (cards.size - 1).coerceAtLeast(1)).coerceAtMost(if (icons == null) 60 else width)
            var x = side
            for ((label, card) in cards) {
                g.drawImage(card, x, y + 90, null)
                write(image, label, x + 4, y + 90 + card.height + 40, 32f, 0xFFB5C7D9.toInt())
                x += card.width + gap
            }
            y += heights[r]
        }
        if (icons == null) return image
        write(image, "The clothes, enlarged and as large as on the small, wide and large card", side, y + 60, 46f)
        g.drawImage(icons, side, y + 90, null)
        return image
    }
}
