package com.sleetweather.core.shaders.wardrobe

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No two things in the wardrobe fight for the same cells while the phone leans, swerves and is shaken. Before
 * their layers had real distances the ends of the scarf alone did so in 7265 cells of these 28 seconds.
 *
 * A hard shake never ends twice alike: a hand that is stronger by a hundredth gives three times as many cells for a
 * leg, or none. So each limit is for the mean of some hands that are nearly the same.
 */
class LayeringTest {

    private fun flickers(day: String, isPair: (Set<String>) -> Boolean) =
        days.getValue(day).sumOf { seen -> seen.flickers.entries.sumOf { (pair, cells) -> if (isPair(pair.split(" | ").toSet())) cells else 0 } } / STRENGTHS.size

    @Test
    fun `the ends of a scarf lie over each other and not in each other`() {
        val cells = flickers("hard frost") { it == setOf("scarf, left end", "scarf, right end") }
        assertTrue("$cells cells", cells <= 80)
    }

    @Test
    fun `a scarf lies on the coat and out of its hood`() {
        val cells = flickers("hard frost") { pair -> pair.any { it.startsWith("scarf") } && pair.any { it.startsWith("body") || it.startsWith("collar") } }
        assertTrue("$cells cells", cells <= 240)
    }

    @Test
    fun `shoes fall onto the clothes and not into them`() {
        for (day in days.keys) {
            val cells = flickers(day) { pair -> pair.any { it.startsWith("shoe") } && pair.any { !it.startsWith("shoe") } }
            assertTrue("$day: $cells cells", cells <= 80)
        }
    }

    @Test
    fun `nobody sees the back of a leg through its front`() {
        for (day in days.keys) for (leg in listOf("pants L", "pants R")) {
            val cells = flickers(day) { it == setOf(leg, "$leg, back, inside") }
            assertTrue("$day: $cells cells of $leg", cells <= 40)
        }
    }

    /** What is left is where pieces are sewn together, and touch: some cell or two in a picture. */
    @Test
    fun `hardly anything flickers`() {
        for ((day, seen) in days) {
            val cells = seen.sumOf { it.flickers.values.sum() } / seen.sumOf { it.pictures }.toFloat()
            assertTrue("$day: %.2f cells in a picture".format(cells), cells <= 2.2f)
        }
    }

    private companion object {
        val STRENGTHS = listOf(0.99f, 1f, 1.01f)

        /** Worked out once for all of these tests. */
        val days by lazy {
            val hands = STRENGTHS.flatMap { by -> Layering.HANDS.map { Layering.Companion.Hand("${it.name} $by", it.frames) { t, to -> it.at(t, to); to[0] *= by } } }
            Layering.DAYS.entries.toList().parallelStream().map { (day, outfit) -> day to Layering.of(outfit, hands).values }.toList().toMap()
        }
    }
}
