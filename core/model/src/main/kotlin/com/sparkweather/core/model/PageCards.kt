package com.sparkweather.core.model

import kotlinx.serialization.Serializable

/** How much of the two columns a card takes, in squares. The names are stored, see [CardLayout.text]. */
enum class CardSize(val columns: Int, val rows: Int) {
    SMALL(1, 1),
    WIDE(2, 1),
    LARGE(2, 2)
}

/**
 * The cards of a city's page that the user can move, in their standard order. [id] is stored, so it
 * never changes. A card with one size only has a height of its own and cannot be resized.
 */
enum class PageCard(val id: String, val standardSize: CardSize, val sizes: List<CardSize>) {
    HOURS("hours", CardSize.WIDE, listOf(CardSize.WIDE)),
    DAYS("days", CardSize.WIDE, listOf(CardSize.WIDE)),
    MAP("map", CardSize.WIDE, listOf(CardSize.WIDE)),

    /** Its sizes are those of the water. The simple form has one height, see [WaveForm]. */
    WAVES("waves", CardSize.WIDE, CardSize.entries),
    AIR_QUALITY("air_quality", CardSize.WIDE, CardSize.entries),
    FEELS_LIKE("feels_like", CardSize.SMALL, CardSize.entries),
    WIND("wind", CardSize.SMALL, CardSize.entries),
    MOON("moon", CardSize.SMALL, CardSize.entries),
    SUN("sun", CardSize.SMALL, CardSize.entries),
    UV("uv", CardSize.SMALL, CardSize.entries),
    AVERAGES("averages", CardSize.SMALL, CardSize.entries),
    PRECIPITATION("precipitation", CardSize.SMALL, CardSize.entries),
    VISIBILITY("visibility", CardSize.SMALL, CardSize.entries),
    HUMIDITY("humidity", CardSize.SMALL, CardSize.entries),
    PRESSURE("pressure", CardSize.SMALL, CardSize.entries);

    val isResizable: Boolean get() = sizes.size > 1

    companion object {
        fun of(id: String): PageCard? = entries.firstOrNull { it.id == id }
    }
}

/** What the wave card looks like. [id] is stored. */
@Serializable
enum class WaveForm(val id: String) {
    /** One line with a small crest, always as wide as the page and as high as it is. */
    ORIGINAL("original"),

    /** A sea that moves with the phone, in every [CardSize]. */
    WATER("water");

    companion object {
        /** Whatever is not known, as from before there were two of them, is the original. */
        fun of(id: String?): WaveForm = entries.firstOrNull { it.id == id } ?: ORIGINAL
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
    /** Off hides the wave card for good. On shows it wherever there is a reading. */
    val showsWaves: Boolean = true,
    val waveForm: WaveForm = WaveForm.ORIGINAL,
    /** Cards of a later version of the app and what they stand behind, so that going back to it loses nothing. */
    private val unknown: List<Pair<String, String?>> = emptyList()
) {
    val isStandard: Boolean get() = hasStandardCards && showsWaves && waveForm == WaveForm.ORIGINAL

    /** The size of [card], which the wave card also keeps while its form has no sizes. */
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
        fun of(text: String?, showsWaves: Boolean = true, waveForm: WaveForm = WaveForm.ORIGINAL): CardLayout {
            if (text.isNullOrBlank()) return CardLayout(showsWaves = showsWaves, waveForm = waveForm)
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
            return CardLayout(cards, showsWaves, waveForm, unknown)
        }

        private fun idOf(entry: String): String = entry.substringBefore(':')
    }
}
