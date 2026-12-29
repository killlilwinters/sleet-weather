package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace

/**
 * The real stars in the upper [rows] of a small sky, the brightest first, for whoever draws them in a way of
 * their own as the first widgets do. The view is the one that [StarField] has in a widget.
 *
 * @param skyRows how high 266 dp are.
 * @param cellsToAStar how many cells there are to each star, on the average over the sky.
 */
class SkyPoints(place: SkyPlace, columns: Int, rows: Int, skyRows: Int, cellsToAStar: Int) {
    private val found: IntArray
    private val at: IntArray
    private val last: Int

    /** How many there are. */
    val size: Int get() = found.size

    init {
        val view = StarView.window(columns, skyRows, rows)
        last = StarField.around(view, cellsToAStar.toFloat()).toInt().coerceIn(1, StarCatalog.size)
        val sky = StarSky(place, view)
        val stars = (0 until last).filter { sky.find(it) && sky.column >= 0f && sky.column < columns && sky.row >= 0f && sky.row < rows }
        found = stars.toIntArray()
        at = IntArray(stars.size) { sky.find(found[it]); sky.row.toInt() * columns + sky.column.toInt() }
    }

    /** The cell of star [k], row by row. */
    fun cell(k: Int): Int = at[k]

    /** How star [k] stands among all that could be here: 1 for the brightest and 0 for the faintest. */
    fun rank(k: Int): Float = 1f - found[k] / last.toFloat()

    /** The color of star [k], from about -0.3 for blue to 0.6 for the sun's and 1.8 for orange. */
    fun color(k: Int): Float = StarCatalog.color[found[k]]
}
