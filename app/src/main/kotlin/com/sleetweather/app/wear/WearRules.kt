package com.sleetweather.app.wear

import androidx.annotation.StringRes
import com.sleetweather.app.AppStrings
import com.sleetweather.app.R
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.wardrobe.Outfit
import com.sleetweather.core.shaders.wardrobe.WornLegs
import com.sleetweather.core.shaders.wardrobe.WornShoes
import com.sleetweather.core.shaders.wardrobe.WornTop
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What is worn above all else, from the hottest day to the coldest. Each is a little warmer than the one before,
 * and shares with it all but one piece: up to the sweater one top takes the place of another, and from there on
 * the sweater stays and something goes over it. [fromC] is the lowest felt temperature it is for.
 */
internal enum class Top(@param:StringRes val label: Int, val grid: List<String>, val fromC: Float, val isOverSweater: Boolean = false) {
    TANK_TOP(R.string.wear_tank_top, GarmentIcons.TankTop, 33f),
    TSHIRT(R.string.wear_tshirt, GarmentIcons.TShirt, 21f),
    LONG_SLEEVES(R.string.wear_long_sleeves, GarmentIcons.LongSleeves, 18f),
    HOODIE(R.string.wear_hoodie, GarmentIcons.Hoodie, 15f),
    SWEATER(R.string.wear_sweater, GarmentIcons.Sweater, 12f),
    LIGHT_JACKET(R.string.wear_light_jacket, GarmentIcons.LightJacket, 8f, isOverSweater = true),
    JACKET(R.string.wear_jacket, GarmentIcons.Jacket, 3f, isOverSweater = true),
    COAT(R.string.wear_coat, GarmentIcons.WinterCoat, -10f, isOverSweater = true),
    PARKA(R.string.wear_parka, GarmentIcons.Parka, -99f, isOverSweater = true);

    /** Whether it still will do at [felt], being worn already: a degree beyond its limits nobody changes. */
    fun stillDoes(felt: Float): Boolean = felt >= fromC - WearPlan.MARGIN_C && (ordinal == 0 || felt < entries[ordinal - 1].fromC + WearPlan.MARGIN_C)

    /** Whether to change into [other] is worth a word. The next step is not, unless something is put on over the sweater or taken off. */
    fun isFarFrom(other: Top): Boolean = kotlin.math.abs(ordinal - other.ordinal) >= 2 || isOverSweater != other.isOverSweater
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
    SANDALS(R.string.wear_sandals, GarmentIcons.Sandals),
    PANTS(R.string.wear_pants, GarmentIcons.Trousers),
    WARM_PANTS(R.string.wear_warm_pants, GarmentIcons.WarmPants);

    /** They belong to the top, and stand right beside it. */
    val isForLegs get() = this == SHORTS || this == PANTS || this == WARM_PANTS
}

/** What a card has said, for the next one: whoever is dressed changes for a real difference and not for a tenth of a degree. */
internal class WearSaid(val top: Top?, val extras: Set<Extra>)

internal class WearHour(val epochSec: Long, val feltC: Float?, val mm: Float, val isSnow: Boolean, val windMs: Float, val uv: Float?, val isOpenSky: Boolean) {
    /** Whole degrees decide, as they are shown: 8.6 and 9.1 are both 9, and nobody would know why they differ. */
    val degree: Float? get() = feltC?.roundToInt()?.toFloat()
}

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
    val isAhead: Boolean = false,
    /** What was said of this place a moment ago, if anything. */
    private val before: WearSaid? = null
) {
    private val now = hours.first()

    /** Hour by hour what is worn: the same as in the hour before for as long as that will do. */
    private val tops: List<Top?> = buildList {
        for ((i, h) in hours.withIndex()) {
            val worn = if (i == 0) before?.top else last()
            add(h.degree?.let { felt -> worn?.takeIf { it.stillDoes(felt) } ?: topFor(felt) })
        }
    }

    /** Null without a felt temperature: then nothing is advised. */
    val top: Top? = tops.first()

    fun topAt(i: Int): Top? = tops.getOrNull(i)

    /** The hours with rain, and those with snow. */
    val wet: List<Int> = hours.indices.filter { hours[it].mm >= WET_MM && !hours[it].isSnow }
    val snowyHours: List<Int> = hours.indices.filter { hours[it].mm >= WET_MM && hours[it].isSnow }
    private val snowy = snowyHours.isNotEmpty()
    private val snowUntil = hours.indices.lastOrNull { hours[it].mm >= WET_MM && hours[it].isSnow }?.plus(1)?.takeIf { it < hours.size }
    val windiest: Float = hours.maxOf { it.windMs }
    private val isTooWindy = wet.any { hours[it].windMs >= TOO_WINDY_MS }
    private val hardest = wet.maxOfOrNull { hours[it].mm } ?: 0f

    /** Raining now, hard enough or with too much wind for an umbrella alone. */
    val wearsRainJacket: Boolean = 0 in wet && top != null && top < Top.COAT && (isTooWindy || top > Top.TSHIRT && hardest >= MODERATE_MM)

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

    /** How many steps it is at [i] from what is worn now: above 0 for something warmer. */
    private fun stepsAt(i: Int): Int = topAt(i)?.let { it.ordinal - (top ?: it).ordinal } ?: 0

    /**
     * The top furthest from the one worn now, if as much or more is needed for two hours or longer. A single
     * step on the way is only seen in the hours. Under a rain jacket nobody changes.
     */
    val change: Pair<Int, Top>? = top?.let { worn ->
        (rainJacketUntil.coerceAtLeast(1) until hours.size - 1).mapNotNull { i ->
            val steps = stepsAt(i)
            val next = topAt(i)?.takeIf { it.isFarFrom(worn) } ?: return@mapNotNull null
            (i to next).takeIf { isAsFar(i + 1, steps) }
        }.maxWithOrNull(compareBy({ kotlin.math.abs(it.second.ordinal - worn.ordinal) }, { -it.first }))
    }

    private fun isAsFar(i: Int, steps: Int) = if (steps < 0) stepsAt(i) <= steps else stepsAt(i) >= steps

    /** The hour from which it is too much or too little. */
    val changeEnds: Int? = change?.let { (from, _) -> (from until hours.size).firstOrNull { !isAsFar(it, stepsAt(from)) } }

    /** What is worn below the outermost: the sweater stays on when a jacket goes over it. */
    val under: Top? = top?.let { if (it.isOverSweater) Top.SWEATER else it.takeIf { wearsRainJacket && it >= Top.HOODIE } }

    val sunUntil: Int? = hours.indices.lastOrNull { (hours[it].uv ?: 0f).roundToInt() >= UV_PROTECT && hours[it].isOpenSky }?.plus(1)
    private val strongUntil: Int? = hours.indices.lastOrNull { (hours[it].uv ?: 0f).roundToInt() >= UV_STRONG && hours[it].isOpenSky }?.plus(1)
    val uvPeak: Float = hours.filter { it.isOpenSky }.maxOfOrNull { it.uv ?: 0f } ?: 0f
    private val coldest = hours.take(COLD_HOURS).mapNotNull { it.degree }.minOrNull() ?: 99f

    /** Colder than [limit], or warmer. What was advised a moment ago stays a degree longer, as a top does. */
    private fun isBelow(limit: Float, extra: Extra) = coldest < upTo(limit, extra)
    private fun upTo(limit: Float, extra: Extra) = limit + if (before != null && extra in before.extras) MARGIN_C else 0f
    private fun isAbove(limit: Float, extra: Extra) = (now.degree ?: 0f) >= limit - if (before != null && extra in before.extras) MARGIN_C else 0f

    /** Below zero nobody stands in sneakers, whether it snows or not. It is no advice, so no words name them. */
    val isForBoots: Boolean = coldest < BOOTS_C

    /** Most needed first. */
    val extras: List<Extra> = if (top == null) emptyList() else buildList {
        if (wet.isNotEmpty() && !isTooWindy) add(Extra.UMBRELLA)
        if (isTooWindy && !wearsRainJacket && top < Top.COAT) add(Extra.RAIN_JACKET)
        if (hardest >= HEAVY_MM) add(Extra.RAIN_BOOTS)
        if (snowy) add(Extra.SNOW_BOOTS)
        if (isBelow(HAT_C, Extra.HAT)) add(Extra.HAT)
        if (isBelow(GLOVES_C, Extra.GLOVES)) add(Extra.GLOVES)
        if (isBelow(SCARF_C, Extra.SCARF)) add(Extra.SCARF)
        val isHot = isAbove(SHORTS_C, Extra.SHORTS)
        if (isHot) add(Extra.SHORTS)
        if (uvPeak.roundToInt() >= UV_STRONG) add(Extra.SUN_HAT)
        if (uvPeak.roundToInt() >= UV_PROTECT) add(Extra.SUNGLASSES)
        if (isAbove(SANDALS_C, Extra.SANDALS) && wet.isEmpty()) add(Extra.SANDALS)
        if (!isHot) add(if (isBelow(WARM_PANTS_C, Extra.WARM_PANTS)) Extra.WARM_PANTS else Extra.PANTS)
    }

    val said: WearSaid get() = WearSaid(top, extras.toSet())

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
            coldest < COLD_C -> words.say(if (isAhead) R.string.wear_note_cold_day else R.string.wear_note_cold, words.degrees(coldest))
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
        val names = (listOfNotNull(under?.label) + extras.map { it.label }).fold(headline) { said, label -> words.say(R.string.wear_list, said, words.say(label)) }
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
                Extra.PANTS, Extra.WARM_PANTS, Extra.SHORTS, Extra.SANDALS -> Unit
                Extra.RAIN_BOOTS -> add(extra, until(rainUntil))
                Extra.SNOW_BOOTS -> add(extra, until(snowUntil))
                Extra.HAT -> add(extra, whileBelow(upTo(HAT_C, extra)))
                Extra.GLOVES -> add(extra, whileBelow(upTo(GLOVES_C, extra)))
                Extra.SCARF -> add(extra, whileBelow(upTo(SCARF_C, extra)))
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
        val from = hours.indexOfFirst { (it.degree ?: 99f) < limit }
        return span(from, (from until hours.size).firstOrNull { (hours[it].degree ?: 99f) >= limit })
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
        // Dressed from the middle outwards. What is below the outermost is more than pants, which nobody forgets
        val (legs, others) = extras.partition { it.isForLegs }
        val hasUnder = under != null && others.size < most - 1
        val chosen = extras.take((most - if (hasUnder) 2 else 1).coerceAtLeast(0))
        return listOfNotNull(topGrid, under?.grid.takeIf { hasUnder }) + (chosen.filter { it in legs } + chosen.filter { it in others }).map { it.grid }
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
    fun name(@StringRes label: Int, vararg args: Any): String = words.say(label, *args)

    /** "8AM–8PM", all that is spoken of. */
    val window: String get() = words.span(hourOf(0), hourOf(hours.lastIndex))

    fun degreesAt(i: Int): String = words.degrees(hours[i].feltC)

    fun clock(i: Int): String = words.clock(hourOf(i))

    companion object {
        /*
         * Where each thing begins to be needed, in °C felt. No two are at the same degree, so that one degree
         * changes one thing. Tops have their limits in [Top].
         *
         * Where they are follows from how warm clothes are (ISO 9920: T-shirt 0.09 clo, thin sweater 0.20, thick
         * one 0.35, light jacket 0.25, jacket 0.35, coat 0.60, parka 0.70, pants 0.25) and lies between what a
         * walk of 4 km/h asks for and what people were seen to wear outdoors (UTCI clothing model: 0.72 clo at 20,
         * 1.49 at 0). From 25 on, and below -10, no sum of clothes says it: there it is the lightest and the
         * warmest that people have. A tank top is for great heat alone, so that the T-shirt has all of summer.
         * Sandals, the hat and what hands and neck need are judgment.
         */
        const val SANDALS_C = 28f
        const val SHORTS_C = 25f
        const val HAT_C = 5f
        const val GLOVES_C = 0f
        const val BOOTS_C = -2f
        const val SCARF_C = -4f
        const val WARM_PANTS_C = -7f

        /** From here on the cold itself is the news. */
        private const val COLD_C = -7f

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

        /** What is worn stays on up to this far past its limit, over the hours of a forecast and from one forecast to the next. */
        const val MARGIN_C = 1f
        const val HOURS = 13

        fun topFor(felt: Float): Top = Top.entries.first { felt >= it.fromC }

        private val OpenSky = setOf(0, 1, 2)

        fun hourOf(h: HourlyForecastItem, felt: Float? = h.feelsLikeC) =
            WearHour(h.epochSec, felt, h.precipMm, h.isSnow, h.windExactMs ?: h.windMs.toFloat(), h.uvIndex, h.wmoCode in OpenSky)

        fun of(snapshot: WeatherSnapshot, words: WearWords, before: WearSaid? = null): WearPlan {
            // The reading on the page stands for the hour in progress
            val felt = snapshot.current.feelsLikeC?.toFloat()
            val hours = snapshot.hourly.take(HOURS).mapIndexed { i, h -> if (i == 0) hourOf(h, felt) else hourOf(h) }
            return WearPlan(hours.ifEmpty { listOf(nothingBut(felt)) }, ZoneId.of(snapshot.location.timezoneId), words, before = before)
        }

        /** A forecast without hours still may know what it feels like now. */
        fun nothingBut(felt: Float?) = WearHour(0L, felt, 0f, isSnow = false, windMs = 0f, uv = null, isOpenSky = false)

        /** From cold to hot: where each top begins to be worn, as the scale beside the chart. */
        val Bands = Top.entries.reversed().map { it.fromC to it.grid }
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
    // A coat has hat, gloves and boots around it already
    under = under?.takeIf { next == null && top != null && top < Top.COAT && !wearsRainJacket }?.worn,
    legs = when {
        Extra.SHORTS in extras -> WornLegs.SHORTS
        Extra.WARM_PANTS in extras -> WornLegs.WARM_PANTS
        else -> WornLegs.PANTS
    },
    shoes = when {
        Extra.SNOW_BOOTS in extras || isForBoots -> WornShoes.SNOW_BOOTS
        Extra.RAIN_BOOTS in extras -> WornShoes.RAIN_BOOTS
        Extra.SANDALS in extras -> WornShoes.SANDALS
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
    Top.TANK_TOP -> WornTop.TANK_TOP
    Top.TSHIRT -> WornTop.TSHIRT
    Top.LONG_SLEEVES -> WornTop.LONG_SLEEVES
    Top.HOODIE -> WornTop.HOODIE
    Top.SWEATER -> WornTop.SWEATER
    Top.LIGHT_JACKET -> WornTop.LIGHT_JACKET
    Top.JACKET -> WornTop.JACKET
    Top.COAT -> WornTop.COAT
    Top.PARKA -> WornTop.PARKA
}
