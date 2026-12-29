package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Which part of the sky a picture shows: how large it is drawn, and which height above the horizon stands
 * in which row. In cells of the picture.
 *
 * The direction is south, and north for the southern part of the Earth, where the sun, the planets and the
 * constellations of the zodiac go by. It depends on nothing but the latitude, so a city never turns round.
 */
internal class StarView private constructor(
    val columns: Int,
    val rows: Int,
    /** Cells to a radian in the middle of the picture. */
    val focal: Float,
    /** The row that [altitude] is about. */
    val aimRow: Float,
    /** How high the view goes, in degrees, by the latitude towards the pole it has in its back. */
    private val altitude: (Float) -> Float
) {
    fun altitudeAt(latitude: Float): Float = altitude(if (looksSouth(latitude)) latitude else -latitude)

    companion object {
        /**
         * South of this one looks north. A little south of the equator, since between the two the southern
         * sky is the richer one, with the Cross and the Scorpion, and nobody misses the Pole Star.
         */
        private const val NORTHWARD_FROM = -10f

        fun looksSouth(latitude: Float): Boolean = latitude >= NORTHWARD_FROM

        /**
         * The sky of the main screen, [rows] being all of the screen's height. The horizon lies just below
         * the edge of the first card, and above the middle one looks up beyond the zenith.
         */
        fun page(columns: Int, rows: Int): StarView {
            val down = 2f * tan(PAGE_AIM_DEG * RAD / 2f)
            val up = 2f * tan((PAGE_TOP_DEG - PAGE_AIM_DEG) * RAD / 2f)
            val focal = PAGE_HORIZON * rows / (down + up)
            return StarView(columns, rows, focal, focal * up) { PAGE_AIM_DEG }
        }

        /**
         * A window onto the sky of which only the upper [visible] rows are seen, as a card in the city list or
         * a widget. It looks to where Orion, the Lion and the Eagle go by: at the celestial equator, which stands at the
         * same height all year. The lower the window, the smaller the sky, so that a constellation still fits in.
         *
         * @param skyRows how high 266 dp are, as [CardSky.Height]: larger windows show more and not larger constellations.
         * @param rows how high the whole picture is, which may go on below what is seen of the sky.
         */
        fun window(columns: Int, skyRows: Int, visible: Int, rows: Int = skyRows): StarView {
            val focal = max(LEAST_FOCAL, min(visible / (4f * tan(STRIP_DEG * RAD / 4f)), skyRows * WINDOW_SHARE))
            // Half of what is seen from top to bottom
            val half = 2f * atan(visible / 4f / focal) / RAD
            return StarView(columns, rows, focal, visible / 2f) { latitude ->
                (90f - latitude).coerceIn(max(LOWEST_AIM_DEG, min(half + ABOVE_HORIZON_DEG, HIGHEST_AIM_DEG)), HIGHEST_AIM_DEG)
            }
        }

        private const val RAD = (PI / 180.0).toFloat()

        /** Shares of the screen's height: the sky takes 55%, and the stars go out softly above the horizon. */
        private const val PAGE_HORIZON = 0.60f
        private const val PAGE_AIM_DEG = 45f

        /** So high that the Big Dipper is seen from the middle north, where it passes over one's head. */
        private const val PAGE_TOP_DEG = 110f

        private const val WINDOW_SHARE = 0.81f
        private const val STRIP_DEG = 26f

        /** Orion's belt is one bright spot in anything smaller. */
        private const val LEAST_FOCAL = 72f
        private const val LOWEST_AIM_DEG = 30f
        private const val HIGHEST_AIM_DEG = 70f
        private const val ABOVE_HORIZON_DEG = 4f
    }
}

/**
 * Puts the stars of [place] into a [view]: sidereal time, precession since the year 2000 and a stereographic
 * projection, which keeps the shapes of constellations however far they are from the middle. All but the
 * projection is one rotation. It agrees with an ephemeris within a few thousandths of a degree.
 */
internal class StarSky(place: SkyPlace, view: StarView? = null) {
    /** From the stars' own axes to east, north and up; row by row. */
    private val toGround = DoubleArray(9)

    /** From the stars' own axes to right, up and into the picture. */
    private val toView = FloatArray(9)
    private val up = FloatArray(3)
    private val focal = view?.focal ?: 1f
    private val middle = (view?.columns ?: 0) / 2f
    private val aimRow = view?.aimRow ?: 0f

    /** Where the last [find] was. */
    var column = 0f
        private set
    var row = 0f
        private set

    /** The sine of the height above the horizon. */
    var height = 0f
        private set

    init {
        val days = (place.epochSec - EPOCH_2000_SEC) / 86_400.0
        val centuries = days / 36_525.0
        val second = PI / 648_000.0
        val zeta = 2306.2181 * centuries * second
        val theta = 2004.3109 * centuries * second
        val sidereal = Math.toRadians((280.46061837 + 360.98564736629 * days + place.longitude).mod(360.0))
        val latitude = Math.toRadians(place.latitude.toDouble())
        // Precession, then the turn of the Earth, which is about the same axis as its last part
        val turned = aboutZ(sidereal - zeta) * aboutY(theta) * aboutZ(-zeta)
        val c = cos(latitude)
        val s = sin(latitude)
        (doubleArrayOf(0.0, 1.0, 0.0, -s, 0.0, c, c, 0.0, s) * turned).copyInto(toGround)
        for (i in 0..2) up[i] = toGround[6 + i].toFloat()
        if (view != null) {
            val azimuth = if (StarView.looksSouth(place.latitude)) PI else 0.0
            val altitude = Math.toRadians(view.altitudeAt(place.latitude).toDouble())
            val (sa, ca) = sin(azimuth) to cos(azimuth)
            val (sh, ch) = sin(altitude) to cos(altitude)
            val facing = doubleArrayOf(ca, -sa, 0.0, -sa * sh, -ca * sh, ch, sa * ch, ca * ch, sh) * toGround
            for (i in 0..8) toView[i] = facing[i].toFloat()
        }
    }

    /** Looks for star number [i]. False if it is below the horizon or behind the viewer. */
    fun find(i: Int): Boolean = find(StarCatalog.x[i], StarCatalog.y[i], StarCatalog.z[i])

    fun find(x: Float, y: Float, z: Float): Boolean {
        height = up[0] * x + up[1] * y + up[2] * z
        if (height <= 0f) return false
        return project(x, y, z)
    }

    /** The same also below the horizon. */
    fun project(x: Float, y: Float, z: Float): Boolean {
        val ahead = toView[6] * x + toView[7] * y + toView[8] * z
        if (ahead < BEHIND) return false
        val scale = 2f * focal / (1f + ahead)
        column = middle + scale * (toView[0] * x + toView[1] * y + toView[2] * z)
        row = aimRow - scale * (toView[3] * x + toView[4] * y + toView[5] * z)
        return true
    }

    /** East, north and up of a direction, for tests. */
    fun ground(x: Double, y: Double, z: Double): DoubleArray =
        DoubleArray(3) { toGround[it * 3] * x + toGround[it * 3 + 1] * y + toGround[it * 3 + 2] * z }

    private companion object {
        /** Noon of January 1, 2000. */
        const val EPOCH_2000_SEC = 946_728_000L

        /** Beyond this the projection goes off to infinity. */
        const val BEHIND = -0.5f

        fun aboutZ(a: Double) = doubleArrayOf(cos(a), sin(a), 0.0, -sin(a), cos(a), 0.0, 0.0, 0.0, 1.0)
        fun aboutY(a: Double) = doubleArrayOf(cos(a), 0.0, -sin(a), 0.0, 1.0, 0.0, sin(a), 0.0, cos(a))
        operator fun DoubleArray.times(b: DoubleArray) =
            DoubleArray(9) { i -> this[i / 3 * 3] * b[i % 3] + this[i / 3 * 3 + 1] * b[3 + i % 3] + this[i / 3 * 3 + 2] * b[6 + i % 3] }
    }
}
