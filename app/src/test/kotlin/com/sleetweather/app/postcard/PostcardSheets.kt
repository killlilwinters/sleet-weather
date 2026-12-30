package com.sleetweather.app.postcard

import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.roundToInt

/** Sheets that lay the pictures side by side, with words for whoever looks at them. Only the words are smooth. */
internal class PostcardSheet(val width: Int, height: Int, ground: Int = 0x15181E) {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val pen: Graphics2D = image.createGraphics().apply {
        color = Color(ground)
        fillRect(0, 0, width, height)
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
    }

    fun card(card: PostcardCanvas, scale: Int, left: Int, top: Int) {
        pen.drawImage(card.enlarged(scale), left, top, null)
    }

    /** Writes [text] below [top], no wider than [room], and returns where the next line would begin. */
    fun text(text: String, left: Int, top: Int, size: Float, argb: Int = 0xC3CBD8, room: Int = Int.MAX_VALUE): Int {
        pen.font = PostcardType.inter.deriveFont(Font.PLAIN, size)
        pen.color = Color(argb)
        val step = (size * 1.36f).roundToInt()
        var y = top
        for (paragraph in text.split('\n')) {
            var line = ""
            for (word in paragraph.split(' ')) {
                val longer = if (line.isEmpty()) word else "$line $word"
                if (pen.fontMetrics.stringWidth(longer) > room && line.isNotEmpty()) {
                    y += step
                    pen.drawString(line, left, y)
                    line = word
                } else {
                    line = longer
                }
            }
            y += step
            pen.drawString(line, left, y)
        }
        return y
    }

    fun heading(text: String, left: Int, top: Int, dot: Int = 3) {
        val line = PostcardType.pixel(text)
        pen.color = Color(0xF6FAFF)
        line.cells(0, 14) { x, y -> pen.fillRect(left + x * dot, top + y * dot, dot, dot) }
    }

    companion object {
        /** What a messenger makes of a picture: a JPEG of middling quality, and what the phone shows of it at [width] px. */
        fun sent(card: PostcardCanvas, scale: Int, width: Int, quality: Float = 0.7f): BufferedImage {
            val bytes = ByteArrayOutputStream()
            val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
            writer.output = ImageIO.createImageOutputStream(bytes)
            writer.write(null, IIOImage(card.enlarged(scale), null, null), writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality
            })
            writer.dispose()
            val jpeg = ImageIO.read(ByteArrayInputStream(bytes.toByteArray()))
            val height = width * card.rows / card.columns
            val shown = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            shown.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                drawImage(jpeg, 0, 0, width, height, null)
                dispose()
            }
            return shown
        }

        /** Two chats at 3 px to a dp, each card as large as messengers show pictures. */
        fun chat(first: PostcardCanvas, second: PostcardCanvas, answer: String): PostcardSheet {
            val sheet = PostcardSheet(1080, 1830, 0x0E1621)
            with(sheet.pen) {
                fun bubble(left: Int, top: Int, width: Int, height: Int, argb: Int) {
                    color = Color(argb)
                    fill(RoundRectangle2D.Float(left + 0f, top + 0f, width + 0f, height + 0f, 54f, 54f))
                }
                fun picture(card: PostcardCanvas, left: Int, top: Int, width: Int, argb: Int) {
                    val shown = sent(card, 4, width)
                    bubble(left - 9, top - 9, width + 18, shown.height + 18, argb)
                    clip = RoundRectangle2D.Float(left + 0f, top + 0f, width + 0f, shown.height + 0f, 42f, 42f)
                    drawImage(shown, left, top, null)
                    clip = null
                }
                picture(first, 1080 - 780 - 45, 60, 780, 0x2B5278)
                bubble(36, 1080, 470, 114, 0x182533)
                sheet.text(answer, 78, 1090, 45f, 0xF6FAFF)
                picture(second, 45, 1240, 780, 0x182533)
            }
            return sheet
        }
    }
}

/** The one picture that says all of it. */
internal object PostcardOverview {
    private const val EDGE = 72
    private const val WIDTH = 3288

    fun paint(): PostcardSheet = with(PostcardScenes) {
        val sheet = PostcardSheet(WIDTH, 7530)
        sheet.heading("Sleet Weather: postcards of a city's weather", EDGE, 60, 4)
        sheet.text("Recommended: A. A printed card with the living picture of the city, and the next four hours as a strip of stamps in its corner. All of it is drawn by the app's own painters. The weather is made up.", EDGE, 124, 32f, room = 3140)

        // Three directions, each where it is at its best
        var top = 270
        sheet.heading("1  Three directions", EDGE, top)
        top += 72
        val cards = listOf(StampCard.paint(paris, Shape.PORTRAIT), GlassPoster.paint(sydney, Shape.PORTRAIT))
        cards.forEachIndexed { i, card -> sheet.card(card, 3, EDGE + i * 832, top) }
        sheet.card(HoursPanorama.paint(tokyoEvening, Shape.LANDSCAPE, 5), 4, EDGE + 2 * 832, top)
        val under = top + 960 + 6
        sheet.text("A  Card and stamps  (recommended)", EDGE, under, 34f, 0xF6FAFF)
        sheet.text("Picture first, facts on the paper. The stamps carry the hours, the postmark the moment. Works in every weather and says at once that it was sent.", EDGE, under + 50, 28f, room = 760)
        sheet.text("B  Glass poster", EDGE + 832, under, 34f, 0xF6FAFF)
        sheet.text("Closest to the app, and readable from afar. But the large figure competes with the city, and it looks like a screenshot.", EDGE + 832, under + 50, 28f, room = 760)
        val right = EDGE + 2 * 832
        sheet.text("C  Panorama of the hours", right, top + 832 + 6, 34f, 0xF6FAFF)
        sheet.text("From left to right the sky itself is the forecast: 15:00 at the left, 19:00 at the right. The most original one, and lovely when the light or the weather changes. When nothing changes it is only a wide picture. A good second one, later.", right, top + 832 + 56, 28f, room = 1240)

        // The shapes
        top = under + 270
        sheet.heading("2  A in the shapes people share", EDGE, top)
        top += 72
        sheet.card(StampCard.paint(tokyo, Shape.PORTRAIT), 3, EDGE, top)
        sheet.card(StampCard.paint(tokyo, Shape.STORY), 3, EDGE + 840, top)
        sheet.card(StampCard.paint(tokyo, Shape.LANDSCAPE), 4, EDGE + 1452, top)
        sheet.text("4:5 for chats, 1024 x 1280 px. 9:16 for stories, 1080 x 1920 px, clear of what apps lay over the top and bottom. 3:2 wide, 1248 x 832 px. A cell is always a whole number of pixels.", EDGE + 1452, top + 836, 28f, room = 1500)

        // Weather, places and languages
        top += 960 + 70
        sheet.heading("3  Weather, long names and languages", EDGE, top)
        top += 72
        val scenes = listOf(newYork, losAngeles, sydney, rio, sanFrancisco, newcastle, kyoto, toronto, parisShort, hidden)
        val notes = listOf("Snow", "Clear night: the real stars of that hour", "Day", "Thunderstorm", "Fog", "A long name", "Japanese", "Ukrainian", "The forecast has two more hours: two stamps", "Place hidden: no name, landmark, stars or time")
        scenes.forEachIndexed { i, scene ->
            val x = EDGE + i % 5 * 632
            val y = top + i / 5 * 720
            sheet.card(StampCard.paint(scene, Shape.PORTRAIT), 2, x, y)
            sheet.text(notes[i], x, y + 642, 25f)
        }

        // In the app, and moving
        top += 2 * 720 + 40
        sheet.heading("4  In the app, and in a chat after a messenger has squeezed it", EDGE, top)
        top += 72
        listOf(
            PostcardMockup.entry(tokyo),
            PostcardMockup.preview(tokyo, StampCard.paint(tokyo, Shape.PORTRAIT), hasCity = true, isMine = false),
            PostcardMockup.preview(losAngeles, StampCard.paint(hidden, Shape.PORTRAIT), hasCity = false, isMine = true)
        ).forEachIndexed { i, screen -> sheet.card(screen, 2, EDGE + i * 752, top) }
        val chat = PostcardSheet.chat(StampCard.paint(newYork, Shape.PORTRAIT), StampCard.paint(sydney, Shape.LANDSCAPE), "Wow! And here:").image
        sheet.pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        sheet.pen.drawImage(chat, EDGE + 3 * 752, top, 888, 888 * chat.height / chat.width, null)
        listOf("The way in: a new row at the foot of a city's page.", "The preview shows exactly what will be sent.", "My Location: the place is left out until the sender turns it on.").forEachIndexed { i, text ->
            sheet.text(text, EDGE + i * 752, top + 1566, 28f, room = 720)
        }

        top += 1560 + 170
        sheet.heading("5  Moving: the picture runs through the hours of the stamps", EDGE, top)
        top += 72
        for ((row, film) in listOf(tokyoFilm(), londonFilm()).withIndex()) {
            listOf(0, 24, 40, 58, 78).forEachIndexed { i, frame -> sheet.card(film.frame(frame), 2, EDGE + i * 632, top + row * 680) }
        }
        sheet.text("Eight seconds, then from the start. The words stay those of now, and a stamp lights up as its hour comes.", EDGE, top + 1324, 28f)
        sheet
    }

    fun tokyoFilm() = PostcardFilm(PostcardScenes.tokyo, Shape.PORTRAIT, listOf(0f, 0.7f, 1.5f, 3.9f))
    fun londonFilm() = PostcardFilm(PostcardScenes.london, Shape.PORTRAIT, listOf(0f, 1f, 2f, 3f, 3.9f))
}
