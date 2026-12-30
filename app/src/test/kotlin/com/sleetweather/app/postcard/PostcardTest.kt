package com.sleetweather.app.postcard

import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.widget.PreviewOutlines
import com.sleetweather.core.data.WmoCodeMapper
import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.PostcardStyle
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import java.awt.Font
import java.io.File
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostcardTest {
    private val type = PostcardExamples.type
    private val kinds = PostcardStyle.entries.flatMap { style -> PostcardShape.entries.map { style to it } }

    private fun card(style: PostcardStyle, shape: PostcardShape, content: PostcardContent) = PostcardDesign.of(style, content, type, shape)

    private fun languages(): List<Pair<String, TestAppStrings>> =
        TestAppStrings.resDir().listFiles { dir -> File(dir, "strings.xml").isFile }.orEmpty().map { it.name }.sorted().map { folder ->
            val tag = folder.removePrefix("values").removePrefix("-").removePrefix("b+").replace('+', '-').replace("-r", "-").ifEmpty { "en" }
            folder to TestAppStrings.forFolder(folder, Locale.forLanguageTag(tag))
        }

    private fun named(name: String, snapshot: WeatherSnapshot) = snapshot.copy(location = snapshot.location.copy(name = name))

    /** All that may be written on the left, on the longest and widest cards there can be. */
    @Test
    fun wordsStayOnTheCardInEveryLanguage() {
        val names = listOf("Newcastle upon Tyne", "Llanfairpwllgwyngyllgogerychwyrn", "Комсомольськ-на-Амурі", "サンフランシスコ", "Rancho Santa Margarita")
        val cold = PostcardExamples.snapshot(PostcardExamples.losAngeles, LocalDateTime.of(2027, 1, 8, 10, 40), -12, listOf(67), listOf(2f), listOf(100))
        val problems = languages().parallelStream().flatMap { (folder, strings) ->
            // The one of its conditions that is the longest
            val codes = listOf(0, 1, 2, 3, 45, 48, 51, 55, 56, 61, 65, 66, 67, 71, 75, 77, 80, 82, 85, 86, 95, 96, 99)
            val longest = codes.map { WmoCodeMapper.map(it, true, 40f, 2f).label }.maxBy { label -> type.pixel(PostcardExample("", labelled(cold, label), strings).content().condition).width }
            kinds.flatMap { (style, shape) ->
                names.mapNotNull { name ->
                    val design = card(style, shape, PostcardExample("", named(name, labelled(cold, longest)), strings).content(is24Hour = false))
                    val empty = PostcardCanvas(design.view.width, design.view.height)
                    val card = design.paint(empty)
                    val edge = edgeOf(card, card.cells[0])
                    if (edge) null else "$folder $style $shape $name: $longest"
                }
            }.stream()
        }.toList()
        assertEquals(emptyList<String>(), problems)
    }

    private fun labelled(snapshot: WeatherSnapshot, label: String) = snapshot.copy(current = snapshot.current.copy(conditionLabel = label))

    /** Whether nothing stands in the outermost cells, which are all [paper]. */
    private fun edgeOf(card: PostcardCanvas, paper: Int): Boolean =
        (0 until card.rows).all { y -> (0 until card.columns).all { x -> (x in EDGE until card.columns - EDGE && y in EDGE until card.rows - EDGE) || card[x, y] == paper } }

    @Test
    fun hoursThatTheForecastLacksAreLeftOut() {
        for (known in listOf(1, 2, 3)) {
            val snapshot = PostcardExamples.snapshot(PostcardExamples.tokyo, LocalDateTime.of(2027, 3, 2, 9, 10), 8, listOf(2), knownHours = known)
            val content = PostcardExample("", snapshot).content()
            assertEquals(known - 1, content.hours(5).size)
            assertEquals(known, content.hoursFromNow(5).size)
            for ((style, shape) in kinds) card(style, shape, content).still()
            for (style in PostcardStyle.entries) card(style, PostcardShape.STORY, content).film().pictures(PostcardFilm.STEPS / 2)
        }
    }

    /** Two cities far from each other, with the same weather on the same day. One card tells nothing of which it is. */
    @Test
    fun aHiddenPlaceLooksLikeAnyOther() {
        for (hour in listOf(11, 22)) {
            fun hidden(place: SavedLocation, minute: Int) = PostcardExample("", PostcardExamples.snapshot(place, LocalDateTime.of(2026, 10, 9, hour, minute), 12, listOf(1, 2, 0), chances = listOf(0, 20)))
                .content(isPlaceHidden = true)
            val sydney = hidden(PostcardExamples.sydney.snapshot.location, 0)
            // With a landmark of its own, another half of the Earth and another time of the sunset
            val london = hidden(PostcardExamples.london.snapshot.location, 0)
            assertNull(sydney.name)
            assertNull(sydney.clock)
            for (ahead in listOf(0f, 0.7f, 2.5f, 4f)) assertEquals(sydney.stateAt(ahead), london.stateAt(ahead))
            for ((style, shape) in kinds) {
                assertArrayEquals("$style $shape", card(style, shape, sydney).still().cells, card(style, shape, london).still().cells)
            }
            for (style in PostcardStyle.entries) for (step in listOf(0, 20, PostcardFilm.STEPS - 1)) {
                val (a, b) = listOf(sydney, london).map { card(style, PostcardShape.WIDE, it).film().pictures(step).last() }
                assertArrayEquals("$style $step", a.cells, b.cells)
            }
            assertEquals(listOf("0", "+1", "+2"), sydney.hoursFromNow(3).map { it.label })
        }
    }

    @Test
    fun sunsetIsNotNamedWhereThePlaceIsHidden() {
        val shown = PostcardExamples.tokyoSunset.content()
        val hidden = PostcardExamples.tokyoSunset.content(isPlaceHidden = true)
        assertEquals("Sunset", shown.condition)
        assertNotEquals("Sunset", hidden.condition)
        assertEquals(hidden.condition, hidden.title)
        assertNull(hidden.subtitle)
    }

    /** Somebody may look at it over and over: nothing in a film flashes. */
    @Test
    fun aFilmChangesLittleByLittleAndClosesItsLoop() {
        val examples = with(PostcardExamples) { listOf(tokyoSunset, rio, london, losAngelesDawn) }
        val worst = examples.flatMap { example -> PostcardStyle.entries.map { example to it } }.parallelStream().map { (example, style) ->
            val film = card(style, PostcardShape.WIDE, example.content()).film()
            val light = (0 until PostcardFilm.STEPS).flatMap { film.pictures(it).map(::brightness) }
            assertEquals(PostcardFilm.COUNT, light.size)
            "${example.name} $style" to light.indices.maxOf { abs(light[it] - light[(it + 1) % light.size]) }
        }.toList()
        // A tenth of full brightness within one picture is where a flash begins, by the rules for television
        assertTrue("$worst", worst.all { it.second < MOST_AT_ONCE })
    }

    private fun brightness(card: PostcardCanvas): Double = card.cells.sumOf {
        0.2126 * (it ushr 16 and 0xFF) + 0.7152 * (it ushr 8 and 0xFF) + 0.0722 * (it and 0xFF)
    } / card.cells.size / 255

    @Test
    fun theDayOnThePostmarkIsInTheOrderOfTheLanguage() {
        assertEquals("M/d", StampCard.dayPattern(Locale.US))
        assertEquals("d.M", StampCard.dayPattern(Locale.GERMANY))
        assertEquals("d.M", StampCard.dayPattern(Locale.forLanguageTag("uk")))
        assertEquals("d/M", StampCard.dayPattern(Locale.FRANCE))
        assertEquals("M/d", StampCard.dayPattern(Locale.JAPAN))
        for ((folder, strings) in languages()) assertTrue(folder, StampCard.dayPattern(strings.locale).matches(Regex("d[./-]M|M[./-]d")))
    }

    /** Whatever else is small comes from the pixel font, all of it. */
    @Test
    fun theSmallestFontHasAllThatIsSetInIt() {
        val font = Font.createFont(Font.TRUETYPE_FONT, File(TestAppStrings.resDir(), "../../../../core/designsystem/src/main/res/font/silkscreen_regular.ttf"))
        assertEquals(emptyList<Char>(), ("0123456789:%+-./ " + ('A'..'Z').joinToString("")).filterNot(font::canDisplay).toList())
        val tiny = PostcardType(PreviewOutlines)
        assertTrue(tiny.tiny("85 %").width < tiny.pixel("85 %").width)
        assertEquals(tiny.pixel("午後").width, tiny.tiny("午後").width)
    }

    @Test
    fun theChosenCardIsMadeFirst() {
        for ((style, shape) in kinds) {
            val kind = PostcardKind(style, shape, isPlaceHidden = true)
            val order = PostcardStudio.orderFrom(kind)
            assertEquals(kind, order.first())
            assertEquals(order.size, order.toSet().size)
            // What the sender hides is not even painted
            assertTrue(order.all { it.isPlaceHidden })
        }
    }

    private companion object {
        const val EDGE = 4
        const val MOST_AT_ONCE = 0.07
    }
}
