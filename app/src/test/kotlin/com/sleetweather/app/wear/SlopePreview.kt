package com.sleetweather.app.wear

import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.core.model.SavedLocation
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Hours of a real place: a line each with its time, what it feels like, mm, cm of snow, wind, UV and code, from Open-Meteo's archive of forecasts. */
internal class RealHours(file: File) {
    private val lines = file.readLines().map { it.split('\t') }
    private fun numbers(column: Int) = lines.map { it[column].toFloatOrNull() }
    val times: List<LocalDateTime> = lines.map { LocalDateTime.parse(it[0]) }
    val felt = numbers(1)
    private val mm = numbers(2)
    private val snow = numbers(3)
    private val wind = numbers(4)
    private val uv = numbers(5)
    private val code = numbers(6)

    fun hour(i: Int) = WearHour(times[i].toEpochSecond(ZoneOffset.UTC), felt[i], mm[i] ?: 0f, (snow[i] ?: 0f) > 0f, wind[i] ?: 0f, uv[i], (code[i] ?: 3f) < 3f)

    /** The day as the page of [place] has it at [at]. */
    fun day(name: String, label: String, place: SavedLocation, at: LocalDateTime): WearDay {
        val from = times.indexOf(at.withMinute(0))
        val codes = List(48) { (code.getOrNull(from + it) ?: 0f).toInt() }
        val base = InventedWeather.snapshot(place, at, felt[from]!!.toInt(), codes, List(48) { mm.getOrNull(from + it) ?: 0f })
        val hours = base.hourly.mapIndexed { i, h -> hour(minOf(from + i, times.lastIndex)).let { real -> h.copy(feelsLikeC = real.feltC, windExactMs = real.windMs, uvIndex = real.uv, isSnow = real.isSnow) } }
        return WearDay(name, label, base.copy(hourly = hours, current = base.current.copy(feelsLikeC = felt[from]!!.roundToInt(), windSpeedMs = wind[from]!!)))
    }
}

/**
 * How gradual the advice is: what is worn at every degree, and over real weeks. With `WEAR_SLOPE_OUT` set to a
 * folder it writes tables, and with `WEAR_SLOPE_REAL` also those of the real places in that one.
 */
class SlopePreview {
    private val out = System.getenv("WEAR_SLOPE_OUT")?.let(::File)
    private val real = System.getenv("WEAR_SLOPE_REAL")?.let(::File)
    private val words = WearWords(TestAppStrings.english(), is24Hour = false, ::celsius)

    private fun even(felt: Float) = WearPlan(List(WearPlan.HOURS) { WearHour(36_000L + it * 3600L, felt, 0f, false, 2f, 0f, false) }, ZoneOffset.UTC, words)

    @Test
    fun table() {
        assumeTrue(out != null)
        out!!.mkdirs()
        File(out, "table.txt").writeText((-25..38).joinToString("\n") { t -> "$t\t" + even(t.toFloat()).pieces().joinToString("|") { it.label } + "\t" + even(t.toFloat()).wardrobe().shoes })
        for (file in real?.listFiles().orEmpty().filter { it.extension == "tsv" }.sortedBy { it.name }) weeks(file)
    }

    /** From hour to hour of the day and from one morning to the next: how much of what is worn changes, and how much warmer or colder it got. */
    private fun weeks(file: File) {
        val hours = RealHours(file)
        // As somebody sees it who looks at the card every hour from the morning on
        var said: WearSaid? = null
        fun planAt(i: Int) = WearPlan(List(WearPlan.HOURS) { hours.hour(i + it) }, ZoneOffset.UTC, words, before = said.takeIf { hours.times[i].hour > 7 })
        fun worn(plan: WearPlan) = plan.pieces().filter { it.time == null || !it.time.startsWith("from") }.map { it.label }.toSet()
        val lines = ArrayList<String>()
        for (i in hours.times.indices) {
            val at = hours.times[i]
            if (at.hour !in 7..21 || i + WearPlan.HOURS > hours.times.size) continue
            val plan = planAt(i)
            said = plan.said
            lines += "$at\t${hours.felt[i]}\t${worn(plan).joinToString("|")}\t${plan.headline}\t${plan.note}"
        }
        File(out!!, "real-${file.nameWithoutExtension}.txt").writeText(lines.joinToString("\n"))
    }

    /** Cards at some degrees in both forms, under one sky, for the pictures of before and after. */
    @Test
    fun cards() {
        assumeTrue(out != null)
        val base = WearDays.mild.snapshot
        for (t in DEGREES) {
            val day = WearDay("$t", "$t", base.copy(hourly = base.hourly.map { it.copy(feelsLikeC = t.toFloat(), uvIndex = if (t >= 24) 5f else 1f) }, current = base.current.copy(feelsLikeC = t)))
            for (size in listOf(WearPreview.Size.SMALL, WearPreview.Size.TALL)) save("icons-${size.name.lowercase()}-$t", WearPreview().card(day, size = size))
            for (size in listOf(WearPreview.Hung.SMALL, WearPreview.Hung.TALL)) save("cloth-${size.name.lowercase()}-$t", WearPreview().wardrobe(day, size))
        }
    }

    /** Real days on the card. */
    @Test
    fun days() {
        assumeTrue(out != null && real != null)
        for (d in DAYS) {
            val day = RealHours(File(real!!, "${d.file}.tsv")).day(d.file, d.label, SavedLocation(d.file, d.city, "", "", d.latitude, d.longitude, d.zone), LocalDateTime.parse(d.at))
            println("${d.file} ${d.at}: ${day.plan.spoken}")
            for (size in WearPreview.Size.entries) save("day-icons-${size.name.lowercase()}-${d.file}", WearPreview().card(day, size = size))
            for (size in WearPreview.Hung.entries) save("day-cloth-${size.name.lowercase()}-${d.file}", WearPreview().wardrobe(day, size))
        }
    }

    private fun save(name: String, image: java.awt.image.BufferedImage) {
        File(out!!, "$name.png").let { it.parentFile!!.mkdirs(); ImageIO.write(image, "png", it) }
    }

    internal class Real(val file: String, val city: String, val label: String, val latitude: Double, val longitude: Double, val zone: String, val at: String)

    internal companion object {
        val DEGREES = listOf(-22, -11, -7, -3, 1, 4, 6, 10, 13, 16, 19, 23, 26, 29, 31, 33)
        val DAYS = listOf(
            Real("london", "London", "Mild, wet winter: London", 51.51, -0.13, "Europe/London", "2026-01-13T08:10"),
            Real("calgary", "Calgary", "Cold, dry winter: Calgary", 51.05, -114.07, "America/Edmonton", "2026-01-22T08:10"),
            Real("madrid", "Madrid", "Spring, cold mornings: Madrid", 40.42, -3.70, "Europe/Madrid", "2026-04-05T08:10"),
            Real("singapore", "Singapore", "Humid summer: Singapore", 1.29, 103.85, "Asia/Singapore", "2026-07-05T08:10"),
            Real("phoenix", "Phoenix", "Desert in winter: Phoenix", 33.45, -112.07, "America/Phoenix", "2026-01-28T08:10")
        )
    }
}
