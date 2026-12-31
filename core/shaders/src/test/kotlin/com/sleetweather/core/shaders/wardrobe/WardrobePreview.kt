package com.sleetweather.core.shaders.wardrobe

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The wardrobe without a phone. Skipped unless WARDROBE_OUT names a folder. */
class WardrobePreview {
    private val out = System.getenv("WARDROBE_OUT")?.takeIf { it.isNotEmpty() }?.let(::File)

    private fun save(cells: IntArray, columns: Int, zoom: Int, ground: Int, name: String) {
        val rows = cells.size / columns
        val image = BufferedImage(columns * zoom, rows * zoom, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until rows * zoom) for (x in 0 until columns * zoom) {
            val c = cells[y / zoom * columns + x / zoom]
            image.setRGB(x, y, over(ground, c))
        }
        ImageIO.write(image, "png", File(checkNotNull(out), "$name.png").apply { parentFile?.mkdirs() })
    }

    private fun over(a: Int, b: Int): Int {
        val t = (b ushr 24) / 255f
        fun part(s: Int) = ((a shr s and 0xFF) * (1 - t) + (b shr s and 0xFF) * t).toInt() shl s
        return part(16) or part(8) or part(0)
    }

    @Test
    fun still() {
        assumeTrue(out != null)
        tops("tshirt", Top3D(Cuts.TSHIRT, TShirtLook, 3))
        tops("jacket", Top3D(Cuts.JACKET, JacketLook, 3))
        tops("sweater", Top3D(Cuts.SWEATER, SweaterLook, 3))
        tops("rain", Top3D(Cuts.RAIN, RainLook, 3))
        tops("coat", Top3D(Cuts.COAT, CoatLook, 3))
        tops("scarf", Top3D(Cuts.COAT, CoatLook, 3, hasScarf = true))
        tops("tank", Top3D(Cuts.TANK_TOP, TankTopLook, 3))
        tops("long", Top3D(Cuts.LONG_SLEEVES, LongSleevesLook, 3))
        tops("hoodie", Top3D(Cuts.HOODIE, HoodieLook, 3))
        tops("light", Top3D(Cuts.LIGHT_JACKET, LightJacketLook, 3))
        tops("parka", Top3D(Cuts.PARKA, ParkaLook, 3))
        for ((name, cut) in listOf("padded" to Pants3D.PADDED, "pants" to Pants3D.CHINOS, "shorts" to Pants3D.SHORTS)) {
            val pants = Pants3D(cut, 3, 0.10f)
            repeat(480) { pants.cloth.step() }
            println("$name points ${pants.cloth.count} stretched ${pants.cloth.mostStretched()}, fastest ${pants.cloth.fastest}")
            picture(name) { pants.follow(); pants.draw(it) }
        }
    }

    private val outfits = linkedMapOf(
        "hot" to Outfit(WornTop.TSHIRT, legs = WornLegs.SHORTS, hasSunHat = true, hasSunglasses = true),
        "mild" to Outfit(WornTop.SWEATER),
        "windy" to Outfit(WornTop.JACKET),
        "rain" to Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true),
        "snow" to Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true),
        "frost" to Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
        "change" to Outfit(WornTop.JACKET, later = WornTop.TSHIRT),
        "later" to Outfit(WornTop.SWEATER, hasUmbrella = true),
        "heat" to Outfit(WornTop.TANK_TOP, legs = WornLegs.SHORTS, shoes = WornShoes.SANDALS, hasSunHat = true, hasSunglasses = true),
        "warm" to Outfit(WornTop.LONG_SLEEVES),
        "fresh" to Outfit(WornTop.HOODIE),
        "cool" to Outfit(WornTop.LIGHT_JACKET, under = WornTop.SWEATER),
        "chilly" to Outfit(WornTop.JACKET, under = WornTop.SWEATER, hasWarmHat = true),
        "ice" to Outfit(WornTop.COAT, legs = WornLegs.WARM_PANTS, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
        "polar" to Outfit(WornTop.PARKA, legs = WornLegs.WARM_PANTS, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
        "cold rain" to WardrobeTest.MORE[6],
        "wet snow" to WardrobeTest.MORE[7],
        "warm rain" to WardrobeTest.MORE[8]
    )

    /** Only those that `WARDROBE_ONLY` names, if it is set. */
    private val shown = System.getenv("WARDROBE_ONLY")?.split(',')?.let { only -> outfits.filterKeys { it in only } } ?: outfits

    /** Pictures side by side, [zoom] pixels to a cell. */
    private class Strip(count: Int, private val columns: Int, private val rows: Int, private val zoom: Int) {
        val image = BufferedImage((columns + 3) * zoom * count, rows * zoom, BufferedImage.TYPE_INT_RGB)
        fun put(at: Int, cells: IntArray, over: (Int, Int) -> Int) {
            for (y in 0 until rows * zoom) for (x in 0 until columns * zoom) image.setRGB(at * (columns + 3) * zoom + x, y, over(0x3E71A3, cells[y / zoom * columns + x / zoom]))
        }
    }

    /** What a frame costs while everything swings. The fastest tenth, as other work on the computer only adds to it. */
    @Test
    fun cost() {
        for (helpers in 0..2) for (name in listOf("windy", "frost")) {
            val clothes = Clothes(outfits.getValue(name), helpers)
            clothes.shape(CELL, CELL, WIDE)
            val steps = ArrayList<Long>()
            fun swing(f: Int): Unit = System.nanoTime().let { t ->
                val lean = 0.5f * kotlin.math.sin(f / 60f * 4f)
                clothes.advance(2, kotlin.math.sin(lean), kotlin.math.cos(lean), 0f)
                steps += System.nanoTime() - t
            }
            repeat(100) { swing(it) }
            val log = StringBuilder()
            for ((px, fine) in listOf(5 to 2, 2 to 1)) {
                val columns = (CELL * 2.75f / px).toInt()
                val rows = (WIDE * 2.75f / px).toInt()
                val cells = IntArray(columns * rows)
                clothes.picture(columns, rows, 2.75f / px, fine)
                val paints = ArrayList<Long>()
                repeat(80) { f ->
                    swing(200 + f)
                    val t = System.nanoTime()
                    clothes.paint(RoomLight(1f, 1f, 1f, 1f), cells)
                    paints += System.nanoTime() - t
                }
                log.append(", $px px at $fine: %.2f".format(paints.sorted()[8] / 1e6))
            }
            println("$name with $helpers helpers: a frame of motion %.2f ms, a picture$log ms".format(steps.sorted()[steps.size / 10] / 1e6))
        }
    }

    @Test
    fun parts() {
        val room = Room(outfits.getValue("windy"))
        room.shape(CELL * 0.0046f, CELL * 0.0046f, WIDE * 0.0046f, 0.43f)
        room.advance(100, 0f, 1f, 0f)
        val canvas = LifeCanvas()
        val cells = IntArray(94 * 194)
        val took = List(4) { ArrayList<Long>() }
        repeat(150) {
            canvas.size(94, 193, 3)
            val a = System.nanoTime()
            canvas.begin(0.55f / 0.0046f, 0f, 0f, 0.1f, 1.5f)
            val b = System.nanoTime()
            room.follow()
            val c = System.nanoTime()
            room.draw(canvas)
            val d = System.nanoTime()
            canvas.finish(LifeLight(), cells)
            val e = System.nanoTime()
            took[0] += b - a; took[1] += c - b; took[2] += d - c; took[3] += e - d
        }
        println("begin, follow, draw, finish: " + took.joinToString { "%.2f".format(it.sorted()[15] / 1e6) })
    }

    @Test
    fun rest() {
        for ((name, cut, look) in listOf(Triple("tee", Cuts.TSHIRT, TShirtLook as TopLook), Triple("jacket", Cuts.JACKET, JacketLook), Triple("sweater", Cuts.SWEATER, SweaterLook))) {
            val top = Top3D(cut, look, 3)
            val c = top.cloth
            c.back = 0.075f - 0.155f
            c.front = 0.27f - 0.155f
            val log = StringBuilder()
            val was = FloatArray(c.count * 3)
            for (s in 0 until 8) {
                repeat(119) { c.step() }
                for (i in 0 until c.count) { was[i * 3] = c.x[i]; was[i * 3 + 1] = c.y[i]; was[i * 3 + 2] = c.z[i] }
                c.step()
                log.append(" %.3f/%.2f".format(c.liveliness, c.fastest))
            }
            println("$name$log")
            val worst = (0 until c.count).sortedByDescending { i -> square(c.x[i] - was[i * 3]) + square(c.y[i] - was[i * 3 + 1]) + square(c.z[i] - was[i * 3 + 2]) }.take(12)
            println(worst.joinToString { i -> "$i(%.2f %.2f %.3f by %.1f %.1f %.1f${if (c.layers.any { i in it.over }) " over" else ""}${if (i in c.tubes.a || i in c.tubes.b) " tube" else ""}${if (i in c.nearHanger) " near" else ""})".format(c.flatX[i], c.flatY[i], c.z[i], (c.x[i] - was[i * 3]) * 1e3, (c.y[i] - was[i * 3 + 1]) * 1e3, (c.z[i] - was[i * 3 + 2]) * 1e3) })
        }
    }

    @Test
    fun smallCoarse() = cards(5, "small", CELL)

    @Test
    fun smallFine() = cards(2, "small", CELL)

    @Test
    fun tallCoarse() = cards(5, "tall", WIDE)

    @Test
    fun tallFine() = cards(2, "tall", WIDE)

    private fun cards(px: Int, name: String, high: Float) {
        assumeTrue(out != null)
        run {
            val columns = (CELL * 2.75f / px).toInt()
            val rows = (high * 2.75f / px).toInt()
            val strip = Strip(shown.size, columns, rows, if (px == 5) 3 else 1)
            val cells = IntArray(columns * rows)
            shown.values.forEachIndexed { i, outfit ->
                val t0 = System.nanoTime()
                val clothes = Clothes(outfit)
                val t1 = System.nanoTime()
                clothes.shape(CELL, CELL, high)
                clothes.settle()
                val rested = clothes.seconds
                val t2 = System.nanoTime()
                clothes.picture(columns, rows, 2.75f / px, if (px == 5) 2 else 1)
                clothes.paint(RoomLight(1f, 1f, 1f, 1f), cells)
                println("$name $px ${shown.keys.elementAt(i)}: made ${(t1 - t0) / 1000000} ms, settled ${(t2 - t1) / 1000000} ms, asleep ${clothes.isAsleep} after ${rested} s ${clothes.liveliness()}, painted ${(System.nanoTime() - t2) / 1000} us")
                strip.put(i, cells, ::over)
            }
            ImageIO.write(strip.image, "png", File(checkNotNull(out), "cards-$name-$px.png"))
        }
    }

    /** From folded to hanging, as the card is pulled taller and back. */
    @Test
    fun unfolding() {
        assumeTrue(out != null)
        val columns = (CELL * 2.75f / 5).toInt()
        val rows = (WIDE * 2.75f / 5).toInt()
        val cells = IntArray(columns * rows)
        for (name in listOf("windy", "rain", "hot")) {
            val clothes = Clothes(outfits.getValue(name))
            clothes.shape(CELL, CELL, CELL)
            clothes.picture(columns, rows, 2.75f / 5, 3)
            val strip = Strip(12, columns, rows, 3)
            for (f in 0 until 12 * 8) {
                val t = f / (12 * 8f)
                val h = CELL + (WIDE - CELL) * ramp(0f, 0.45f, t) * (1f - ramp(0.7f, 1f, t))
                clothes.shape(CELL, CELL, h)
                clothes.advance(2, 0f, 1f, 0f)
                if (f % 8 == 7) { clothes.paint(RoomLight(1f, 1f, 1f, 1f), cells); strip.put(f / 8, cells, ::over) }
            }
            ImageIO.write(strip.image, "png", File(checkNotNull(out), "unfolding-$name.png"))
        }
    }

    @Test
    fun films() {
        assumeTrue(out != null)
        val columns = (CELL * 2.75f / 5).toInt()
        val rows = (WIDE * 2.75f / 5).toInt()
        val cells = IntArray(columns * rows)
        for (name in listOf("windy", "later")) {
            val clothes = Clothes(outfits.getValue(name))
            clothes.shape(CELL, CELL, WIDE)
            clothes.settle()
            clothes.picture(columns, rows, 2.75f / 5, 3)
            val strip = Strip(12, columns, rows, 3)
            val log = StringBuilder()
            clothes.onBump { push, speed -> if (speed > 0.25f) log.append(" %.2f@%.2f".format(push, speed)) }
            for (f in 0 until 12 * 12) {
                val t = f / 60f
                // 30 degrees to the right, then to the left, then upright
                val lean = when { t < 0.9f -> 35f; t < 1.7f -> -35f; else -> 0f } * (PI / 180.0).toFloat()
                clothes.advance(2, kotlin.math.sin(lean), kotlin.math.cos(lean), 0f)
                if (f % 12 == 11) { clothes.paint(RoomLight(1f, 1f, 1f, 1f), cells); strip.put(f / 12, cells, ::over) }
            }
            println("$name bumps$log")
            ImageIO.write(strip.image, "png", File(checkNotNull(out), "film-$name.png"))
        }
    }

    @Test
    fun folded() {
        assumeTrue(out != null)
        val dp = 0.0046f
        for (px in listOf(5, 2)) {
            val canvas = LifeCanvas()
            val columns = 940 / px
            val rows = 940 / px
            canvas.size(columns, rows, if (px == 5) 3 else 1)
            canvas.begin(2.75f / px / dp, 0f, 0f, -0.22f)
            listOf(Cuts.TSHIRT to TShirtLook, Cuts.SWEATER to SweaterLook, Cuts.JACKET to JacketLook, Cuts.RAIN to RainLook, Cuts.COAT to CoatLook).forEachIndexed { i, (cut, look) ->
                val top = Top3D(cut, look, 3)
                for ((k, t) in listOf(1f, 0.55f, 0.3f).withIndex()) {
                    if (k > 0 && i !in 0..2) continue
                    val goal = Cloth.Goal(top.cloth.count)
                    Folding.top(cut, 0.13f, 0.29f).pose(top.cloth, goal, t, 0.17f + 0.31f * i + (if (k == 0) 0f else 0.3f * i), listOf(0.10f, 0.55f, 0.95f)[k], 0.12f)
                    goal.x.copyInto(top.cloth.x); goal.y.copyInto(top.cloth.y); goal.z.copyInto(top.cloth.z)
                    top.follow()
                    top.draw(canvas, withHanger = false)
                }
            }
            for ((i, cut) in listOf(Pants3D.CHINOS, Pants3D.SHORTS).withIndex()) {
                val pants = Pants3D(cut, 3, 0.1f)
                val goal = Cloth.Goal(pants.cloth.count)
                Folding.pants(cut, 0.29f).pose(pants.cloth, goal, 1f, 1.30f, 0.52f + 0.4f * i, 0.12f)
                goal.x.copyInto(pants.cloth.x); goal.y.copyInto(pants.cloth.y); goal.z.copyInto(pants.cloth.z)
                pants.follow()
                pants.draw(canvas, withHanger = false)
            }
            val cells = IntArray(columns * rows)
            canvas.finish(LifeLight(), cells)
            save(cells, columns, px * 2, 0x3E71A3, "folded-$px")
        }
    }

    @Test
    fun shoes() {
        assumeTrue(out != null)
        val canvas = LifeCanvas()
        for ((size, px) in listOf("a" to 5, "b" to 2)) {
            val columns = 720 / px
            val rows = 640 / px
            canvas.size(columns, rows, if (px == 5) 3 else 1)
            val cells = IntArray(columns * rows)
            canvas.begin(2.75f / px / 0.0046f, 0f, 0f, 0.1f)
            val flat = Shoes.turned(0f, 0f)
            val poses = listOf(
                Triple(Shoes.looseSneaker(1).solid, Shoes.turned(0.35f, 0f), floatArrayOf(0.18f, 0.14f)),
                Triple(Shoes.looseBoot(1, false).solid, Shoes.turned(0.35f, 0f), floatArrayOf(0.52f, 0.22f)),
                Triple(Shoes.looseBoot(1, true).solid, Shoes.turned(0.35f, 0f), floatArrayOf(0.88f, 0.20f)),
                Triple(Shoes.looseSneaker(1).solid, Shoes.turned(-PI.toFloat() / 2f, 0f, -1.35f), floatArrayOf(0.10f, 0.42f)),
                Triple(Shoes.looseSneaker(-1).solid, Shoes.turned(-PI.toFloat() / 2f, 0f, -1.35f), floatArrayOf(0.23f, 0.42f)),
                Triple(Extras.warmHat(), flat, floatArrayOf(0.48f, 0.42f)),
                Triple(Extras.gloves(), flat, floatArrayOf(0.72f, 0.42f)),
                Triple(Extras.glovesLying(), flat, floatArrayOf(0.95f, 0.52f)),
                Triple(Extras.sunHat(), flat, floatArrayOf(0.24f, 0.76f)),
                Triple(Extras.socks(), flat, floatArrayOf(0.56f, 0.85f)),
                Triple(Extras.sunglasses(), flat, floatArrayOf(0.90f, 0.72f)),
                Triple(Extras.umbrella().solid, flat, floatArrayOf(1.12f, 0.50f)),
            )
            for ((solid, m, at) in poses) {
                solid.turn(m, at[0], at[1], 0.1f)
                solid.draw(canvas)
            }
            canvas.finish(LifeLight(), cells)
            save(cells, columns, px * 2, 0x3E71A3, "shoes-$size")
        }
    }

    private fun tops(name: String, top: Top3D) {
        val t0 = System.nanoTime()
        repeat(480) { top.cloth.step() }
        val t1 = System.nanoTime()
        println("$name points ${top.cloth.count} links ${top.cloth.links.a.size} step ${(t1 - t0) / 480 / 1000} us, stretched ${top.cloth.mostStretched()}, fastest ${top.cloth.fastest}")
        picture(name) { top.follow(); top.draw(it) }
    }

    private fun picture(name: String, draw: (LifeCanvas) -> Unit) {
        val canvas = LifeCanvas()
        for ((size, px) in listOf("a" to 5, "b" to 2)) {
            val columns = 470 / px
            val rows = 560 / px
            canvas.size(columns, rows, if (px == 5) 3 else 1)
            val cells = IntArray(columns * rows)
            var t = System.nanoTime()
            repeat(20) {
                t = System.nanoTime()
                canvas.begin(2.75f / px / 0.0046f, columns / 2f, 60f / px, 0.1f)
                draw(canvas)
                canvas.finish(LifeLight(), cells)
            }
            println("picture ${(System.nanoTime() - t) / 1000} us")
            save(cells, columns, px * 2, 0x3E71A3, "$name-$size")
        }
    }

    private companion object {
        const val CELL = 171.35f
        const val WIDE = 352.7f
    }
}
