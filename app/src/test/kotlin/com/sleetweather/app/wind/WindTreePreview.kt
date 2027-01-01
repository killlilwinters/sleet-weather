package com.sleetweather.app.wind

import com.sleetweather.app.wear.CardStudio
import com.sleetweather.app.wear.WearCards
import com.sleetweather.app.wear.WearDays
import com.sleetweather.app.wear.wardrobe
import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.app.widget.PreviewOutlines
import com.sleetweather.app.widget.WidgetCanvas
import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.shaders.LightLevel
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.windtree.Crown
import com.sleetweather.core.shaders.windtree.LivingTree
import com.sleetweather.core.shaders.windtree.SnowFall
import com.sleetweather.core.shaders.windtree.TreePainter
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import javax.imageio.ImageIO

/**
 * The Wind card with its tree as it would stand on a city's page. Set `WIND_TREE_OUT` to a folder;
 * `WIND_TREE_ONLY` takes names, parted by commas, and `WIND_TREE_SHOTS` a folder with screenshots of the app
 * at 1080 x 2160, into which the card is put. Films need `ffmpeg`.
 */
class WindTreePreview {
    private val out = System.getenv("WIND_TREE_OUT")?.let(::File)
    private val only = System.getenv("WIND_TREE_ONLY")?.split(",")

    private fun wants(name: String) = only == null || name in only

    private fun save(image: BufferedImage, name: String) {
        val file = File(checkNotNull(out), "$name.png")
        file.parentFile?.mkdirs()
        ImageIO.write(image, "png", file)
    }

    private val la = InventedWeather.losAngeles
    private val chicago = SavedLocation("chicago", "Chicago", "Illinois", "United States", 41.88, -87.63, "America/Chicago")
    private val noon = LocalDateTime.of(2026, 7, 16, 13, 10)
    private val days = mapOf(
        "calm" to WindDay(la, noon, 0.4f, 1f, 270f),
        "light" to WindDay(la, noon, 3f, 5f, 270f),
        "breeze" to WindDay(la, noon, 8f, 12f, 270f),
        "strong" to WindDay(la, noon, 14f, 21f, 270f, listOf(2)),
        "storm" to WindDay(la, noon, 25f, 36f, 270f, listOf(3), cloud = 1f),
        "gale" to WindDay(la, noon, 20f, 45f, 270f, listOf(2)),
        "gale-autumn" to WindDay(chicago, LocalDateTime.of(2026, 10, 20, 13, 0), 20f, 45f, 270f, listOf(2)),
        "gale-bare" to WindDay(chicago, LocalDateTime.of(2027, 1, 20, 12, 0), 20f, 45f, 270f, listOf(2), 2),
        "gale-snow" to WindDay(chicago, LocalDateTime.of(2027, 1, 14, 12, 0), 20f, 45f, 270f, listOf(0), -5, snow = SnowFall(0f, -5f, 0.9f, 0.16f)),
        "north" to WindDay(la, noon, 14f, 21f, 0f, listOf(2)),
        "south" to WindDay(la, noon, 14f, 21f, 180f, listOf(2)),
        "east" to WindDay(la, noon, 14f, 21f, 90f, listOf(2)),
        "east-storm" to WindDay(la, noon, 25f, 36f, 90f, listOf(3), cloud = 1f),
        "north-storm" to WindDay(la, noon, 25f, 36f, 0f, listOf(3), cloud = 1f),
        "east-northeast" to WindDay(la, noon, 14f, 21f, 67f, listOf(2)),
        "west-southwest" to WindDay(la, noon, 14f, 21f, 247f, listOf(2)),
        "north-northwest" to WindDay(la, noon, 14f, 21f, 337f, listOf(2)),
        "golden" to WindDay(la, LocalDateTime.of(2026, 7, 16, 19, 25), 6f, 10f, 250f),
        "night" to WindDay(la, LocalDateTime.of(2026, 7, 27, 23, 10), 5f, 9f, 290f, listOf(0)),
        "closed" to WindDay(chicago, LocalDateTime.of(2026, 9, 2, 12, 0), 9f, 14f, 60f, listOf(3), cloud = 1f),
        "rain" to WindDay(chicago, LocalDateTime.of(2026, 6, 12, 15, 0), 11f, 18f, 240f, listOf(63), mm = listOf(3f), cloud = 1f),
        "spring" to WindDay(chicago, LocalDateTime.of(2026, 4, 26, 12, 0), 5f, 8f, 200f),
        "autumn" to WindDay(chicago, LocalDateTime.of(2026, 10, 20, 13, 0), 10f, 16f, 280f),
        "winter-gust" to WindDay(chicago, LocalDateTime.of(2027, 1, 20, 12, 0), 14f, 21f, 270f, listOf(0), 2),
        "swing" to WindDay(la, noon, 14f, 21f, 270f, listOf(2), swing = 1.8f),
        "snow-low-sun" to WindDay(chicago, LocalDateTime.of(2027, 1, 14, 16, 5), 14f, 21f, 270f, listOf(0), -7, snow = SnowFall(0f, -7f, 0.9f, 0.16f)),
        "snow-moon" to WindDay(chicago, LocalDateTime.of(2027, 1, 22, 21, 0), 14f, 21f, 270f, listOf(0), -9, snow = SnowFall(0f, -9f, 0.9f, 0.16f)),
        "snow-closed" to WindDay(chicago, LocalDateTime.of(2027, 1, 14, 12, 0), 14f, 21f, 270f, listOf(3), -5, cloud = 1f, snow = SnowFall(0f, -5f, 0.9f, 0.16f)),
        // 30 mm an hour is fifteen times a usual snowfall: only so is a film of it short
        "snow-gathers" to WindDay(chicago, LocalDateTime.of(2027, 1, 14, 12, 0), 3f, 16f, 270f, listOf(73), -5, listOf(2f), 1f, SnowFall(30f, -5f)),
        "snow-day" to WindDay(chicago, LocalDateTime.of(2027, 1, 14, 12, 0), 14f, 21f, 270f, listOf(0), -5, snow = SnowFall(0f, -5f, 0.9f, 0.16f)),
        "winter" to WindDay(chicago, LocalDateTime.of(2027, 1, 20, 12, 0), 7f, 11f, 300f, listOf(0), -4),
        "snow" to WindDay(chicago, LocalDateTime.of(2027, 1, 14, 11, 0), 4f, 7f, 330f, listOf(73), -5, listOf(1.4f), 1f, SnowFall(1.4f, -5f, 0.8f, 0.14f))
    )

    /** A moment after a gust. */
    private fun gusted(day: WindDay, crown: Crown = Crown.FULL) = day.tree(crown).apply {
        settle(8f)
        if (day.gust != null) wind.send(0.4f)
        settle(2f)
    }

    /** The card on its glass. */
    private fun card(day: WindDay, cell: Int = 5, crown: Crown = Crown.FULL): BufferedImage {
        val studio = CardStudio(1080, 2160, cell = cell)
        studio.sky(day.scene, day.place.name.hashCode())
        val side = studio.px(WearCards.WIDTH)
        val left = studio.px(20f) / cell * cell
        val top = studio.px(300f) / cell * cell
        studio.glass(left, top, side, side)
        WindTreeCards(studio, day, left, top).run { tree(TreePainter(gusted(day, crown))); words() }
        val margin = studio.px(12f)
        return studio.image(left - margin, top - margin, side + 2 * margin, side + 2 * margin)
    }

    @Test
    fun cards() {
        assumeTrue(out != null)
        days.entries.filter { wants(it.key) }.parallelStream().forEach { (name, day) -> save(card(day), "cards/$name") }
    }

    /** What more leaves and the light in the crown give, each alone and both, at the three Pixel Sizes. `WIND_TREE_CROWNS` takes names of days. */
    @Test
    fun crowns() {
        val asked = System.getenv("WIND_TREE_CROWNS")
        assumeTrue(out != null && asked != null)
        for (name in asked!!.split(",")) for ((cell, size) in listOf(2 to "1x", 5 to "2.5x", 8 to "4x")) {
            val cards = listOf(
                "The first crown" to Crown.of(isFull = false, isShaded = false), "More leaves" to Crown.of(isFull = true, isShaded = false),
                "Better shading" to Crown.of(isFull = false, isShaded = true), "Both" to Crown.FULL
            ).parallelStream().map { (label, crown) -> label to card(days.getValue(name), cell, crown) }.toList()
            save(sheet("$name, Pixel Size $size", cards.chunked(2).map { "" to it }), "crowns/$name-$size")
        }
    }

    /** What the user looks at: the card on real pages, the light and the seasons, the directions and the Pixel Sizes. */
    @Test
    fun sheets() {
        assumeTrue(out != null && only == null)
        fun row(vararg names: Pair<String, String>) = names.toList().parallelStream().map { (name, label) -> label to card(days.getValue(name)) }.toList()
        val light = sheet(
            "The tree in the city's light and seasons", listOf(
                "Los Angeles in July" to row("breeze" to "Day", "golden" to "Golden hour", "night" to "Night"),
                "Chicago under clouds" to row("closed" to "Closed sky", "rain" to "Rain", "snow" to "Snow, January"),
                "Chicago through the year" to row("spring" to "April", "autumn" to "October", "winter" to "January")
            )
        )
        val sizes = sheet("One tree at the three Pixel Sizes", listOf("14 m/s from the west" to listOf(2 to "1x", 5 to "2.5x, the default", 8 to "4x").parallelStream().map { (cell, label) -> label to card(days.getValue("strong"), cell) }.toList()))
        val ways = sheet("The same wind of 14 m/s from four sides", listOf("The viewer looks north" to row("strong" to "From the west", "east" to "From the east", "north" to "From the north", "south" to "From the south")))
        save(light, "light-and-seasons")
        save(sizes, "pixel-sizes")
        save(ways, "directions")
    }

    /** One tree in Chicago, from the last green to the next summer. */
    @Test
    fun year() {
        assumeTrue(out != null && wants("year"))
        val steps = listOf("9-8", "9-24", "10-8", "10-22", "11-3", "11-14", "11-28", "1-20", "4-14", "4-28", "5-10", "6-10").map { it.split("-").map(String::toInt) }
        val cards = steps.parallelStream().map { (month, day) ->
            val at = LocalDateTime.of(if (month < 9) 2027 else 2026, month, day, 13, 0)
            java.time.format.DateTimeFormatter.ofPattern("MMMM d", java.util.Locale.US).format(at) to card(WindDay(chicago, at, 5f, 8f, 250f, tempC = if (month in 4..10) 14 else 2))
        }.toList()
        save(sheet("A year in Chicago, in steps", cards.chunked(4).map { "" to it }), "year")
    }

    /** Which cells of the veil are brighter than white on a display that can show it. The marks are only for this sheet. */
    @Test
    fun aboveWhite() {
        assumeTrue(out != null && wants("above-white"))
        val rows = listOf("snow-low-sun" to "Low sun", "snow-moon" to "Moonlight", "snow-closed" to "Closed sky").parallelStream().map { (name, label) ->
            val day = days.getValue(name)
            val studio = CardStudio(1080, 2160)
            studio.sky(day.scene, day.place.name.hashCode())
            val side = studio.px(WearCards.WIDTH)
            val left = 55
            val top = 825
            studio.glass(left, top, side, side)
            val tree = day.tree()
            tree.settle(12f)
            tree.wind.send(1f)
            tree.settle(3.1f)
            val painter = TreePainter(tree)
            WindTreeCards(studio, day, left, top).run { tree(painter); words() }
            val seen = studio.image(left, top, side, side)
            for (i in studio.pixels.indices) studio.pixels[i] = 0xFF000000.toInt() or (studio.pixels[i] shr 2 and 0x3F3F3F)
            val columns = side / studio.cell
            val glints = painter.glints
            var most = 1f
            for (i in 0 until glints.count) {
                val bright = LightLevel.shown(glints.level[i], LightLevel.BRIGHT_HEADROOM, 1f)
                most = maxOf(most, bright)
                val c = glints.cell[i] % columns
                val r = glints.cell[i] / columns
                val color = if (bright > 1.5f) 0xFFFF4060.toInt() else if (bright > 1.25f) 0xFFFFA030.toInt() else 0xFFFFF060.toInt()
                studio.rect(left + (c - 1) * studio.cell, top + (r - 1) * studio.cell, 3 * studio.cell, 3 * studio.cell, color)
            }
            label to listOf("As it is seen without HDR, and in this picture" to seen, String.format(java.util.Locale.ROOT, "%d cells above white, up to %.2f times white", glints.count, most) to studio.image(left, top, side, side))
        }.toList()
        save(sheet("Yellow: up to 1.25 times white. Orange: up to 1.5. Red: more", listOf("Low sun, moonlight and a closed sky; marks are larger than the cells" to rows.map { it.first to it.second[0].second }, "" to rows.map { it.second[1] })), "above-white")
    }

    @Test
    fun pages() {
        val shots = System.getenv("WIND_TREE_SHOTS")?.let(::File)
        assumeTrue(out != null && shots != null)
        checkNotNull(shots)
        val winter = LocalDateTime.of(2026, 12, 22, 15, 24)
        val pages = listOf("calm" to 0.4f, "breeze" to 8f, "strong" to 14f, "storm" to 25f).parallelStream().map { (name, speed) ->
            val studio = CardStudio(1080, 2160)
            val s = 470
            val at = intArrayOf(55, 937, 969, 969)
            // The small Wind card has grown into the large one, so the next card has moved up into its place
            val page = ImageIO.read(File(shots, "t-w11.png"))
            page.setRGB(554, 438, s, s, page.getRGB(554, 937, s, s, null, 0, s), 0, s)
            studio.page(page, listOf(intArrayOf(55, 937, s, s), intArrayOf(554, 937, s, s), intArrayOf(55, 1436, s, s), intArrayOf(554, 1436, s, s)), listOf(intArrayOf(150, 1520, 290, 290)))
            studio.glassOnPage(at[0], at[1], at[2], at[3])
            val day = WindDay(la, winter, speed, if (speed < 1f) 1f else speed * 1.5f, 270f)
            WindTreeCards(studio, day, at[0], at[1]).run { tree(TreePainter(gusted(day))); words() }
            // Without the header, which is another city's
            studio.image(0, 420, 1080, 1740).also { save(it, "pages/$name") }
        }.toList()
        // The two living things on one page
        val studio = CardStudio(1080, 2160)
        val day = days.getValue("breeze")
        studio.sky(day.scene, day.place.name.hashCode())
        val side = studio.px(WearCards.WIDTH)
        val left = studio.px(20f) / 5 * 5
        val upper = 90
        val lower = upper + side + studio.px(12f) / 5 * 5
        for (top in listOf(upper, lower)) studio.glass(left, top, side, side)
        WindTreeCards(studio, day, left, upper).run { tree(TreePainter(gusted(day))); words() }
        val wear = WearDays.mild
        val clothes = Clothes(wear.plan.wardrobe())
        clothes.shape(WearCards.CELL, WearCards.WIDTH, WearCards.WIDTH)
        clothes.settle()
        WearCards(studio, wear.plan, left, lower, RoomLight.of(day.scene)).largeWardrobe(clothes)
        val both = studio.image()
        save(both, "pages/tree-and-clothes")
        val labels = listOf("Calm, 0.4 m/s", "Breeze, 8 m/s", "Strong wind, 14 m/s", "Storm, 25 m/s")
        save(sheet("The tree in the large Wind card", listOf("" to labels.zip(pages) + ("With the clothes on one page" to both))), "overview")
    }

    /** [sends] are the seconds at which a strong gust arrives, for a film that has to show one. */
    private class Film(val day: String, val seconds: Int, vararg val sends: Float, val settles: Float = 12f)

    private val films = mapOf(
        "breeze" to Film("breeze", 10),
        "strong-gust-west" to Film("strong", 12, 2.5f),
        "gust-north" to Film("north", 12, 2.5f),
        "storm" to Film("storm", 10, 2f),
        "beside" to Film("beside", 10, 1.2f, 6.4f),
        "autumn" to Film("autumn", 10, 2f),
        "winter-gust" to Film("winter-gust", 8, 2f),
        "swing" to Film("swing", 12, 2.5f),
        "snow-low-sun" to Film("snow-low-sun", 16, 3f, settles = 0f),
        "snow-moon" to Film("snow-moon", 16, 3f, settles = 0f),
        "snow-closed" to Film("snow-closed", 16, 3f, settles = 0f),
        "snow-gathers" to Film("snow-gathers", 28, 17f, settles = 1f)
    )

    @Test
    fun films() {
        assumeTrue(out != null && System.getenv("WIND_TREE_FILMS") != null)
        // A few at a time, or the test runs out of memory
        films.entries.filter { wants(it.key) }.chunked(4).forEach { some -> some.parallelStream().forEach { (name, film) -> film(name, film) } }
    }

    /** Five winds on the same full tree, each with gusts of its own, and what is left of the snow. */
    @Test
    fun winds() {
        assumeTrue(out != null && wants("winds"))
        val stages = listOf(5f, 8f, 12f, 17f, 25f).map { speed ->
            val day = WindDay(chicago, LocalDateTime.of(2027, 1, 14, 15, 10), speed, speed * 1.5f, 270f, listOf(0), -7, snow = SnowFall(0f, -7f, 0.9f, 0.16f))
            Stage(day, day.tree())
        }
        val one = stages[0].wide
        val high = one + CAPTION
        val file = File(checkNotNull(out), "films/five-winds.mp4").apply { checkNotNull(parentFile).mkdirs() }
        encode(file, one * stages.size, high, 30, "scale=iw*3/5:-2:flags=area") { to ->
            val row = IntArray(one * stages.size * high)
            repeat(30 * 30) {
                stages.indices.toList().parallelStream().forEach { i ->
                    stages[i].step(4)
                    stages[i].copy(row, i * one, one * stages.size)
                }
                to(row)
            }
        }
    }

    /**
     * A storm and a light wind at every size of cells, with the same gust at the same moment. Each name is a day, a
     * size of cells in pixels and `slow` for the peak at a quarter of its speed, as `gale-5-slow`; several joined by
     * `+` are one film side by side. `WIND_TREE_FILMS` takes them, parted by commas. A phone shows 30 pictures a second.
     */
    @Test
    fun gales() {
        val asked = System.getenv("WIND_TREE_FILMS")
        assumeTrue(out != null && asked != null && "-" in asked)
        // Two at a time, or the test runs out of memory
        asked!!.split(",").chunked(2).forEach { two -> two.parallelStream().forEach { name ->
            val isSlow = name.endsWith("-slow")
            val stages = name.removeSuffix("-slow").split("+").map { one ->
                val day = days.getValue(one.substringBeforeLast("-"))
                // `5b` is blurred and `5s` is not, whatever the app does at that size
                val look = one.substringAfterLast("-")
                val cell = look.trimEnd('b', 's').toInt()
                val isBlurred = if (look.last().isDigit()) TreePainter.isBlurred(cell.toFloat()) else look.last() == 'b'
                val size = (if (cell == 1) "1 px a cell" else "${if (cell % 2 == 0) "${cell / 2}" else "${cell / 2f}"}x") + if (isBlurred) ", blur" else ", no blur"
                // A storm would have blown the snow off before the film begins
                Stage(day, day.tree().apply { if ("snow" !in one) settle(12f) }, cell, if (isSlow) "$size, 1/4 speed" else size, isBlurred = isBlurred)
            }
            val one = stages[0].wide
            val high = one + CAPTION
            // Four would be wider than most players take
            val across = if (stages.size > 3) 2 else stages.size
            val down = (stages.size + across - 1) / across
            val file = File(checkNotNull(out), "films/$name.mp4").apply { checkNotNull(parentFile).mkdirs() }
            val isGale = (stages[0].day.gust ?: 0f) > 30f
            // So small cells would lose their colors in a film, which keeps those only for every other pixel
            val filter = if (stages.size == 1 && stages[0].cell < 3) "scale=iw*2:ih*2:flags=neighbor" else null
            encode(file, one * across, high * down, 30, filter, 11) { to ->
                val row = IntArray(one * across * high * down)
                fun picture(steps: Int, isShown: Boolean) {
                    stages.indices.toList().parallelStream().forEach { i ->
                        if (isShown) stages[i].step(steps) else stages[i].tree.advance(steps)
                        if (isShown) stages[i].copy(row, i % across * one + i / across * one * across * high, one * across)
                    }
                    if (isShown) to(row)
                }
                for (frame in 0 until if (isGale) 360 else 180) {
                    if (isGale && frame == 45) stages.forEach { it.tree.wind.send(1f, 1.2f) }
                    if (!isSlow) picture(4, true) else if (frame in 72 until 144) repeat(4) { picture(1, true) } else if (frame < 72) picture(4, false)
                }
            }
        } }
    }

    /** A card with its living tree, and below it how hard it blows at that moment and what is left of the snow. */
    private inner class Stage(val day: WindDay, val tree: LivingTree, val cell: Int = 5, private val note: String? = null, val hasCaption: Boolean = true, private val isBlurred: Boolean = TreePainter.isBlurred(cell.toFloat())) {
        private val studio = CardStudio(1080, 2160, cell = cell)
        private val side = studio.px(WearCards.WIDTH)
        private val left = 55 / cell * cell
        private val top = 825 / cell * cell
        private val margin = 30
        val wide = (side + 2 * margin) / 2 * 2
        private val glass: IntArray
        private val card = WindTreeCards(studio, day, left, top)
        private val words: Overlay
        private val painter = TreePainter(tree)
        private val caption = BufferedImage(wide, CAPTION, BufferedImage.TYPE_INT_ARGB)
        private var said = ""
        private var now = tree.wind.now()

        init {
            studio.sky(day.scene, day.place.name.hashCode())
            studio.glass(left, top, side, side)
            glass = studio.pixels.copyOf()
            words = Overlay(studio) { card.words() }
        }

        fun step(steps: Int) {
            tree.advance(steps)
            // The mean of about a second, as nobody can read a figure that is never the same
            now += (tree.wind.now() - now) * steps / 120f
            glass.copyInto(studio.pixels)
            card.tree(painter, isBlurred)
            words.draw()
            if (hasCaption) say()
        }

        private fun say() {
            val gust = day.gust ?: day.speed
            val isGust = now > day.speed + 0.35f * (gust - day.speed)
            val text = String.format(java.util.Locale.ROOT, "Now %.0f m/s%s|Snow left %.0f%%", now, if (isGust) ", gust" else "", tree.snowLeft * 100).let { if (note == null) it else it.substringBefore("|") + "|" + note }
            if (text == said) return
            said = text
            val g = caption.createGraphics()
            g.color = Color(0x10161F)
            g.fillRect(0, 0, wide, CAPTION)
            g.dispose()
            val (wind, snow) = text.split("|")
            write(caption, wind, margin, 72, 50f, if (isGust) 0xFFFFD27A.toInt() else 0xFFF6FAFF.toInt())
            write(caption, snow, wide / 2 + 40, 72, 50f)
        }

        fun copy(to: IntArray, x: Int, width: Int) {
            for (y in 0 until wide) System.arraycopy(studio.pixels, (top - margin + y) * studio.width + left - margin, to, y * width + x, wide)
            if (hasCaption) caption.getRGB(0, 0, wide, CAPTION, to, wide * width + x, width)
        }
    }

    private fun encode(file: File, wide: Int, high: Int, rate: Int, filter: String?, quality: Int = if (filter == null) 14 else 21, draw: ((IntArray) -> Unit) -> Unit) {
        val ffmpeg = ProcessBuilder(
            listOf("ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "${wide}x$high", "-r", "$rate", "-i", "-") +
                (filter?.let { listOf("-vf", it) } ?: emptyList()) +
                listOf("-c:v", "libx264", "-crf", "$quality", "-preset", "fast", "-pix_fmt", "yuv420p", "-movflags", "+faststart", file.path)
        ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val bytes = ByteBuffer.allocate(wide * high * 4).order(ByteOrder.LITTLE_ENDIAN)
        ffmpeg.outputStream.use { to ->
            draw { pixels ->
                bytes.clear()
                bytes.asIntBuffer().put(pixels, 0, wide * high)
                to.write(bytes.array())
            }
        }
        check(ffmpeg.waitFor() == 0)
    }

    private fun film(name: String, film: Film) {
        // The video's storm would tear a real tree apart; its course over a wind that is only strong is what is compared
        val day = days[film.day] ?: WindDay(la, noon, 9f, 27f, 270f, listOf(2))
        val tree = day.tree()
        tree.settle(film.settles)
        val stage = Stage(day, tree, hasCaption = name.startsWith("snow"))
        val high = stage.wide + if (stage.hasCaption) CAPTION else 0
        val file = File(checkNotNull(out), "films/$name.mp4").apply { checkNotNull(parentFile).mkdirs() }
        encode(file, stage.wide, high, 60, null) { to ->
            val picture = IntArray(stage.wide * high)
            for (frame in 0 until film.seconds * 60) {
                for (at in film.sends) if (frame == ((at - 1f) * 60).toInt()) tree.wind.send(1f)
                stage.step(2)
                stage.copy(picture, 0, stage.wide)
                to(picture)
            }
        }
    }

    /** What [draw] puts on a card, found once by drawing it over black and over white, so that a film need not fill letters anew. */
    private class Overlay(private val studio: CardStudio, draw: () -> Unit) {
        private val places: IntArray
        private val colors: IntArray

        init {
            val kept = studio.pixels.copyOf()
            fun over(ground: Int): IntArray {
                studio.pixels.fill(ground)
                draw()
                return studio.pixels.copyOf()
            }
            val black = over(0xFF000000.toInt())
            val white = over(0xFFFFFFFF.toInt())
            kept.copyInto(studio.pixels)
            places = black.indices.filter { black[it] != 0xFF000000.toInt() || white[it] != 0xFFFFFFFF.toInt() }.toIntArray()
            colors = IntArray(places.size) { i ->
                val b = black[places[i]]
                val alpha = (255 - ((white[places[i]] and 255) - (b and 255))).coerceIn(1, 255)
                fun part(shift: Int) = ((b ushr shift and 255) * 255 / alpha).coerceAtMost(255) shl shift
                (alpha shl 24) or part(16) or part(8) or part(0)
            }
        }

        fun draw() {
            for (i in places.indices) studio.pixels[places[i]] = WidgetCanvas.over(studio.pixels[places[i]], colors[i])
        }
    }

    private fun sheet(title: String, rows: List<Pair<String, List<Pair<String, BufferedImage>>>>): BufferedImage {
        val gap = 40
        val wide = rows.maxOf { row -> row.second.sumOf { it.second.width + gap } } + gap
        val image = BufferedImage(wide, 150 + rows.sumOf { row -> row.second.maxOf { it.second.height } + 150 }, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(0x10161F)
        g.fillRect(0, 0, image.width, image.height)
        write(image, title, gap, 100, 60f)
        var y = 150
        for ((name, cards) in rows) {
            write(image, name, gap, y + 50, 38f)
            var x = gap
            for ((label, card) in cards) {
                g.drawImage(card, x, y + 75, null)
                write(image, label, x + 6, y + 75 + card.height + 42, 34f, 0xFFB5C7D9.toInt())
                x += card.width + gap
            }
            y += cards.maxOf { it.second.height } + 150
        }
        return image
    }

    private fun write(image: BufferedImage, text: String, left: Int, baseline: Int, px: Float, argb: Int = 0xFFF6FAFF.toInt()) {
        if (text.isEmpty()) return
        val mask = PreviewOutlines.fill(text, WidgetFace.REGULAR, px, 0f)
        for (y in 0 until mask.height) for (x in 0 until mask.width) {
            val at = mask.at(x, y)
            val toX = left + x
            val toY = baseline - mask.baseline + y
            if (at > 0 && toX in 0 until image.width && toY in 0 until image.height) image.setRGB(toX, toY, WidgetCanvas.over(image.getRGB(toX, toY), WidgetCanvas.faded(argb, at)))
        }
    }

    private companion object {
        /** px of the line below a card in a film. */
        const val CAPTION = 110
    }
}
