package com.sleetweather.core.shaders.windtree

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** A year is a slope: from one day to the next, and from one place to the next, a few leaves change. */
class FoliageTest {
    /** The shares of all leaves that hang, that have turned and that are fresh, and how much of the crown they fill. */
    private fun numbers(f: Foliage) = floatArrayOf(f.leaves, f.turned * (f.leaves - f.stays), f.fresh * (f.leaves - f.stays), f.load)

    @Test
    fun noDayChangesTheWholeTree() {
        for (latitude in listOf(60f, 42f, 36f, 33f, 5f, -34f, -42f)) for (day in 1..365) {
            val a = numbers(Foliage.of(latitude, day))
            val b = numbers(Foliage.of(latitude, day % 365 + 1))
            for (i in a.indices) assertTrue("$latitude, day $day: ${a.toList()} ${b.toList()}", abs(a[i] - b[i]) < 0.045f)
        }
    }

    @Test
    fun noDegreeOfLatitudeChangesTheWholeTree() {
        for (day in 1..365 step 7) for (tenth in 250..600 step 2) {
            val a = Foliage.of(tenth / 10f, day)
            val b = Foliage.of(tenth / 10f + 0.2f, day)
            assertTrue("$day $tenth: ${a.leaves} ${b.leaves}", abs(a.leaves - b.leaves) < 0.06f)
        }
    }

    /** The same leaves stay as others go. */
    @Test
    fun leavesGoInOneOrder() {
        val wood = Wood()
        val days = LeafDays(wood, Twigs(wood, Limbs(wood), Wood.SEED))
        val places = days.falls.sorted()
        for (i in places.indices) assertEquals((i + 0.5f) / places.size, places[i], 1e-5f)
        var last = 1f
        for (day in 275..340) Foliage.of(42f, day).leaves.let { assertTrue(it <= last); last = it }
        assertEquals(0f, last, 0.001f)
    }

    @Test
    fun seasonsGoByTheHemisphere() {
        assertEquals(0f, Foliage.of(42f, 20).leaves, 0f)
        for (f in listOf(Foliage.of(42f, 200), Foliage.of(-42f, 20), Foliage.of(1f, 20), Foliage.of(1f, 300))) {
            assertEquals(1f, f.leaves, 0f)
            assertTrue(f.stays == 1f || f.turned == 0f && f.fresh == 0f)
        }
        assertTrue(Foliage.of(42f, 293).let { it.turned > 0.9f && it.leaves > 0.8f })
        assertTrue(Foliage.of(-42f, 293).let { it.fresh > 0.9f && it.leaves > 0.3f })
    }

    @Test
    fun fallenLeavesLieOnTheGrassAsTheCrownThins() {
        val days = listOf(270, 295, 310, 325).map { Foliage.of(42f, it) }
        days.zipWithNext { a, b -> assertTrue(b.lying > a.lying - 1e-6f && b.leaves < a.leaves + 1e-6f) }
        // And where few are left, few can fall
        assertTrue(days[3].loose < days[1].loose)
    }
}
