package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyRoomTest {
    @Test
    fun aPhonesSkyIsTheSameToTheLastBit() {
        val frame = SkyFrame().apply { discX = 0.7612345f; discY = 0.1851234f }
        SkyRoom.Whole.place(frame)
        assertEquals(0.7612345f, frame.discX, 0f)
        assertEquals(0.1851234f, frame.discY, 0f)
        assertSame(KeepClear.HEADER, SkyRoom.Whole.header)
    }

    @Test
    fun besideASidebarTheMoonStandsBesideTheText() {
        // A window of 932 dp with a sidebar of 323
        val room = SkyRoom(left = 323f / 932f, width = 609f / 932f)
        val frame = SkyFrame().apply { discX = SkyDisc.MOON_X; discY = SkyDisc.MOON_Y }
        room.place(frame)
        val radius = SkyDisc.RADIUS * 704f
        val middle = 323f + 609f / 2f
        assertTrue(frame.discX * 932f - radius > middle + 100f)
        assertTrue(room.header.left > 323f / 932f && room.header.right < 1f)
    }

    @Test
    fun aLowSunStandsAboveTheCardsOfALowWindow() {
        val room = SkyRoom(width = 385f / 466f, depth = 0.47f / 0.55f)
        val low = room.y(SkyDisc.LOW_SUN_Y) + SkyDisc.RADIUS
        assertTrue(low < 0.47f)
    }
}
