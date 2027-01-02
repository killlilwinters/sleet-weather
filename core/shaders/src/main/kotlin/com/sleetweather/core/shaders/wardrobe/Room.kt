package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The wardrobe of a card, from the clothes folded in a pile and seen from above to the clothes on their
 * hangers and the shoes on the floor. It is one and the same thing: how high the card is says how far they
 * are folded, and its sides are the walls. Meters, with 0, 0 in the upper left corner of the card, z = 0 at
 * the back wall and [DEEP] at the glass.
 *
 * One thread at a time. Nothing is allocated once it is made.
 */
internal class Room(val outfit: Outfit, private val crew: Crew? = null) {
    private val garments = ArrayList<Garment>()
    private val stiffs = ArrayList<Stiff>()
    private val pile = ArrayList<Piece>()
    private val shoes = ArrayList<Stiff>()
    var glasses: Glasses? = null
        private set

    /** What hangs in front of the other clothes. */
    private var worn: Top3D? = null
    private val sheets = ArrayList<() -> Unit>()
    private val follows = ArrayList<() -> Unit>()
    val tumble: Tumble
    private var rod: Solid? = null
    private var rodRight = 0f

    /** How far the clothes are folded, 0 hanging to 1. */
    var folded = -1f
        private set

    /** The middle of the arrow between what is worn now and later, m, or NaN. */
    var arrowX = Float.NaN
        private set
    var isAsleep = false
        private set
    var seconds = 0f
        private set
    private var quietFor = 0f

    /** How long nobody has moved the phone or the card. */
    private var alone = 0
    private val aloneFor get() = alone * Cloth.STEP_S
    private var column = 0f
    private var width = 0f
    private var height = 0f
    private var lastX = 0f
    private var lastY = 1f
    private var lastZ = 0f
    val cloths: List<Cloth> get() = garments.map { it.cloth }

    /** Nothing that reaches up to the ankle. */
    private val isLow = outfit.shoes == WornShoes.SNEAKERS || outfit.shoes == WornShoes.SANDALS

    init {
        // Either way there are two tops on the pole, with an arrow between them only where one comes after the other
        val second = outfit.later ?: outfit.under
        val hasSecond = second != null
        val hasUnder = hasSecond && outfit.later == null
        val main = outfit.top?.let { garment(it, if (outfit.later != null) TOP_X - 0.030f else if (hasSecond) TOP_X - UNDER_ASIDE else if (outfit.hasSunHat) TOP_X + 0.045f else TOP_X, outfit.hasScarf, if (hasUnder) HANG_Z + UNDER_DEEP / 2 else HANG_Z, if (hasUnder) BETWEEN + UNDER_DEEP else if (outfit.top == WornTop.TANK_TOP) BETWEEN + APART else BETWEEN, FRONT) }
        main?.let { pile += it }
        if (second != null) pile += garment(second, if (hasUnder) UNDER_X else LATER_X, false, if (hasUnder) PANTS_Z + UNDER_DEEP else PANTS_Z, if (hasUnder) UNDER_DEEP else 0f, (if (hasUnder) UNDER_DEEP else 0f) + BETWEEN + 0.01f)
        // Behind what is worn together hang the pants. What comes later leaves no room for them
        if (outfit.top != null && (second == null || hasUnder)) {
            val cut = when (outfit.legs) {
                WornLegs.SHORTS -> Pants3D.SHORTS
                WornLegs.PANTS -> Pants3D.CHINOS
                WornLegs.WARM_PANTS -> Pants3D.PADDED
            }
            // Shorts on longer clips, or they would hide behind the shirt
            val pants = Pants3D(cut, FINER, if (outfit.legs == WornLegs.SHORTS) 0.36f else 0.125f)
            pile += Garment(
                pants.cloth, Folding.pants(cut, PANTS_HIGH), PANTS_HIGH, 0.255f, if (hasUnder) TOP_X - UNDER_ASIDE else TOP_X, ROD_Y, if (hasUnder) UNDER_DEEP / 2 else PANTS_Z, pants.hanger.hook, 0.1275f, 0f, pants.follows,
                { on, hanger -> on.share = hanger; if (hanger > 0f) pants.drawHanger(on); on.share = 1f; pants.draw(on, withHanger = false) }
            ).also { add(it, 0f, if (hasUnder) UNDER_DEEP else BETWEEN + 0.01f) }
        }
        dress()
        tumble = Tumble(stiffs.map { it.body })
        tumble.back = SHOES_BACK
        tumble.front = DEEP
        tumble.beforeClothes = FRONT
        for (g in garments) {
            sheets += g.follows.sheets
            follows += g.follows.rest
        }
        for (s in stiffs) follows += s.body::follow
        glasses?.let { follows += it::follow }
    }

    private fun garment(what: WornTop, x: Float, hasScarf: Boolean, z: Float, back: Float, front: Float): Garment {
        val (cut, look) = when (what) {
            WornTop.TANK_TOP -> Cuts.TANK_TOP to TankTopLook
            WornTop.TSHIRT -> Cuts.TSHIRT to TShirtLook
            WornTop.LONG_SLEEVES -> Cuts.LONG_SLEEVES to LongSleevesLook
            WornTop.HOODIE -> Cuts.HOODIE to HoodieLook
            WornTop.LIGHT_JACKET -> Cuts.LIGHT_JACKET to LightJacketLook
            WornTop.PARKA -> Cuts.PARKA to ParkaLook
            WornTop.SWEATER -> Cuts.SWEATER to SweaterLook
            WornTop.JACKET -> Cuts.JACKET to JacketLook
            WornTop.RAIN_JACKET -> Cuts.RAIN to RainLook
            WornTop.COAT -> Cuts.COAT to CoatLook
        }
        // A hood or a collar lies above the fold: together they are as high as everything else in the pile
        val collar = when (what) {
            WornTop.TANK_TOP -> 0.004f
            WornTop.TSHIRT, WornTop.LONG_SLEEVES -> 0.008f
            WornTop.LIGHT_JACKET -> 0.020f
            WornTop.SWEATER -> 0.014f
            WornTop.JACKET -> 0.024f
            WornTop.RAIN_JACKET, WornTop.HOODIE -> 0.050f
            WornTop.COAT, WornTop.PARKA -> 0.055f
        }
        // And a thick one shows its edge below
        val edge = when (what) {
            WornTop.TANK_TOP, WornTop.TSHIRT, WornTop.LONG_SLEEVES -> 0.004f
            WornTop.RAIN_JACKET, WornTop.LIGHT_JACKET, WornTop.HOODIE -> 0.018f
            WornTop.JACKET, WornTop.SWEATER -> 0.028f
            WornTop.COAT, WornTop.PARKA -> 0.064f
        }
        val high = PILE_HIGH - collar - edge
        val top = Top3D(cut, look, if (what == WornTop.COAT) FINER_QUILT else FINER, hasScarf)
        // The second one's parts have names of their own
        if (worn == null) worn = top else for (sheet in top.sheets) sheet.mesh.name = "second " + sheet.mesh.name
        if ((what == WornTop.TSHIRT || what == WornTop.TANK_TOP) && outfit.hasSunglasses && outfit.top == what) {
            glasses = Glasses(top)
        }
        val made = Garment(
            top.cloth, Folding.top(cut, FOLDED_HALF, high), high + edge - collar, 2f * FOLDED_HALF, x, ROD_Y, z, top.hanger.hook, 0f, back, top.follows,
            { on, hanger -> on.share = hanger; if (hanger > 0f) top.drawHanger(on); on.share = 1f; top.draw(on, withHanger = false) }
        )
        add(made, back, front)
        return made
    }

    private fun add(garment: Garment, back: Float, front: Float) {
        garment.cloth.back = back
        garment.cloth.front = front
        garment.cloth.bottom = 10f
        garments += garment
    }

    /** Shoes on the floor, and what hangs beside the clothes. */
    private fun dress() {
        if (outfit.top == null) return
        val flat = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        val isPair = outfit.later == null
        val fromAbove = Shoes.turned(-PI.toFloat() / 2f, 0f, -1.35f)
        val onSide = Shoes.times(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), Shoes.turned(0.12f, 0.06f, 0f))
        fun hang(body: Loose, x: Float, wide: Float, lying: FloatArray, up: Float, isInPile: Boolean, low: Float = 0f) {
            body.pegX = x
            body.pegY = ROD_Y
            body.pegZ = SIDE_Z
            val hold = body.hold!!
            stiffs += Stiff(body, wide, lying, up).also {
                it.low = low
                it.stand(x - hold[0], ROD_Y - hold[1], SIDE_Z - hold[2], flat)
                if (isInPile) pile += it
            }
        }
        val left = ArrayList<(Float) -> Unit>()
        val right = ArrayList<(Float) -> Unit>()
        if (outfit.hasSunHat) left += { x -> hang(Extras.hanging("hat", Extras.sunHat(), 0.10f, floatArrayOf(0f, Extras.SUN_HAT_Y, 0.02f), floatArrayOf(0.32f, 0.32f, 0.10f), floatArrayOf(-0.12f, Extras.SUN_HAT_Y, 0.02f, 0.03f, 0.12f, Extras.SUN_HAT_Y, 0.02f, 0.03f, 0f, 0.245f, 0.02f, 0.03f), floatArrayOf(0f, Extras.SUN_HAT_Y, 0.02f, 0.13f), 0f), x + 0.115f, 0.300f, flat, 0.02f, true) }
        if (outfit.hasWarmHat) left += { x -> hang(Extras.hanging("hat", Extras.warmHat(), 0.12f, floatArrayOf(0f, 0.15f, 0f), floatArrayOf(0.20f, 0.20f, 0.16f), floatArrayOf(-0.055f, 0.19f, 0f, 0.05f, 0.055f, 0.19f, 0f, 0.05f), floatArrayOf(-0.084f, 0.225f, 0f, 0.025f, 0.084f, 0.225f, 0f, 0.025f, 0f, 0.225f, -0.062f, 0.025f, 0f, 0.225f, 0.062f, 0.025f, 0f, 0.03f, 0f, 0.032f), 0f), x, 0.205f, Shoes.turned(0f, 0.10f), 0.07f, true) }
        if (outfit.hasUmbrella) right += { x -> hang(Extras.umbrella(), x, 0.160f, Shoes.turned(0f, 0.55f), 0.05f, true, low = 0.036f) }
        if (outfit.hasGloves) right += { x -> hang(Extras.hanging("gloves", Extras.gloves(), 0.10f, floatArrayOf(0f, 0.15f, 0f), floatArrayOf(0.17f, 0.20f, 0.05f), floatArrayOf(-0.045f, 0.18f, 0f, 0.035f, 0.045f, 0.18f, 0f, 0.035f), floatArrayOf(-0.125f, 0.165f, 0f, 0.022f, 0.105f, 0.165f, 0f, 0.022f, 0f, 0.225f, 0f, 0.025f), 0f), x, 0.170f, flat, 0.05f, true) }
        if (isPair && !outfit.hasSunHat && !outfit.hasWarmHat && outfit.shoes == WornShoes.SNEAKERS) left += { x -> hang(Extras.hanging("socks", Extras.socksOnClip(), 0.07f, floatArrayOf(0.02f, 0.16f, 0f), floatArrayOf(0.15f, 0.24f, 0.04f), floatArrayOf(0f, 0.10f, 0f, 0.03f, 0.05f, 0.22f, 0f, 0.03f), floatArrayOf(-0.025f, 0.08f, 0f, 0.022f, 0.125f, 0.235f, 0f, 0.025f), 0f), x, 0.140f, flat, 0f, false) }
        left.forEachIndexed { i, put -> put(LEFT_X + 0.13f * i) }
        right.forEachIndexed { i, put -> put((if (outfit.hasUmbrella) RIGHT_X else RIGHT_X - 0.025f) - 0.12f * i) }

        val isBoot = !isLow
        for (side in intArrayOf(-1, 1)) {
            val shoe = when (outfit.shoes) {
                WornShoes.SANDALS -> Shoes.looseSandal(side)
                WornShoes.SNEAKERS -> Shoes.looseSneaker(side)
                else -> Shoes.looseBoot(side, outfit.shoes == WornShoes.SNOW_BOOTS)
            }
            stiffs += Stiff(shoe, if (isBoot) 0.27f else 0.115f, if (isBoot) onSide else fromAbove, if (isBoot) 0.05f else 0.03f).also {
                if (!isBoot) it.low = -0.008f
                // Not quite straight, as somebody puts them down
                it.stand(if (side < 0) 0.235f else 0.555f, 0f, if (side < 0) 0.27f else 0.24f, Shoes.turned(if (side < 0) 0.30f else 0.16f, 0f))
                shoes += it
            }
        }
        // There is room for them in the pile only without much else
        if (isPair && pile.size < 3) if (isBoot) pile.add(1, shoes[1]) else pile += shoes
    }

    /**
     * The inside of the card. [column] is how wide the part with the clothes is, which stays the same when the
     * card gets wider; the floor goes on to [width]. [now] is how far the clothes are folded in it.
     */
    fun shape(column: Float, width: Float, height: Float, pileY: Float, now: Float = 1f - ramp(FOLDS_BELOW, HANGS_FROM, height)) {
        if (column == this.column && width == this.width && height == this.height) return
        val isFirst = folded < 0f
        this.height = height
        this.width = width
        wake()
        if (column != this.column) {
            this.column = column
            lay(column, pileY)
        }
        tumble.bottom = floorOf(height)
        tumble.left = CORNER
        tumble.right = width - CORNER
        tumble.besideWords = column - CORNER
        for (g in garments) g.cloth.right = column + 0.02f
        for (g in garments) g.cloth.left = 0f
        // A shelf lies above the pole: whatever is thrown up in a shake stays out of the words. A pile lies higher and has none
        tumble.top = SHELF
        for (g in garments) g.cloth.top = if (now > 0f) -10f else SHELF - g.cloth.padding
        if (rodRight != column) {
            rodRight = column
            rod = Extras.rod(0.050f, column - 0.050f, ROD_Y + 0.001f, 0.10f).named("pole").also { it.turn(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), 0f, 0f, 0f) }
        }
        folded = now
        if (isFirst) {
            for (s in shoes) s.body.let { s.stand(it.x, tumble.bottom - standing(it), it.z, it.turn.copyOf()) }
            for (g in garments) g.hang()
            glasses?.put()
        }
        for (s in stiffs) s.fold(now, if (s.body.hold == null) tumble.bottom else 0f)
        for (g in garments) {
            g.fold(now)
            if (isFirst) g.put()
        }
        if (isFirst) glasses?.put()
        if (isFirst && now >= 1f) isAsleep = true
    }

    private fun standing(body: Loose): Float {
        body.settle()
        var low = 0f
        for (k in 0 until body.at.size / 4) low = max(low, body.at[k * 4 + 1] + body.at[k * 4 + 3])
        return low
    }

    /** Side by side with equal gaps, or as much over each other as they have to. The first lies highest. */
    private fun lay(column: Float, y: Float) {
        val hasArrow = outfit.later != null
        val sum = pile.sumOf { it.wide.toDouble() }.toFloat()
        // From margin to margin in the picture, which shows them a little smaller
        val side = column / 2f - (column / 2f - SIDE) / Clothes.FOLDED_NEAR
        val room = column - 2f * side
        val arrow = if (hasArrow) max(0.09f, room - sum) else 0f
        val gap = if (pile.size < 2) 0f else if (hasArrow) arrow else min(MOST_GAP, (room - sum) / (pile.size - 1))
        var x = side
        pile.forEachIndexed { i, piece ->
            piece.lieX = x + piece.wide / 2f
            piece.lieY = y
            piece.lieZ = if (gap < 0f) 0.035f * (pile.size - 1 - i) else 0f
            x += piece.wide + gap
        }
        for (piece in pile) {
            if (piece is Garment) piece.lieZ += PILE_Z
            // Seen at an angle, what lies higher seems to lie further up
            val up = if (piece is Stiff) piece.lieZ + piece.lyingUp else piece.lieZ
            piece.lieY = (y + piece.low - up * kotlin.math.sin(PITCH_FOLDED)) / kotlin.math.cos(PITCH_FOLDED)
        }
        arrowX = if (hasArrow) (pile[0].lieX + pile[1].lieX) / 2f else Float.NaN
        // What is not in the pile waits beside the picture
        for (s in stiffs) if (s !in pile) { s.lieX = if (s in shoes) column / 2f else s.body.x; s.lieY = if (s in shoes) y + 0.4f else s.body.y; if (s !in shoes) s.lieZ = s.body.z }
    }

    fun wake() {
        isAsleep = false
        quietFor = 0f
        alone = 0
    }

    /** [x], [y] and [z] are what pulls, in g: to the right, down and to the viewer. */
    fun advance(steps: Int, x: Float, y: Float, z: Float) {
        if (abs(x - lastX) + abs(y - lastY) + abs(z - lastZ) > STIRS) {
            lastX = x
            lastY = y
            lastZ = z
            // A pile that lies on a shelf has nowhere to go
            if (folded < 1f) wake()
        }
        if (isAsleep) return
        alone += steps
        val free = 1f - folded
        for (g in garments) {
            val c = g.cloth
            c.pullX = x * G * free
            c.pullY = y * G * free
            c.pullZ = z * G * free
        }
        tumble.pullX = x * G
        tumble.pullY = y * G
        tumble.pullZ = z * G
        seconds += steps * Cloth.STEP_S
        // They hang behind each other and never touch, and shoes fall onto the clothes as they were: so each can go its way by itself
        this.steps = steps
        // Before anything moves: so it does not matter who is faster
        worn?.let { if (free > 0f) tumble.look(it.relief, it.cloth) }
        crew.each(garments.size + 1, movePart)
        var fast = 0f
        for (i in garments.indices) fast = max(fast, max(garments[i].cloth.liveliness, garments[i].cloth.fastest * (STILL / STILL_POINT)))
        // Folded it is where it should be, and only has to get there
        val isStill = fast < STILL && tumble.fastest < STILL_THINGS && (glasses?.pace ?: 0f) < STILL_THINGS
        // What is pressed against a wall may snap to and fro by a hair for ever. What still slides or sinks back is given its time
        val isEnough = aloneFor > PATIENT_S || aloneFor > ENOUGH_S && tumble.hangs && fast < HARDLY * STILL
        val isQuiet = folded >= 1f || isStill || isEnough && tumble.fastest < HARDLY * STILL_THINGS
        quietFor = if (isQuiet) quietFor + steps * Cloth.STEP_S else 0f
        if (quietFor > SLEEPS_S) {
            isAsleep = true
            for (i in garments.indices) garments[i].cloth.rest()
            tumble.rest()
            glasses?.rest()
        }
    }

    private var steps = 0

    /** By the time of each step, and not of each picture, or the speed of the phone would be seen in how it comes to rest. */
    private fun aloneAt(step: Int) = (alone - steps + step + 1) * Cloth.STEP_S
    private fun calmAt(step: Int) = Cloth.CALM * ramp(CALMS_FROM_S, CALMS_TO_S, aloneAt(step))

    private val movePart: (Int) -> Unit = { n ->
        if (n == garments.size) repeat(steps) {
            tumble.calm = calmAt(it)
            tumble.stands = aloneAt(it) > STANDS_FROM_S && (tumble.stands || tumble.isUp)
            tumble.step()
        }
        else if (folded >= 1f) {
            garments[n].put()
            if (n == 0) glasses?.put()
        } else repeat(steps) {
            val c = garments[n].cloth
            c.rests = ramp(RESTS_FROM_S, RESTS_TO_S, aloneAt(it))
            c.calm = calmAt(it)
            c.sticks = ramp(STICKS_FROM_S, STICKS_TO_S, aloneAt(it))
            c.step()
            if (n == 0) glasses?.step(folded)
        }
    }

    /** The speed of all the clothes and of the fastest other thing, m/s: for tests. */
    fun liveliness(): Pair<List<Float>, Float> = garments.map { it.cloth.liveliness } to tumble.fastest

    private val followPart: (Int) -> Unit = { if (it < sheets.size) sheets[it]() else follows[it - sheets.size]() }

    /** Lays what is drawn over what is moved. */
    fun follow() = crew.each(sheets.size + follows.size, followPart)

    /** The same for a GPU, which lays the sheets itself: so little is left that nobody has to help. */
    fun followForGpu() {
        for (i in follows.indices) follows[i]()
    }

    /** Hands in all of it. Nothing may change until the picture is finished. */
    fun draw(on: LifeTarget) {
        // The pole and the hangers come out of the grid of the picture as the clothes rise to them
        val there = 1f - ramp(0.30f, 0.70f, folded)
        on.share = there
        if (there > 0f) rod?.draw(on)
        on.share = 1f
        for (i in garments.indices) {
            garments[i].draw(on, there)
        }
        for (i in stiffs.indices) {
            val s = stiffs[i]
            val b = s.body
            if (folded >= 1f && s !in pile) continue
            if (s !in pile) on.share = 1f - ramp(0.2f, 0.7f, folded)
            b.solid.draw(on)
            on.share = 1f
        }
        glasses?.draw(on)
    }

    companion object {
        const val G = 9.81f

        /** What is drawn is this much finer than what is moved. A quilt has more to show. */
        private const val FINER = 2
        private const val FINER_QUILT = 3

        /** How deep the wardrobe is, m: pants at the back, then the top, then what hangs beside it. */
        const val DEEP = 0.40f
        private const val BETWEEN = 0.075f
        private const val FRONT = 0.27f
        private const val PANTS_Z = 0.045f
        private const val HANG_Z = 0.155f
        private const val SIDE_Z = 0.305f
        private const val SHOES_BACK = 0.09f

        /** The pole, and what hangs where on it, m. */
        const val ROD_Y = 0.500f
        private const val TOP_X = 0.394f
        private const val LATER_X = 0.560f

        /** A sweater with its sleeves is wider than what comes later mostly is, and has to be seen up to its edge. */
        private const val UNDER_X = 0.500f
        private const val UNDER_ASIDE = 0.046f

        /** And so much further to the front, m: the pants hang behind it. */
        private const val UNDER_DEEP = 0.050f

        /** So much further from the shorts hangs what is narrow, or both would be seen in the same place. */
        private const val APART = 0.012f
        private const val SHELF = ROD_Y - 0.014f
        private const val LEFT_X = 0.105f
        private const val RIGHT_X = 0.680f

        /** A folded garment, as shops fold them. */
        private const val FOLDED_HALF = 0.13f
        private const val PILE_HIGH = 0.252f
        private const val PANTS_HIGH = 0.25f
        private const val PILE_Z = 0.05f

        /** The margins of every card, 16 dp. */
        private const val SIDE = 16f * Clothes.M_PER_DP
        private const val MOST_GAP = 0.05f

        /** The heights of a card at which its clothes are folded and at which they hang, m. */
        const val FOLDS_BELOW = 190f * Clothes.M_PER_DP
        const val HANGS_FROM = 325f * Clothes.M_PER_DP

        /** From how far above one looks at the floor, and at the shelf, in radians. */
        const val PITCH = 0.10f
        const val PITCH_FOLDED = -0.22f

        fun pitchOf(folded: Float) = mixed(PITCH, PITCH_FOLDED, folded)

        /** Where the floor is, so that its front edge is that of the card. */
        fun floorOf(height: Float) = (height - RIM - DEEP * kotlin.math.sin(PITCH)) / kotlin.math.cos(PITCH)

        /** The round corners of the card begin below it. */
        private const val RIM = 0.030f
        private const val CORNER = 0.020f

        private const val STIRS = 0.004f
        /** After this time under the same pull its clothes lie on each other as at rest, see [Cloth.rests]. */
        private const val RESTS_FROM_S = 1f
        private const val RESTS_TO_S = 2.5f

        /** And then the last of a swing dies away. */
        private const val CALMS_FROM_S = 2f
        private const val CALMS_TO_S = 4f

        /** What is folded over has fallen open by then, and its threads hold on to each other, see [Cloth.sticks]. */
        private const val STICKS_FROM_S = 3f
        private const val STICKS_TO_S = 6f

        /** By then shoes have fallen down and got up, and hold on to where they stand. */
        private const val STANDS_FROM_S = 3f

        /** And then a last tremble is not worth another frame. */
        private const val ENOUGH_S = 5f

        /** What does not hang yet is given longer to sink back to where it does, unless it lies still. */
        private const val PATIENT_S = 9f
        private const val HARDLY = 3f
        private const val STILL = 0.004f

        /** And the same for its fastest point, or the end of a string would stop in the middle of a swing. */
        private const val STILL_POINT = 0.02f
        private const val STILL_THINGS = 0.02f
        private const val SLEEPS_S = 0.6f
    }
}
