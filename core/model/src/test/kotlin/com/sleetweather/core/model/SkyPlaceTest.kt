package com.sleetweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SkyPlaceTest {
    private val evening = Instant.parse("2026-12-30T05:07:40Z").epochSecond

    @Test
    fun theSkyTurnsInStepsOfAQuarterOfAnHour() {
        val sky = SkyPlace.of(34.05223, -118.24368, evening)
        assertEquals(Instant.parse("2026-12-30T05:00:00Z").epochSecond, sky.epochSec)
        assertEquals(sky, SkyPlace.of(34.05223, -118.24368, evening + 7 * 60))
        assertNotEquals(sky, SkyPlace.of(34.05223, -118.24368, evening + 8 * 60))
        assertEquals(sky, sky.at(evening))
    }

    @Test
    fun aPositionThatIsFoundAgainHasTheSameStars() {
        assertEquals(SkyPlace.of(34.0522, -118.2437, evening), SkyPlace.of(34.0531, -118.2412, evening))
        assertNotEquals(SkyPlace.of(34.0522, -118.2437, evening), SkyPlace.of(-33.8688, 151.2093, evening))
    }

    /** Whoever is nowhere yet has the hour of their own night, and never the sky of the city that stands in. */
    @Test
    fun aPhoneThatIsNowhereGoesByItsTimeZone() {
        val here = DefaultLocations.losAngeles.copy(timezoneId = "Asia/Tokyo")
        assertTrue(!here.isLocated)
        val sky = SkyPlace.of(here, evening)
        assertEquals(135f, sky.longitude, 0.01f)
        assertEquals(40f, sky.latitude, 0f)
        assertEquals(SkyPlace.inZone("Asia/Tokyo", evening), sky)
        assertEquals("a zone nobody knows", 0f, SkyPlace.inZone("Nowhere/AtAll", evening).longitude, 0f)
    }
}
