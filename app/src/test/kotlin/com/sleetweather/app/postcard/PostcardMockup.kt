package com.sleetweather.app.postcard

import com.sleetweather.app.mixColors
import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import kotlin.math.hypot

/**
 * How a postcard is reached in the app and what is seen before it is sent: 360 x 780 dp, a cell being a dp. The
 * sizes are those of `PageFooter`, `DetailSheetShell` and `Dock`. Its glass is the one of the previews.
 */
internal object PostcardMockup {
    private const val WIDTH = 360
    private const val HEIGHT = 780
    private const val WHITE = 0xFFF6FAFF.toInt()
    private const val PALE = 0xFFDDE7F2.toInt()
    private const val MUTED = 0xFFB5C7D9.toInt()
    private const val RULE = 0x4DFFFFFF
    private const val SHEET = 0xFF1A1A1C.toInt()
    private const val CARD = 0xFF27262B.toInt()
    private const val RAISED = 0xFF3E3D43.toInt()
    private const val GREEN = 0xFF30D158.toInt()

    /** New, and not approved: a card that leaves. Every other icon is the app's. */
    private val send = listOf(
        "....................",
        ".........WW.........",
        "........WWWW........",
        ".......WWWWWW.......",
        "......WW.WW.WW......",
        ".....WW..WW..WW.....",
        ".........WW.........",
        ".........WW.........",
        "...WWWW..WW..WWWW...",
        "..WWWWW..WW..WWWWW..",
        "..WW.....WW.....WW..",
        "..WW.....WW.....WW..",
        "..WW............WW..",
        "..WW............WW..",
        "..WW............WW..",
        "..WW............WW..",
        "..WWWWWWWWWWWWWWWW..",
        "...WWWWWWWWWWWWWW...",
        "....................",
        "...................."
    )

    /** The foot of a city's page, where the cards end. The first row is new. */
    fun entry(scene: PostcardScene): PostcardCanvas {
        val screen = screen(scene, 0.78f to 0.52f)
        screen.middle("JAPAN", 37, PostcardType.large("JAPAN", 11, WidgetFace.SEMIBOLD))
        screen.middle(scene.place.name, 72, PostcardType.large(scene.place.name, 32))
        val now = "${scene.tempText} | ${scene.condition}"
        screen.middle(now, 95, PostcardType.large(now, 17))
        square(screen, Box(20, 108, 174, 204), "drop", "PRECIPITATION", "0 mm", "Today")
        square(screen, Box(186, 108, 340, 204), "visibility", "VISIBILITY", "24 km", null)
        square(screen, Box(20, 215, 174, 369), "humidity", "HUMIDITY", "48%", null, "The dew point is", "-1° right now.")
        square(screen, Box(186, 215, 340, 369), "pressure", "PRESSURE", "1018 hPa", null, "Steady.")
        frosted(screen, Box(20, 380, 340, 482))
        screen.tinyIcon("bubble", 33, 398, 0x80FFFFFF.toInt(), dot = 2)
        screen.tinyIcon("bubble_mark", 33, 398, WHITE, dot = 2)
        screen.draw(PostcardType.pixel("Report an Issue"), 82, 412, WHITE)
        screen.draw(PostcardType.pixel("Something wrong? Write"), 82, 434, PALE)
        screen.draw(PostcardType.pixel("us an email."), 82, 452, PALE)
        val rows = listOf("Send a Postcard" to send, "Arrange Cards" to null, "Open in Maps" to null)
        screen.rect(38, 500, WIDTH - 76, 1, RULE)
        rows.forEachIndexed { i, (text, icon) ->
            val top = 500 + i * 50
            screen.draw(PostcardType.pixel(text), 38, top + 31, WHITE)
            if (icon != null) screen.tinyIcon(icon, WIDTH - 58, top + 16, PALE) else screen.tinyIcon(if (i == 1) "pencil" else "open_out", WIDTH - 58, top + 16, PALE)
            screen.rect(38, top + 50, WIDTH - 76, 1, RULE)
        }
        screen.middle("credits", 677, PostcardType.pixel("Weather data by Open-Meteo"), 0xB3DDE7F2.toInt())
        for ((left, icon) in listOf(28 to "map", 156 to null, 284 to "list")) {
            screen.glass(Box(left, 712, left + 48, 760), 24f, cellDp = 1f)
            if (icon != null) screen.tinyIcon(icon, left + 14, 726, WHITE) else for (dot in 0 until 3) screen.rect(left + 13 + dot * 9, 734, 5, 5, if (dot == 1) WHITE else 0x80FFFFFF.toInt())
        }
        return screen
    }

    /** What is seen before it goes out: the card itself in full, its shape, and what is on it. */
    fun preview(behind: PostcardScene, card: PostcardCanvas, hasCity: Boolean, isMine: Boolean): PostcardCanvas {
        val screen = screen(behind, 0.78f to 0.52f)
        screen.rect(0, 0, WIDTH, HEIGHT, 0x8C000000.toInt())
        statusBar(screen, behind)
        screen.round(Box(0, 40, WIDTH, HEIGHT + 60), 34, SHEET)
        val title = PostcardType.pixel("Postcard")
        screen.draw(title, (WIDTH - title.width) / 2, 83, WHITE)
        glassOn(screen, Box(300, 55, 344, 99), "close")
        screen.blit(card.cells, card.columns, (WIDTH - card.columns) / 2, 112)
        val shapes = Box(52, 446, 308, 482)
        screen.round(shapes, 18, CARD)
        listOf("Portrait", "Story", "Wide").forEachIndexed { i, text ->
            val third = shapes.width / 3
            val box = Box(shapes.left + i * third + 3, shapes.top + 3, shapes.left + (i + 1) * third - 2, shapes.bottom - 3)
            if (i == 0) screen.lens(box)
            val line = PostcardType.pixel(text)
            screen.draw(line, (box.left + box.right - line.width) / 2, box.top + 21, if (i == 0) WHITE else MUTED)
        }
        screen.round(Box(12, 496, WIDTH - 12, 676), 20, CARD)
        switchRow(screen, 508, "Show City", if (isMine) listOf("Off for My Location until you", "turn it on.") else listOf("Its name, skyline, stars", "and time."), hasCity)
        screen.rect(26, 586, WIDTH - 52, 1, 0x1FFFFFFF)
        switchRow(screen, 598, "Animated", listOf("The next hours as a film of", "a few seconds."), false)
        val button = Box(28, 694, WIDTH - 28, 742)
        screen.round(button, 24, 0xFF2F6FB4.toInt())
        screen.lens(button, tint = 0f)
        val send = PostcardType.pixel("Send")
        screen.tinyIcon(this.send, 180 - (send.width + 28) / 2, button.top + 14, WHITE)
        screen.draw(send, 180 - (send.width + 28) / 2 + 28, button.top + 30, WHITE)
        screen.round(Box(126, 766, 234, 770), 2, 0x99FFFFFF.toInt())
        return screen
    }

    private fun screen(scene: PostcardScene, disc: Pair<Float, Float>): PostcardCanvas {
        val screen = PostcardCanvas(WIDTH, HEIGHT)
        val sky = StillSky.paint(scene.state, StillSkyView(WIDTH / 2, HEIGHT / 2, HEIGHT / 2, discX = disc.first, discY = disc.second, seed = scene.place.id.hashCode()))
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) screen.put(x, y, sky[y / 2 * (WIDTH / 2) + x / 2])
        statusBar(screen, scene)
        return screen
    }

    private fun statusBar(screen: PostcardCanvas, scene: PostcardScene) {
        screen.draw(PostcardType.large(scene.clock().replace("AM", "").replace("PM", ""), 14), 16, 19, WHITE)
        screen.round(Box(318, 9, 340, 19), 3, WHITE)
        for (bar in 0 until 4) screen.rect(296 + bar * 4, 16 - bar * 2, 3, 3 + bar * 2, WHITE)
    }

    private fun square(screen: PostcardCanvas, box: Box, icon: String, title: String, value: String, under: String?, vararg notes: String) {
        frosted(screen, box)
        screen.tinyIcon(icon, box.left + 12, box.top + 7, 0x99DDE7F2.toInt())
        screen.draw(PostcardType.pixel(title), box.left + 36, box.top + 23, 0x99DDE7F2.toInt())
        screen.draw(PostcardType.pixel(value, 2), box.left + 14, box.top + 58, WHITE)
        under?.let { screen.draw(PostcardType.pixel(it), box.left + 14, box.top + 80, WHITE) }
        notes.reversed().forEachIndexed { up, text -> screen.draw(PostcardType.pixel(text), box.left + 14, box.bottom - 15 - up * 17, WHITE) }
    }

    /** A card of the main screen: the blurred sky, a little darker and grayer, with a light edge. */
    private fun frosted(screen: PostcardCanvas, box: Box) {
        val soft = screen.softened(9)
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            if (isInside(box, 28, x, y)) screen.put(x, y, mixColors(soft[y * screen.columns + x], 0xFF3A3448.toInt(), 0.42f))
        }
        screen.lens(box, tint = 0.02f, radius = 28)
    }

    private fun switchRow(screen: PostcardCanvas, top: Int, title: String, notes: List<String>, isOn: Boolean) {
        screen.draw(PostcardType.pixel(title), 26, top + 18, WHITE)
        notes.forEachIndexed { i, note -> screen.draw(PostcardType.pixel(note), 26, top + 38 + i * 17, MUTED) }
        val track = Box(278, top + 16, 334, top + 42)
        screen.round(track, 13, if (isOn) GREEN else 0xFF50535F.toInt())
        screen.round(if (isOn) Box(track.right - 36, track.top + 1, track.right - 1, track.bottom - 1) else Box(track.left + 1, track.top + 1, track.left + 36, track.bottom - 1), 12, WHITE)
    }

    private fun glassOn(screen: PostcardCanvas, box: Box, icon: String) {
        screen.round(box, box.width / 2, RAISED)
        screen.lens(box, tint = 0f)
        screen.tinyIcon(icon, (box.left + box.right) / 2 - 10, (box.top + box.bottom) / 2 - 10, WHITE)
    }

    /** Glass over a plain ground, where it has nothing to bend: a lighter body and the glint along its top and bottom. */
    private fun PostcardCanvas.lens(box: Box, tint: Float = 0.16f, radius: Int = minOf(box.width, box.height) / 2) {
        round(box, radius, ((tint * 255).toInt() shl 24) or 0xFFFFFF)
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            if (isInside(box, radius, x, y) && (!isInside(box, radius, x, y - 1) || !isInside(box, radius, x, y + 1))) put(x, y, 0x38FFFFFF)
        }
    }

    private fun PostcardCanvas.round(box: Box, radius: Int, argb: Int) {
        for (y in box.top until box.bottom) for (x in box.left until box.right) if (isInside(box, radius, x, y)) put(x, y, argb)
    }

    private fun isInside(box: Box, radius: Int, x: Int, y: Int): Boolean {
        if (x < box.left || x >= box.right || y < box.top || y >= box.bottom) return false
        val dx = maxOf(box.left + radius - x - 0.5f, x + 0.5f - box.right + radius, 0f)
        val dy = maxOf(box.top + radius - y - 0.5f, y + 0.5f - box.bottom + radius, 0f)
        return hypot(dx, dy) <= radius
    }

    private fun PostcardCanvas.middle(text: String, baseline: Int, line: PostcardCanvas.Line, argb: Int = WHITE) {
        if (text.isNotEmpty()) draw(line, (columns - line.width) / 2, baseline, argb, 0x66000000)
    }
}
