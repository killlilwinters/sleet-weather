package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.WaterLight
import com.sleetweather.core.shaders.WaterPainter
import com.sleetweather.core.shaders.WaveTank
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.Outfit
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.wardrobe.WornShoes
import com.sleetweather.core.shaders.wardrobe.WornTop
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.sin

/**
 * What a 60th of a second costs on this computer, on one thread: the tree, the clothes and the water, each at
 * the size and with the cells of a 2x2 card. Best of a few rounds, one after the other so that all are
 * equally warm. Runs with `LIVING_COSTS=1`.
 */
class LivingCosts {
    @Test
    fun measure() {
        assumeTrue(System.getenv("LIVING_COSTS") != null)
        for (px in listOf(5, 2, 8)) {
            val cell = px / 2.75f
            val n = ceil(352.7f / cell).toInt()
            val fine = if (px < 4) 1 else if (px < 7) 2 else 3
            val cells = IntArray(n * n)
            val light = RoomLight(1f, 1f, 1f, 1f)
            for ((name, foliage) in listOf("tree, summer" to Foliage.SUMMER, "tree, winter" to Foliage.WINTER)) {
                val tree = LivingTree(TreeWind(14f, 21f, 270f), foliage)
                val painter = TreePainter(tree)
                report("$name, px $px", { tree.advance(2) }) { painter.paint(TreeView(238f, 287f, 11.0f), n, n, cell, fine, light, cells) }
            }
            val storm = LivingTree(TreeWind(20f, 45f, 270f))
            storm.settle(5f)
            storm.wind.send(0.1f, 2f)
            val quick = TreePainter(storm)
            report("tree, gust of 45 m/s, px $px", { storm.advance(2) }) { quick.paint(TreeView(238f, 287f, 11.0f), n, n, cell, fine, light, cells) }
            // New snow for every round, or it would be gone after the first
            for ((name, speed, gust) in listOf(Triple("a gust in 5 m/s", 5f, 17f), Triple("12 m/s", 12f, 18f), Triple("a storm of 25 m/s", 25f, 37.5f))) {
                fun snowy() = LivingTree(TreeWind(speed, gust, 270f), Foliage.WINTER, SnowFall(0f, -7f, 0.9f, 0.16f))
                var tree = snowy()
                var veil = TreePainter(tree)
                var most = 0
                report("tree, snow blown off by $name, px $px", {
                    tree.advance(2)
                    most = maxOf(most, tree.flurry.flying)
                }, before = {
                    tree = snowy()
                    tree.wind.send(1f)
                    tree.settle(3.4f)
                    veil = TreePainter(tree)
                }) { veil.paint(TreeView(238f, 287f, 11.0f), n, n, cell, fine, light, cells) }
                println(">> with up to $most flakes")
            }
            val coat = Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true)
            for ((name, outfit) in listOf("clothes, jacket" to Outfit(WornTop.JACKET), "clothes, coat and all" to coat)) {
                val clothes = Clothes(outfit, helpers = 0)
                clothes.shape(171.35f, 352.7f, 352.7f)
                clothes.settle(120)
                var f = 0
                report("$name, px $px", { clothes.advance(2, 0.5f * sin(f++ * 0.05f), 0.9f, 0f) }) {
                    clothes.picture(n, n, 1f / cell, fine)
                    clothes.paint(light, cells)
                }
                clothes.close()
            }
            // In the app a shader paints the water; this is the same work in Kotlin
            val water = WaveTank(352.7f, 352.7f, mostWidth = 352.7f, mostHeight = 352.7f).also { it.meters = 1.5f }
            val painter = WaterPainter(water.tank, water.field, n + 2, n + 2, cell)
            val lines = painter.Lines()
            val colors = IntArray(painter.mostColumns * painter.mostRows)
            val sea = WaterLight(WeatherSceneState(WeatherCondition.CLEAR_DAY, 48f, 0.25f, 0f, 0.4f))
            repeat(240) { water.advance(2, 0f, 1f) }
            report("water, 1.5 m, px $px", { water.advance(2, 0f, 1f) }) {
                painter.frame(water.walls.cardLeft, 352.7f, n, n)
                painter.prepare(sea, 0.7f, water.seconds)
                painter.paint(colors, lines)
            }
        }
    }

    private fun report(name: String, move: () -> Unit, before: () -> Unit = {}, paint: () -> Unit) {
        var moved = Double.MAX_VALUE
        var painted = Double.MAX_VALUE
        repeat(ROUNDS) {
            var a = 0L
            var b = 0L
            before()
            repeat(FRAMES) {
                val t0 = System.nanoTime()
                move()
                val t1 = System.nanoTime()
                paint()
                a += t1 - t0
                b += System.nanoTime() - t1
            }
            moved = minOf(moved, a / 1e6 / FRAMES)
            painted = minOf(painted, b / 1e6 / FRAMES)
        }
        println(">> %-52s move %.2f ms, paint %.2f ms".format(Locale.ROOT, name, moved, painted))
    }

    private companion object {
        const val ROUNDS = 5
        const val FRAMES = 60
    }
}
