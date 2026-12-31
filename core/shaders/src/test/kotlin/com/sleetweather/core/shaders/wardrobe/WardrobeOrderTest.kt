package com.sleetweather.core.shaders.wardrobe

import java.util.Random
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words stay free, and whatever a hand has shaken up finds its place again. */
class WardrobeOrderTest {
    private val outfits = listOf(
        Outfit(WornTop.TSHIRT, legs = WornLegs.SHORTS, hasSunHat = true, hasSunglasses = true),
        Outfit(WornTop.JACKET),
        Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true),
        Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true)
    ) + WardrobeTest.MORE
    private val light = RoomLight(1f, 1f, 1f, 1f)

    /** All at the same time: every one has a wardrobe of its own. */
    private fun each(outfits: List<Outfit>, look: (Outfit) -> Unit) = outfits.parallelStream().forEach(look)

    /** A hard shake of a phone that lies nearly flat or is held upright, another one for each [seed]. */
    private fun shake(seed: Int, isFlat: Boolean, advance: (Float, Float, Float) -> Unit) {
        val chance = Random(seed * 77L + 5)
        val fx = 2.6f + 1.6f * chance.nextFloat()
        val fy = 2.2f + 2f * chance.nextFloat()
        val fz = 1.5f + 2f * chance.nextFloat()
        val begins = chance.nextFloat() * 6f
        val frames = 90 + chance.nextInt(80)
        for (f in 0 until frames) {
            val t = f / 60f * 2f * PI.toFloat()
            val hard = min(1f, min(f, frames - f) / 8f)
            advance(
                2.6f * hard * sin(t * fx + begins), (if (isFlat) LITTLE else 1f) + 2.4f * hard * sin(t * fy), (if (isFlat) -0.99f else 0f) + 1.4f * hard * sin(t * fz + begins)
            )
        }
    }

    /** Small phones and some foldables have squares of 151 dp. There the same clothes are seen from further away. */
    @Test
    fun aNarrowColumnShowsAllOfThemBelowTheWords() {
        fun picture(outfit: Outfit, column: Float, high: Float): Pair<Int, List<Int>> {
            val columns = (column * CELLS).toInt()
            val rows = (high * CELLS).toInt()
            val cells = IntArray(columns * rows)
            Clothes(outfit).run { shape(column, column, high); settle(); picture(columns, rows, CELLS, 2); paint(light, cells) }
            val seen = cells.indices.filter { cells[it] ushr 24 == 0xFF }
            // From where on something is seen, and how far from the left and the right edge
            return seen.first() / columns to listOf(seen.minOf { it % columns }, columns - 1 - seen.maxOf { it % columns })
        }
        each(outfits) { outfit -> for (isTall in listOf(true, false)) {
            val (top, sides) = picture(outfit, WIDE, if (isTall) HIGH else WIDE)
            for (column in listOf(151f, 160f)) {
                val (narrowTop, narrowSides) = picture(outfit, column, if (isTall) 2 * column + 10f else column)
                if (isTall) assertTrue("${outfit.top} begins at $narrowTop, else at $top", kotlin.math.abs(narrowTop - top) <= 1)
                for (i in 0..1) assertTrue("${outfit.top} is $narrowSides from the edges of $column, else $sides", narrowSides[i] >= sides[i] - 2)
            }
        } }
    }

    @Test
    fun nothingGetsIntoTheWordsAboveThePole() {
        val columns = ceil(WIDE * CELLS).toInt()
        val rows = ceil(HIGH * CELLS).toInt()
        val cells = IntArray(columns * rows)
        each(outfits) { outfit -> for (seed in 0..1) {
            val clothes = Clothes(outfit)
            clothes.shape(WIDE, WIDE, HIGH)
            clothes.settle()
            clothes.picture(columns, rows, CELLS, 2)
            var n = 0
            fun look() {
                clothes.paint(light, cells)
                for (i in 0 until (WORDS_END * CELLS).toInt() * columns) assertTrue("${outfit.top} at ${i / columns / CELLS} dp", cells[i] ushr 24 < 0xFF)
            }
            shake(seed, isFlat = seed == 0) { x, y, z ->
                clothes.advance(2, x, y, z)
                if (n++ % 5 == 0) look()
            }
            var frames = 0
            while (!clothes.isAsleep && frames < MOST_FRAMES) { clothes.advance(2, 0.03f, LITTLE, -0.99f); frames++ }
            assertTrue("${outfit.top} $seed: asleep on a table, ${clothes.liveliness()}", clothes.isAsleep)
            look()
        } }
    }

    @Test
    fun heldUprightAgainAllOfItIsInOrder() {
        each(outfits) { outfit -> for (seed in 0..3) {
            val room = Room(outfit)
            room.shape(WIDE * Clothes.M_PER_DP, WIDE * Clothes.M_PER_DP, HIGH * Clothes.M_PER_DP, Clothes.PILE_DP * Clothes.M_PER_DP)
            shake(seed, isFlat = seed % 2 == 0) { x, y, z -> room.advance(2, x, y, z) }
            repeat(600) { room.advance(2, 0f, 1f, 0f) }
            assertTrue(room.isAsleep)
            for (thing in room.tumble.things) {
                if (thing.hold != null) {
                    assertTrue("${outfit.top}: it hangs", thing.y - thing.pegY > 0.9f * thing.reach)
                    assertTrue("${outfit.top}: it faces the viewer, ${thing.turn[8]}", thing.turn[8] > 0.8f)
                } else assertTrue("${outfit.top}: a shoe is not on its head, ${thing.turn[4]}", thing.turn[4] > -0.2f)
            }
        } }
    }

    @Test
    fun aShoeOnItsHeadOrItsSideStandsUp() {
        for (from in listOf(Shoes.turned(0f, PI.toFloat()), Shoes.turned(0f, PI.toFloat() * 0.9f), Shoes.turned(0.3f, PI.toFloat() / 2f))) for (shoe in listOf(Shoes.looseSneaker(1), Shoes.looseBoot(1, true), Shoes.looseSandal(1))) {
            shoe.place(0.4f, 0.8f, 0.2f, from)
            val tumble = Tumble(listOf(shoe))
            repeat(600) { tumble.step() }
            assertTrue("${shoe.turn[4]}", shoe.turn[4] > 0.9f)
        }
    }

    @Test
    fun theGlassesHangDownFromTheCollar() {
        val top = Top3D(Cuts.TSHIRT, TShirtLook, 2)
        top.hang(0f, 0f, 0f)
        val glasses = Glasses(top)
        var leastDown = 1f
        fun step(n: Int, x: Float, y: Float, z: Float) = repeat(n) {
            top.cloth.pullX = x * Room.G
            top.cloth.pullY = y * Room.G
            top.cloth.pullZ = z * Room.G
            top.cloth.step()
            glasses.step(0f)
            leastDown = min(leastDown, glasses.down())
        }
        step(240, 0f, 1f, 0f)
        assertTrue("Straight down: ${glasses.down()}", glasses.down() > 0.97f)
        var swung = 1f
        step(40, 0.6f, 0.8f, 0f)
        swung = min(swung, glasses.down())
        assertTrue("They swing: $swung", swung < 0.995f)
        for (seed in 0..3) shake(seed, seed % 2 == 0) { x, y, z -> step(2, x, y, z) }
        step(240, 0f, -1f, 0f)
        assertTrue("Never turned up: $leastDown", leastDown > 0.2f)
        step(480, 0f, 1f, 0f)
        assertTrue("Straight down again: ${glasses.down()}", glasses.down() > 0.97f)
        assertTrue("They come to rest with the shirt: ${glasses.speed}", glasses.speed < 0.3f)
    }

    @Test
    fun aPileLeavesTheWordsTheirRoom() {
        val columns = ceil(WIDE * CELLS).toInt()
        val cells = IntArray(columns * columns)
        for (outfit in outfits + outfits.map { it.copy(legs = WornLegs.PANTS, hasScarf = false, hasSunHat = false) } + Outfit(WornTop.SWEATER) + Outfit(WornTop.JACKET, later = WornTop.TSHIRT)) {
            val clothes = Clothes(outfit)
            clothes.shape(WIDE, WIDE, WIDE)
            clothes.settle()
            clothes.picture(columns, columns, CELLS, 2)
            clothes.paint(light, cells)
            val rows = (0 until columns).filter { r -> (0 until columns).any { cells[r * columns + it] != 0 } }
            assertTrue("${outfit.top} begins at ${rows.first() / CELLS}", rows.first() / CELLS > HEADLINE_ENDS)
            val things = rows.last { r -> (0 until columns).any { cells[r * columns + it] ushr 24 == 0xFF } }
            assertTrue("${outfit.top} ends at ${(things + 1) / CELLS}", (things + 1) / CELLS < SENTENCE_BEGINS)
            // With six things the first lies so high that its shadow gets a cell further than that
            assertTrue("The shadow of ${outfit.top} ends at ${(rows.last() + 1) / CELLS}", (rows.last() + 1) / CELLS < SENTENCE_BEGINS + 2f)
        }
    }

    @Test
    fun helpersChangeNothing() {
        val columns = ceil(WIDE * CELLS).toInt()
        val rows = ceil(HIGH * CELLS).toInt()
        val outfit = outfits[3]
        val pictures = listOf(0, 2).map { helpers ->
            val clothes = Clothes(outfit, helpers)
            clothes.shape(WIDE, WIDE, HIGH)
            clothes.picture(columns, rows, CELLS, 2)
            val all = IntArray(columns * rows * 20)
            val cells = IntArray(columns * rows)
            repeat(20) {
                clothes.advance(3, 0.5f * sin(it * 0.5f), 0.9f, 0f)
                clothes.paint(light, cells)
                cells.copyInto(all, it * cells.size)
            }
            clothes.close()
            all
        }
        assertArrayEquals(pictures[0], pictures[1])
        assertEquals(20 * columns * rows, max(pictures[0].size, pictures[1].size))
    }

    private companion object {
        const val WIDE = 171.35f
        const val HIGH = 352.7f

        /** Cells to a dp at the usual Pixel Size of a phone 1080 pixels wide. */
        const val CELLS = 2.75f / 5f

        /** By then all of it sleeps, whatever still trembles: 10 s of a phone with 60 frames a second. */
        const val MOST_FRAMES = 600

        /** How much of the pull is left along the screen of a phone on a table that is not quite level. */
        const val LITTLE = 0.13f

        /** Where words are on the card, dp: the lower line of the sentence over the pole, the headline and the sentence below a pile. */
        const val WORDS_END = 100f
        const val HEADLINE_ENDS = 58.5f
        const val SENTENCE_BEGINS = 128f
    }
}
