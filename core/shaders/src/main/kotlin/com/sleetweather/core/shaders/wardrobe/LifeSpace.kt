package com.sleetweather.core.shaders.wardrobe

/**
 * The room that a [LifeCanvas] works in: twelve numbers for each sample of a picture, some 20 MB for a large
 * card. Nothing in it outlives a picture. So whatever is painted on one thread shares one of these, however many
 * pages of cities are kept ready: with one for each card, seven of them took all the memory an app may have.
 *
 * It is made when it is first needed, and given back once the last of its [users] has closed.
 */
internal class LifeSpace {
    var size = 0
        private set
    var depth = NONE
        private set
    var nx = NONE
        private set
    var ny = NONE
        private set
    var nz = NONE
        private set
    var tone = NONE
        private set
    var blurA = NONE
        private set
    var blurB = NONE
        private set
    var spareA = NONE
        private set
    var spareB = NONE
        private set
    var light = NONE
        private set
    var dye = arrayOfNulls<Dye>(0)
        private set
    var shows = IntArray(0)
        private set

    /** The cells of the picture that is being made. */
    var cells = IntArray(0)
        private set
    private var users = 0

    /** For a picture that has something quick in it. */
    val smear = Smear()

    fun fit(samples: Int) {
        if (size >= samples) return
        // The old ones go first, and a card that is pulled larger does not ask for new ones at every cell
        drop()
        val n = (samples + STEP - 1) / STEP * STEP
        depth = FloatArray(n)
        nx = FloatArray(n)
        ny = FloatArray(n)
        nz = FloatArray(n)
        tone = FloatArray(n)
        blurA = FloatArray(n)
        blurB = FloatArray(n)
        spareA = FloatArray(n)
        spareB = FloatArray(n)
        light = FloatArray(n)
        dye = arrayOfNulls(n)
        shows = IntArray(n)
        size = n
    }

    /** At least [count] cells to paint into. */
    fun cells(count: Int): IntArray {
        if (cells.size < count) cells = IntArray(count)
        return cells
    }

    fun open() {
        users++
    }

    fun close() {
        if (--users > 0) return
        users = 0
        drop()
        cells = IntArray(0)
    }

    private fun drop() {
        smear.drop()
        size = 0
        depth = NONE
        nx = NONE
        ny = NONE
        nz = NONE
        tone = NONE
        blurA = NONE
        blurB = NONE
        spareA = NONE
        spareB = NONE
        light = NONE
        dye = arrayOfNulls(0)
        shows = IntArray(0)
    }

    private companion object {
        val NONE = FloatArray(0)
        const val STEP = 1 shl 15
    }
}
