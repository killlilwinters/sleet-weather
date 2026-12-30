package com.sleetweather.app.wear

import androidx.annotation.StringRes
import com.sleetweather.app.AppStrings
import com.sleetweather.app.R
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.wardrobe.Outfit
import com.sleetweather.core.shaders.wardrobe.WornShoes
import com.sleetweather.core.shaders.wardrobe.WornTop
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** What is worn above all else. The warmest is last. */
internal enum class Top(@param:StringRes val label: Int, val grid: List<String>, val fromC: Float) {
    TSHIRT(R.string.wear_tshirt, GarmentIcons.TShirt, WearPlan.TSHIRT_C),
    SWEATER(R.string.wear_sweater, GarmentIcons.Sweater, WearPlan.SWEATER_C),
    JACKET(R.string.wear_jacket, GarmentIcons.Jacket, WearPlan.JACKET_C),
    COAT(R.string.wear_coat, GarmentIcons.WinterCoat, -99f)
}

/** What goes with it. */
internal enum class Extra(@param:StringRes val label: Int, val grid: List<String>) {
    UMBRELLA(R.string.wear_umbrella, GarmentIcons.Umbrella),
    RAIN_JACKET(R.string.wear_rain_jacket, GarmentIcons.RainJacket),
    RAIN_BOOTS(R.string.wear_rain_boots, GarmentIcons.RainBoots),
    SNOW_BOOTS(R.string.wear_snow_boots, GarmentIcons.SnowBoots),
    HAT(R.string.wear_hat, GarmentIcons.Beanie),
    GLOVES(R.string.wear_gloves, GarmentIcons.Gloves),
    SCARF(R.string.wear_scarf, GarmentIcons.Scarf),
    SUN_HAT(R.string.wear_sun_hat, GarmentIcons.SunHat),
    SUNGLASSES(R.string.wear_sunglasses, GarmentIcons.Sunglasses),
    SHORTS(R.string.wear_shorts, GarmentIcons.Shorts),
    PANTS(R.string.wear_pants, GarmentIcons.Trousers)
}

internal class WearHour(val epochSec: Long, val feltC: Float?, val mm: Float, val isSnow: Boolean, val windMs: Float, val uv: Float?, val isOpenSky: Boolean)

/** A row of the large card. */
internal class WearLine(val grid: List<String>, val label: String, val time: String)

/** The words of a [WearPlan]: the texts of the app, the user's clock and [degrees], a felt temperature in their unit. */
internal class WearWords(private val strings: AppStrings, private val is24Hour: Boolean, val degrees: (Float?) -> String) {
    fun say(@StringRes id: Int): String = strings.get(id)
    fun say(@StringRes id: Int, vararg args: Any): String = strings.get(id, *args)

    /** "5PM" or "17:00". */
    fun clock(hour: Int): String = if (is24Hour) String.format(Locale.US, "%02d:00", hour) else "${if (hour % 12 == 0) 12 else hour % 12}${if (hour < 12) "AM" else "PM"}"

    /** "3–6PM", and with both halves of the day "11AM–2PM". */
    fun span(from: Int, to: Int): String {
        val a = clock(from)
        val b = clock(to)
        return say(R.string.wear_span, if (!is24Hour && a.takeLast(2) == b.takeLast(2)) a.dropLast(2) else a, b)
    }
}

/**
 * From the forecast to clothes: the rules of the card "What to Wear" and all that it says. Every limit is
 * here. What the forecast lacks is not advised on, and nothing is promised for hours it does not know.
 */
internal class WearPlan(
    val hours: List<WearHour>,
    private val zone: ZoneId,
    private val words: WearWords,
    /** For a day that is still to come: it begins in the morning, and nothing about it is now. */
    val isAhead: Boolean = false
) {
    private val now = hours.first()

    /** Null without a felt temperature: then nothing is advised. */
    val top: Top? = now.feltC?.let(::topFor)

    fun topAt(i: Int): Top? = hours.getOrNull(i)?.feltC?.let(::topFor)

    /** The hours with rain, and those with snow. */
    val wet: List<Int> = hours.indices.filter { hours[it].mm >= WET_MM && !hours[it].isSnow }
    val snowyHours: List<Int> = hours.indices.filter { hours[it].mm >= WET_MM && hours[it].isSnow }
    private val snowy = snowyHours.isNotEmpty()
    private val snowUntil = hours.indices.lastOrNull { hours[it].mm >= WET_MM && hours[it].isSnow }?.plus(1)?.takeIf { it < hours.size }
    val windiest: Float = hours.maxOf { it.windMs }
    private val isTooWindy = wet.any { hours[it].windMs >= TOO_WINDY_MS }
    private val hardest = wet.maxOfOrNull { hours[it].mm } ?: 0f

    /** Raining now, hard enough or with too much wind for an umbrella alone. */
    val wearsRainJacket: Boolean = 0 in wet && top != null && top != Top.COAT && (isTooWindy || top != Top.TSHIRT && hardest >= MODERATE_MM)

    /** The hour up to which the rain jacket stays on: after the last rain that asks for one. */
    private val rainJacketUntil: Int = if (!wearsRainJacket) 0 else {
        (wet.lastOrNull { hours[it].mm >= MODERATE_MM || hours[it].windMs >= TOO_WINDY_MS } ?: 0) + 1
    }

    fun isInRainJacket(i: Int): Boolean = i < rainJacketUntil

    val rainFrom: Int? = wet.firstOrNull()

    /** The end of the last rain, as for snow and sun: whoever goes by it is never caught by a second shower. */
    val rainUntil: Int? = wet.lastOrNull()?.plus(1)

    /** Dry for longer than an hour in between. */
    private val rainBreaks = wet.zipWithNext().any { (one, next) -> next - one > 2 }

    /** The top furthest from the one worn now, if it stays for two hours or longer and is no matter of a single degree. Under a rain jacket nobody changes. */
    val change: Pair<Int, Top>? = top?.let { worn ->
        (rainJacketUntil.coerceAtLeast(1) until hours.size - 1).mapNotNull { i ->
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
    val uvPeak: Float = hours.filter { it.isOpenSky }.maxOfOrNull { it.uv ?: 0f } ?: 0f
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
        if (!isHot) add(Extra.PANTS)
    }

    val headline: String = when {
        top == null -> "--"
        wearsRainJacket -> words.say(R.string.wear_rain_jacket)
        else -> words.say(top.label)
    }

    val topGrid: List<String>? get() = if (wearsRainJacket) GarmentIcons.RainJacket else top?.grid

    /** Whether the forecast has all of the hours that are spoken of. */
    private val isKnown = hours.size >= HOURS && hours.all { it.feltC != null }

    /** So much wind that it feels colder. In warm air nobody minds. */
    private val isWindChilly = windiest >= WINDY_MS && (now.feltC ?: 99f) < CHILLY_C

    /** Whether the wind has a say in what is worn. */
    val isWindFelt: Boolean = isWindChilly || isTooWindy

    /** The one sentence below. What cannot be seen from the window comes first. */
    val note: String by lazy(LazyThreadSafetyMode.NONE) {
        val felt = now.feltC
        val change = change
        when {
            top == null || felt == null -> words.say(R.string.wear_note_none)
            rainFrom != null && rainFrom > 0 -> words.say(
                when {
                    Extra.UMBRELLA in extras -> R.string.wear_note_rain_from_umbrella
                    Extra.RAIN_JACKET in extras -> R.string.wear_note_rain_from_jacket
                    else -> R.string.wear_note_rain_from
                },
                clock(rainFrom)
            )
            rainFrom == 0 && rainBreaks -> words.say(R.string.wear_note_rain_breaks)
            rainFrom == 0 && rainUntil != null && rainUntil < hours.size -> words.say(R.string.wear_note_rain_until, clock(rainUntil))
            rainFrom == 0 -> words.say(if (isAhead) R.string.wear_note_rain_day else if (isKnown) R.string.wear_note_rain_all else R.string.wear_note_rain_now)
            change != null -> {
                val (from, to) = change
                when {
                    to > top -> words.say(R.string.wear_note_change_from, words.say(to.label), clock(from))
                    changeEnds != null -> words.say(R.string.wear_note_change_span, words.say(to.label), clock(from), clock(changeEnds))
                    else -> words.say(R.string.wear_note_change_by, words.say(to.label), clock(from))
                }
            }
            coldest < SCARF_C -> words.say(if (isAhead) R.string.wear_note_cold_day else R.string.wear_note_cold, words.degrees(coldest))
            snowUntil != null -> words.say(R.string.wear_note_snow_until, clock(snowUntil))
            isWindChilly -> words.say(R.string.wear_note_wind)
            uvPeak.roundToInt() >= UV_STRONG && strongUntil != null -> words.say(R.string.wear_note_sun, clock(strongUntil))
            else -> words.say(if (isAhead) R.string.wear_note_good_day else if (isKnown) R.string.wear_note_good else R.string.wear_note_good_now)
        }
    }

    /**
     * All of it for whoever cannot see the clothes: their names and the sentence, the same in both forms
     * and at every size.
     */
    val spoken: String by lazy(LazyThreadSafetyMode.NONE) {
        if (top == null) return@lazy note
        val names = extras.fold(headline) { said, extra -> words.say(R.string.wear_list, said, words.say(extra.label)) }
        words.say(R.string.wear_card_cd, names, note)
    }

    /** For the largest card: things with their hours. */
    val lines: List<WearLine> by lazy(LazyThreadSafetyMode.NONE) {
        buildList {
            fun add(extra: Extra, time: String) = add(WearLine(extra.grid, words.say(extra.label), time))
            change?.let { (from, to) -> add(WearLine(to.grid, words.say(to.label), span(from, changeEnds))) }
            for (extra in extras) when (extra) {
                Extra.UMBRELLA, Extra.RAIN_JACKET -> add(extra, span(rainFrom!!, rainUntil))
                Extra.SUN_HAT -> add(extra, words.say(R.string.wear_until, clock(strongUntil!!)))
                Extra.SUNGLASSES -> add(extra, words.say(R.string.wear_until, clock(sunUntil!!)))
                Extra.PANTS, Extra.SHORTS -> Unit
                Extra.RAIN_BOOTS -> add(extra, until(rainUntil))
                Extra.SNOW_BOOTS -> add(extra, until(snowUntil))
                Extra.HAT -> add(extra, whileBelow(HAT_C))
                Extra.GLOVES -> add(extra, whileBelow(GLOVES_C))
                Extra.SCARF -> add(extra, whileBelow(SCARF_C))
            }
        }
    }

    /** From now to an hour, or all the time where the forecast sees no end. */
    private fun until(end: Int?): String = if (isSeen(end)) words.say(R.string.wear_until, clock(end!!)) else words.say(R.string.wear_all_the_time)

    private fun isSeen(end: Int?) = end != null && end < hours.size

    private fun span(from: Int, end: Int?): String = when {
        from == 0 -> until(end)
        end == null || !isSeen(end) -> words.say(R.string.wear_from, clock(from))
        else -> words.span(hourOf(from), hourOf(end))
    }

    private fun whileBelow(limit: Float): String {
        val from = hours.indexOfFirst { (it.feltC ?: 99f) < limit }
        return span(from, (from until hours.size).firstOrNull { (hours[it].feltC ?: 99f) >= limit })
    }

    /** "12° to 23°", what the next hours feel like. */
    val range: String by lazy(LazyThreadSafetyMode.NONE) {
        val felt = hours.mapNotNull { it.feltC }
        if (felt.isEmpty()) "--" else {
            val low = words.degrees(felt.min())
            val high = words.degrees(felt.max())
            if (low == high) low else words.say(R.string.wear_range, low, high)
        }
    }

    /** What the small card turns into later, unless rain or snow are more important. */
    val next: Top? = change?.second?.takeIf { rainFrom == null && !snowy }

    /** What is worn, from the head of the list down: as many as there is room for. */
    fun outfit(most: Int): List<List<String>> {
        val chosen = extras.take(most - 1)
        // Dressed from the middle outwards: pants belong to the top
        return listOfNotNull(topGrid) + chosen.sortedBy { if (it == Extra.PANTS || it == Extra.SHORTS) 0 else 1 }.map { it.grid }
    }

    /** The local hour at [i], also for the end of the last hour there is. */
    fun hourOf(i: Int): Int = Instant.ofEpochSecond(hours.getOrNull(i)?.epochSec ?: (hours.last().epochSec + 3600L * (i - hours.lastIndex))).atZone(zone).hour

    /** "3PM: Jacket, Umbrella, 12°." for one hour of the card, whose clothes are only pictures. [now] is the word for the first. */
    fun spokenAt(i: Int, now: String): String {
        val said = listOfNotNull(wornAt(i), degreesAt(i)).reduce { all, next -> words.say(R.string.wear_list, all, next) }
        return words.say(R.string.widget_cd_value, if (i == 0 && !isAhead) now else clock(i), said)
    }

    /** "Jacket, Umbrella", or null without a felt temperature. */
    fun wornAt(i: Int): String? {
        val worn = if (isInRainJacket(i)) R.string.wear_rain_jacket else topAt(i)?.label
        return names(listOfNotNull(worn, besidesAt(i)?.label).map(words::say))
    }

    fun names(all: List<String>): String? = all.reduceOrNull { said, next -> words.say(R.string.wear_list, said, next) }

    fun name(@StringRes label: Int): String = words.say(label)

    /** "8AM–8PM", all that is spoken of. */
    val window: String get() = words.span(hourOf(0), hourOf(hours.lastIndex))

    fun degreesAt(i: Int): String = words.degrees(hours[i].feltC)

    fun clock(i: Int): String = words.clock(hourOf(i))

    companion object {
        /** Lowest felt temperature for each top, in °C. */
        const val TSHIRT_C = 20f
        const val SWEATER_C = 14f
        const val JACKET_C = 7f
        const val SHORTS_C = 26f
        const val HAT_C = 3f
        const val GLOVES_C = 0f
        const val SCARF_C = -7f

        /** Cold is what the next hours bring and not the night. */
        const val COLD_HOURS = 6

        /** mm an hour: enough to get wet, and the app's own limits of moderate and heavy rain. */
        const val WET_MM = 0.2f
        const val MODERATE_MM = 2.5f
        const val HEAVY_MM = 7.6f

        /** m/s. A fresh breeze, and Beaufort 6, in which umbrellas are hard to hold. */
        const val WINDY_MS = 8f
        const val TOO_WINDY_MS = 10.8f
        private const val CHILLY_C = 20f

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

        private val OpenSky = setOf(0, 1, 2)

        fun hourOf(h: HourlyForecastItem, felt: Float? = h.feelsLikeC) =
            WearHour(h.epochSec, felt, h.precipMm, h.isSnow, h.windExactMs ?: h.windMs.toFloat(), h.uvIndex, h.wmoCode in OpenSky)

        fun of(snapshot: WeatherSnapshot, words: WearWords): WearPlan {
            // The reading on the page stands for the hour in progress
            val felt = snapshot.current.feelsLikeC?.toFloat()
            val hours = snapshot.hourly.take(HOURS).mapIndexed { i, h -> if (i == 0) hourOf(h, felt) else hourOf(h) }
            return WearPlan(hours.ifEmpty { listOf(nothingBut(felt)) }, ZoneId.of(snapshot.location.timezoneId), words)
        }

        /** A forecast without hours still may know what it feels like now. */
        fun nothingBut(felt: Float?) = WearHour(0L, felt, 0f, isSnow = false, windMs = 0f, uv = null, isOpenSky = false)

        /** From cold to hot: where each thing begins to be needed, and what stands for it beside the chart. */
        val Bands = listOf(
            -99f to GarmentIcons.Scarf, SCARF_C to GarmentIcons.Gloves, GLOVES_C to GarmentIcons.WinterCoat, JACKET_C to GarmentIcons.Jacket,
            SWEATER_C to GarmentIcons.Sweater, TSHIRT_C to GarmentIcons.TShirt, SHORTS_C to GarmentIcons.Shorts
        )
    }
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
