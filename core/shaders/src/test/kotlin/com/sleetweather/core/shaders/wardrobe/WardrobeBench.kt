package com.sleetweather.core.shaders.wardrobe

import kotlin.math.sin

/**
 * What the clothes cost under Android's own compiler, where most of it differs from the JVM of the tests:
 * turned into dex and started on a phone or emulator with app_process, it prints the best of a few rounds
 * and a number made from every picture, by which one sees that a faster way still gives the same ones.
 * With "prove" as its first word it takes no time and makes such numbers of many more situations.
 */
object WardrobeBench {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.firstOrNull() == "prove") return prove(args.getOrNull(1)?.toInt() ?: 0)
        val outfits = listOf(
            "T-shirt" to Outfit(WornTop.TSHIRT),
            "jacket" to Outfit(WornTop.JACKET),
            "coat" to Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
            "jacket, later a shirt" to Outfit(WornTop.JACKET, later = WornTop.TSHIRT),
            "tank top" to Outfit(WornTop.TANK_TOP, legs = WornLegs.SHORTS, shoes = WornShoes.SANDALS, hasSunglasses = true),
            "long sleeves" to Outfit(WornTop.LONG_SLEEVES),
            "hoodie" to Outfit(WornTop.HOODIE),
            "light jacket over a sweater" to Outfit(WornTop.LIGHT_JACKET, under = WornTop.SWEATER),
            "jacket over a sweater" to Outfit(WornTop.JACKET, under = WornTop.SWEATER, hasWarmHat = true),
            "parka" to Outfit(WornTop.PARKA, legs = WornLegs.WARM_PANTS, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
            "rain" to Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true),
            "cold rain" to Outfit(WornTop.JACKET, under = WornTop.SWEATER, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true, hasWarmHat = true, hasGloves = true)
        )
        val columns = 471 / 5
        val rows = 970 / 5
        for ((name, outfit) in outfits) {
            val clothes = Clothes(outfit, helpers = args.firstOrNull()?.toInt() ?: 0)
            clothes.shape(171.35f, 171.35f, 352.7f)
            clothes.settle(120)
            val cells = IntArray(columns * rows)
            var move = Double.MAX_VALUE
            var paint = Double.MAX_VALUE
            var f = 0
            var seen = 0
            repeat(ROUNDS) {
                var a = 0L
                var b = 0L
                repeat(FRAMES) {
                    val lean = 0.5f * sin(f++ * 0.05f)
                    val t0 = System.nanoTime()
                    clothes.advance(2, lean, 0.9f, 0f)
                    val t1 = System.nanoTime()
                    clothes.picture(columns, rows, 2.75f / 5f, 2)
                    clothes.paint(RoomLight(1f, 1f, 1f, 1f), cells)
                    a += t1 - t0
                    b += System.nanoTime() - t1
                    seen = 31 * seen + cells.contentHashCode()
                }
                move = minOf(move, a / 1e6 / FRAMES)
                paint = minOf(paint, b / 1e6 / FRAMES)
            }
            println("$name: move %.2f ms, paint %.2f ms, pictures %x".format(java.util.Locale.ROOT, move, paint, seen))
            clothes.close()
        }
        System.exit(0)
    }

    /** Every garment at every size of a card and three sizes of a cell: swung, shaken, laid flat, pulled open and shut. */
    private fun prove(helpers: Int) {
        val outfits = listOf(
            "T-shirt, pants" to Outfit(WornTop.TSHIRT, hasSunglasses = true),
            "T-shirt, shorts" to Outfit(WornTop.TSHIRT, legs = WornLegs.SHORTS, hasSunHat = true),
            "sweater" to Outfit(WornTop.SWEATER),
            "jacket" to Outfit(WornTop.JACKET),
            "jacket, later a shirt" to Outfit(WornTop.JACKET, later = WornTop.TSHIRT),
            "rain" to Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true),
            "coat" to Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true)
        )
        for ((name, outfit) in outfits) {
            val seen = IntArray(3)
            val clothes = Clothes(outfit, helpers)
            val cells = IntArray(520 * 520)
            var n = 0
            for (f in 0 until 420) {
                // High, then pulled down to a low card and up again, and wide at the end
                val high = if (f < 200) 352.7f else if (f < 260) 352.7f - (f - 200) * 3.02f else if (f < 280) 171.35f else if (f < 330) 171.35f + (f - 280) * 3.6f else 352.7f
                clothes.shape(171.35f, if (f < 380) 171.35f else 354f, high)
                val shake = if (f in 90..130) 1.6f * sin(f * 1.1f) else 0f
                val flat = if (f in 150..200) 0.95f else 0.1f
                clothes.advance(if (f % 7 == 0) 3 else 2, 0.5f * sin(f * 0.05f) + shake, (1f - flat) * 0.95f + shake * 0.4f, flat)
                val k = f % 3
                val cell = floatArrayOf(2f, 5f, 8f)[k]
                val columns = kotlin.math.ceil((if (f < 380) 171.35f else 354f) * 2.75f / cell).toInt()
                val rows = kotlin.math.ceil(high * 2.75f / cell).toInt()
                clothes.picture(columns, rows, 2.75f / cell, k + 1)
                clothes.paint(if (f and 1 == 0) RoomLight(1f, 1f, 1f, 1f) else RoomLight(0.8f, 0.85f, 1f, 0.3f), cells)
                for (i in 0 until columns * rows) seen[k] = 31 * seen[k] + cells[i]
                n++
            }
            println("$name: $n pictures %08x %08x %08x".format(seen[0], seen[1], seen[2]))
            clothes.close()
        }
        System.exit(0)
    }

    private const val ROUNDS = 8
    private const val FRAMES = 60
}
