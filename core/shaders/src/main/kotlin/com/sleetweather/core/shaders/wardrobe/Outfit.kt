package com.sleetweather.core.shaders.wardrobe

/** What is worn above all else. */
enum class WornTop { TSHIRT, SWEATER, JACKET, RAIN_JACKET, COAT }

enum class WornShoes { SNEAKERS, RAIN_BOOTS, SNOW_BOOTS }

/** What lies or hangs in the wardrobe. Which weather asks for what is not known here. */
data class Outfit(
    /** Null is a hanger with nothing on it. */
    val top: WornTop?,
    /** What to change into later: it hangs beside the top, in place of the pants. */
    val later: WornTop? = null,
    val isShort: Boolean = false,
    val shoes: WornShoes = WornShoes.SNEAKERS,
    val hasUmbrella: Boolean = false,
    val hasWarmHat: Boolean = false,
    val hasGloves: Boolean = false,
    val hasScarf: Boolean = false,
    val hasSunHat: Boolean = false,
    val hasSunglasses: Boolean = false
)

/** The light of the city's sky in the wardrobe: how much of red, green and blue there is, and how much of it comes from the top left. */
data class RoomLight(val red: Float, val green: Float, val blue: Float, val key: Float)
