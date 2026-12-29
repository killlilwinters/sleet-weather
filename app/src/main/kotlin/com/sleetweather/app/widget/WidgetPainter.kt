package com.sleetweather.app.widget

import com.sleetweather.app.R
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.widget.WidgetInk.Companion.strong
import com.sleetweather.core.model.ClimateNormals
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import java.time.ZoneId
import kotlin.math.min
import kotlin.math.roundToInt

/** Everything a widget can show: a forecast, or an honest reason why there is none. */
internal sealed interface WidgetSubject {
    data class Weather(
        val city: String,
        val reading: WidgetReading,
        val note: String?,
        val nowMs: Long,
        val is24Hour: Boolean = true,
        val isCurrentLocation: Boolean = false,
        /** Null when the history behind it is not stored. */
        val normals: ClimateNormals? = null,
        /** What shines on the sea. Null leaves it without glitter. */
        val seaLight: SeaLight? = null,
        /** Whose stars there are, where that is not to be those of now: see [FilmPart.seenFrom]. */
        val seenFrom: SkyPlace? = null
    ) : WidgetSubject {
        /** The sky as the main screen would draw it. */
        val scene: WeatherSceneState get() = reading.scene.let { if (seenFrom == null) it else it.copy(seenFrom = seenFrom) }
    }

    /** The Moon needs a place and a time, and no forecast. */
    data class Moon(val place: SavedLocation, val zone: ZoneId, val nowMs: Long, val is24Hour: Boolean) : WidgetSubject

    data class Message(val title: String, val detail: String) : WidgetSubject
}

/** The kinds of widgets in the launcher's picker. */
internal enum class WidgetKind {
    FORECAST,
    DAILY,

    /** Lines the user picks. */
    DETAILS,

    /** One card of the app. */
    TILE,
    MOON,
    WAVES;

    /** These are round on one cell and a pill in one row. */
    val isTile: Boolean get() = this == TILE || this == MOON || this == WAVES

    /**
     * Whether it can move, as a film. This is the one place that says so: its setup screen has the switch
     * Animated then, and all that has to do with films asks [WidgetSettings.isAnimated], which asks this.
     */
    val canMove: Boolean get() = this == WAVES

    /** Whether [subject] gives it anything that moves. Without a forecast or a sea there are only words. */
    fun hasMotion(subject: WidgetSubject): Boolean =
        canMove && subject is WidgetSubject.Weather && (this != WAVES || subject.reading.waveHeightM != null)
}

/**
 * A finished widget in screen pixels. [content] is null when everything is in [ground]; a tinted
 * widget keeps them apart for the launcher to color.
 */
internal class WidgetPicture(val width: Int, val height: Int, val ground: IntArray, val content: IntArray?, val film: WidgetFilm? = null)

/** The water of a film that is kept while the words on it are drawn anew. [light] is that of its [WidgetFilm]. */
internal class OldWater(val light: ByteArray?)

/** What the phone and the app's settings say about all widgets. */
internal data class WidgetSurroundings(
    val density: Float,
    val pixelSizePx: Float,
    val isEasyToRead: Boolean = false,
    val increaseContrast: Boolean = false,
    /** No clear glass, see `AccessibilityStyle`. */
    val reduceTransparency: Boolean = false,
    val isWallpaperBright: Boolean = false,
    val cornerDp: Float = 24f
)

/** Draws widgets, without anything of Android, so that tests and previews draw them too. */
internal class WidgetPainter(
    private val glyphs: WidgetGlyphs,
    private val units: UnitFormat,
    private val around: WidgetSurroundings
) {
    /**
     * @param items what the user picked for this widget: the lines of the details, or the one card of a tile.
     * @param cutRight how many pixels wider than this one the widget is that both are pictures of, and
     * [cutBottom] how many higher. This one is the same picture, cut off sooner and with corners of its own.
     * @param water that of an older film which is there already: only what stands on it is drawn, as the content.
     */
    fun draw(
        kind: WidgetKind,
        content: WidgetSubject,
        look: WidgetLook,
        items: List<TileMetric>,
        width: Int,
        height: Int,
        isMoving: Boolean = false,
        cutRight: Int = 0,
        cutBottom: Int = 0,
        water: OldWater? = null
    ): WidgetPicture {
        val layout = TileLayout.of(width / around.density, height / around.density).takeIf { kind.isTile && content !is WidgetSubject.Message }
        // Round things are round in every launcher's cell, however tall
        val isBead = layout == TileLayout.BEAD
        val w = if (isBead) min(width, height) else width
        val h = if (isBead) min(width, height) else height
        val right = if (isBead) 0 else cutRight
        val bottom = if (isBead) 0 else cutBottom

        val canvas = WidgetCanvas(w + right, h + bottom, around.density, look.cell(around.pixelSizePx), glyphs, inkOf(look), around.isEasyToRead)
        val parts = WidgetParts(canvas, units, (content as? WidgetSubject.Weather)?.reading?.plainHours)
        val ground = WidgetGround(
            material = look.material,
            opacity = if (around.reduceTransparency) 1f else look.opacity,
            isWallpaperBright = around.isWallpaperBright,
            cornerDp = if (layout == TileLayout.BEAD || layout == TileLayout.PILL) min(w, h) / 2f / around.density else around.cornerDp,
            cutRight = right,
            cutBottom = bottom
        )
        var film: WidgetFilm? = null
        when (content) {
            is WidgetSubject.Message -> {
                message(parts, content)
                // A quiet night, so that it is seen at once that this is not the weather
                with(ground) { canvas.paint(MoonFace.Night, DiscPlace.OUTSIDE, content.title.hashCode()) }
            }
            is WidgetSubject.Moon -> {
                MoonFace(parts, MoonReading.at(content.place, content.zone, content.nowMs, content.is24Hour, units.strings)).draw(layout ?: TileLayout.CARD)
                with(ground) { if (isBead) canvas.leaveOut() else canvas.paint(MoonFace.Night.copy(seenFrom = SkyPlace.of(content.place, content.nowMs / 1000)), DiscPlace.OUTSIDE, content.place.name.hashCode()) }
            }
            is WidgetSubject.Weather -> film = weather(kind, content, items, layout ?: TileLayout.CARD, parts, ground, isMoving, water)
        }
        val isApart = look.material == WidgetMaterial.TINTED || film != null || water != null
        return WidgetPicture(
            width, height,
            (if (isApart) canvas.ground else canvas.flattened()).cut(canvas.width, w, h).centred(w, h, width, height),
            if (isApart) canvas.front.cut(canvas.width, w, h).centred(w, h, width, height) else null,
            film?.placed((width - w) / 2, (height - h) / 2)
        )
    }

    private fun inkOf(look: WidgetLook): WidgetInk = when (look.material) {
        WidgetMaterial.SKY -> WidgetInk()
        WidgetMaterial.GLASS -> GlassInk
        WidgetMaterial.TINTED -> GlassInk.copy(isTinted = true)
    }.let { if (around.increaseContrast) it.strong() else it }

    /** The sign for a widget of [width] x [height] pixels whose film is being made. [text] is said and, where it fits, shown. */
    fun sign(look: WidgetLook, width: Int, height: Int, text: String): WidgetSign {
        val layout = TileLayout.of(width / around.density, height / around.density)
        val isBead = layout == TileLayout.BEAD
        val w = if (isBead) min(width, height) else width
        val h = if (isBead) min(width, height) else height
        val corner = if (isBead || layout == TileLayout.PILL) min(w, h) / 2 else min((around.cornerDp * around.density).roundToInt(), min(w, h) / 2)
        val sign = WidgetSign.draw(
            { wide, high -> WidgetCanvas(wide, high, around.density, look.cell(around.pixelSizePx), glyphs, inkOf(look), around.isEasyToRead) },
            text, w, h, corner,
            plate = WidgetCanvas.faded(
                SIGN_PLATE,
                when {
                    around.reduceTransparency -> 255
                    around.increaseContrast -> 230
                    else -> 184
                }
            )
        )
        return if (w == width && h == height) sign else WidgetSign(sign.left + (width - w) / 2, sign.top + (height - h) / 2, sign.width, sign.height, sign.text, sign.ground, sign.turns)
    }

    private fun weather(
        kind: WidgetKind,
        content: WidgetSubject.Weather,
        items: List<TileMetric>,
        layout: TileLayout,
        parts: WidgetParts,
        ground: WidgetGround,
        isMoving: Boolean,
        water: OldWater?
    ): WidgetFilm? {
        val canvas = parts.canvas
        val seed = content.city.hashCode()
        val scene = content.scene
        val reader = TileReader(content.reading, units, content.nowMs, content.is24Hour, content.normals)
        when (kind) {
            WidgetKind.FORECAST -> {
                val shape = ForecastLayout.of(canvas.widthDp, canvas.heightDp)
                ForecastFace(parts, content).draw(shape)
                with(ground) { canvas.paint(scene, ForecastLayout.discIn(shape), seed) }
            }
            WidgetKind.DAILY -> {
                DailyFace(parts, content).draw()
                with(ground) { canvas.paint(scene, DiscPlace.OUTSIDE, seed) }
            }
            WidgetKind.DETAILS -> {
                val face = DetailsFace(parts, content, items.filter(reader::has).map(reader::read))
                face.draw()
                with(ground) { canvas.paint(scene, face.disc, seed) }
            }
            WidgetKind.TILE -> {
                val face = TileFace(parts, reader.read(items.firstOrNull() ?: TileMetric.OfTiles.first()))
                face.draw(layout)
                with(ground) { canvas.paint(scene, DiscPlace.OUTSIDE, seed, TILE_CEILING, land = face.land(layout, content.reading.shown.current.visibilityKm, content.reading.shown.current.isDay, seed)) }
            }
            // Has a subject of its own
            WidgetKind.MOON -> Unit
            WidgetKind.WAVES -> {
                val waves = WaveReading.of(content.reading.shown.waves, content.nowMs / 1000)
                if (waves == null) {
                    message(parts, WidgetSubject.Message(content.city, units.strings.get(R.string.waves_empty)))
                    with(ground) { canvas.paint(scene, DiscPlace.OUTSIDE, seed) }
                } else {
                    WaveFace(parts, content, waves).draw(layout)
                    if (water != null) {
                        with(ground) { canvas.paintWords(water.light) }
                        return null
                    }
                    val sea = SeaWindow(canvas, layout, waves.nowM, scene, content.seaLight ?: SeaLight(-90f, 0f, isMoon = true), seed)
                    return with(ground) { canvas.paint(scene, sea.disc, seed, SEA_CEILING, sea, isMoving) }
                }
            }
        }
        return null
    }

    /** The upper left [w] x [h] of a picture that is [from] wide. */
    private fun IntArray.cut(from: Int, w: Int, h: Int): IntArray =
        if (size == w * h) this else IntArray(w * h) { this[it / w * from + it % w] }

    /** A picture of [w] x [h] in the middle of a clear one. */
    private fun IntArray.centred(w: Int, h: Int, width: Int, height: Int): IntArray {
        if (w == width && h == height) return this
        val whole = IntArray(width * height)
        val left = (width - w) / 2
        val top = (height - h) / 2
        for (y in 0 until h) copyInto(whole, (top + y) * width + left, y * w, (y + 1) * w)
        return whole
    }

    private fun message(parts: WidgetParts, content: WidgetSubject.Message) = with(parts.canvas) {
        val pad = px(14f)
        val room = width - 2 * pad
        val body = WidgetText.Body
        val small = WidgetText.Small
        val step = px(17f)
        val lines = parts.wrap(content.detail, room, small).take(((height - 2 * pad) / step - 1).coerceAtLeast(0))
        var base = (height - capHeight(body) - lines.size * step) / 2 + capHeight(body)
        textCentred(content.title, width / 2, base, room, ink.primary, body, small)
        lines.forEach {
            base += step
            textCentred(it, width / 2, base, room, ink.muted, small)
        }
    }

    companion object {
        /** Tiles stand in rows, and their thin rings need a darker sky than large figures. */
        private const val TILE_CEILING = 0.42f

        /** Over the sea the sky may glow: its text is large and stands away from the sun. */
        private const val SEA_CEILING = 0.72f

        private const val SIGN_PLATE = 0xFF0B1420.toInt()

        /** On glass everything is white, as on Apple's clear widgets: the wallpaper brings the color. */
        val GlassInk = WidgetInk(
            primary = 0xFFFFFFFF.toInt(),
            secondary = 0xF0FFFFFF.toInt(),
            muted = 0xD0FFFFFF.toInt(),
            rule = 0x40FFFFFF,
            track = 0x40FFFFFF,
            isMonochrome = true
        )
    }
}
