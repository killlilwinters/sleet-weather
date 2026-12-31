package com.sleetweather.core.shaders.wardrobe

import com.sleetweather.core.model.WeatherSceneState

/** What is worn above all else. A hoodie is open, with a T-shirt below it. */
enum class WornTop { TANK_TOP, TSHIRT, LONG_SLEEVES, HOODIE, SWEATER, LIGHT_JACKET, JACKET, RAIN_JACKET, COAT, PARKA }

enum class WornLegs { SHORTS, PANTS, WARM_PANTS }

enum class WornShoes { SANDALS, SNEAKERS, RAIN_BOOTS, SNOW_BOOTS }

/** What lies or hangs in the wardrobe. Which weather asks for what is not known here. */
data class Outfit(
    /** Null is a hanger with nothing on it. */
    val top: WornTop?,
    /** What to change into later: it hangs beside the top, in place of the pants. */
    val later: WornTop? = null,
    /** What is worn below the top: it hangs there as well, for whoever wears both. */
    val under: WornTop? = null,
    val legs: WornLegs = WornLegs.PANTS,
    val shoes: WornShoes = WornShoes.SNEAKERS,
    val hasUmbrella: Boolean = false,
    val hasWarmHat: Boolean = false,
    val hasGloves: Boolean = false,
    val hasScarf: Boolean = false,
    val hasSunHat: Boolean = false,
    val hasSunglasses: Boolean = false
)

/** The light of the city's sky in the wardrobe: how much of red, green and blue there is, and how much of it comes from the top left. */
data class RoomLight(val red: Float, val green: Float, val blue: Float, val key: Float) {
    private fun to(red: Float, green: Float, blue: Float, key: Float, t: Float) =
        RoomLight(mixed(this.red, red, t), mixed(this.green, green, t), mixed(this.blue, blue, t), mixed(this.key, key, t))

    companion object {
        /** White cloth has to look white by day, and never glare under a night sky or beside a gray one. */
        fun of(scene: WeatherSceneState): RoomLight {
            val height = scene.solarElevationDeg
            val isWet = scene.precipIntensity > 0f && !scene.condition.isSnow
            val clouds = scene.cloudCover.coerceIn(0f, 1f)
            // Clear noon; then warmer and softer the lower the sun is, and blue without it
            return RoomLight(1f, 1f, 1f, 1f)
                .to(1.0f, 0.86f, 0.76f, 0.9f, (1f - ramp(4f, 24f, height)) * (1f - 0.6f * clouds))
                .to(0.90f, 0.93f, 0.97f, 0.55f, ramp(0.5f, 1f, clouds))
                .to(0.80f, 0.85f, 0.92f, 0.40f, if (isWet) 1f else 0f)
                .to(0.66f, 0.69f, 0.80f, 0.75f, 1f - ramp(-8f, 1f, height))
        }
    }
}
