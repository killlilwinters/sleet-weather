package com.sleetweather.app.postcard

import com.sleetweather.app.AppStrings
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.app.widget.PreviewOutlines
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import java.time.LocalDateTime
import java.util.Locale

/** Weather made up in the shape the app stores it, over large cities, and never over the place of anyone who works on the app. */
internal class PostcardExample(
    val name: String,
    val snapshot: WeatherSnapshot,
    private val strings: AppStrings = TestAppStrings.english(),
    private val is24Hour: Boolean = true
) {
    fun content(isPlaceHidden: Boolean = false, strings: AppStrings = this.strings, is24Hour: Boolean = this.is24Hour, useFahrenheit: Boolean = false) =
        PostcardContent(snapshot, listOf(snapshot.location), strings, is24Hour, useFahrenheit, isPlaceHidden)
}

internal object PostcardExamples {
    val type = PostcardType(PreviewOutlines)

    private fun place(id: String, name: String, latitude: Double, longitude: Double, zone: String) =
        SavedLocation(id, name, "", "", latitude, longitude, zone)

    val tokyo = place("tokyo", "Tokyo", 35.68, 139.69, "Asia/Tokyo")
    val losAngeles = place("la", "Los Angeles", 34.05, -118.24, "America/Los_Angeles")

    /** @param knownHours for how many hours, this one included, the forecast has values. */
    fun snapshot(
        place: SavedLocation, local: LocalDateTime, tempC: Int, codes: List<Int>, mm: List<Float> = listOf(0f),
        chances: List<Int> = listOf(0), knownHours: Int = 48
    ): WeatherSnapshot = InventedWeather.snapshot(place, local, tempC, codes, mm).let { all ->
        all.copy(hourly = all.hourly.mapIndexed { i, hour ->
            val chanced = hour.copy(precipChancePct = chances.getOrElse(i) { chances.last() }, tempExactC = hour.tempC.toFloat())
            if (i < knownHours) chanced else chanced.copy(wmoCode = null, tempExactC = null)
        })
    }

    private fun example(name: String, snapshot: WeatherSnapshot, strings: AppStrings = TestAppStrings.english(), is24Hour: Boolean = true) =
        PostcardExample(name, snapshot, strings, is24Hour)

    val tokyoSunset = example("tokyo-sunset", snapshot(tokyo, LocalDateTime.of(2026, 12, 30, 15, 50), 9, listOf(1, 1, 0, 0)))
    val paris = place("paris", "Paris", 48.86, 2.35, "Europe/Paris")
    val parisRain = example("paris-rain", snapshot(paris, LocalDateTime.of(2026, 11, 12, 14, 20), 12, listOf(63, 63, 61, 3, 3), listOf(3.2f, 2.8f, 0.8f, 0f), listOf(90, 80, 45, 20)))
    val parisShort = example("paris-few-hours", snapshot(paris, LocalDateTime.of(2027, 3, 2, 9, 10), 8, listOf(2), knownHours = 3))
    val newYork = example("new-york-snow", snapshot(place("nyc", "New York", 40.71, -74.01, "America/New_York"), LocalDateTime.of(2027, 1, 14, 10, 40), -4, listOf(73, 73, 71, 3), listOf(1.2f, 1.4f, 0.5f, 0f), listOf(95, 90, 60, 30)), is24Hour = false)
    val losAngelesNight = example("los-angeles-night", snapshot(losAngeles, LocalDateTime.of(2027, 1, 14, 20, 30), 14, listOf(0)), is24Hour = false)
    val losAngelesDawn = example("los-angeles-dawn", snapshot(losAngeles, LocalDateTime.of(2027, 4, 14, 4, 40), 11, listOf(0, 0, 1)), is24Hour = false)
    val sydney = example("sydney-day", snapshot(place("sydney", "Sydney", -33.87, 151.21, "Australia/Sydney"), LocalDateTime.of(2027, 1, 9, 11, 15), 26, listOf(1, 1, 2, 2)), is24Hour = false)
    val rio = example("rio-storm", snapshot(place("rio", "Rio de Janeiro", -22.91, -43.17, "America/Sao_Paulo"), LocalDateTime.of(2027, 1, 20, 19, 45), 24, listOf(95, 95, 80, 3), listOf(9f, 12f, 3f, 0f), listOf(95, 90, 70, 35)))
    val sanFrancisco = example("san-francisco-fog", snapshot(place("sf", "San Francisco", 37.77, -122.42, "America/Los_Angeles"), LocalDateTime.of(2026, 7, 18, 8, 5), 13, listOf(45, 45, 45, 2)), is24Hour = false)
    val londonDay = example("london-quiet-day", snapshot(place("london", "London", 51.51, -0.13, "Europe/London"), LocalDateTime.of(2026, 6, 9, 11, 10), 19, listOf(0)))
    val london = example("london-rain-comes", snapshot(place("london", "London", 51.51, -0.13, "Europe/London"), LocalDateTime.of(2026, 6, 9, 13, 10), 19, listOf(1, 2, 3, 63, 63), listOf(0f, 0f, 0f, 3.5f, 3.5f), listOf(0, 10, 40, 85, 90)))
    val warsawStorm = example("warsaw-storm-comes", snapshot(place("warsaw", "Warsaw", 52.23, 21.01, "Europe/Warsaw"), LocalDateTime.of(2026, 7, 9, 15, 10), 31, listOf(1, 2, 3, 95, 80), listOf(0f, 0f, 0.1f, 11f, 4f), listOf(0, 20, 50, 85, 80)))
    val overcast = example("seattle-overcast", snapshot(place("seattle", "Seattle", 47.61, -122.33, "America/Los_Angeles"), LocalDateTime.of(2026, 10, 9, 13, 10), 13, listOf(3)), is24Hour = false)

    // Words that are longer, or not Latin

    val newcastle = example("newcastle-drizzle", snapshot(place("newcastle", "Newcastle upon Tyne", 54.97, -1.61, "Europe/London"), LocalDateTime.of(2026, 10, 3, 16, 5), 11, listOf(55, 55, 3, 3), listOf(0.6f, 0.5f, 0f), listOf(70, 60, 30, 10)))
    val kyoto = example("kyoto-japanese", snapshot(place("kyoto", "京都市", 35.02, 135.75, "Asia/Tokyo"), LocalDateTime.of(2027, 4, 5, 10, 30), 16, listOf(2, 2, 1, 1)), TestAppStrings.forFolder("values-ja", Locale.JAPAN))
    val toronto = example("toronto-ukrainian", snapshot(place("toronto", "Торонто", 43.65, -79.38, "America/Toronto"), LocalDateTime.of(2027, 1, 22, 17, 40), -9, listOf(75, 73, 73, 71), listOf(2.6f, 1.6f, 0.9f, 0.4f), listOf(95, 95, 80, 65)), TestAppStrings.ukrainian())
    val frankfurt = example("frankfurt-german", snapshot(place("frankfurt", "Frankfurt am Main", 50.12, 8.68, "Europe/Berlin"), LocalDateTime.of(2027, 1, 8, 8, 40), -11, listOf(67, 66, 61, 3), listOf(2.6f, 1.2f, 0.4f, 0f), listOf(95, 75, 40, 20)), TestAppStrings.forFolder("values-de", Locale.GERMANY))

    val all = listOf(tokyoSunset, parisRain, newYork, losAngelesNight, sydney, rio, sanFrancisco, london, londonDay, losAngelesDawn, warsawStorm, overcast, newcastle, kyoto, toronto, frankfurt, parisShort)
}
