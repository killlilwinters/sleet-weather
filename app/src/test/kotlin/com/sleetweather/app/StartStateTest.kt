package com.sleetweather.app

import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DefaultLocations
import org.junit.Assert.assertEquals
import org.junit.Test

class StartStateTest {
    private val start = StartState(listOf(DefaultLocations.losAngeles, kyiv, tokyo), emptyMap(), AppPreferences())

    @Test
    fun aNewUserHasOnePage() {
        val start = StartState(DefaultLocations.initialList(), emptyMap(), AppPreferences())
        assertEquals(0, start.pageOf(null))
        assertEquals(0, start.pageOf(tokyo.id))
    }

    @Test
    fun withoutAWidgetTheFirstPageOpens() {
        assertEquals(0, start.pageOf(null))
    }

    @Test
    fun aWidgetOpensItsCity() {
        assertEquals(2, start.pageOf(tokyo.id))
    }

    @Test
    fun aWidgetOfARemovedCityOpensTheFirstPage() {
        assertEquals(0, start.pageOf("removed"))
    }

    @Test
    fun aWidgetOfTheCityThePhoneIsInOpensMyLocation() {
        val here = DefaultLocations.losAngeles.copy(name = "Kyiv", latitude = 50.44, longitude = 30.51)
        val start = StartState(listOf(here, kyiv, tokyo), emptyMap(), AppPreferences())
        assertEquals(0, start.pageOf(kyiv.id))
        // The pages behind it have moved up
        assertEquals(1, start.pageOf(tokyo.id))
    }
}
