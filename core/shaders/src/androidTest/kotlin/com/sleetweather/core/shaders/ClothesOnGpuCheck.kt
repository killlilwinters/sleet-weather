package com.sleetweather.core.shaders

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES31
import android.os.Bundle
import com.sleetweather.core.shaders.gpu.Gl
import com.sleetweather.core.shaders.gpu.PictureWindow
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.ClothesWorkshop
import com.sleetweather.core.shaders.wardrobe.GpuClothesPainter
import com.sleetweather.core.shaders.wardrobe.Outfit
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.wardrobe.WornLegs
import com.sleetweather.core.shaders.wardrobe.WornShoes
import com.sleetweather.core.shaders.wardrobe.WornTop
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sin

/**
 * Holds the clothes that the GPU paints against those that Kotlin paints, the same clothes at the same moment, on a real
 * GPU. The shaders repeat the Kotlin code, and no test on a computer can run them, so run this after any change to either:
 *
 *     ./gradlew :core:shaders:installDebugAndroidTest
 *     adb shell am instrument -w -e what clothes com.sleetweather.core.shaders.test/com.sleetweather.core.shaders.OnGpuCheck
 *
 * Every outfit is swung, shaken, laid flat, folded and pulled open again. It says how many cells differ, by how much, and
 * whether that is more than is known to be harmless. `-e only coat,rain` and `-e pxs 5,2` take some of it, and `-e save
 * true` leaves pictures in the files of the test app. Each film has a sum: after a change that should be for speed alone
 * they are the same as before. `-e times 60` measures in place of that what so many pictures cost the GPU and the processor.
 */
internal class ClothesOnGpuCheck(private val context: Context, private val arguments: Bundle, private val say: (String) -> Unit) {
    private var isGood = true

    /** True if nothing differs more than it should. */
    fun run(): Boolean {
        val only = arguments.getString("only")?.split(",")
        val pxs = arguments.getString("pxs")?.split(",")?.map { it.toFloat() } ?: listOf(2f, 3f, 5f, 8f)
        val times = arguments.getString("times")?.toInt()
        val folder = if (arguments.getString("save") == "true") File(context.getExternalFilesDir(null), "clothes").apply { mkdirs() } else null
        val gl = Gl.open()
        if (gl == null) say("This phone paints the clothes without its GPU") else {
            val shop = ClothesWorkshop(gl)
            for ((name, outfit) in OUTFITS) if (only == null || name in only) for (px in pxs) {
                if (times != null) measure(gl, shop, name, outfit, px, times) else compare(gl, shop, name, outfit, px, folder)
            }
            shop.close()
            say(if (isGood) "\nAll as it should be" else "\nMORE DIFFERS THAN SHOULD")
        }
        return isGood
    }

    private fun measure(gl: Gl, shop: ClothesWorkshop, name: String, outfit: Outfit, px: Float, times: Int) {
        val clothes = Clothes(outfit, 2)
        clothes.shape(COLUMN, WIDE, HIGH)
        clothes.settle(FIRST)
        val side = sideOf(px)
        val window = checkNotNull(PictureWindow.open(gl, "clothes", side, side))
        gl.goTo(window.window)
        val painter = GpuClothesPainter(shop)
        val moved = ArrayList<Float>()
        val told = ArrayList<Float>()
        val all = ArrayList<Float>()
        for (n in 0 until times) {
            val began = System.nanoTime()
            clothes.advance(STEPS, 0.5f * sin(n * 0.05f), 0.9f, 0f)
            val from = System.nanoTime()
            check(window.hasRoom())
            size(clothes, WIDE, HIGH, px)
            check(clothes.paint(LIGHTS[0], painter, side, side))
            val said = System.nanoTime()
            GLES31.glFinish()
            if (n >= times / 4) {
                moved += (from - began) / 1e6f
                told += (said - from) / 1e6f
                all += (System.nanoTime() - from) / 1e6f
            }
            awaitPicture(window)
        }
        fun List<Float>.middle() = sorted()[size / 2]
        say("%s %d px: moved in %.2f ms, painted in %.2f, of which the processor has %.2f".format(name, px.toInt(), moved.middle(), all.middle(), told.middle()))
        painter.close()
        window.close()
        clothes.close()
    }

    /** Large, pulled to a high card and then to a low one, folded, and open again. */
    private fun compare(gl: Gl, shop: ClothesWorkshop, name: String, outfit: Outfit, px: Float, folder: File?) {
        val clothes = Clothes(outfit, 2)
        clothes.shape(COLUMN, WIDE, HIGH)
        clothes.settle(FIRST)
        val side = sideOf(px)
        val window = checkNotNull(PictureWindow.open(gl, "clothes", side, side))
        gl.goTo(window.window)
        val painter = GpuClothesPainter(shop)
        val cells = IntArray(side * side)
        val mine = IntArray(side * side)
        var any = 0
        var differ = 0
        var far = 0
        var worst = 0f
        var sum = 0
        for (f in 0 until FILM) {
            val high = HIGH - (HIGH - COLUMN) * (if (f < 40) 0f else if (f < 60) (f - 40) / 20f else if (f < 66) 1f else max(0f, 1f - (f - 66) / 20f))
            val wide = if (f < 30 || f > 88) WIDE else COLUMN
            clothes.shape(COLUMN, wide, high)
            val shake = if (f in 10..20) 1.6f * sin(f * 1.1f) else 0f
            val flat = if (f in 24..36) 0.95f else 0.1f
            clothes.advance(4, 0.5f * sin(f * 0.15f) + shake, (1f - flat) * 0.95f + shake * 0.4f, flat)
            if (f % LOOKS != 0) continue
            val light = LIGHTS[f / LOOKS % LIGHTS.size]
            val (columns, rows) = size(clothes, wide, high, px)
            clothes.paint(light, cells)
            check(window.hasRoom() && clothes.paint(light, painter, side, side))
            val got = awaitPicture(window)
            // Through a bitmap too, so that both have been premultiplied
            val want = Bitmap.createBitmap(columns, rows, Bitmap.Config.ARGB_8888).also { it.setPixels(cells, 0, columns, 0, 0, columns, rows) }
            want.getPixels(cells, 0, columns, 0, 0, columns, rows)
            got.getPixels(mine, 0, columns, 0, 0, columns, rows)
            var here = 0
            var farHere = 0
            for (i in 0 until columns * rows) {
                sum = 31 * sum + mine[i]
                if (mine[i] or cells[i] == 0) continue
                here++
                val d = intArrayOf(0, 8, 16, 24).maxOf { abs((mine[i] ushr it and 255) - (cells[i] ushr it and 255)) }
                if (d > 1) differ++
                if (d > FAR) farHere++
            }
            any += here
            far += farHere
            worst = max(worst, 100f * farHere / max(here, 1))
            if (folder != null) {
                got.save(File(folder, "%s_%d_%03d_gpu.png".format(name, px.toInt(), f)))
                want.save(File(folder, "%s_%d_%03d_cpu.png".format(name, px.toInt(), f)))
            }
        }
        val share = 100f * far / max(any, 1)
        val isFine = share < MOST_FAR
        if (!isFine) isGood = false
        say("%s %d px: of %d cells %.3f%% differ, %.3f%% by more than %d, in the worst picture %.3f%%, sum %08x%s".format(name, px.toInt(), any, 100f * differ / max(any, 1), share, FAR, worst, sum, if (isFine) "" else "  <- TOO MANY"))
        painter.close()
        window.close()
        clothes.close()
    }

    private fun sideOf(px: Float) = ceil((2 * COLUMN + 80f) * DENSITY / px).toInt()

    private fun size(clothes: Clothes, wide: Float, high: Float, px: Float): Pair<Int, Int> {
        val columns = ceil(wide * DENSITY / px).toInt()
        val rows = ceil(high * DENSITY / px).toInt()
        clothes.picture(columns, rows, DENSITY / px, if (px < 4f) 1 else if (px < 7f) 2 else 3)
        return columns to rows
    }

    private fun Bitmap.save(to: File) = to.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun awaitPicture(window: PictureWindow): Bitmap {
        val done = CountDownLatch(1)
        var got: Bitmap? = null
        check(window.show { bitmap, number ->
            got = bitmap?.copy(Bitmap.Config.ARGB_8888, false)
            window.taken = number + 3
            done.countDown()
        })
        done.await()
        return checkNotNull(got)
    }

    private companion object {
        val OUTFITS = listOf(
            "coat" to Outfit(WornTop.COAT, legs = WornLegs.WARM_PANTS, shoes = WornShoes.SNOW_BOOTS, hasUmbrella = true, hasWarmHat = true, hasScarf = true),
            "parka" to Outfit(WornTop.PARKA, legs = WornLegs.WARM_PANTS, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
            "cold_rain" to Outfit(WornTop.JACKET, under = WornTop.SWEATER, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true, hasWarmHat = true, hasGloves = true),
            "rain" to Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true),
            "later" to Outfit(WornTop.JACKET, later = WornTop.TSHIRT),
            "light_jacket" to Outfit(WornTop.LIGHT_JACKET, under = WornTop.SWEATER),
            "hoodie" to Outfit(WornTop.HOODIE),
            "long_sleeves" to Outfit(WornTop.LONG_SLEEVES),
            "tshirt" to Outfit(WornTop.TSHIRT, legs = WornLegs.SHORTS, hasSunHat = true),
            "tank_top" to Outfit(WornTop.TANK_TOP, legs = WornLegs.SHORTS, shoes = WornShoes.SANDALS, hasSunglasses = true),
            "nothing" to Outfit(null)
        )
        val LIGHTS = listOf(RoomLight(1f, 1f, 1f, 1f), RoomLight(0.66f, 0.69f, 0.80f, 0.75f), RoomLight(0.80f, 0.85f, 0.92f, 0.40f))
        const val DENSITY = 2.75f
        const val COLUMN = 171.35f
        const val WIDE = 354.7f
        const val HIGH = 352.7f
        const val FIRST = 240

        /** Of the simulation from one picture to the next, as at 60 a second. */
        const val STEPS = 2
        const val FILM = 100
        const val LOOKS = 4

        /** Of 255: more than a tone. */
        const val FAR = 40

        /** Percent of the cells that may differ so much: where a thing ends right between two cells, or two are equally near. */
        const val MOST_FAR = 0.1f
    }
}
