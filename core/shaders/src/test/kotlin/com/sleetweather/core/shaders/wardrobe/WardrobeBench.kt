package com.sleetweather.core.shaders.wardrobe

import kotlin.math.sin

/**
 * What the clothes cost under Android's own compiler, where most of it differs from the JVM of the tests:
 * turned into dex and started on a phone or emulator with app_process, it prints the best of a few rounds
 * and a number made from every picture, by which one sees that a faster way still gives the same ones.
 */
object WardrobeBench {
    @JvmStatic
    fun main(args: Array<String>) {
        val outfits = listOf(
            "T-shirt" to Outfit(WornTop.TSHIRT),
            "jacket" to Outfit(WornTop.JACKET),
            "coat" to Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true)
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

    private const val ROUNDS = 8
    private const val FRAMES = 60
}
