package com.sleetweather.core.shaders.wardrobe

import kotlin.math.max
import kotlin.math.sqrt

/** A place of a form while it is made. */
internal class Place(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
    fun set(x: Float, y: Float, z: Float) {
        this.x = x
        this.y = y
        this.z = z
    }
}

/**
 * A surface that keeps its form: [shape] gives the place for each a and b from 0 to 1. The [art] is
 * painted in the same terms, a times [wide] and b times [high] meters, so that it can ask for places too.
 */
internal class Form(
    columns: Int,
    rows: Int,
    val wide: Float,
    val high: Float,
    val inside: Dye?,
    private val shape: (a: Float, b: Float, to: Place) -> Unit,
    /** Which side looks out, for a surface that does not tell by itself, like a flat one. */
    isInsideOut: Boolean? = null,
    paint: Spot.(a: Float, b: Float, at: Place) -> Unit
) {
    val mesh = LifeMesh((columns + 1) * (rows + 1), columns * rows * 2)
    val art: Art

    init {
        val w = columns + 1
        val p = Place()
        val q = Place()
        for (r in 0..rows) for (c in 0..columns) {
            val i = r * w + c
            val a = c / columns.toFloat()
            val b = r / rows.toFloat()
            shape(a, b, p)
            mesh.x[i] = p.x
            mesh.y[i] = p.y
            mesh.z[i] = p.z
            mesh.u[i] = a * wide
            mesh.v[i] = b * high
            // Normals from the shape itself, so that a seam where it closes is not seen
            val e = 0.004f
            shape(a + e, b, p)
            shape(a - e, b, q)
            val ax = p.x - q.x
            val ay = p.y - q.y
            val az = p.z - q.z
            shape(a, minOf(b + e, 1f), p)
            shape(a, maxOf(b - e, 0f), q)
            val bx = p.x - q.x
            val by = p.y - q.y
            val bz = p.z - q.z
            var nx = ay * bz - az * by
            var ny = az * bx - ax * bz
            var nz = ax * by - ay * bx
            val l = sqrt(nx * nx + ny * ny + nz * nz) + 1e-20f
            mesh.nx[i] = nx / l
            mesh.ny[i] = ny / l
            mesh.nz[i] = nz / l
        }
        val mx = mesh.x.average()
        val my = mesh.y.average()
        val mz = mesh.z.average()
        // Out is away from its middle
        val isTurned = isInsideOut ?: (mesh.x.indices.sumOf { (mesh.x[it] - mx) * mesh.nx[it] + (mesh.y[it] - my) * mesh.ny[it] + (mesh.z[it] - mz) * mesh.nz[it] } < 0.0)
        if (isTurned) for (i in mesh.nx.indices) {
            mesh.nx[i] = -mesh.nx[i]
            mesh.ny[i] = -mesh.ny[i]
            mesh.nz[i] = -mesh.nz[i]
        }
        var k = 0
        for (r in 0 until rows) for (c in 0 until columns) {
            val i = r * w + c
            if (isTurned) {
                mesh.corner[k++] = i; mesh.corner[k++] = i + w; mesh.corner[k++] = i + 1
                mesh.corner[k++] = i + 1; mesh.corner[k++] = i + w; mesh.corner[k++] = i + w + 1
            } else {
                mesh.corner[k++] = i; mesh.corner[k++] = i + 1; mesh.corner[k++] = i + w
                mesh.corner[k++] = i + 1; mesh.corner[k++] = i + w + 1; mesh.corner[k++] = i + w
            }
        }
        art = Art(0f, 0f, wide, high, 0.0025f) { u, v ->
            val a = (u / wide).coerceIn(0f, 1f)
            val b = (v / high).coerceIn(0f, 1f)
            shape(a, b, p)
            paint(a, b, p)
        }
    }
}

/**
 * A thing that keeps its form: shoes, boots, an umbrella. Its [forms] are in its own meters around its
 * center of mass; [turn] puts them where it is. One that gets smaller in the pile is [folded] there: that has the
 * same points in other places, and the way from one to the other is straight.
 */
internal class Solid(val forms: List<Form>, private val folded: Solid? = null) {
    /** 0 as it is, to 1 as [folded]. */
    var foldedBy = 0f

    fun foldingTo(folded: Solid?) = if (folded == null) this else Solid(forms, folded)

    fun moved(x: Float, y: Float, z: Float) = apply {
        for (form in forms) for (i in form.mesh.x.indices) {
            form.mesh.x[i] += x
            form.mesh.y[i] += y
            form.mesh.z[i] += z
        }
    }

    private val parts = List(forms.size) { Part(it) }

    /** The other one of the two that fold into each other. */
    private var partner = folded

    init {
        folded?.partner = this
    }

    // How it stands now, and how much of the other one is in it
    private val turned = FloatArray(9)
    private var atX = 0f
    private var atY = 0f
    private var atZ = 0f
    private var highest = -10f
    private var share = 0f

    /** One of its [forms] where it stands now. */
    inner class Part(val k: Int) : MeshRule {
        val mesh = LifeMesh(forms[k].mesh.x.size, forms[k].mesh.triangles)
        private var isLaid = false

        init {
            forms[k].mesh.u.copyInto(mesh.u)
            forms[k].mesh.v.copyInto(mesh.v)
            forms[k].mesh.corner.copyInto(mesh.corner)
            mesh.rule = this
        }

        fun isOld() {
            isLaid = false
        }

        /** As it was made, and the other one that it may fold into. */
        val made: LifeMesh get() = forms[k].mesh
        val other: LifeMesh? get() = partner?.forms?.get(k)?.mesh

        /** Its [solid]'s other self has the same part, which is drawn in place of this one. */
        val twin: Part? get() = partner?.parts?.get(k)
        val solid get() = this@Solid

        /** Works its corners out, unless that has been done. */
        fun lay() {
            if (isLaid) return
            isLaid = true
            put(made, if (share > 0f) other else null, mesh)
        }
    }

    fun named(name: String): Solid = apply { for (part in parts) part.mesh.name = name; folded?.named(name) }

    /** [m] is a rotation, row by row. Nothing of it is drawn above [highest], m. Only noted: whoever draws it puts its corners there. */
    fun turn(m: FloatArray, px: Float, py: Float, pz: Float, highest: Float = -10f) {
        // Nearer to the other one it is that one which is drawn, with what is painted on it
        if (folded != null && foldedBy > 0.5f) folded.note(1f - foldedBy, m, px, py, pz, highest)
        else note(if (folded == null) 0f else foldedBy, m, px, py, pz, highest)
    }

    /** [share] of the way to the other one. */
    private fun note(share: Float, m: FloatArray, px: Float, py: Float, pz: Float, highest: Float) {
        this.share = share
        m.copyInto(turned)
        atX = px
        atY = py
        atZ = pz
        this.highest = highest
        for (part in parts) part.isOld()
    }

    /** The same as [POSE] numbers from [at] on: its rotation with its place beside each row, what it is not drawn above and how much of the other one is in it. */
    fun tell(to: FloatArray, at: Int) {
        for (r in 0..2) turned.copyInto(to, at + r * 4, r * 3, r * 3 + 3)
        to[at + 3] = atX
        to[at + 7] = atY
        to[at + 11] = atZ
        to[at + 12] = highest
        to[at + 13] = share
    }

    /** Where its middle is now, and how far it reaches around that at most, m. */
    fun middle(to: (x: Float, y: Float, z: Float, around: Float) -> Unit) = to(atX, atY, atZ, reach)

    /** From where it turns about to its furthest corner, in either form. */
    private val reach by lazy { max(reachOf(this), partner?.let { reachOf(it) } ?: 0f) }

    private fun reachOf(solid: Solid) = solid.forms.maxOf { form -> form.mesh.run { x.indices.maxOf { sqrt(x[it] * x[it] + y[it] * y[it] + z[it] * z[it]) } } }

    private fun put(a: LifeMesh, c: LifeMesh?, b: LifeMesh) {
        val m = turned
        for (i in a.x.indices) {
            var x = a.x[i]
            var y = a.y[i]
            var z = a.z[i]
            var nx = a.nx[i]
            var ny = a.ny[i]
            var nz = a.nz[i]
            if (c != null) {
                x = mixed(x, c.x[i], share)
                y = mixed(y, c.y[i], share)
                z = mixed(z, c.z[i], share)
                nx = mixed(nx, c.nx[i], share)
                ny = mixed(ny, c.ny[i], share)
                nz = mixed(nz, c.nz[i], share)
            }
            b.x[i] = m[0] * x + m[1] * y + m[2] * z + atX
            b.y[i] = max(highest, m[3] * x + m[4] * y + m[5] * z + atY)
            b.z[i] = m[6] * x + m[7] * y + m[8] * z + atZ
            b.nx[i] = m[0] * nx + m[1] * ny + m[2] * nz
            b.ny[i] = m[3] * nx + m[4] * ny + m[5] * nz
            b.nz[i] = m[6] * nx + m[7] * ny + m[8] * nz
        }
    }

    fun draw(on: LifeTarget, lift: Float = 0f) {
        if (folded != null && foldedBy > 0.5f) return folded.draw(on, lift)
        for (k in forms.indices) on.draw(parts[k].mesh, forms[k].art, forms[k].inside, lift)
    }

    companion object {
        const val POSE = 16
    }
}
