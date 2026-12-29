package com.sleetweather.core.shaders

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Every star that can be seen with the naked eye, some 5,000 to magnitude 6, the brightest first. A star's
 * number is its place in this order, so it is the same star everywhere in the app.
 *
 * Packed by `tools/build_stars.py` from the data of d3-celestial. It takes a few milliseconds to read: call
 * [load] ahead of the first picture, away from the main thread.
 */
object StarCatalog {
    private class Stars(bytes: ByteArray) {
        val size = bytes.size / BYTES
        val x = FloatArray(size)
        val y = FloatArray(size)
        val z = FloatArray(size)
        val magnitude = FloatArray(size)
        val color = FloatArray(size)

        init {
            fun byte(at: Int) = bytes[at].toInt() and 0xFF
            for (i in 0 until size) {
                val at = i * BYTES
                val ascension = (byte(at) shl 8 or byte(at + 1)) * (2.0 * PI / 65_536.0)
                val declination = (byte(at + 2) shl 8 or byte(at + 3)).toShort() * (0.5 * PI / 32_767.0)
                x[i] = (cos(declination) * cos(ascension)).toFloat()
                y[i] = (cos(declination) * sin(ascension)).toFloat()
                z[i] = sin(declination).toFloat()
                magnitude[i] = byte(at + 4) / 30f - 2f
                color[i] = byte(at + 5) / 80f - 0.5f
            }
        }
    }

    private val stars by lazy {
        Stars(checkNotNull(StarCatalog::class.java.classLoader?.getResourceAsStream(FILE)) { "no $FILE" }.use { it.readBytes() })
    }

    /** Returns once the stars are there. */
    fun load() {
        stars
    }

    val size: Int get() = stars.size

    /** Unit vectors to the stars, as they stood in the year 2000: x to the spring equinox, z to the north pole. */
    internal val x: FloatArray get() = stars.x
    internal val y: FloatArray get() = stars.y
    internal val z: FloatArray get() = stars.z

    /** The smaller, the brighter: -1.4 for Sirius, 2 for the Big Dipper, 6 for what one can just see. */
    internal val magnitude: FloatArray get() = stars.magnitude

    /** The color index B-V: below 0 blue, about 0.6 as the sun, above 1.4 orange. */
    internal val color: FloatArray get() = stars.color

    private const val FILE = "sleet/stars.bin"
    private const val BYTES = 6
}
