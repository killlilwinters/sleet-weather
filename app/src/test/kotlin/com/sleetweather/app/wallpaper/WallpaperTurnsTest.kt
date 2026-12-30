package com.sleetweather.app.wallpaper

import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sky never comes before its sea, and never waits for one that will not come. */
class WallpaperTurnsTest {
    private val layout = WallpaperLayout(1080, 2400, 2.625f, 5, moves = true)
    private val city = DefaultLocations.initialList().first()

    private fun look(
        condition: WeatherCondition, elevation: Float, meters: Float? = 1.2f, isStill: Boolean = false, layout: WallpaperLayout = this.layout, id: String = city.id
    ): WallpaperLook {
        val scene = WeatherSceneState(condition = condition, solarElevationDeg = elevation, cloudCover = 0.1f, precipIntensity = 0f, windSpeed = 4f)
        val sea = meters?.let { SeaReading(it, SeaLight.of(scene, moonElevationDeg = 20f, moonLit = 0.9f)) }
        return WallpaperLook(WallpaperContent(city.copy(id = id), scene, null, sea, null, AppPreferences()), layout, isStill)
    }

    private val day = look(WeatherCondition.CLEAR_DAY, 45f)
    private val dusk = look(WeatherCondition.SUNSET, 3f)
    private val night = look(WeatherCondition.CLEAR_NIGHT, -40f)

    private class Shelf : SeaShelf {
        val stock = HashMap<Int?, SeaStock>()
        override var isFlowing = true
        override fun stockOf(look: WallpaperLook) = stock[look.key] ?: SeaStock.NONE
        operator fun set(look: WallpaperLook, there: SeaStock) {
            stock[look.key] = there
        }
    }

    private val seas = Shelf()
    private val turns = WallpaperTurns()

    /** [look] on the screen, with nothing under way. */
    private fun showing(look: WallpaperLook) {
        seas[look] = SeaStock.FILM
        turns.ask(look)
        assertTrue(turns.begin(seas))
        turns.end()
    }

    @Test
    fun `the old look stays until the whole film of the new sea is there`() {
        showing(day)
        turns.ask(dusk)
        for (there in listOf(SeaStock.NONE, SeaStock.PICTURE)) {
            seas[dusk] = there
            assertFalse(turns.begin(seas))
            assertSame(day, turns.shown)
        }
        seas[dusk] = SeaStock.FILM
        assertTrue(turns.begin(seas))
        assertSame(dusk, turns.shown)
        assertTrue(turns.isTurning)
        assertFalse("only once", turns.begin(seas))
    }

    @Test
    fun `only the newest is waited for`() {
        showing(day)
        turns.ask(dusk)
        assertFalse(turns.begin(seas))
        turns.ask(night)
        seas[dusk] = SeaStock.FILM
        assertFalse("nobody asks for that any more", turns.begin(seas))
        seas[night] = SeaStock.FILM
        assertTrue(turns.begin(seas))
        assertSame(night, turns.shown)
    }

    @Test
    fun `who changes back while waiting has never left`() {
        showing(day)
        turns.ask(dusk)
        assertFalse(turns.begin(seas))
        val again = look(WeatherCondition.CLEAR_DAY, 45f)
        turns.ask(again)
        assertFalse("nothing to see", turns.begin(seas))
        assertSame(again, turns.shown)
        assertFalse(turns.isTurning)
    }

    @Test
    fun `a change that has begun is brought to its end before the next one`() {
        showing(day)
        seas[dusk] = SeaStock.FILM
        seas[night] = SeaStock.FILM
        turns.ask(dusk)
        assertTrue(turns.begin(seas))
        turns.ask(night)
        assertFalse(turns.begin(seas))
        assertSame(dusk, turns.shown)
        turns.end()
        assertTrue(turns.begin(seas))
        assertSame(night, turns.shown)
    }

    @Test
    fun `a sea that cannot be made keeps no sky waiting`() {
        showing(day)
        turns.ask(dusk)
        seas[dusk] = SeaStock.NO_MORE
        assertTrue(turns.begin(seas))
    }

    @Test
    fun `without a sea nothing waits`() {
        val sky = look(WeatherCondition.CLEAR_DAY, 45f, meters = null)
        val rain = look(WeatherCondition.HEAVY_RAIN, 20f, meters = null)
        turns.ask(sky)
        assertTrue("the first one", turns.begin(seas))
        turns.end()
        turns.ask(rain)
        assertTrue(turns.begin(seas))
        turns.end()
        // Nor does one that leaves its sea
        showing(night)
        turns.ask(rain)
        assertTrue(turns.begin(seas))
    }

    @Test
    fun `the same sea under a sun that hardly moved does not wait`() {
        showing(day)
        val later = look(WeatherCondition.CLEAR_DAY, 45.4f)
        assertEquals(day.key, later.key)
        turns.ask(later)
        assertTrue(turns.begin(seas))
    }

    @Test
    fun `one picture is enough where nothing that moves would stand still`() {
        val stillDay = look(WeatherCondition.CLEAR_DAY, 45f, isStill = true)
        val stillDusk = look(WeatherCondition.SUNSET, 3f, isStill = true)
        showing(stillDay)
        turns.ask(stillDusk)
        assertFalse(turns.begin(seas))
        seas[dusk] = SeaStock.PICTURE
        assertTrue(turns.begin(seas))
        turns.end()

        showing(day)
        seas[dusk] = SeaStock.PICTURE
        seas.isFlowing = false
        turns.ask(dusk)
        assertTrue("the old one has no film either", turns.begin(seas))
    }

    @Test
    fun `another city or a sea in place of the sky is the user's choice, and comes with its first picture`() {
        val there = look(WeatherCondition.SUNSET, 3f, id = "another")
        showing(day)
        seas[there] = SeaStock.PICTURE
        turns.ask(there)
        assertTrue(turns.begin(seas))
        turns.end()

        showing(look(WeatherCondition.CLEAR_DAY, 45f, meters = null))
        seas.isFlowing = false
        turns.ask(dusk)
        assertTrue(turns.begin(seas))
    }

    @Test
    fun `another size of the screen has nothing to keep`() {
        val unfolded = look(WeatherCondition.SUNSET, 3f, layout = layout.copy(width = 2208, height = 1840))
        showing(day)
        assertNotEquals(day.key, unfolded.key)
        turns.ask(unfolded)
        assertTrue(turns.begin(seas))
    }

    @Test
    fun `hidden in the middle of a change it is over, and a wait goes on`() {
        showing(day)
        seas[dusk] = SeaStock.FILM
        turns.ask(dusk)
        assertTrue(turns.begin(seas))
        turns.ask(night)
        turns.end()
        assertSame(dusk, turns.shown)
        assertFalse(turns.begin(seas))
        assertSame("still to come", night, turns.wanted)
        seas[night] = SeaStock.FILM
        assertTrue(turns.begin(seas))
    }

    @Test
    fun `without a surface it begins anew with the newest`() {
        showing(day)
        turns.ask(dusk)
        assertFalse(turns.begin(seas))
        turns.forget()
        assertTrue(turns.begin(seas))
        assertSame(dusk, turns.shown)
    }
}
