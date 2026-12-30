package com.sleetweather.app.wear

import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.wardrobe.Outfit
import com.sleetweather.core.shaders.wardrobe.WornShoes
import com.sleetweather.core.shaders.wardrobe.WornTop
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** What is worn above all else. The warmest is last. */
internal enum class Top(val label: String, val grid: List<String>, val fromC: Float) {
    TSHIRT("T-shirt", GarmentIcons.TShirt, WearPlan.TSHIRT_C),
    SWEATER("Sweater", GarmentIcons.Sweater, WearPlan.SWEATER_C),
    JACKET("Jacket", GarmentIcons.Jacket, WearPlan.JACKET_C),
    COAT("Warm coat", GarmentIcons.WinterCoat, -99f)
}

/** What goes with it. */
internal enum class Extra(val label: String, val grid: List<String>) {
    UMBRELLA("Umbrella", GarmentIcons.Umbrella),
    RAIN_JACKET("Rain jacket", GarmentIcons.RainJacket),
    RAIN_BOOTS("Rain boots", GarmentIcons.RainBoots),
    SNOW_BOOTS("Snow boots", GarmentIcons.SnowBoots),
    HAT("Warm hat", GarmentIcons.Beanie),
    GLOVES("Gloves", GarmentIcons.Gloves),
    SCARF("Scarf", GarmentIcons.Scarf),
    SUN_HAT("Sun hat", GarmentIcons.SunHat),
    SUNGLASSES("Sunglasses", GarmentIcons.Sunglasses),
    SHORTS("Shorts", GarmentIcons.Shorts),
    TROUSERS("Trousers", GarmentIcons.Trousers)
}

internal class WearHour(val epochSec: Long, val feltC: Float?, val mm: Float, val isSnow: Boolean, val windMs: Float, val uv: Float?, val isOpenSky: Boolean)

/** A row of the large card. */
internal class WearLine(val grid: List<String>, val label: String, val time: String)

/**
 * From the forecast to clothes: a study of the rules for the card "What to Wear", so that its pictures show
 * what the app would say and not what looks best. Every limit is here. See the design note for the reasons.
 */
internal class WearPlan(
    val hours: List<WearHour>,
    private val zone: ZoneId,
    private val is24Hour: Boolean = false,
    /** A felt temperature in the user's unit. */
    private val degrees: (Float?) -> String = Companion::degrees
) {
    private val now = hours.first()

    /** Null without a felt temperature: then nothing is advised. */
    val top: Top? = now.feltC?.let(::topFor)

    fun topAt(i: Int): Top? = hours.getOrNull(i)?.feltC?.let(::topFor)

    private val wet = hours.indices.filter { hours[it].mm >= WET_MM && !hours[it].isSnow }
    private val snowy = hours.any { it.mm >= WET_MM && it.isSnow }
    private val snowUntil = hours.indices.lastOrNull { hours[it].mm >= WET_MM && hours[it].isSnow }?.plus(1)?.takeIf { it < hours.size }
    private val windiest = hours.maxOf { it.windMs }
    private val isTooWindy = wet.any { hours[it].windMs >= TOO_WINDY_MS }
    private val hardest = wet.maxOfOrNull { hours[it].mm } ?: 0f

    /** Raining now, hard enough or with too much wind for an umbrella alone. */
    val wearsRainJacket: Boolean = 0 in wet && top != null && top != Top.COAT && (isTooWindy || top != Top.TSHIRT && hardest >= MODERATE_MM)

    val rainFrom: Int? = wet.firstOrNull()
    val rainUntil: Int? = rainFrom?.let { from -> var end = from; while (end + 1 in wet) end++; end + 1 }

    /** The top furthest from the one worn now, if it stays for two hours or longer and is no matter of a single degree. */
    val change: Pair<Int, Top>? = top?.let { worn ->
        (1 until hours.size - 1).mapNotNull { i ->
            val next = topAt(i)
            if (next != null && next != worn && topAt(i + 1) == next && isClear(worn, next)) i to next else null
        }.maxWithOrNull(compareBy({ kotlin.math.abs(it.second.ordinal - worn.ordinal) }, { -it.first }))
    }

    /** The hour from which it is too much or too little. */
    val changeEnds: Int? = change?.let { (from, to) -> (from until hours.size).firstOrNull { topAt(it) != to } }

    private fun isClear(from: Top, to: Top): Boolean {
        val felt = hours.indices.filter { topAt(it) == to }.mapNotNull { hours[it].feltC }
        return if (to < from) felt.max() >= to.fromC + MARGIN_C else felt.min() <= Top.entries[to.ordinal - 1].fromC - MARGIN_C
    }

    val sunUntil: Int? = hours.indices.lastOrNull { (hours[it].uv ?: 0f).roundToInt() >= UV_PROTECT && hours[it].isOpenSky }?.plus(1)
    private val strongUntil: Int? = hours.indices.lastOrNull { (hours[it].uv ?: 0f).roundToInt() >= UV_STRONG && hours[it].isOpenSky }?.plus(1)
    private val uvPeak = hours.filter { it.isOpenSky }.maxOfOrNull { it.uv ?: 0f } ?: 0f
    private val coldest = hours.take(COLD_HOURS).mapNotNull { it.feltC }.minOrNull() ?: 99f

    /** Most needed first. */
    val extras: List<Extra> = if (top == null) emptyList() else buildList {
        if (wet.isNotEmpty() && !isTooWindy) add(Extra.UMBRELLA)
        if (isTooWindy && !wearsRainJacket && top != Top.COAT) add(Extra.RAIN_JACKET)
        if (hardest >= HEAVY_MM) add(Extra.RAIN_BOOTS)
        if (snowy) add(Extra.SNOW_BOOTS)
        if (coldest < HAT_C) add(Extra.HAT)
        if (coldest < GLOVES_C) add(Extra.GLOVES)
        if (coldest < SCARF_C) add(Extra.SCARF)
        val isHot = (now.feltC ?: 0f) >= SHORTS_C
        if (isHot) add(Extra.SHORTS)
        if (uvPeak.roundToInt() >= UV_STRONG) add(Extra.SUN_HAT)
        if (uvPeak.roundToInt() >= UV_PROTECT) add(Extra.SUNGLASSES)
        if (!isHot) add(Extra.TROUSERS)
    }

    val headline: String get() = when {
        top == null -> "--"
        wearsRainJacket -> "Rain jacket"
        else -> top.label
    }

    val topGrid: List<String>? get() = if (wearsRainJacket) GarmentIcons.RainJacket else top?.grid

    /** The one sentence below. What cannot be seen from the window comes first. */
    val note: String get() {
        val felt = now.feltC
        val change = change
        return when {
            top == null || felt == null -> "Not in the saved forecast."
            rainFrom != null && rainFrom > 0 -> "Rain from ${clock(rainFrom)}." + when {
                Extra.UMBRELLA in extras -> " Take an umbrella."
                Extra.RAIN_JACKET in extras -> " Take a rain jacket."
                else -> ""
            }
            rainFrom == 0 && rainUntil != null && rainUntil < hours.size -> "Rain until ${clock(rainUntil)}."
            rainFrom == 0 -> "Rain for the next 12 hours."
            change != null && change.second < top -> if (changeEnds != null) "${change.second.label} from ${clock(change.first)} to ${clock(changeEnds)}." else "${change.second.label} by ${clock(change.first)}."
            change != null -> "${change.second.label} from ${clock(change.first)}."
            coldest < SCARF_C -> "It feels like ${degrees(coldest)} out there."
            snowUntil != null -> "Snow until ${clock(snowUntil)}."
            windiest >= WINDY_MS && felt < 20f -> "The wind makes it feel colder."
            uvPeak.roundToInt() >= UV_STRONG && strongUntil != null -> "Strong sun until$NO_BREAK${clock(strongUntil)}."
            else -> "Good for the next 12 hours."
        }
    }

    /** For the largest card: things with their hours. */
    val lines: List<WearLine> get() = buildList {
        change?.let { (from, to) -> add(WearLine(to.grid, to.label, changeEnds?.let { span(from, it) } ?: "from ${clock(from)}")) }
        for (extra in extras) when (extra) {
            Extra.UMBRELLA, Extra.RAIN_JACKET -> add(WearLine(extra.grid, extra.label, if (rainFrom == 0) rainUntil?.takeIf { it < hours.size }?.let { "until ${clock(it)}" } ?: ALL else span(rainFrom!!, rainUntil!!)))
            Extra.SUN_HAT -> add(WearLine(extra.grid, extra.label, "until ${clock(strongUntil!!)}"))
            Extra.SUNGLASSES -> add(WearLine(extra.grid, extra.label, "until ${clock(sunUntil!!)}"))
            Extra.TROUSERS, Extra.SHORTS -> Unit
            Extra.RAIN_BOOTS -> add(WearLine(extra.grid, extra.label, rainUntil?.takeIf { it < hours.size }?.let { "until ${clock(it)}" } ?: ALL))
            Extra.SNOW_BOOTS -> add(WearLine(extra.grid, extra.label, snowUntil?.let { "until ${clock(it)}" } ?: ALL))
            Extra.HAT -> add(WearLine(extra.grid, extra.label, whileBelow(HAT_C)))
            Extra.GLOVES -> add(WearLine(extra.grid, extra.label, whileBelow(GLOVES_C)))
            Extra.SCARF -> add(WearLine(extra.grid, extra.label, whileBelow(SCARF_C)))
        }
    }

    private fun whileBelow(limit: Float): String {
        val from = hours.indexOfFirst { (it.feltC ?: 99f) < limit }
        val to = (from until hours.size).firstOrNull { (hours[it].feltC ?: 99f) >= limit }
        return if (from == 0) to?.let { "until ${clock(it)}" } ?: ALL else to?.let { span(from, it) } ?: "from ${clock(from)}"
    }

    /** "12° to 23°", what the next hours feel like. */
    val range: String get() = hours.mapNotNull { it.feltC }.let { if (it.isEmpty()) "--" else if (degrees(it.min()) == degrees(it.max())) degrees(it.min()) else "${degrees(it.min())} to ${degrees(it.max())}" }

    /** What the small card turns into later, unless rain or snow are more important. */
    val next: Top? = change?.second?.takeIf { rainFrom == null && !snowy }

    /** What is worn, from the head of the list down: as many as there is room for. */
    fun outfit(most: Int): List<List<String>> {
        val chosen = extras.take(most - 1)
        // Dressed from the middle outwards: trousers belong to the top
        return listOfNotNull(topGrid) + chosen.sortedBy { if (it == Extra.TROUSERS || it == Extra.SHORTS) 0 else 1 }.map { it.grid }
    }

    fun hourOf(i: Int): Int = Instant.ofEpochSecond(hours[i].epochSec).atZone(zone).hour

    fun degreesAt(i: Int): String = degrees(hours[i].feltC)

    fun clock(i: Int): String = if (is24Hour) String.format(Locale.US, "%02d:00", hourOf(i)) else hourOf(i).let { h -> "${if (h % 12 == 0) 12 else h % 12}${if (h < 12) "AM" else "PM"}" }

    private fun span(from: Int, to: Int): String {
        val a = clock(from)
        val b = clock(to)
        return if (!is24Hour && a.takeLast(2) == b.takeLast(2)) "${a.dropLast(2)}–$b" else "$a–$b"
    }

    companion object {
        /** Lowest felt temperature for each top, in °C. */
        const val TSHIRT_C = 20f
        const val SWEATER_C = 14f
        const val JACKET_C = 7f
        const val SHORTS_C = 26f
        const val HAT_C = 3f
        const val GLOVES_C = 0f
        const val SCARF_C = -7f

        /** A time stays with the word before it. */
        private const val NO_BREAK = '\u00a0'
        private const val ALL = "all the time"

        /** Cold is what the next hours bring and not the night. */
        const val COLD_HOURS = 6

        /** mm an hour: enough to get wet, and the app's own limits of moderate and heavy rain. */
        const val WET_MM = 0.2f
        const val MODERATE_MM = 2.5f
        const val HEAVY_MM = 7.6f

        /** m/s. A fresh breeze, and Beaufort 6, in which umbrellas are hard to hold. */
        const val WINDY_MS = 8f
        const val TOO_WINDY_MS = 10.8f

        /** The World Health Organization's steps: protection from 3 on, and more of it from 6 on. */
        const val UV_PROTECT = 3
        const val UV_STRONG = 6

        /** A change has to go this far past its limit. */
        private const val MARGIN_C = 1f
        const val HOURS = 13

        fun topFor(felt: Float): Top = when {
            felt >= TSHIRT_C -> Top.TSHIRT
            felt >= SWEATER_C -> Top.SWEATER
            felt >= JACKET_C -> Top.JACKET
            else -> Top.COAT
        }

        fun of(snapshot: WeatherSnapshot, is24Hour: Boolean = false, degrees: (Float?) -> String = ::degrees): WearPlan {
            val open = setOf(0, 1, 2)
            return WearPlan(
                snapshot.hourly.take(HOURS).mapIndexed { i, h ->
                    WearHour(
                        h.epochSec,
                        // The reading on the page stands for the hour in progress
                        if (i == 0) snapshot.current.feelsLikeC?.toFloat() else h.feelsLikeC,
                        h.precipMm, h.isSnow, h.windExactMs ?: h.windMs.toFloat(), h.uvIndex, h.wmoCode in open
                    )
                },
                ZoneId.of(snapshot.location.timezoneId), is24Hour, degrees
            )
        }

        /** From cold to hot: where each thing begins to be needed, and what stands for it beside the chart. */
        val Bands = listOf(
            -99f to GarmentIcons.Scarf, SCARF_C to GarmentIcons.Gloves, GLOVES_C to GarmentIcons.WinterCoat, JACKET_C to GarmentIcons.Jacket,
            SWEATER_C to GarmentIcons.Sweater, TSHIRT_C to GarmentIcons.TShirt, SHORTS_C to GarmentIcons.Shorts
        )

        fun degrees(felt: Float?): String = felt?.let { String.format(Locale.US, "%d°", it.roundToInt()) } ?: "--"
    }
}

/** Texts of the study outside of its card, in English until it is taken up. */
internal object WearWords {
    const val SWITCH = "Moving Clothes"
    const val SWITCH_NOTE = "The clothes card shows real fabric that hangs, folds, and swings with your phone."
}

/** What of a [WearPlan] is in the wardrobe. */
internal fun WearPlan.wardrobe() = Outfit(
    top = when {
        top == null -> null
        wearsRainJacket -> WornTop.RAIN_JACKET
        else -> top.worn
    },
    later = next?.worn,
    isShort = Extra.SHORTS in extras,
    shoes = when {
        // Below zero nobody stands in sneakers, whether it snows or not. It is no advice, so no words name them
        Extra.SNOW_BOOTS in extras || Extra.GLOVES in extras -> WornShoes.SNOW_BOOTS
        Extra.RAIN_BOOTS in extras -> WornShoes.RAIN_BOOTS
        else -> WornShoes.SNEAKERS
    },
    hasUmbrella = Extra.UMBRELLA in extras,
    hasWarmHat = Extra.HAT in extras,
    hasGloves = Extra.GLOVES in extras,
    hasScarf = Extra.SCARF in extras,
    // With two tops on the rail there is no room for it. The large card still names it
    hasSunHat = Extra.SUN_HAT in extras && next == null,
    hasSunglasses = Extra.SUNGLASSES in extras
)

private val Top.worn: WornTop get() = when (this) {
    Top.TSHIRT -> WornTop.TSHIRT
    Top.SWEATER -> WornTop.SWEATER
    Top.JACKET -> WornTop.JACKET
    Top.COAT -> WornTop.COAT
}
