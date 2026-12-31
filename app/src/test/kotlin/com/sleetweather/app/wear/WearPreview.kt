package com.sleetweather.app.wear

import com.sleetweather.app.AppStrings
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.RoomLight
import java.awt.image.BufferedImage
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** A day made up for a picture. */
internal class WearDay(val name: String, val label: String, val snapshot: WeatherSnapshot) {
    val plan = planIn(TestAppStrings.english())

    fun planIn(strings: AppStrings, is24Hour: Boolean = false) = WearPlan.of(snapshot, WearWords(strings, is24Hour, ::celsius))

    val scene = snapshot.toSceneState()
}

internal fun celsius(felt: Float?): String = felt?.let { "${it.roundToInt()}°" } ?: "--"

internal object WearDays {
    private val chicago = SavedLocation("chicago", "Chicago", "Illinois", "United States", 41.88, -87.63, "America/Chicago")

    /** [felt] by the hour of the day; [mm], [wind] and [uv] by hours from now. */
    private fun day(
        name: String, label: String, place: SavedLocation, at: LocalDateTime, codes: List<Int>, felt: (Float) -> Float,
        mm: List<Float> = listOf(0f), wind: Float = 3f, uvPeak: Float = 3f, cloud: Float? = null
    ): WearDay {
        val base = InventedWeather.snapshot(place, at, felt(at.hour + at.minute / 60f).roundToInt(), codes, mm)
        val zone = ZoneId.of(place.timezoneId)
        val hours = base.hourly.map { h ->
            val hour = Instant.ofEpochSecond(h.epochSec).atZone(zone).hour.toFloat()
            h.copy(feelsLikeC = felt(hour), windExactMs = wind, uvIndex = uvPeak * cos((hour - 13f) * PI / 14).toFloat().coerceAtLeast(0f).let { it * it })
        }
        val now = base.current
        return WearDay(name, label, base.copy(hourly = hours, current = now.copy(feelsLikeC = felt(at.hour.toFloat()).roundToInt(), windSpeedMs = wind, cloudCoverFraction = cloud ?: now.cloudCoverFraction)))
    }

    private fun wave(mean: Float, swing: Float, peak: Float = 15f) = { hour: Float -> mean + swing * cos((hour - peak) * PI.toFloat() / 12f) }

    private val la = InventedWeather.losAngeles
    val hot = day("hot", "Hot sun", la, LocalDateTime.of(2026, 7, 16, 12, 10), listOf(0), wave(29f, 5.5f), uvPeak = 10f)
    val mild = day("mild", "Mild", la, LocalDateTime.of(2026, 4, 14, 10, 20), listOf(2), wave(16.4f, 1.8f), uvPeak = 2.4f, cloud = 0.5f)
    val windy = day("windy", "Cool and windy", chicago, LocalDateTime.of(2026, 10, 20, 11, 0), listOf(3), wave(9.6f, 2f), wind = 9.5f, uvPeak = 2f, cloud = 0.75f)
    val rain = day("rain", "Rain", InventedWeather.tokyo, LocalDateTime.of(2026, 6, 18, 14, 0), listOf(63, 63, 65, 61, 61, 3), wave(16.2f, 1.6f), mm = listOf(3.1f, 4.4f, 8.2f, 3f, 0.6f, 0f), wind = 5f)
    val snow = day("snow", "Snow", InventedWeather.denver, LocalDateTime.of(2027, 1, 14, 9, 30), listOf(73, 73, 73, 71, 71, 3), wave(-4.5f, 2.2f), mm = listOf(1.1f, 1.4f, 1.6f, 0.9f, 0.4f, 0f), uvPeak = 1f)
    val frost = day("frost", "Hard frost", chicago, LocalDateTime.of(2027, 1, 20, 21, 10), listOf(0), wave(-14f, 4f), wind = 6f, uvPeak = 1f)
    val change = day("change", "Cold to warm", InventedWeather.denver, LocalDateTime.of(2026, 5, 6, 8, 5), listOf(1), wave(14.6f, 9f), uvPeak = 6.4f)
    val later = day("later", "Rain later", la, LocalDateTime.of(2026, 3, 3, 12, 0), listOf(2, 2, 3, 3, 61, 61, 61, 3), wave(16.4f, 1.9f), mm = listOf(0f, 0f, 0f, 0f, 1.2f, 1.8f, 0.7f, 0f), uvPeak = 2.4f)
    val night = day("night", "Clear night", la, LocalDateTime.of(2026, 12, 30, 20, 0), listOf(0), wave(12.5f, 2.6f), uvPeak = 3f)
    val dusk = day("dusk", "Sunset", InventedWeather.rio, LocalDateTime.of(2026, 6, 18, 16, 52), listOf(1), wave(22f, 2.6f), uvPeak = 5f)

    /** What the screenshots of the page mockups show: 0°, 24° and 13° felt. The hours after that are made up. */
    val tokyoWinter = day("tokyo", "Tokyo", InventedWeather.tokyo, LocalDateTime.of(2026, 12, 22, 15, 24), listOf(0), wave(-2.2f, 2.3f), uvPeak = 2f)
    val honolulu = day("honolulu", "Honolulu", SavedLocation("honolulu", "Honolulu", "Hawaii", "United States", 21.31, -157.86, "Pacific/Honolulu"), LocalDateTime.of(2026, 12, 20, 16, 16), listOf(1), wave(22.6f, 1.9f), uvPeak = 6f)
    val laNight = day("la-night", "Los Angeles", la, LocalDateTime.of(2026, 12, 20, 18, 18), listOf(0), wave(11.8f, 1.8f), uvPeak = 3f)

    /** A light rain from a T-shirt to a warm coat with gloves: days with an umbrella. */
    val wet = listOf("shirt" to 23.4f, "sweater" to 13.4f, "jacket" to 5.6f, "coat" to -1.6f).map { (name, felt) ->
        day("wet-$name", "Light rain, $name", InventedWeather.tokyo, LocalDateTime.of(2026, 11, 18, 11, 0), listOf(61), wave(felt, 0.4f), mm = listOf(0.6f), wind = 2.5f, uvPeak = 1f)
    }

    val six = listOf(hot, mild, windy, rain, snow, frost, change)
}

/**
 * Pictures of the card "What to Wear": set `WEAR_PREVIEW_OUT` to a folder. `WEAR_PREVIEW_SHOTS` may name
 * one with screenshots of the app at 1080 x 2160, into which the card is then put between real ones.
 */
class WearPreview {
    private val out = System.getenv("WEAR_PREVIEW_OUT")?.let(::File)

    private fun save(image: BufferedImage, name: String) {
        val file = File(checkNotNull(out), "$name.png")
        file.parentFile?.mkdirs()
        ImageIO.write(image, "png", file)
    }

    internal enum class Size { SMALL, TALL, WIDE, LARGE }

    /** One card on a piece of its city's page, as large as on the phone. */
    internal fun card(day: WearDay, design: WearDesign = WearDesign.LAID_OUT, size: Size = Size.SMALL, cell: Int = 5, isEasy: Boolean = false, strings: AppStrings? = null): BufferedImage {
        val studio = CardStudio(1080, 2160, cell = cell, isEasy = isEasy)
        studio.sky(day.scene, day.snapshot.location.name.hashCode())
        val w = studio.px(if (size == Size.SMALL || size == Size.TALL) WearCards.CELL else WearCards.WIDTH)
        val h = studio.px(if (size == Size.LARGE || size == Size.TALL) WearCards.WIDTH else WearCards.CELL)
        val left = studio.px(20f)
        // On whole cells of the sky, as cards mostly are not; here it keeps the rows of a sheet alike
        val top = studio.px(300f) / cell * cell
        studio.glass(left, top, w, h)
        val cards = if (strings == null) WearCards(studio, day.plan, left, top) else WearCards(studio, day.planIn(strings, is24Hour = true), left, top, strings = strings)
        cards.run { when (size) { Size.SMALL -> small(design); Size.TALL -> tall(); Size.WIDE -> wide(); Size.LARGE -> large() } }
        val margin = studio.px(12f)
        return studio.image(left - margin, top - margin, w + 2 * margin, h + 2 * margin)
    }

    /** The card in every language and size, on two days with long texts. */
    @Test
    fun languages() {
        assumeTrue(out != null)
        val days = listOf(WearDays.later, WearDays.rain, WearDays.change)
        // One after another: each card has the sky of a whole screen in memory
        for ((folder, strings) in TestAppStrings.folders()) {
            val cards = days.flatMap { day -> listOf(Size.SMALL, Size.TALL, Size.WIDE, Size.LARGE).map { card(day, size = it, strings = strings) } }
            val sheet = BufferedImage(cards.take(4).sumOf { it.width }, 3 * cards[3].height, BufferedImage.TYPE_INT_RGB)
            val g = sheet.createGraphics()
            cards.forEachIndexed { i, card -> g.drawImage(card, cards.take(i % 4).sumOf { it.width }, i / 4 * cards[3].height, null) }
            save(sheet, "languages/$folder")
        }
    }

    internal enum class Hung(val wide: Float, val high: Float) {
        SMALL(WearCards.CELL, WearCards.CELL), TALL(WearCards.CELL, WearCards.WIDTH), WIDE(WearCards.WIDTH, WearCards.CELL), LARGE(WearCards.WIDTH, WearCards.WIDTH)
    }

    /** A card with the wardrobe, its clothes at rest. */
    internal fun wardrobe(day: WearDay, size: Hung, cell: Int = 5, isEasy: Boolean = false, clothes: Clothes = Clothes(day.plan.wardrobe())): BufferedImage {
        val studio = CardStudio(1080, 2160, cell = cell, isEasy = isEasy)
        studio.sky(day.scene, day.snapshot.location.name.hashCode())
        val w = studio.px(size.wide)
        val h = studio.px(size.high)
        val left = studio.px(20f) / cell * cell
        val top = studio.px(300f) / cell * cell
        studio.glass(left, top, w, h)
        clothes.shape(WearCards.CELL, size.wide, size.high)
        clothes.settle()
        WearCards(studio, day.plan, left, top, RoomLight.of(day.scene)).run {
            when (size) { Hung.SMALL, Hung.TALL -> wardrobe(clothes, size.high); Hung.WIDE -> wideWardrobe(clothes); Hung.LARGE -> largeWardrobe(clothes) }
        }
        val margin = studio.px(12f)
        return studio.image(left - margin, top - margin, w + 2 * margin, h + 2 * margin)
    }

    /** The wardrobe in many weathers, sizes and Pixel Sizes, several at a time. */
    @Test
    fun wardrobes() {
        assumeTrue(out != null)
        val days = WearDays.six + listOf(WearDays.later, WearDays.night, WearDays.dusk)
        val jobs = days.flatMap { day -> Hung.entries.map { size -> { save(wardrobe(day, size), "wardrobe/raw/${size.name.lowercase()}-${day.name}") } } } +
            listOf(2, 8).flatMap { cell -> listOf(WearDays.windy, WearDays.frost).flatMap { day -> listOf(Hung.SMALL, Hung.TALL).map { size -> { save(wardrobe(day, size, cell), "wardrobe/raw/${size.name.lowercase()}-${day.name}-px$cell") } } } } +
            listOf(Hung.TALL, Hung.LARGE).map { size -> { save(wardrobe(WearDays.change, size, isEasy = true), "wardrobe/raw/${size.name.lowercase()}-change-easy") } }
        jobs.parallelStream().forEach { it() }
    }

    /** The umbrella in every size, beside narrow and wide tops. */
    @Test
    fun umbrellas() {
        assumeTrue(out != null)
        WearDays.wet.forEach { println("${it.name}: ${it.plan.spoken}") }
        WearDays.wet.flatMap { day -> Hung.entries.map { size -> { save(wardrobe(day, size), "umbrella/${size.name.lowercase()}-${day.name}") } } }.parallelStream().forEach { it() }
    }

    @Test
    fun cards() {
        assumeTrue(out != null)
        for (day in WearDays.six + listOf(WearDays.later, WearDays.night, WearDays.dusk)) {
            println("${day.name}: ${day.plan.headline} | ${day.plan.note} | ${day.plan.extras} | ${day.plan.lines.map { it.label + " " + it.time }}")
            for (design in WearDesign.entries) save(card(day, design), "raw/${design.name.lowercase()}-${day.name}")
            save(card(day, size = Size.TALL), "raw/tall-${day.name}")
            save(card(day, size = Size.WIDE), "raw/wide-${day.name}")
            save(card(day, size = Size.LARGE), "raw/large-${day.name}")
        }
        for (cell in listOf(2, 8)) for (day in listOf(WearDays.hot, WearDays.change, WearDays.rain, WearDays.night)) {
            save(card(day, cell = cell), "raw/laid_out-${day.name}-px$cell")
            save(card(day, size = Size.TALL, cell = cell), "raw/tall-${day.name}-px$cell")
            save(card(day, size = Size.LARGE, cell = cell), "raw/large-${day.name}-px$cell")
        }
        save(card(WearDays.change, isEasy = true), "raw/laid_out-change-easy")
        save(card(WearDays.change, size = Size.LARGE, isEasy = true), "raw/large-change-easy")
        val unknown = WearDays.windy.let { d -> WearDay("empty", "No felt temperature", d.snapshot.copy(current = d.snapshot.current.copy(feelsLikeC = null))) }
        save(card(unknown), "raw/laid_out-empty")
        save(card(unknown, size = Size.TALL), "raw/tall-empty")
        save(card(WearDays.change, size = Size.TALL, isEasy = true), "raw/tall-change-easy")
    }

    /** The card in its place: real screenshots, in which it has the place of another one. */
    @Test
    fun pages() {
        val shots = System.getenv("WEAR_PREVIEW_SHOTS")?.let(::File)
        assumeTrue(out != null && shots != null)
        val s = 470
        fun page(shot: String, name: String, day: WearDay, cell: Int, cards: List<IntArray>, at: IntArray, busy: List<IntArray> = emptyList(), draw: WearCards.() -> Unit) {
            val studio = CardStudio(1080, 2160, cell = cell)
            studio.page(ImageIO.read(File(shots, "$shot.png")), cards, busy)
            studio.glassOnPage(at[0], at[1], at[2], at[3])
            WearCards(studio, day.plan, at[0], at[1]).draw()
            save(studio.image(), "pages/$name")
        }
        val left = 55
        val right = 554
        val wide = right + s - left
        val moon = intArrayOf(150, 1520, 290, 290)
        val a = intArrayOf(left, 937, s, s)
        val b = intArrayOf(right, 937, s, s)
        val c = intArrayOf(left, 1436, s, s)
        val d = intArrayOf(right, 1436, s, s)
        page("t-w11", "tokyo-small", WearDays.tokyoWinter, 5, listOf(b), b) { small(WearDesign.LAID_OUT) }
        page("t-w11", "tokyo-wide", WearDays.tokyoWinter, 5, listOf(c, d), intArrayOf(left, 1436, wide, s), listOf(moon)) { wide() }
        page("t-w11", "tokyo-large", WearDays.tokyoWinter, 5, listOf(a, b, c, d), intArrayOf(left, 937, wide, 1436 + s - 937), listOf(moon)) { large() }
        val wind = intArrayOf(right, 472, s, s)
        page("day-small", "honolulu-small", WearDays.honolulu, 5, listOf(wind), wind) { small(WearDesign.LAID_OUT) }
        val sun = intArrayOf(right, 1462, s, s)
        page("fine-a", "los-angeles-night-1x", WearDays.laNight, 2, listOf(sun), sun) { small(WearDesign.LAID_OUT) }
    }

    /** All clothes, enlarged and at the three sizes of the card, on a bright, a dark and an orange sky. */
    @Test
    fun icons() {
        assumeTrue(out != null)
        save(WearSheets.icons(big = 10, perRow = 5), "icons")
    }

    /** Everything that matters on one sheet, from the pictures made by the others, so run them first. */
    @Test
    fun overview() {
        assumeTrue(out != null && File(out, "pages/tokyo-small.png").isFile && File(out, "raw/large-snow.png").isFile)
        save(WearSheets.overview(checkNotNull(out)), "overview")
    }

    /** Both forms of the card on one sheet, from the pictures of [cards] and [wardrobes]. */
    @Test
    fun forms() {
        assumeTrue(out != null && File(out, "raw/tall-hot.png").isFile && File(out, "wardrobe/raw/tall-hot.png").isFile)
        save(WearSheets.forms(checkNotNull(out)), "forms")
    }

    /** The same for the wardrobe: `WEAR_PREVIEW_A` names a folder with version A's small cards, and `frames` has moments of the films. */
    @Test
    fun wardrobeOverview() {
        val versionA = System.getenv("WEAR_PREVIEW_A")?.let(::File)
        assumeTrue(out != null && versionA != null && File(out, "wardrobe/frames/resize-5.png").isFile)
        save(WearSheets.wardrobe(File(checkNotNull(out), "wardrobe"), checkNotNull(versionA)), "wardrobe/overview")
    }

    @Test
    fun gridsAreEven() {
        for (grid in Top.entries.map { it.grid } + Extra.entries.map { it.grid }) assertTrue(grid.all { it.length == grid[0].length })
    }
}
