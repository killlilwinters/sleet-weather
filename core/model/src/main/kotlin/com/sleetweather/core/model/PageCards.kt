package com.sleetweather.core.model

import kotlinx.serialization.Serializable

/** How much of the two columns a card takes, in squares. The names are stored, see [CardLayout.text]. */
enum class CardSize(val columns: Int, val rows: Int) {
    SMALL(1, 1),
    WIDE(2, 1),
    LARGE(2, 2),

    /** Only for a card that has something high and narrow to show. */
    TALL(1, 2);

    companion object {
        /** What a square card can become. */
        val ofSquareCards: List<CardSize> = listOf(SMALL, WIDE, LARGE)
    }
}

/**
 * The cards of a city's page that the user can move, in their standard order. [id] is stored, so it
 * never changes. A card with one size only has a height of its own and cannot be resized.
 */
enum class PageCard(val id: String, val standardSize: CardSize, val sizes: List<CardSize>) {
    HOURS("hours", CardSize.WIDE, listOf(CardSize.WIDE)),
    DAYS("days", CardSize.WIDE, listOf(CardSize.WIDE)),
    MAP("map", CardSize.WIDE, listOf(CardSize.WIDE)),
    WAVES("waves", CardSize.WIDE, CardSize.ofSquareCards),
    AIR_QUALITY("air_quality", CardSize.WIDE, CardSize.ofSquareCards),

    /**
     * Next to what it is made from. High by default, as the small cards behind it are an even number: a
     * small one more would leave a hole. Its sizes are in the order that a tap on the grip goes through.
     */
    WEAR("wear", CardSize.TALL, listOf(CardSize.SMALL, CardSize.TALL, CardSize.LARGE, CardSize.WIDE)),
    FEELS_LIKE("feels_like", CardSize.SMALL, CardSize.ofSquareCards),
    WIND("wind", CardSize.SMALL, CardSize.ofSquareCards),
    MOON("moon", CardSize.SMALL, CardSize.ofSquareCards),
    SUN("sun", CardSize.SMALL, CardSize.ofSquareCards),
    UV("uv", CardSize.SMALL, CardSize.ofSquareCards),
    AVERAGES("averages", CardSize.SMALL, CardSize.ofSquareCards),
    PRECIPITATION("precipitation", CardSize.SMALL, CardSize.ofSquareCards),
    VISIBILITY("visibility", CardSize.SMALL, CardSize.ofSquareCards),
    HUMIDITY("humidity", CardSize.SMALL, CardSize.ofSquareCards),
    PRESSURE("pressure", CardSize.SMALL, CardSize.ofSquareCards);

    val isResizable: Boolean get() = sizes.size > 1

    companion object {
        fun of(id: String): PageCard? = entries.firstOrNull { it.id == id }
    }
}

/** What the wave card looks like, in the same place and in every [CardSize]: a setting, and no part of the [CardLayout]. [id] is stored. */
@Serializable
enum class WaveForm(val id: String) {
    /** One line with small crests. */
    ORIGINAL("original"),

    /** A sea that moves with the phone. */
    WATER("water");

    companion object {
        /** Whatever is not known, as from before there were two of them, is the original. */
        fun of(id: String?): WaveForm = entries.firstOrNull { it.id == id } ?: ORIGINAL
    }
}

/** What the card that says what to wear is filled with, as [WaveForm] for the waves: one card with the same words. [id] is stored. */
@Serializable
enum class WearForm(val id: String) {
    /** Icons side by side. */
    ICONS("icons"),

    /** Clothes that are folded or hang on a rail, and move with the phone. */
    CLOTHES("clothes");

    companion object {
        fun of(id: String?): WearForm = entries.firstOrNull { it.id == id } ?: ICONS
    }
}

/** What the large wind card is filled with, as [WaveForm] for the waves. The smaller ones are the same in both. [id] is stored. */
@Serializable
enum class WindForm(val id: String) {
    /** The compass, and a chart of the next hours. */
    CHART("chart"),

    /** The compass, and a tree that stands in the wind of the forecast. */
    TREE("tree");

    companion object {
        fun of(id: String?): WindForm = entries.firstOrNull { it.id == id } ?: CHART
    }
}

/** A card in the size the user gave it. */
@Serializable
data class SizedCard(val card: PageCard, val size: CardSize = card.standardSize)

/**
 * Which cards a city's page shows, in which order and size: one layout for all cities. It has every
 * card there is, also those a city has no data for, so that these keep their place.
 */
@Serializable
data class CardLayout(
    val cards: List<SizedCard> = Standard,
    /** On keeps the wave card in every city, so that no other card moves from one to the next. Off shows it only where there are waves. */
    val keepsWaves: Boolean = true,
    /** Cards of a later version of the app and what they stand behind, so that going back to it loses nothing. */
    private val unknown: List<Pair<String, String?>> = emptyList()
) {
    val isStandard: Boolean get() = hasStandardCards && keepsWaves

    /** The size of [card], which the wave card also keeps while there is only its empty place. */
    fun sizeOf(card: PageCard): CardSize = cards.firstOrNull { it.card == card }?.size ?: card.standardSize

    /** Order and sizes alone, which is what [text] says. */
    val hasStandardCards: Boolean get() = cards == Standard

    /**
     * This layout after a page showed only some of its cards and [shown] is what became of those. A
     * card that was not shown stays behind the one it was behind, unless that is the one that was [moved].
     */
    fun with(shown: List<SizedCard>, moved: PageCard? = null): CardLayout {
        val present = shown.mapTo(mutableSetOf()) { it.card }
        val result = shown.toMutableList()
        cards.forEachIndexed { index, hidden ->
            if (hidden.card in present) return@forEachIndexed
            val before = cards.take(index).lastOrNull { it.card != moved }?.card
            result.add(result.indexOfFirst { it.card == before } + 1, hidden)
        }
        return copy(cards = result)
    }

    /** The order and sizes as one line, such as `hours,days,uv:large`. A standard size is left out. */
    fun text(): String {
        val entries = cards.mapTo(mutableListOf()) { it.card.id to if (it.size == it.card.standardSize) it.card.id else "${it.card.id}:${it.size.name.lowercase()}" }
        for ((entry, before) in unknown) entries.add(entries.indexOfFirst { it.first == before } + 1, idOf(entry) to entry)
        return entries.joinToString(",") { it.second }
    }

    companion object {
        val Standard: List<SizedCard> = PageCard.entries.map { SizedCard(it) }

        /**
         * Reads [text]. A card that is missing in it, because it is newer than the stored layout,
         * comes behind the card it stands behind in the standard order.
         */
        fun of(text: String?, keepsWaves: Boolean = true): CardLayout {
            if (text.isNullOrBlank()) return CardLayout(keepsWaves = keepsWaves)
            val cards = mutableListOf<SizedCard>()
            val unknown = mutableListOf<Pair<String, String?>>()
            var before: String? = null
            for (entry in text.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
                val card = PageCard.of(idOf(entry))
                if (card == null) {
                    unknown += entry to before
                } else if (cards.none { it.card == card }) {
                    val size = CardSize.entries.firstOrNull { it.name.equals(entry.substringAfter(':', ""), ignoreCase = true) }
                    cards += SizedCard(card, size?.takeIf { it in card.sizes } ?: card.standardSize)
                }
                before = idOf(entry)
            }
            PageCard.entries.forEachIndexed { index, card ->
                if (cards.any { it.card == card }) return@forEachIndexed
                val previous = PageCard.entries.getOrNull(index - 1)
                cards.add(cards.indexOfFirst { it.card == previous } + 1, SizedCard(card))
            }
            return CardLayout(cards, keepsWaves, unknown)
        }

        private fun idOf(entry: String): String = entry.substringBefore(':')
    }
}
