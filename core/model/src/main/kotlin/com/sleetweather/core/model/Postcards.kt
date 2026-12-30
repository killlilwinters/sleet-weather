package com.sleetweather.core.model

import kotlinx.serialization.Serializable

/** What a postcard of a city's weather looks like. The sender chooses, and the order is the one they are swiped in. [id] is stored. */
@Serializable
enum class PostcardStyle(val id: String) {
    /** A card of paper with a stamp for each of the coming hours. */
    STAMPS("stamps"),

    /** A poster of the city, with the hours in a strip of glass. */
    GLASS("glass"),

    /** One picture that is a coming hour in each of its columns. */
    HOURS("hours");

    companion object {
        fun of(id: String?): PostcardStyle = entries.firstOrNull { it.id == id } ?: STAMPS
    }
}

/** The shapes people share, in cells, and to how many pixels a cell of them is sent. [id] is stored. */
@Serializable
enum class PostcardShape(val id: String, val columns: Int, val rows: Int, val scale: Int) {
    // Times 4 no side is longer than 1280 px, which messengers leave alone, and a cell is a quarter of a
    // JPEG block, so that its edges fall together. Times 6 a story is 1080 by 1920
    PORTRAIT("portrait", 256, 320, 4),
    STORY("story", 180, 320, 6),
    WIDE("wide", 312, 208, 4);

    companion object {
        fun of(id: String?): PostcardShape = entries.firstOrNull { it.id == id } ?: PORTRAIT
    }
}
