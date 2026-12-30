package com.sleetweather.app.postcard

import com.sleetweather.app.AppStrings
import com.sleetweather.app.CitySkyline
import com.sleetweather.app.Landmark
import com.sleetweather.app.SkylineGrid
import com.sleetweather.app.SkylineLook
import com.sleetweather.app.SkylinePainter
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.displayCondition
import com.sleetweather.app.rows
import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.core.data.SunCalcService
import com.sleetweather.core.data.WmoCodeMapper
import com.sleetweather.core.model.FallRate
import com.sleetweather.core.model.HourlyIconKind
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.LivingStars
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import javax.imageio.ImageIO

/** One of the coming hours. A null is a value the forecast does not have, and is left out. */
internal class PostcardHour(val hour: Int, val tempC: Int?, val icon: HourlyIconKind?, val chancePct: Int?)

/**
 * All that a postcard says, and nothing it does not know. The weather is made up in the shape the app stores
 * it, so scene, words and icons are what the app makes of it.
 */
internal class PostcardScene(
    val name: String,
    val place: SavedLocation,
    val landmark: Landmark?,
    val local: LocalDateTime,
    tempC: Int,
    private val codes: List<Int>,
    private val mm: List<Float> = listOf(0f),
    private val chances: List<Int> = listOf(0),
    val strings: AppStrings = TestAppStrings.english(),
    val is24Hour: Boolean = true,
    val seed: Int = 0,
    /**
     * The sender does not want to say where this is. Then nothing in the picture may: no name, no landmark but
     * houses that are the same for everybody, no stars of that place, no clock, and hours that count from now.
     */
    val isPlaceHidden: Boolean = false,
    /** For how many hours, this one included, the forecast has values. */
    knownHours: Int = 8,
    /** Name of the cells that `PostcardStorm` in core/shaders has made for it. */
    val storm: String? = null
) {
    val snapshot = InventedWeather.snapshot(place, local, tempC, codes, mm)
    val state: WeatherSceneState = snapshot.toSceneState()
        val tempText = "${snapshot.current.tempC}°"
    val highLow = "${snapshot.current.highC}°" to "${snapshot.current.lowC}°"
    val condition: String = strings.displayCondition(snapshot.current.conditionLabel)
    val skyline = if (isPlaceHidden) CitySkyline(null, HIDDEN_TOWN) else CitySkyline(landmark, seed)
    val title: String = if (isPlaceHidden) condition else place.name
    val hours: List<PostcardHour> = snapshot.hourly.take(8).mapIndexed { i, item ->
        PostcardHour((local.hour + i) % 24, item.tempC.takeIf { i < knownHours }, item.icon.takeIf { i < knownHours }, chances.getOrElse(i) { chances.last() }.takeIf { i < knownHours })
    }

    /**
     * The scene that the forecast has [ahead] hours from now, as the app would make it then: the sun at its
     * height over the city at that moment, and the weather of that hour.
     */
    fun stateAt(ahead: Float): WeatherSceneState {
        val at = local.atZone(ZoneId.of(place.timezoneId)).plusSeconds((ahead * 3600).toLong()).toInstant()
        val sun = SunCalcService().compute(place.latitude, place.longitude, place.timezoneId, at)
        val hour = (ahead + local.minute / 60f).toInt()
        val code = codes.getOrElse(hour) { codes.last() }
        val water = mm.getOrElse(hour) { mm.last() }
        val mapped = WmoCodeMapper.map(code, sun.solarElevationDeg > -0.8f, sun.solarElevationDeg, water)
        return state.copy(
            condition = mapped.condition, solarElevationDeg = sun.solarElevationDeg,
            cloudCover = when (code) { 0 -> 0.05f; 1 -> 0.2f; 2 -> 0.45f; 45 -> 0.6f; else -> 0.92f },
            precipIntensity = FallRate.share(water, mapped.condition.isSnow),
            dayProgress = WeatherSceneState.dayProgress(sun.sunriseEpochSec, sun.sunsetEpochSec, sun.nowEpochSec),
            seenFrom = SkyPlace.of(place, at.epochSecond)
        )
    }

    /** The sky of [columns] by [rows] cells, with [horizon] the share of it that is above the houses' feet. */
    fun sky(columns: Int, rows: Int, state: WeatherSceneState = this.state, disc: Pair<Float, Float>?, scale: Float = 1f, living: LivingStars? = null, seenFrom: SkyPlace? = state.seenFrom): IntArray {
        if (state == this.state) storm?.let { stormCells(it, columns, rows)?.let { cells -> return cells } }
        // The picture ends at the horizon: what the main screen has under its cards is not seen
        val skyRows = (rows * SKY_BELOW).toInt()
        return StillSky.paint(if (isPlaceHidden) state.copy(seenFrom = null) else state.copy(seenFrom = seenFrom), StillSkyView(
            columns, rows, skyRows, unit = 1f, hasDisc = disc != null,
            discX = disc?.first ?: -1f, discY = disc?.second?.let { it / SKY_BELOW }, discScale = scale,
            seed = place.id.hashCode() + seed, starRows = rows, starSkyRows = rows
        ), living = living)
    }

    /** Half of the city's own building, in cells of the art. */
    private val halfBuilding = (skyline.landmark?.rows?.maxOf { it.length } ?: 24) / 2 + 3

    /** Where in a picture of [width] cells the building stands: on its own side as in the app, but whole. In a wide one the stamps have the right. */
    fun buildingAt(width: Int, scale: Int, isWide: Boolean): Float {
        val least = halfBuilding * scale / width.toFloat()
        return if (skyline.onRight && !isWide) minOf(0.66f, 1f - least) else maxOf(if (isWide) 0.26f else 0.34f, least)
    }

    /** The city for a picture [width] cells wide, a cell of the art being [scale] of them. ARGB, 0 where the sky is. */
    fun city(width: Int, scale: Int, left: Int, foot: Int, isWide: Boolean = false, state: WeatherSceneState = this.state): City {
        val at = buildingAt(width, scale, isWide)
        // Houses to beyond both edges, where they would run out
        val needed = (maxOf(at, 1f - at) * width / scale).toInt() + BLEED
        val columns = 3 * needed
        val grid = SkylineGrid(columns * scale, SkylinePainter.HEIGHT * scale, cell = 1, scale = scale, isLong = width / scale > SkylinePainter.WIDTH)
        val look = SkylineLook.of(state, top = 0.35f, bottom = 0.6f)
        val column = left + (at * width).toInt() - grid.pivot(skyline.onRight) * scale
        val pixels = SkylinePainter.paint(skyline, look, grid, column = Math.floorMod(column, 8), row = Math.floorMod(foot - grid.rows, 8))
        return City(pixels, grid.columns, column, foot - grid.rows, look)
    }

    /** The sun or moon beside the building, and a low sun down at the roofs. */
    fun discAt(width: Int, scale: Int, isWide: Boolean, state: WeatherSceneState = this.state, high: Float = 0.42f): Pair<Float, Float> {
        val at = buildingAt(width, scale, isWide)
        val isLow = state.condition == WeatherCondition.SUNSET || state.condition == WeatherCondition.FOG
        val low = if (isLow) 0.66f else 0.54f
        val x = when { isWide -> 0.60f; at > 0.5f -> 0.27f; else -> 0.75f }
        return x to if (isLow || isWide) maxOf(low, if (isWide) 0f else high) else high
    }

    class City(val pixels: IntArray, val columns: Int, val left: Int, val top: Int, val look: SkylineLook)

    fun hourLabel(ahead: Int, hour: Int): String = if (isPlaceHidden) "+$ahead" else if (is24Hour) String.format(Locale.ROOT, "%02d", hour) else "${if (hour % 12 == 0) 12 else hour % 12}${if (hour < 12) "AM" else "PM"}"

    fun clock(): String = if (is24Hour) String.format(Locale.ROOT, "%02d:%02d", local.hour, local.minute) else String.format(Locale.ROOT, "%d:%02d%s", if (local.hour % 12 == 0) 12 else local.hour % 12, local.minute, if (local.hour < 12) "AM" else "PM")

    companion object {
        private const val SKY_BELOW = 1.45f
        private const val BLEED = 14
        private const val HIDDEN_TOWN = 43
        val out: File? = System.getenv("POSTCARD_OUT")?.let(::File)

        /** The lightning is made in the module that knows it. What is not there yet is asked for: run `PostcardStorm`, then this again. */
        fun stormCells(name: String, columns: Int, rows: Int): IntArray? {
            val file = File(out, "cells/$name-${columns}x$rows.png")
            if (file.isFile) return ImageIO.read(file).getRGB(0, 0, columns, rows, null, 0, columns)
            File(out, "cells/wanted.txt").also { it.parentFile?.mkdirs() }.appendText("${columns}x$rows\n")
            return null
        }
    }
}

/** The examples: large cities, and never the place of anyone who works on the app. */
internal object PostcardScenes {
    private fun place(id: String, name: String, country: String, latitude: Double, longitude: Double, zone: String) =
        SavedLocation(id, name, "", country, latitude, longitude, zone)

    val tokyo = PostcardScene("tokyo-sunset", place("tokyo", "Tokyo", "Japan", 35.68, 139.69, "Asia/Tokyo"), Landmark.TOKYO_TOWER,
        LocalDateTime.of(2026, 12, 30, 16, 10), 9, listOf(1, 1, 0, 0))
    /** Somewhat earlier, so that direction C has more of the evening in it. */
    val tokyoEvening = PostcardScene("tokyo-evening", tokyo.place, Landmark.TOKYO_TOWER, LocalDateTime.of(2026, 12, 30, 15, 40), 10, listOf(0))
    /** The forecast ends in two hours. */
    val parisShort = PostcardScene("paris-few-hours", place("paris", "Paris", "France", 48.86, 2.35, "Europe/Paris"), Landmark.EIFFEL_TOWER,
        LocalDateTime.of(2027, 3, 2, 9, 10), 8, listOf(2), knownHours = 3)
    val paris = PostcardScene("paris-rain", place("paris", "Paris", "France", 48.86, 2.35, "Europe/Paris"), Landmark.EIFFEL_TOWER,
        LocalDateTime.of(2026, 11, 12, 14, 20), 12, listOf(63, 63, 61, 3, 3), listOf(3.2f, 2.8f, 0.8f, 0f), chances = listOf(90, 80, 45, 20))
    val newYork = PostcardScene("new-york-snow", place("nyc", "New York", "United States", 40.71, -74.01, "America/New_York"), Landmark.EMPIRE_STATE,
        LocalDateTime.of(2027, 1, 14, 10, 40), -4, listOf(73, 73, 71, 3), listOf(1.2f, 1.4f, 0.5f, 0f), chances = listOf(95, 90, 60, 30), is24Hour = false)
    val losAngeles = PostcardScene("los-angeles-night", place("la", "Los Angeles", "United States", 34.05, -118.24, "America/Los_Angeles"), Landmark.GRIFFITH_OBSERVATORY,
        LocalDateTime.of(2027, 1, 14, 20, 30), 14, listOf(0), is24Hour = false)
    val sydney = PostcardScene("sydney-day", place("sydney", "Sydney", "Australia", -33.87, 151.21, "Australia/Sydney"), Landmark.SYDNEY_OPERA_HOUSE,
        LocalDateTime.of(2027, 1, 9, 11, 15), 26, listOf(1, 1, 2, 2), is24Hour = false)
    val rio = PostcardScene("rio-storm", place("rio", "Rio de Janeiro", "Brazil", -22.91, -43.17, "America/Sao_Paulo"), Landmark.CHRIST_THE_REDEEMER,
        LocalDateTime.of(2027, 1, 20, 19, 45), 24, listOf(95, 95, 80, 3), listOf(9f, 12f, 3f, 0f), chances = listOf(95, 90, 70, 35), storm = "storm")
    val sanFrancisco = PostcardScene("san-francisco-fog", place("sf", "San Francisco", "United States", 37.77, -122.42, "America/Los_Angeles"), Landmark.GOLDEN_GATE,
        LocalDateTime.of(2026, 7, 18, 8, 5), 13, listOf(45, 45, 45, 2), is24Hour = false)

    // Words that are longer, or not Latin

    val newcastle = PostcardScene("newcastle-drizzle", place("newcastle", "Newcastle upon Tyne", "United Kingdom", 54.97, -1.61, "Europe/London"), Landmark.NEWCASTLE_UPON_TYNE,
        LocalDateTime.of(2026, 10, 3, 16, 5), 11, listOf(55, 55, 3, 3), listOf(0.6f, 0.5f, 0f), chances = listOf(70, 60, 30, 10))
    val kyoto = PostcardScene("kyoto-japanese", place("kyoto", "京都市", "日本", 35.02, 135.75, "Asia/Tokyo"), Landmark.KYOTO,
        LocalDateTime.of(2027, 4, 5, 10, 30), 16, listOf(2, 2, 1, 1), strings = TestAppStrings.forFolder("values-ja", Locale.JAPAN))
    val toronto = PostcardScene("toronto-ukrainian", place("toronto", "Торонто", "Канада", 43.65, -79.38, "America/Toronto"), Landmark.TORONTO,
        LocalDateTime.of(2027, 1, 22, 17, 40), -9, listOf(75, 73, 73, 71), listOf(2.6f, 1.6f, 0.9f, 0.4f), chances = listOf(95, 95, 80, 65), strings = TestAppStrings.ukrainian())
    val london = PostcardScene("london-rain-comes", place("london", "London", "United Kingdom", 51.51, -0.13, "Europe/London"), Landmark.ELIZABETH_TOWER,
        LocalDateTime.of(2026, 6, 9, 13, 10), 19, listOf(1, 2, 3, 63, 63), listOf(0f, 0f, 0f, 3.5f, 3.5f), chances = listOf(0, 10, 40, 85, 90))
    val frankfurt = PostcardScene("frankfurt-german", place("frankfurt", "Frankfurt am Main", "Deutschland", 50.12, 8.68, "Europe/Berlin"), Landmark.FRANKFURT_AM_MAIN,
        LocalDateTime.of(2027, 1, 8, 8, 40), -1, listOf(67, 66, 61, 3), listOf(2.6f, 1.2f, 0.4f, 0f), chances = listOf(95, 75, 40, 20), strings = TestAppStrings.forFolder("values-de", Locale.GERMANY))
    val hidden = PostcardScene("place-hidden", place("hidden", "", "", 34.05, -118.24, "America/Los_Angeles"), null,
        LocalDateTime.of(2027, 1, 14, 20, 30), 14, listOf(0), is24Hour = false, isPlaceHidden = true)
}
