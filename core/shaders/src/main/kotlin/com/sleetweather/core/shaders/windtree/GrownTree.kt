package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.Dye
import com.sleetweather.core.shaders.wardrobe.LifeMesh
import com.sleetweather.core.shaders.wardrobe.LifeTarget
import com.sleetweather.core.shaders.wardrobe.RoomLight

/**
 * A tree with all that has to be known of it before [GpuTreePainter] can paint it. That is a good half second of work for
 * a phone, and none of it needs the GPU, so any thread can do it while the one for the trees moves another one.
 */
internal class GrownTree(val tree: LivingTree) {
    val leaves = TreeLeaves(tree)
    val wood = WoodLayer(tree, leaves.around)
    val meadow = MeadowLayer(tree, leaves.around)

    /** Works out its shade in this [light], so that the first picture takes no longer than the others. */
    fun light(light: RoomLight, low: Float, view: TreeView, cellDp: Float) {
        leaves.lamp(light, low)
        wood.draw(Nowhere, view, cellDp)
        meadow.draw(Nowhere, view, cellDp)
    }

    private object Nowhere : LifeTarget {
        override var share = 1f
        override fun draw(mesh: LifeMesh, art: Art, inside: Dye?, lift: Float, isSame: Boolean, yields: Float, insideYields: Float) = Unit
    }
}
