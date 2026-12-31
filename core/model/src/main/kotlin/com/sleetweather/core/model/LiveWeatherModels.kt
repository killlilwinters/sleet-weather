package com.sleetweather.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@Serializable
enum class WindUnit(val label: String) {
    MS("m/s"),
    KMH("km/h"),
    MPH("mph");

    fun formatSpeed(ms: Float): String = when (this) {
        MS -> "${ms.roundToInt()} m/s"
        KMH -> "${(ms * 3.6f).roundToInt()} km/h"
        MPH -> "${(ms * 2.23694f).roundToInt()} mph"
    }

    fun formatSpeedValue(ms: Float): String = when (this) {
        MS -> ms.roundToInt().toString()
        KMH -> (ms * 3.6f).roundToInt().toString()
        MPH -> (ms * 2.23694f).roundToInt().toString()
    }
}

fun formatTemp(tempC: Int, useFahrenheit: Boolean): String {
    val value = if (useFahrenheit) (tempC * 9f / 5f + 32f).roundToInt() else tempC
    return "$value°"
}

@Serializable
data class SavedLocation(
    val id: String,
    val name: String,
    val admin1: String = "",
    val country: String = "",
    val latitude: Double,
    val longitude: Double,
    val timezoneId: String = "Europe/Kyiv",
    val isCurrentLocation: Boolean = false,
    val sortOrder: Int = 0,
    /** IATA code when the place was added as an airport, else empty. */
    val airportCode: String = "",
    /** 0 if the search does not know it. Null in places saved by older versions, and for where the phone is. */
    val population: Int? = null
) {
    /** False for "My Location" until the phone has been located: then it is nowhere, and has no weather. */
    val isLocated: Boolean
        get() = !isCurrentLocation ||
            latitude != DefaultLocations.losAngeles.latitude || longitude != DefaultLocations.losAngeles.longitude

    /** True for a fixed city kept by a widget on its own, outside the app's saved list. */
    val isWidgetPlace: Boolean
        get() = id.startsWith(DefaultLocations.WIDGET_PLACE_ID_PREFIX)

    fun encodeJson(): String = SavedLocationJson.encodeToString(serializer(), this)

    companion object {
        private val SavedLocationJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun decodeJson(raw: String?): SavedLocation? =
            raw?.let { runCatching { SavedLocationJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

@Serializable
data class GeocodingResult(
    val id: Long,
    val name: String,
    val admin1: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    /** Empty for airports: the forecast reports the zone once the place has been fetched. */
    val timezoneId: String,
    val iata: String = "",
    val icao: String = "",
    val population: Int = 0
) {
    val isAirport: Boolean get() = iata.isNotEmpty()

    /** The id a saved location made from this result gets. */
    val locationId: String get() = if (isAirport) "air_$iata" else "geo_$id"

    fun toLocation(): SavedLocation = SavedLocation(
        id = locationId,
        name = name,
        airportCode = iata,
        admin1 = admin1,
        country = country,
        latitude = latitude,
        longitude = longitude,
        timezoneId = timezoneId,
        population = population
    )
}

@Serializable
data class AstronomyInfo(
    val solarElevationDeg: Float,
    val solarAzimuthDeg: Float,
    val sunriseTime: String,
    val sunsetTime: String,
    val sunriseEpochSec: Long,
    val sunsetEpochSec: Long,
    val nowEpochSec: Long,
    val moonPhase: Float,
    val moonIlluminationPct: Int,
    val moonPhaseName: String,
    val nextFullMoonDays: Int,
    val moonriseTime: String,
    val moonsetTime: String,
    /** The Moon's next rise or set after [nowEpochSec], today or later. */
    val nextMoonEventEpochSec: Long? = null,
    val nextMoonEventIsSet: Boolean = true,
    /** Counter-clockwise lean of lunar north from straight up at [nowEpochSec], radians. */
    val moonTiltRad: Float? = null
)

@Serializable
data class AirQualityInfo(
    val europeanAqi: Int,
    val usAqi: Int,
    val category: String,
    val pm25: Float,
    val pm10: Float,
    val no2: Float,
    val o3: Float
)

/** A null is a figure that is not known for the present moment, and shows as "--". */
@Serializable
data class CurrentWeatherMetrics(
    val tempC: Int?,
    val feelsLikeC: Int?,
    val highC: Int?,
    val lowC: Int?,
    val wmoCode: Int?,
    val isDay: Boolean,
    val conditionLabel: String,
    val condition: WeatherCondition,
    val cloudCoverFraction: Float,
    /** mm of water an hour, snow as water too. */
    val precipMmHr: Float,
    /** The same as a share from 0 to 1, see [FallRate]. */
    val precipIntensityNorm: Float,
    val precip24hMm: Float?,
    val windSpeedMs: Float?,
    val windGustMs: Float?,
    val windDirDeg: Float?,
    val windCardinal: String?,
    val uvIndex: Float?,
    val uvMaxToday: Float?,
    val uvCategory: String?,
    val humidityPct: Int?,
    val dewPointC: Int?,
    val visibilityKm: Float?,
    val pressureHpa: Int?,
    val pressureTrend: String?,
    /** Unrounded, for what turns on a threshold. Null in forecasts stored by older versions. */
    val tempExactC: Float? = null
)

@Serializable
data class WeatherSnapshot(
    val location: SavedLocation,
    val fetchedAtEpochMs: Long,
    val isLive: Boolean,
    val current: CurrentWeatherMetrics,
    val astronomy: AstronomyInfo,
    val airQuality: AirQualityInfo?,
    val hourly: List<HourlyForecastItem>,
    val daily: List<DailyForecastItem>,
    /** Today's and tomorrow's. */
    val sunEvents: List<SunEvent> = emptyList(),
    /**
     * The fetched current conditions were too old to show, so [current] comes from the stored
     * forecast. Set only on a snapshot read for a later moment, which is never stored.
     */
    val isOutdated: Boolean = false,
    val waves: WaveForecast? = null,
    /**
     * The hours before the first of [hourly], the oldest first and a day of them at most, for what is still
     * there of their weather, as snow is. Empty in forecasts stored by older versions.
     */
    val pastHours: List<PastHour> = emptyList()
) {
    fun toSceneState(lightningFlash: Float = 0f): WeatherSceneState = WeatherSceneState(
        condition = current.condition,
        solarElevationDeg = astronomy.solarElevationDeg,
        cloudCover = current.cloudCoverFraction,
        precipIntensity = current.precipIntensityNorm,
        windSpeed = ((current.windSpeedMs ?: 0f) / 10f).coerceIn(0.12f, 1.5f),
        lightningFlash = lightningFlash,
        moonPhase = astronomy.moonPhase,
        dayProgress = WeatherSceneState.dayProgress(astronomy.sunriseEpochSec, astronomy.sunsetEpochSec, astronomy.nowEpochSec),
        windMs = current.windSpeedMs,
        gustMs = current.windGustMs,
        windFromDeg = current.windDirDeg,
        tempC = current.tempExactC ?: current.tempC?.toFloat(),
        humidityPct = current.humidityPct,
        seenFrom = SkyPlace.of(location, astronomy.nowEpochSec)
    )
}

/** Keep both ends of a marine lookup: GPS drift must not move either end of the cached query. */
@Serializable
data class MarineSite(val latitude: Double, val longitude: Double, val seaLatitude: Double, val seaLongitude: Double)

/**
 * Hourly significant wave height in meters. An empty series caches a negative coastal lookup.
 *
 * Its age only says when to ask again, see [isRecentAt]. What may be shown is up to the hours: they
 * are good for as long as they cover the moment, also without a connection.
 */
@Serializable
data class WaveForecast(
    val checkedAtMs: Long,
    val startEpochSec: Long,
    val metres: List<Float?>,
    val site: MarineSite? = null,
    /** The wave model that was asked for by name, null for the default one. */
    val model: String? = null
) {
    /** Whether there is a sea near enough at all, whatever the hour. */
    val isCoastal: Boolean get() = metres.isNotEmpty()

    /** Nothing newer is worth asking for yet. Age is wall time, never the hour scrubbed to on the map. */
    fun isRecentAt(nowMs: Long): Boolean =
        nowMs - checkedAtMs in 0 until (if (isCoastal) 3 else 24) * 3_600_000L

    /** Whether there is a reading for all of the hour from [epochSec] on. In a half-hour zone it lies in two samples. */
    fun coversHour(epochSec: Long): Boolean = heightAt(epochSec) != null && heightAt(epochSec + 3599L) != null

    fun heightAt(epochSec: Long): Float? {
        if (epochSec < startEpochSec) return null
        return metres.getOrNull(((epochSec - startEpochSec) / 3600L).toInt())
    }
}

@Serializable
data class AppPreferences(
    val typographyMode: TypographyMode = TypographyMode.CRISP_PIXEL_SANS,
    val tintAmount: Float = 0f,
    val pixelSizePx: Float = PixelScale.DEFAULT,
    val useFahrenheit: Boolean = false,
    /** [useFahrenheit] then comes from the phone's own setting. */
    val usesSystemTemperature: Boolean = false,
    val windUnit: WindUnit = WindUnit.MS,
    val precipUnit: PrecipUnit = PrecipUnit.MM,
    val pressureUnit: PressureUnit = PressureUnit.HPA,
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val selectedLocationId: String = DefaultLocations.MY_LOCATION_ID,
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false,
    val increaseContrast: Boolean = false,
    /** Light brighter than white, on displays that can show it. */
    val hdrEnabled: Boolean = false,
    /** How far above white that light goes, see [HdrIntensity]. */
    val hdrIntensity: Float = HdrIntensity.DEFAULT,
    /** Whether anything in the app may be felt. Off silences it all, whatever the phone allows. */
    val vibrations: Boolean = true,
    /** Glass buttons of a city below zero are iced over. */
    val frozenGlass: Boolean = true,
    /** Rain and snow lean with the phone, and land on the glass once the screen faces the ground. */
    val gravityEffects: Boolean = true,
    /** A local pixel-art skyline in the space above the first forecast card. */
    val cityLandmarks: Boolean = false,
    /** Order and sizes of the cards on every city's page. */
    val cardLayout: CardLayout = CardLayout(),
    /** What the wave card is filled with. */
    val waveForm: WaveForm = WaveForm.ORIGINAL,
    /** What the card that says what to wear is filled with. */
    val wearForm: WearForm = WearForm.ICONS,
    /** What the large wind card is filled with. */
    val windForm: WindForm = WindForm.CHART,
    /** Rain, snow and fog stand around the viewer, and the phone looks into them. Only with [gravityEffects]. */
    val compassEffects: Boolean = false,
    /** The postcard that was looked at last. */
    val postcardStyle: PostcardStyle = PostcardStyle.STAMPS,
    val postcardShape: PostcardShape = PostcardShape.PORTRAIT
)

object DefaultLocations {
    const val MY_LOCATION_ID = "my_location"

    /** Prefix for fixed places kept by widgets alone, outside the app's own saved list. */
    const val WIDGET_PLACE_ID_PREFIX = "widget_place_"

    /** The name of the phone's place when Android has none for it. Shown translated. */
    const val UNNAMED = "My Location"

    /**
     * "My Location" before the phone has been located. It is stored like this since the first version, but
     * never shown as Los Angeles: see [SavedLocation.isLocated] and, for the city itself, [defaultCity].
     */
    val losAngeles = SavedLocation(
        id = MY_LOCATION_ID,
        name = "Los Angeles",
        admin1 = "California",
        country = "United States",
        latitude = 34.0522,
        longitude = -118.2437,
        timezoneId = "America/Los_Angeles",
        isCurrentLocation = true,
        sortOrder = 0
    )

    /** What there is without a location and without any other city. A city like any other, with the search's id. */
    val defaultCity = losAngeles.copy(id = "geo_5368361", isCurrentLocation = false, population = 3_820_914)

    /**
     * The id the search has for a city. Up to version 1.3 the first list had three cities with ids of
     * their own, which are still stored on many phones and in their widgets.
     */
    fun searchId(id: String): String = when (id) {
        "kyiv_ua" -> "geo_703448"
        "tokyo_jp" -> "geo_1850147"
        "reykjavik_is" -> "geo_3413829"
        else -> id
    }

    /**
     * What a new user starts with: only their own place. All other cities are theirs to choose. It has no
     * name, as one called Los Angeles is how older versions stored a city that was seen, see
     * [LocationList.withoutHere].
     */
    fun initialList(): List<SavedLocation> =
        listOf(losAngeles.copy(name = UNNAMED, admin1 = "", country = ""))

    fun fallbackSnapshot(
        location: SavedLocation = losAngeles,
        condition: WeatherCondition = WeatherCondition.HEAVY_RAIN
    ): WeatherSnapshot {
        val nowSec = System.currentTimeMillis() / 1000L
        return WeatherSnapshot(
            location = location,
            fetchedAtEpochMs = 0L,
            isLive = false,
            current = CurrentWeatherMetrics(
                tempC = condition.defaultTempC,
                feelsLikeC = condition.feelsLikeC,
                highC = condition.highC,
                lowC = condition.lowC,
                wmoCode = if (condition.isSnow) 73 else if (condition.isStorm) 95 else 65,
                isDay = !condition.isNight,
                conditionLabel = condition.displayName,
                condition = condition,
                cloudCoverFraction = condition.defaultCloudCover,
                precipMmHr = if (condition.defaultPrecipIntensity > 0f) 3.2f else 0f,
                precipIntensityNorm = condition.defaultPrecipIntensity,
                precip24hMm = if (condition.defaultPrecipIntensity > 0f) 11.4f else 0f,
                windSpeedMs = (condition.defaultWindSpeed * 6f).coerceAtLeast(1.5f),
                windGustMs = (condition.defaultWindSpeed * 11f).coerceAtLeast(3.0f),
                windDirDeg = 220f,
                windCardinal = "SW",
                uvIndex = if (condition.isNight) 0f else 2.4f,
                uvMaxToday = 4.1f,
                uvCategory = if (condition.isNight) "Low" else "Moderate",
                humidityPct = 82,
                dewPointC = condition.defaultTempC - 3,
                visibilityKm = if (condition.isFog) 1.2f else 10.0f,
                pressureHpa = 1013,
                pressureTrend = "Steady"
            ),
            astronomy = AstronomyInfo(
                solarElevationDeg = condition.defaultSolarElevationDeg,
                solarAzimuthDeg = 205f,
                sunriseTime = "07:28",
                sunsetTime = "15:46",
                sunriseEpochSec = nowSec - 10_800L,
                sunsetEpochSec = nowSec + 10_800L,
                nowEpochSec = nowSec,
                moonPhase = 0.72f,
                moonIlluminationPct = 66,
                moonPhaseName = "Waning Gibbous",
                nextFullMoonDays = 10,
                moonriseTime = "21:14",
                moonsetTime = "10:02"
            ),
            airQuality = AirQualityInfo(
                europeanAqi = 24,
                usAqi = 32,
                category = "Good",
                pm25 = 7.4f,
                pm10 = 13.8f,
                no2 = 11.2f,
                o3 = 52.0f
            ),
            hourly = SampleWeatherData.hourlyFor(condition),
            daily = SampleWeatherData.dailyFor(condition)
        )
    }
}
