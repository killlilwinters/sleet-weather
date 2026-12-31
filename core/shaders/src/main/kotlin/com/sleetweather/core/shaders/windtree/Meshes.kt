package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.LifeMesh

/** A mesh of [count] leaves of two triangles each. */
internal fun kites(count: Int) = LifeMesh(count * 4, count * 2).also { mesh ->
    for (k in 0 until count) {
        val v = k * 4
        val c = k * 6
        mesh.corner[c] = v
        mesh.corner[c + 1] = v + 1
        mesh.corner[c + 2] = v + 2
        mesh.corner[c + 3] = v + 3
        mesh.corner[c + 4] = v + 2
        mesh.corner[c + 5] = v + 1
        for (q in v..v + 3) mesh.v[q] = 0.0015f
    }
}

/** Takes leaf [k] out of a mesh of [kites]. */
internal fun LifeMesh.hideKite(k: Int) {
    x.fill(-9f, k * 4, k * 4 + 4)
    y.fill(-9f, k * 4, k * 4 + 4)
}

/** [count] strips from one end to the other, with [across] points at each end. */
internal fun strips(count: Int, across: Int) = LifeMesh(count * across * 2, count * (across - 1) * 2).also { mesh ->
    var c = 0
    for (k in 0 until count) for (a in 0 until across - 1) {
        val v = k * across * 2 + a
        mesh.corner[c++] = v
        mesh.corner[c++] = v + across + 1
        mesh.corner[c++] = v + 1
        mesh.corner[c++] = v
        mesh.corner[c++] = v + across
        mesh.corner[c++] = v + across + 1
    }
}
