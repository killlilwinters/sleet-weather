package com.sleetweather.app.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.sleetweather.app.CitySkyline
import com.sleetweather.app.LongSkyline
import com.sleetweather.app.SkylineGrid
import com.sleetweather.app.SkylineLook
import com.sleetweather.app.SkylinePainter

/** The skyline at the foot of a wallpaper, painted once for each light. */
internal class WallpaperCity {
    private data class Key(val skyline: CitySkyline, val look: SkylineLook, val grid: SkylineGrid, val row: Int)

    private var key: Key? = null
    private var picture: Bitmap? = null
    private val to = Rect()
    private val paint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
    }

    fun prepare(content: WallpaperContent, layout: WallpaperLayout) {
        val wanted = content.skyline?.let { keyOf(it, content, layout) }
        if (wanted == key) return
        key = wanted
        picture = wanted?.run {
            Bitmap.createBitmap(SkylinePainter.paint(skyline, look, grid, row = row), grid.columns, grid.rows + grid.footing, Bitmap.Config.ARGB_8888)
        }
    }

    private fun keyOf(skyline: CitySkyline, content: WallpaperContent, layout: WallpaperLayout): Key? {
        val width = layout.columns * layout.cell
        val most = (layout.height * HIGHEST).toInt()
        val grid = SkylineGrid.fit(width, (layout.height * ROOM).toInt(), most, layout.cell, LongSkyline(gap = null, footing = 0)) ?: return null
        val top = 1f - grid.rows / layout.rows.toFloat()
        val look = SkylineLook.of(content.scene, top, 1f, layout.columns / layout.rows.toFloat())
        return Key(skyline, look, grid, layout.rows - grid.rows)
    }

    fun draw(canvas: Canvas, layout: WallpaperLayout, left: Int) {
        val picture = picture ?: return
        // The art is a whole number of cells wide, and what is left over is shared between both ends
        val start = left + (layout.columns - picture.width) / 2 * layout.cell
        val top = (layout.rows - picture.height) * layout.cell
        to.set(start, top, start + picture.width * layout.cell, top + picture.height * layout.cell)
        canvas.drawBitmap(picture, null, to, paint)
    }

    private companion object {
        /** Shares of the screen's height. Lower, and the icons at its foot would hide the city. */
        const val ROOM = 0.18f
        const val HIGHEST = 0.24f
    }
}
