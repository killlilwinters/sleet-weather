package com.sleetweather.core.shaders

import android.app.Activity
import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.Paint
import android.opengl.GLES31
import android.os.Bundle
import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.windtree.BackLightSource
import com.sleetweather.core.shaders.windtree.Backlight
import com.sleetweather.core.shaders.windtree.Foliage
import com.sleetweather.core.shaders.windtree.Gl
import com.sleetweather.core.shaders.windtree.Glints
import com.sleetweather.core.shaders.windtree.GpuTreePainter
import com.sleetweather.core.shaders.windtree.GrownTree
import com.sleetweather.core.shaders.windtree.LivingTree
import com.sleetweather.core.shaders.windtree.SnowFall
import com.sleetweather.core.shaders.windtree.SnowLight
import com.sleetweather.core.shaders.windtree.ThroughCrown
import com.sleetweather.core.shaders.windtree.TreePainter
import com.sleetweather.core.shaders.windtree.TreeView
import com.sleetweather.core.shaders.windtree.TreeWind
import com.sleetweather.core.shaders.windtree.TreeWorkshop
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Holds the wind tree that the GPU paints against the one that Kotlin paints, the same tree at the same moment, on a real
 * GPU. The shaders repeat the Kotlin code, and no test on a computer can run them, so run this after any change to either:
 *
 *     ./gradlew :core:shaders:installDebugAndroidTest
 *     adb shell am instrument -w com.sleetweather.core.shaders.test/com.sleetweather.core.shaders.TreeOnGpuCheck
 *
 * It says how many cells differ, by how much, and whether that is more than is known to be harmless. `-e only leaf,snow`
 * and `-e pxs 5,2` take some of it, `-e films 60` goes on for so many pictures, and `-e save true` leaves all pictures in the
 * files of the test app. Each picture has a sum: after a change that should be for speed alone they are the same as before.
 * `-e times 60` measures in place of that what so many pictures cost the GPU, without and with a light behind the tree.
 */
class TreeOnGpuCheck : Instrumentation() {
    private class Scene(val name: String, val day: Int, val wind: Float, val snow: SnowFall = SnowFall.NONE, val light: RoomLight = RoomLight(1f, 1f, 1f, 1f), val low: Float = 0f)

    private lateinit var arguments: Bundle
    private var isGood = true

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        this.arguments = arguments ?: Bundle()
        start()
    }

    override fun onStart() {
        super.onStart()
        val only = arguments.getString("only")?.split(",")
        val pxs = arguments.getString("pxs")?.split(",")?.map { it.toFloat() } ?: listOf(2f, 3f, 5f, 8f)
        val films = arguments.getString("films")?.toInt() ?: 1
        val times = arguments.getString("times")?.toInt()
        val folder = if (arguments.getString("save") == "true") File(context.getExternalFilesDir(null), "tree").apply { mkdirs() } else null
        val gl = Gl.open()
        if (gl == null) say("This phone paints the tree without its GPU") else {
            val shop = TreeWorkshop(gl)
            val crew = Crew(2)
            for (scene in SCENES) if (only == null || scene.name in only) for (px in pxs) {
                if (times != null) measure(gl, shop, scene, px, times) else compare(gl, shop, crew, scene, px, films, folder)
            }
            crew.close()
            shop.close()
            say(if (isGood) "\nAll as it should be" else "\nMORE DIFFERS THAN SHOULD")
        }
        finish(if (isGood) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle())
    }

    private fun measure(gl: Gl, shop: TreeWorkshop, scene: Scene, px: Float, times: Int) {
        val cellDp = px / DENSITY
        val side = ceil(CARD_DP / cellDp).toInt()
        val tree = LivingTree(TreeWind(scene.wind, scene.wind * 2.1f, 270f), Foliage.of(41.9f, scene.day), scene.snow)
        tree.settle(4f)
        val view = VIEW.inWind(tree.wind, cellDp)
        val radius = DISC_DP / cellDp
        for (sees in listOf(false, true)) {
            val window = checkNotNull(TreeWindow.open(gl, side, if (sees) side * ThroughCrown.PICTURES else side))
            gl.goTo(window.window)
            val gpu = GpuTreePainter(GrownTree(tree), shop)
            gpu.isShutterOpen = TreePainter.isBlurred(px)
            gpu.sparkleAround(DISC_X / cellDp, DISC_Y / cellDp, radius)
            val took = ArrayList<Float>()
            var got: Bitmap? = null
            for (n in 0 until times) {
                tree.advance(STEPS)
                check(window.hasRoom())
                // The timer of some drivers leaves out compute work, so the clock has it
                GLES31.glFinish()
                val from = System.nanoTime()
                check(gpu.paint(view, side, side, cellDp, TreeMaker.fine(px), scene.light, SnowLight.DAY, scene.low, (CORNER_DP / cellDp).roundToInt(), hasRoom = false, seesThrough = sees))
                GLES31.glFinish()
                if (n >= times / 4) took += (System.nanoTime() - from) / 1e6f
                got = awaitPicture(window)
            }
            took.sort()
            say("%s %d px%s: %.2f ms for a picture, %.2f in one of ten".format(scene.name, px.toInt(), if (sees) " with a light" else "", took[took.size / 2], took[took.size * 9 / 10]))
            if (sees) {
                val shader = TreeBacklight.shader()
                TreeBacklight.tell(shader, checkNotNull(got), side, DISC_X / cellDp, DISC_Y / cellDp, radius, LIGHTS[0].second, cellDp, FloatArray(TreeBacklight.MOST_WORDS * 4) { -1e5f }, 1f, 1f, hasTree = true)
                val lit = CellPicture()
                fun milliseconds(layers: Int): Float {
                    val all = (0 until 12).map {
                        val from = System.nanoTime()
                        check(lit.paint(side, side) { canvas -> repeat(layers) { canvas.drawRect(0f, 0f, side.toFloat(), side.toFloat(), Paint().also { it.shader = shader }) } })
                        checkNotNull(lit.bitmap).copy(Bitmap.Config.ARGB_8888, false)
                        (System.nanoTime() - from) / 1e6f
                    }
                    return all.sorted()[5]
                }
                say("   and the light on it %.2f ms in each frame".format((milliseconds(9) - milliseconds(1)) / 8f))
                lit.close()
            }
            gpu.close()
            window.close()
        }
    }

    private fun compare(gl: Gl, shop: TreeWorkshop, crew: Crew, scene: Scene, px: Float, films: Int, folder: File?) {
        val cellDp = px / DENSITY
        val side = ceil(CARD_DP / cellDp).toInt()
        val fine = TreeMaker.fine(px)
        val corner = (CORNER_DP / cellDp).roundToInt()
        val tree = LivingTree(TreeWind(scene.wind, scene.wind * 2.1f, 270f), Foliage.of(41.9f, scene.day), scene.snow)
        tree.settle(4f)
        val words = IntArray(WORDS.size) { (WORDS[it] / cellDp).roundToInt() }
        val view = VIEW.inWind(tree.wind, cellDp)
        val window = checkNotNull(TreeWindow.open(gl, side, side * ThroughCrown.PICTURES))
        gl.goTo(window.window)
        val gpu = GpuTreePainter(GrownTree(tree), shop)
        val cpu = TreePainter(tree, crew)
        gpu.keepClear(words)
        cpu.keepClear(words)
        cpu.seeThrough()
        val backlight = Backlight()
        val lit = CellPicture()
        gpu.isShutterOpen = TreePainter.isBlurred(px)
        cpu.isShutterOpen = gpu.isShutterOpen
        val cells = IntArray(side * side)
        for (n in 0 until films) {
            if (n > 0) tree.advance(STEPS)
            check(window.hasRoom() && gpu.paint(view, side, side, cellDp, fine, scene.light, SnowLight.DAY, scene.low, corner, hasRoom = true, seesThrough = true))
            // Like the Kotlin painter's picture on its way through a bitmap, so that both have been premultiplied
            val got = awaitPicture(window)
            gpu.readGlints(IntArray(Glints.MOST))
            cpu.paint(view, side, side, cellDp, fine, scene.light, cells, SnowLight.DAY, scene.low)
            TreeMaker.roundCorners(cells, side, corner)
            val want = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { it.setPixels(cells, 0, side, 0, 0, side, side) }
            val name = "${scene.name}_${px.toInt()}" + if (films > 1) "_%03d".format(n) else ""
            tell(name, got, want, side)
            val same = (0 until gpu.glints.count).count { k -> (0 until cpu.glints.count).any { cpu.glints.cell[it] == gpu.glints.cell[k] } }
            if (cpu.glints.count > 0) say("   glints above white: $same of ${cpu.glints.count} the same")
            val through = checkNotNull(cpu.behind)
            val both = Bitmap.createBitmap(side, side * ThroughCrown.PICTURES, Bitmap.Config.ARGB_8888).also { all ->
                all.setPixels(cells, 0, side, 0, 0, side, side)
                val numbers = IntArray(side * side)
                for (k in 1 until ThroughCrown.PICTURES) {
                    all.setPixels(through.asPicture(k, numbers), 0, side, 0, side * k, side, side)
                    val seen = IntArray(side * side).also { got.getPixels(it, 0, side, 0, side * k, side, side) }
                    for ((part, what) in (if (k == 1) listOf("red", "green", "gap") else listOf("blue", "wood", "sparkle")).withIndex()) {
                        var off = 0L
                        var far = 0
                        for (i in seen.indices) {
                            val d = abs((seen[i] ushr (16 - 8 * part) and 255) - (numbers[i] ushr (16 - 8 * part) and 255))
                            off += d
                            if (d > FAR) far++
                        }
                        say("   lets through %s: %.2f of 255 off on average, %.2f%% by more than %d".format(what, off.toFloat() / seen.size, 100f * far / seen.size, FAR))
                    }
                }
            }
            for ((light, source) in LIGHTS) {
                val radius = DISC_DP / cellDp
                val x = DISC_X / cellDp
                val y = DISC_Y / cellDp
                check(backlight.light(cells, through, source, x, y, radius, cellDp, words))
                val over = backlight.over
                for (i in 0 until side * side) {
                    fun part(k: Int, glass: Int) = (glass * (1f - over[i * 4 + 3]) + over[i * 4 + k] * 255f + 0.5f).toInt().coerceIn(0, 255)
                    cells[i] = (0xFF shl 24) or (part(0, GLASS shr 16 and 255) shl 16) or (part(1, GLASS shr 8 and 255) shl 8) or part(2, GLASS and 255)
                }
                val wanted = Bitmap.createBitmap(cells, side, side, Bitmap.Config.ARGB_8888)
                for ((by, from) in listOf("shader alone" to both, "all of it" to got)) {
                    val shader = TreeBacklight.shader()
                    TreeBacklight.tell(shader, from, side, x, y, radius, source, cellDp, FloatArray(TreeBacklight.MOST_WORDS * 4) { if (it < words.size) words[it].toFloat() else -1e5f }, Backlight.BEHIND_WORDS, 1f, hasTree = true)
                    check(lit.paint(side, side) { canvas ->
                        canvas.drawColor(GLASS)
                        canvas.drawRect(0f, 0f, side.toFloat(), side.toFloat(), Paint().also { it.shader = shader })
                    })
                    val shown = checkNotNull(lit.bitmap).copy(Bitmap.Config.ARGB_8888, false)
                    tell("$name $light, $by", shown, wanted, side)
                    folder?.let { shown.save(File(it, "${name}_${light}_${by.substringBefore(' ')}.png")) }
                }
                folder?.let { wanted.save(File(it, "${name}_${light}_cpu.png")) }
                want.getPixels(cells, 0, side, 0, 0, side, side)
            }
            folder?.let {
                got.save(File(it, "${name}_gpu.png"))
                want.save(File(it, "${name}_cpu.png"))
            }
        }
        lit.close()
        gpu.close()
        window.close()
    }

    private fun Bitmap.save(to: File) = to.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun awaitPicture(window: TreeWindow): Bitmap {
        val done = CountDownLatch(1)
        var got: Bitmap? = null
        check(window.show { bitmap, number ->
            got = bitmap?.copy(Bitmap.Config.ARGB_8888, false)
            window.taken = number + MOST_PICTURES
            done.countDown()
        })
        done.await()
        return checkNotNull(got)
    }

    private fun tell(name: String, got: Bitmap, want: Bitmap, side: Int) {
        val a = IntArray(side * side).also { got.getPixels(it, 0, side, 0, 0, side, side) }
        val b = IntArray(side * side).also { want.getPixels(it, 0, side, 0, 0, side, side) }
        var any = 0
        var differ = 0
        var far = 0
        for (i in a.indices) if (a[i] or b[i] != 0) {
            any++
            val d = intArrayOf(0, 8, 16, 24).maxOf { abs((a[i] ushr it and 255) - (b[i] ushr it and 255)) }
            if (d > 1) differ++
            if (d > FAR) far++
        }
        val farShare = 100f * far / max(any, 1)
        val isFine = farShare < MOST_FAR
        if (!isFine) isGood = false
        say("%s: of %d cells %.2f%% differ, %.2f%% by more than %d, sum %08x%s".format(name, any, 100f * differ / max(any, 1), farShare, FAR, a.contentHashCode(), if (isFine) "" else "  <- TOO MANY"))
    }

    private fun say(line: String) = sendStatus(0, Bundle().apply { putString(REPORT_KEY_STREAMRESULT, line + "\n") })

    private companion object {
        val SCENES = listOf(
            Scene("leaf", 197, 21f), Scene("bare", 15, 21f), Scene("autumn", 290, 12f), Scene("calm", 197, 3f),
            Scene("snow", 15, 14f, SnowFall(0f, -5f, 1f, 0.2f)), Scene("dusk", 197, 21f, light = RoomLight(0.95f, 0.72f, 0.6f, 0.8f), low = 0.8f)
        )
        /** What may be behind it, and the glass it is seen on. */
        val LIGHTS = listOf("low sun" to BackLightSource().sun(1f, 1f, 0f), "moon" to BackLightSource().moon(1f, 1f, 0f))
        const val GLASS = 0xFF28405A.toInt()
        const val DENSITY = 2.75f
        const val CARD_DP = 363.6f

        /** A disc behind the crown, as large as on a screen 785 dp high, dp. */
        const val DISC_X = 262f
        const val DISC_Y = 120f
        const val DISC_DP = 0.056f * 0.93f * 785f
        const val CORNER_DP = 28f
        val VIEW = TreeView(238f, 287f, 11f)
        val WORDS = intArrayOf(12, 12, 100, 90, 12, 130, 120, 200, 12, 290, 350, 350)

        /** Of the simulation from one picture to the next, as at 60 a second. */
        const val STEPS = 2
        const val MOST_PICTURES = 3

        /** Of 255: more than a tone. */
        const val FAR = 40

        /** Percent of the cells that may differ so much: where two leaves are equally near, or a thing ends right between two cells. */
        const val MOST_FAR = 0.7f
    }
}
