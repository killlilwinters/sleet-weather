package com.sleetweather.core.shaders.wardrobe

/** Hears what bumps: [push] is the momentum in kg m/s, [speed] how fast the two met in m/s. */
fun interface ClothesBumped {
    fun bumped(push: Float, speed: Float)
}

/**
 * The clothes of a card as its card sees them: it says how large it is, how the phone is held and how much
 * time has passed, and gets a picture with one pixel for each cell. All of it belongs to one thread, which
 * [helpers] others help to move and to paint; they end with [close]. It paints in [space], which all clothes of a
 * thread share.
 */
class Clothes internal constructor(val outfit: Outfit, helpers: Int, space: LifeSpace) {
    constructor(outfit: Outfit, helpers: Int = 0) : this(outfit, helpers, LifeSpace())

    private val crew = if (helpers > 0) Crew(helpers) else null
    internal val room = Room(outfit, crew)
    private val canvas = LifeCanvas(crew, space)
    private var perDp = 1f
    private var height = 0f
    private var column = 0f
    private var pileY = 0f

    /** How many meters a dp is, and at which dp the room begins. */
    private var perDpM = M_PER_DP
    private var topDp = 0f

    /** Nothing moves, and the last picture stays true until something wakes it. */
    val isAsleep: Boolean get() = room.isAsleep

    /** 1 when the clothes lie folded, 0 when they hang. */
    val folded: Float get() = room.folded

    /** Between what is worn now and later there is room for an arrow, at this dp. NaN if there is none. */
    val arrowDp: Float get() = (column / 2f + (room.arrowX - column / 2f) * near()) / perDpM

    /** Folded clothes are looked at from a little further away, so that the words above and below them have room of their own. */
    private fun near() = mixed(1f, FOLDED_NEAR, room.folded)

    fun onBump(listener: ClothesBumped?) {
        room.tumble.bumped = listener?.let { l -> Bumped { _, push, speed -> l.bumped(push, speed) } }
    }

    /**
     * The card in dp. [column] is the part with the clothes, one column of cards wide, [pileY] the middle of
     * the folded clothes. Whatever has changed moves them. In a column narrower than [WHOLE_DP] the same clothes
     * are seen from further away, about their pole, which stays right below the words.
     */
    fun shape(column: Float, width: Float, height: Float, pileY: Float = pileIn(column)) {
        val nearer = nearIn(column)
        perDpM = M_PER_DP / nearer
        topDp = POLE_DP * (1f - nearer)
        this.height = (height - topDp) * perDpM
        this.column = column * perDpM
        this.pileY = (pileY - topDp) * perDpM
        room.shape(this.column, width * perDpM, this.height, this.pileY, foldedAt(height, column))
    }

    /** How large the picture is: [cellsPerDp] cells to a dp, each looked at [fine] x [fine] times. */
    fun picture(columns: Int, rows: Int, cellsPerDp: Float, fine: Int) {
        canvas.size(columns, rows, fine)
        perDp = cellsPerDp
    }

    /** Lets [steps] times [STEP_S] pass, under a pull of [x], [y] and [z] g to the right, down and to the viewer. */
    fun advance(steps: Int, x: Float, y: Float, z: Float) = room.advance(steps, x, y, z)

    /** How much time has passed for them, s. */
    val seconds: Float get() = room.seconds

    internal fun liveliness() = room.liveliness()

    /** Lets them hang until they rest, for a picture that stands still, or for [most] steps. */
    fun settle(most: Int = MOST_SETTLING) {
        var n = 0
        while (!room.isAsleep && n < most) {
            room.advance(4, 0f, 1f, 0f)
            n += 4
        }
    }

    fun paint(light: RoomLight, out: IntArray) {
        see(canvas::begin)
        room.follow()
        room.draw(canvas)
        canvas.finish(LifeLight(light.red, light.green, light.blue, light.key), out)
    }

    /** The same picture from the GPU, into the upper left corner of a window of [wide] x [high] cells. False if it cannot. */
    internal fun paint(light: RoomLight, painter: GpuClothesPainter, wide: Int, high: Int): Boolean {
        painter.size(canvas.columns, canvas.rows, canvas.fine)
        see(painter::begin)
        room.followForGpu()
        room.draw(painter)
        return painter.finish(LifeLight(light.red, light.green, light.blue, light.key), wide, high)
    }

    /** From where all of it is seen. */
    private inline fun see(begin: (cellsPerMeter: Float, originColumn: Float, originRow: Float, pitch: Float, floor: Float) -> Unit) {
        val folded = room.folded
        val near = near()
        val perM = perDp / perDpM
        // From further away about the middle of the pile
        begin(perM * near, column / 2f * (1f - near) * perM, pileY * (1f - near) * perM + topDp * perDp, Room.pitchOf(folded), if (folded < 1f) Room.floorOf(height) else 1e6f)
    }

    fun close() {
        crew?.close()
    }

    companion object {
        const val STEP_S = Cloth.STEP_S

        /** The scale of the wardrobe: a card of 171 dp is 79 cm wide. */
        const val M_PER_DP = 0.0046f

        /** A column this wide shows all of them at that scale. Those of small phones and of some foldables are narrower. */
        private const val WHOLE_DP = 171f
        private const val POLE_DP = Room.ROD_Y / M_PER_DP

        private fun nearIn(column: Float) = (column / WHOLE_DP).coerceIn(0.5f, 1f)

        /** [folded] in a card so many dp high, in a [column] so wide. */
        fun foldedAt(height: Float, column: Float): Float = 1f - ramp(Room.FOLDS_BELOW, Room.HANGS_FROM, height / nearIn(column) * M_PER_DP)

        /** Where folded clothes lie on a square card, between the headline and the sentence. */
        const val PILE_DP = 90.5f

        /** The same on a card of any [column]: the sentence stands higher on a lower one, and the headline does not. */
        fun pileIn(column: Float): Float = PILE_DP - maxOf(0f, WHOLE_DP - column) / 2f

        /** How large they are there, as a share of their size on the rail. */
        internal const val FOLDED_NEAR = 0.85f
        private const val MOST_SETTLING = 1200
    }
}
