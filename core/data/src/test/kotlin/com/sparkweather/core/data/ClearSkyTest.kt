package com.sparkweather.core.data

import com.sparkweather.core.model.DefaultLocations
import com.sparkweather.core.model.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ClearSkyTest {
    private fun at(time: String) = clearSky(kyiv, SunCalcService(), Instant.parse(time))

    @Test
    fun theSunIsWhereItReallyIs() {
        val noon = at("2026-06-21T10:00:00Z")
        assertEquals(WeatherCondition.CLEAR_DAY, noon.current.condition)
        assertTrue(noon.astronomy.solarElevationDeg > 60f)
        val night = at("2026-12-25T00:00:00Z")
        assertEquals(WeatherCondition.CLEAR_NIGHT, night.current.condition)
        assertTrue(night.astronomy.solarElevationDeg < -30f)
    }

    @Test
    fun itSaysThatItsFiguresAreNotReal() {
        assertFalse(at("2026-06-21T10:00:00Z").isLive)
    }

    @Test
    fun aPhoneThatIsNowhereYetHasTheHourOfItsTimeZone() {
        val inTokyo = DefaultLocations.losAngeles.copy(timezoneId = "Asia/Tokyo")
        fun at(time: String) = clearSky(inTokyo, SunCalcService(), Instant.parse(time)).current.condition
        assertEquals(WeatherCondition.CLEAR_DAY, at("2026-03-21T03:00:00Z"))
        assertEquals(WeatherCondition.CLEAR_NIGHT, at("2026-03-21T15:00:00Z"))
    }
}
