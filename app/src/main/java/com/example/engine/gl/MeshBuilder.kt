package com.example.engine.gl

import com.example.data.CarBodyStyle
import com.example.engine.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure procedural geometry engine implementing:
 *  - Subdivision Surface (smooth midpoint triangle subdivision + radial normal averaging)
 *  - Bevel (chamfered multi-face box/edge builder so PBR Clear Coat catches every sharp ridge)
 *  - Sculpted sports car body meshes (4 distinct styles), multi-spoke rims, brake calipers,
 *    cockpit steering wheel, skyscrapers, trees, street lights, traffic signals, tunnel arches, bridge pillars.
 */
class MeshData(
    val vertices: MutableList<Float> = mutableListOf(),
    val indices: MutableList<Int> = mutableListOf()
) {
    fun addVertex(p: Vec3, n: Vec3, u: Float, v: Float, r: Float = 1f, g: Float = 1f, b: Float = 1f): Int {
        val idx = vertices.size / 11
        val nn = n.normalized()
        vertices.add(p.x); vertices.add(p.y); vertices.add(p.z)
        vertices.add(nn.x); vertices.add(nn.y); vertices.add(nn.z)
        vertices.add(u); vertices.add(v)
        vertices.add(r); vertices.add(g); vertices.add(b)
        return idx
    }

    fun addTri(a: Int, b: Int, c: Int) {
        indices.add(a); indices.add(b); indices.add(c)
    }

    fun addQuad(a: Int, b: Int, c: Int, d: Int) {
        indices.add(a); indices.add(b); indices.add(c)
        indices.add(a); indices.add(c); indices.add(d)
    }

    fun toGlMesh(): GlMesh = GlMesh(vertices.toFloatArray(), indices.toIntArray())

    /**
     * Real Subdivision Surface pass: splits every triangle into 4 smooth sub-triangles
     * and recomputes smooth area-weighted vertex normals for glossy automotive reflections.
     */
    fun subdivideSmooth(iterations: Int = 1, smoothFactor: Float = 0.25f): MeshData {
        var curVerts = vertices.toMutableList()
        var curIdx = indices.toMutableList()

        repeat(iterations) {
            val edgeMap = HashMap<Long, Int>()
            val newIdx = ArrayList<Int>(curIdx.size * 4)

            fun getPos(i: Int) = Vec3(curVerts[i * 11], curVerts[i * 11 + 1], curVerts[i * 11 + 2])
            fun getNorm(i: Int) = Vec3(curVerts[i * 11 + 3], curVerts[i * 11 + 4], curVerts[i * 11 + 5])

            fun midpoint(a: Int, b: Int): Int {
                val lo = minOf(a, b)
                val hi = maxOf(a, b)
                val key = (lo.toLong() shl 32) or (hi.toLong() and 0xFFFFFFFFL)
                edgeMap[key]?.let { return it }

                val pa = getPos(a); val pb = getPos(b)
                val na = getNorm(a); val nb = getNorm(b)
                val avgN = (na + nb).normalized()
                // Push midpoint slightly outward along averaged normal for organic curve curvature
                val chordLen = (pb - pa).length()
                val bulge = avgN * (chordLen * smoothFactor * (1f - na.dot(nb)).coerceIn(0f, 0.55f))
                val pm = (pa + pb) * 0.5f + bulge

                val ua = curVerts[a * 11 + 6]; val va = curVerts[a * 11 + 7]
                val ub = curVerts[b * 11 + 6]; val vb = curVerts[b * 11 + 7]
                val ra = curVerts[a * 11 + 8]; val ga = curVerts[a * 11 + 9]; val ba = curVerts[a * 11 + 10]
                val rb = curVerts[b * 11 + 8]; val gb = curVerts[b * 11 + 9]; val bb = curVerts[b * 11 + 10]

                val m = curVerts.size / 11
                curVerts.add(pm.x); curVerts.add(pm.y); curVerts.add(pm.z)
                curVerts.add(avgN.x); curVerts.add(avgN.y); curVerts.add(avgN.z)
                curVerts.add((ua + ub) * 0.5f); curVerts.add((va + vb) * 0.5f)
                curVerts.add((ra + rb) * 0.5f); curVerts.add((ga + gb) * 0.5f); curVerts.add((ba + bb) * 0.5f)
                edgeMap[key] = m
                return m
            }

            for (i in curIdx.indices step 3) {
                val a = curIdx[i]
                val b = curIdx[i + 1]
                val c = curIdx[i + 2]
                val ab = midpoint(a, b)
                val bc = midpoint(b, c)
                val ca = midpoint(c, a)
                newIdx.add(a); newIdx.add(ab); newIdx.add(ca)
                newIdx.add(ab); newIdx.add(b); newIdx.add(bc)
                newIdx.add(ca); newIdx.add(bc); newIdx.add(c)
                newIdx.add(ab); newIdx.add(bc); newIdx.add(ca)
            }
            curIdx = newIdx
        }

        // Recompute smooth vertex normals across shared triangles
        val vertCount = curVerts.size / 11
        val accum = Array(vertCount) { floatArrayOf(0f, 0f, 0f) }
        for (i in curIdx.indices step 3) {
            val i0 = curIdx[i]; val i1 = curIdx[i + 1]; val i2 = curIdx[i + 2]
            val p0 = Vec3(curVerts[i0 * 11], curVerts[i0 * 11 + 1], curVerts[i0 * 11 + 2])
            val p1 = Vec3(curVerts[i1 * 11], curVerts[i1 * 11 + 1], curVerts[i1 * 11 + 2])
            val p2 = Vec3(curVerts[i2 * 11], curVerts[i2 * 11 + 1], curVerts[i2 * 11 + 2])
            val fn = (p1 - p0).cross(p2 - p0)
            for (vi in intArrayOf(i0, i1, i2)) {
                accum[vi][0] += fn.x; accum[vi][1] += fn.y; accum[vi][2] += fn.z
            }
        }
        for (v in 0 until vertCount) {
            val n = Vec3(accum[v][0], accum[v][1], accum[v][2]).normalized()
            curVerts[v * 11 + 3] = n.x
            curVerts[v * 11 + 4] = n.y
            curVerts[v * 11 + 5] = n.z
        }
        return MeshData(curVerts, curIdx)
    }
}

object MeshBuilder {

    /**
     * Beveled Box builder: rounds/chamfers box corners slightly along outward normals
     * so clear-coat and metallic highlights catch crisp bevel ridges.
     */
    fun addBeveledBox(
        m: MeshData,
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        bevel: Float = 0.04f,
        r: Float = 1f, g: Float = 1f, b: Float = 1f
    ) {
        val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
        val bv = minOf(bevel, minOf(hx, minOf(hy, hz)) * 0.42f)

        val faces = listOf(
            // normal, uAxis, vAxis, dist, halfU, halfV
            Triple(Vec3(0f, 0f, 1f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f)) to floatArrayOf(hz, hx, hy),
            Triple(Vec3(0f, 0f, -1f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f)) to floatArrayOf(hz, hx, hy),
            Triple(Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f), Vec3(0f, 1f, 0f)) to floatArrayOf(hx, hz, hy),
            Triple(Vec3(-1f, 0f, 0f), Vec3(0f, 0f, 1f), Vec3(0f, 1f, 0f)) to floatArrayOf(hx, hz, hy),
            Triple(Vec3(0f, 1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f)) to floatArrayOf(hy, hx, hz),
            Triple(Vec3(0f, -1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f)) to floatArrayOf(hy, hx, hz)
        )

        val center = Vec3(cx, cy, cz)
        for ((axes, dims) in faces) {
            val (n, u, v) = axes
            val dist = dims[0]; val hu = dims[1]; val hv = dims[2]
            val iu = (hu - bv).coerceAtLeast(0.001f)
            val iv = (hv - bv).coerceAtLeast(0.001f)

            val c = center + n * dist
            val i0 = m.addVertex(c - u * iu - v * iv, n, 0f, 0f, r, g, b)
            val i1 = m.addVertex(c + u * iu - v * iv, n, 1f, 0f, r, g, b)
            val i2 = m.addVertex(c + u * iu + v * iv, n, 1f, 1f, r, g, b)
            val i3 = m.addVertex(c - u * iu + v * iv, n, 0f, 1f, r, g, b)
            m.addQuad(i0, i1, i2, i3)

            if (bv > 0.001f) {
                val cb = center + n * (dist - bv)
                val o0 = m.addVertex(cb - u * hu - v * hv, (n - u - v).normalized(), 0f, 0f, r, g, b)
                val o1 = m.addVertex(cb + u * hu - v * hv, (n + u - v).normalized(), 1f, 0f, r, g, b)
                val o2 = m.addVertex(cb + u * hu + v * hv, (n + u + v).normalized(), 1f, 1f, r, g, b)
                val o3 = m.addVertex(cb - u * hu + v * hv, (n - u + v).normalized(), 0f, 1f, r, g, b)
                m.addQuad(o0, o1, i1, i0)
                m.addQuad(o1, o2, i2, i1)
                m.addQuad(o2, o3, i3, i2)
                m.addQuad(o3, o0, i0, i3)
            }
        }
    }

    fun addCylinder(
        m: MeshData,
        cx: Float, cy: Float, cz: Float,
        radius: Float, width: Float,
        segments: Int = 20,
        axisX: Boolean = true,
        r: Float = 1f, g: Float = 1f, b: Float = 1f
    ) {
        val hw = width * 0.5f
        val ring0 = IntArray(segments)
        val ring1 = IntArray(segments)
        for (i in 0 until segments) {
            val a = (i.toFloat() / segments) * 2f * PI.toFloat()
            val ca = cos(a); val sa = sin(a)
            if (axisX) {
                ring0[i] = m.addVertex(Vec3(cx - hw, cy + ca * radius, cz + sa * radius), Vec3(0f, ca, sa), i.toFloat() / segments, 0f, r, g, b)
                ring1[i] = m.addVertex(Vec3(cx + hw, cy + ca * radius, cz + sa * radius), Vec3(0f, ca, sa), i.toFloat() / segments, 1f, r, g, b)
            } else {
                ring0[i] = m.addVertex(Vec3(cx + ca * radius, cy - hw, cz + sa * radius), Vec3(ca, 0f, sa), i.toFloat() / segments, 0f, r, g, b)
                ring1[i] = m.addVertex(Vec3(cx + ca * radius, cy + hw, cz + sa * radius), Vec3(ca, 0f, sa), i.toFloat() / segments, 1f, r, g, b)
            }
        }
        for (i in 0 until segments) {
            val next = (i + 1) % segments
            m.addQuad(ring0[i], ring0[next], ring1[next], ring1[i])
        }
        // Caps
        if (axisX) {
            val cL = m.addVertex(Vec3(cx - hw, cy, cz), Vec3(-1f, 0f, 0f), 0.5f, 0.5f, r, g, b)
            val cR = m.addVertex(Vec3(cx + hw, cy, cz), Vec3(1f, 0f, 0f), 0.5f, 0.5f, r, g, b)
            for (i in 0 until segments) {
                val next = (i + 1) % segments
                val a0 = (i.toFloat() / segments) * 2f * PI.toFloat()
                val a1 = (next.toFloat() / segments) * 2f * PI.toFloat()
                val l0 = m.addVertex(Vec3(cx - hw, cy + cos(a0) * radius, cz + sin(a0) * radius), Vec3(-1f, 0f, 0f), 0.5f, 0.5f, r, g, b)
                val l1 = m.addVertex(Vec3(cx - hw, cy + cos(a1) * radius, cz + sin(a1) * radius), Vec3(-1f, 0f, 0f), 0.5f, 0.5f, r, g, b)
                m.addTri(cL, l1, l0)
                val r0 = m.addVertex(Vec3(cx + hw, cy + cos(a0) * radius, cz + sin(a0) * radius), Vec3(1f, 0f, 0f), 0.5f, 0.5f, r, g, b)
                val r1 = m.addVertex(Vec3(cx + hw, cy + cos(a1) * radius, cz + sin(a1) * radius), Vec3(1f, 0f, 0f), 0.5f, 0.5f, r, g, b)
                m.addTri(cR, r0, r1)
            }
        } else {
            val cB = m.addVertex(Vec3(cx, cy - hw, cz), Vec3(0f, -1f, 0f), 0.5f, 0.5f, r, g, b)
            val cT = m.addVertex(Vec3(cx, cy + hw, cz), Vec3(0f, 1f, 0f), 0.5f, 0.5f, r, g, b)
            for (i in 0 until segments) {
                val next = (i + 1) % segments
                val a0 = (i.toFloat() / segments) * 2f * PI.toFloat()
                val a1 = (next.toFloat() / segments) * 2f * PI.toFloat()
                val b0 = m.addVertex(Vec3(cx + cos(a0) * radius, cy - hw, cz + sin(a0) * radius), Vec3(0f, -1f, 0f), 0.5f, 0.5f, r, g, b)
                val b1 = m.addVertex(Vec3(cx + cos(a1) * radius, cy - hw, cz + sin(a1) * radius), Vec3(0f, -1f, 0f), 0.5f, 0.5f, r, g, b)
                m.addTri(cB, b0, b1)
                val t0 = m.addVertex(Vec3(cx + cos(a0) * radius, cy + hw, cz + sin(a0) * radius), Vec3(0f, 1f, 0f), 0.5f, 0.5f, r, g, b)
                val t1 = m.addVertex(Vec3(cx + cos(a1) * radius, cy + hw, cz + sin(a1) * radius), Vec3(0f, 1f, 0f), 0.5f, 0.5f, r, g, b)
                m.addTri(cT, t1, t0)
            }
        }
    }

    /**
     * Builds a sculpted, smooth subdivided sports car chassis + separate glass cabin + aero trim + lights.
     */
    data class CarMeshPack(
        val body: GlMesh,
        val glass: GlMesh,
        val trim: GlMesh,
        val headlights: GlMesh,
        val taillights: GlMesh,
        val exhaust: GlMesh,
        val neonStrip: GlMesh
    )

    fun buildCarMeshPack(style: CarBodyStyle, width: Float, length: Float, height: Float, spoilerH: Float): CarMeshPack {
        val hw = width * 0.5f
        val hl = length * 0.5f

        val bodyMesh = MeshData()
        // Sculpted longitudinal profile for subdivided car body
        val hoodY = when (style) {
            CarBodyStyle.HYPER_WEDGE -> 0.54f
            CarBodyStyle.PROTOTYPE_GT -> 0.50f
            CarBodyStyle.WIDEBODY_MUSCLE -> 0.68f
            CarBodyStyle.SPORT_COUPE -> 0.62f
        }
        val waistY = hoodY + 0.08f
        val roofY = height * 0.96f
        val noseZ = hl
        val rearZ = -hl

        // Main lower fuselage (beveled + subdivided smoothly)
        addBeveledBox(bodyMesh, 0f, 0.36f, 0f, width * 0.96f, 0.42f, length * 0.92f, 0.14f)
        // Flared widebody fenders (front & rear arches)
        val archFlare = if (style == CarBodyStyle.WIDEBODY_MUSCLE) 0.12f else 0.07f
        addBeveledBox(bodyMesh, hw - 0.14f, 0.44f, hl * 0.56f, 0.28f + archFlare, 0.42f, 1.12f, 0.11f)
        addBeveledBox(bodyMesh, -hw + 0.14f, 0.44f, hl * 0.56f, 0.28f + archFlare, 0.42f, 1.12f, 0.11f)
        addBeveledBox(bodyMesh, hw - 0.14f, 0.46f, -hl * 0.56f, 0.30f + archFlare, 0.46f, 1.20f, 0.12f)
        addBeveledBox(bodyMesh, -hw + 0.14f, 0.46f, -hl * 0.56f, 0.30f + archFlare, 0.46f, 1.20f, 0.12f)
        // Sculpted hood & rear deck
        addBeveledBox(bodyMesh, 0f, hoodY - 0.08f, hl * 0.48f, width * 0.80f, 0.24f, length * 0.42f, 0.09f)
        addBeveledBox(bodyMesh, 0f, waistY - 0.04f, -hl * 0.52f, width * 0.86f, 0.28f, length * 0.40f, 0.10f)
        // Roof panel
        addBeveledBox(bodyMesh, 0f, roofY - 0.06f, -hl * 0.06f, width * 0.66f, 0.12f, length * 0.32f, 0.05f)
        // Side mirrors
        addBeveledBox(bodyMesh, hw * 0.82f, waistY + 0.14f, hl * 0.18f, 0.22f, 0.10f, 0.14f, 0.03f)
        addBeveledBox(bodyMesh, -hw * 0.82f, waistY + 0.14f, hl * 0.18f, 0.22f, 0.10f, 0.14f, 0.03f)
        // Apply actual Subdivision Surface smoothing pass!
        val smoothBody = bodyMesh.subdivideSmooth(iterations = 1, smoothFactor = 0.22f)

        // Cockpit glass canopy
        val glassMesh = MeshData()
        addBeveledBox(glassMesh, 0f, waistY + (roofY - waistY) * 0.42f, -hl * 0.04f, width * 0.69f, (roofY - waistY) * 0.86f, length * 0.48f, 0.12f)
        val smoothGlass = glassMesh.subdivideSmooth(iterations = 1, smoothFactor = 0.28f)

        // Carbon aero trim: front splitter, side skirts, rear diffuser, GT wing spoiler
        val trimMesh = MeshData()
        addBeveledBox(trimMesh, 0f, 0.16f, noseZ - 0.08f, width * 0.98f, 0.07f, 0.34f, 0.02f, 0.10f, 0.11f, 0.13f)
        addBeveledBox(trimMesh, hw * 0.92f, 0.17f, 0f, 0.16f, 0.08f, length * 0.54f, 0.02f, 0.10f, 0.11f, 0.13f)
        addBeveledBox(trimMesh, -hw * 0.92f, 0.17f, 0f, 0.16f, 0.08f, length * 0.54f, 0.02f, 0.10f, 0.11f, 0.13f)
        addBeveledBox(trimMesh, 0f, 0.22f, rearZ + 0.06f, width * 0.88f, 0.18f, 0.26f, 0.03f, 0.09f, 0.10f, 0.12f)
        // Rear GT wing & pylons
        addBeveledBox(trimMesh, 0f, waistY + spoilerH + 0.08f, rearZ + 0.18f, width * 0.96f, 0.06f, 0.32f, 0.02f, 0.12f, 0.13f, 0.16f)
        addBeveledBox(trimMesh, hw * 0.44f, waistY + spoilerH * 0.48f, rearZ + 0.22f, 0.05f, spoilerH + 0.12f, 0.18f, 0.01f, 0.10f, 0.10f, 0.12f)
        addBeveledBox(trimMesh, -hw * 0.44f, waistY + spoilerH * 0.48f, rearZ + 0.22f, 0.05f, spoilerH + 0.12f, 0.18f, 0.01f, 0.10f, 0.10f, 0.12f)
        // Endplates
        addBeveledBox(trimMesh, hw * 0.49f, waistY + spoilerH + 0.08f, rearZ + 0.18f, 0.04f, 0.20f, 0.38f, 0.01f, 0.88f, 0.10f, 0.18f)
        addBeveledBox(trimMesh, -hw * 0.49f, waistY + spoilerH + 0.08f, rearZ + 0.18f, 0.04f, 0.20f, 0.38f, 0.01f, 0.88f, 0.10f, 0.18f)

        // Emissive LED Headlights
        val hlMesh = MeshData()
        addBeveledBox(hlMesh, hw * 0.62f, 0.48f, noseZ - 0.08f, 0.42f, 0.09f, 0.18f, 0.02f)
        addBeveledBox(hlMesh, -hw * 0.62f, 0.48f, noseZ - 0.08f, 0.42f, 0.09f, 0.18f, 0.02f)

        // Emissive Full-Width Signature Taillight Bar + Brake Pods
        val tlMesh = MeshData()
        addBeveledBox(tlMesh, 0f, 0.56f, rearZ + 0.05f, width * 0.82f, 0.07f, 0.10f, 0.015f)
        addBeveledBox(tlMesh, hw * 0.64f, 0.56f, rearZ + 0.04f, 0.34f, 0.12f, 0.12f, 0.02f)
        addBeveledBox(tlMesh, -hw * 0.64f, 0.56f, rearZ + 0.04f, 0.34f, 0.12f, 0.12f, 0.02f)

        // Dual Exhaust Pipes
        val exMesh = MeshData()
        addBeveledBox(exMesh, 0.36f, 0.22f, rearZ + 0.02f, 0.12f, 0.10f, 0.18f, 0.02f)
        addBeveledBox(exMesh, -0.36f, 0.22f, rearZ + 0.02f, 0.12f, 0.10f, 0.18f, 0.02f)

        // Neon Underglow Strip under side skirts
        val neonMesh = MeshData()
        addBeveledBox(neonMesh, hw * 0.82f, 0.12f, 0f, 0.08f, 0.04f, length * 0.58f, 0.005f)
        addBeveledBox(neonMesh, -hw * 0.82f, 0.12f, 0f, 0.08f, 0.04f, length * 0.58f, 0.005f)

        return CarMeshPack(
            body = smoothBody.toGlMesh(),
            glass = smoothGlass.toGlMesh(),
            trim = trimMesh.toGlMesh(),
            headlights = hlMesh.toGlMesh(),
            taillights = tlMesh.toGlMesh(),
            exhaust = exMesh.toGlMesh(),
            neonStrip = neonMesh.toGlMesh()
        )
    }

    fun buildWheelTire(radius: Float = 0.36f, width: Float = 0.28f): GlMesh {
        val m = MeshData()
        addCylinder(m, 0f, 0f, 0f, radius, width, segments = 22, axisX = true, r = 0.11f, g = 0.11f, b = 0.13f)
        return m.toGlMesh()
    }

    fun buildWheelRim(radius: Float = 0.25f, width: Float = 0.29f): GlMesh {
        val m = MeshData()
        // Outer metallic hub & multi-spoke design
        addCylinder(m, 0f, 0f, 0f, radius * 0.34f, width, segments = 12, axisX = true)
        for (i in 0 until 7) {
            val a = (i.toFloat() / 7f) * 2f * PI.toFloat()
            val y = cos(a) * radius * 0.54f
            val z = sin(a) * radius * 0.54f
            addBeveledBox(m, width * 0.32f, y, z, 0.06f, 0.055f, radius * 0.62f, 0.01f)
        }
        // Center red locknut ring
        addBeveledBox(m, width * 0.48f, 0f, 0f, 0.04f, radius * 0.22f, radius * 0.22f, 0.01f, 0.96f, 0.16f, 0.24f)
        return m.toGlMesh()
    }

    fun buildBrakeCaliper(radius: Float = 0.21f): GlMesh {
        val m = MeshData()
        addBeveledBox(m, 0.06f, 0.05f, -radius * 0.72f, 0.14f, 0.16f, 0.11f, 0.02f, 1.0f, 0.15f, 0.20f)
        return m.toGlMesh()
    }

    /**
     * Cockpit steering wheel mesh (ring + spokes + red center marker) visible in COCKPIT camera!
     */
    fun buildSteeringWheel(): GlMesh {
        val m = MeshData()
        val segments = 18
        val r = 0.17f
        for (i in 0 until segments) {
            val a = (i.toFloat() / segments) * 2f * PI.toFloat()
            val isTopMarker = i == 4 || i == 5
            addBeveledBox(
                m,
                cos(a) * r, sin(a) * r, 0f,
                0.045f, 0.045f, 0.04f, 0.01f,
                if (isTopMarker) 1f else 0.18f,
                if (isTopMarker) 0.12f else 0.19f,
                if (isTopMarker) 0.18f else 0.22f
            )
        }
        // Spokes & center hub
        addBeveledBox(m, 0f, -0.02f, 0f, r * 1.65f, 0.04f, 0.03f, 0.008f, 0.28f, 0.30f, 0.35f)
        addBeveledBox(m, 0f, -r * 0.5f, 0f, 0.045f, r, 0.03f, 0.008f, 0.28f, 0.30f, 0.35f)
        addBeveledBox(m, 0f, 0f, 0.01f, 0.08f, 0.07f, 0.04f, 0.01f, 0.12f, 0.13f, 0.16f)
        return m.toGlMesh()
    }

    fun buildDashboard(): GlMesh {
        val m = MeshData()
        addBeveledBox(m, 0f, 0f, 0f, 1.48f, 0.28f, 0.42f, 0.05f, 0.08f, 0.09f, 0.12f)
        // Hood pillars
        addBeveledBox(m, 0.72f, 0.22f, 0.16f, 0.08f, 0.46f, 0.10f, 0.02f, 0.08f, 0.09f, 0.12f)
        addBeveledBox(m, -0.72f, 0.22f, 0.16f, 0.08f, 0.46f, 0.10f, 0.02f, 0.08f, 0.09f, 0.12f)
        return m.toGlMesh()
    }

    fun buildSkyscraper(): GlMesh {
        val m = MeshData()
        // Unit height 1.0, width/depth 1.0 so per-instance scale creates skyline variety
        addBeveledBox(m, 0f, 0.5f, 0f, 1.0f, 1.0f, 1.0f, 0.04f)
        // Stepped crown/penthouse ledge
        addBeveledBox(m, 0f, 1.03f, 0f, 0.78f, 0.08f, 0.78f, 0.02f)
        return m.toGlMesh()
    }

    fun buildTree(): GlMesh {
        val m = MeshData()
        addCylinder(m, 0f, 1.8f, 0f, 0.24f, 3.6f, segments = 8, axisX = false, r = 0.34f, g = 0.24f, b = 0.15f)
        addBeveledBox(m, 0f, 4.4f, 0f, 2.3f, 2.2f, 2.3f, 0.65f, 0.12f, 0.42f, 0.20f)
        addBeveledBox(m, 0.6f, 5.4f, -0.3f, 1.6f, 1.5f, 1.6f, 0.45f, 0.16f, 0.48f, 0.22f)
        return m.toGlMesh()
    }

    fun buildStreetLightPole(): GlMesh {
        val m = MeshData()
        addBeveledBox(m, 0f, 4.0f, 0f, 0.22f, 8.0f, 0.22f, 0.03f, 0.32f, 0.35f, 0.40f)
        addBeveledBox(m, 1.4f, 7.85f, 0f, 2.9f, 0.18f, 0.22f, 0.03f, 0.36f, 0.39f, 0.44f)
        return m.toGlMesh()
    }

    fun buildLightHead(): GlMesh {
        val m = MeshData()
        addBeveledBox(m, 2.55f, 7.72f, 0f, 0.75f, 0.10f, 0.32f, 0.02f)
        return m.toGlMesh()
    }

    fun buildTrafficLightHousing(): GlMesh {
        val m = MeshData()
        addBeveledBox(m, 0f, 3.2f, 0f, 0.22f, 6.4f, 0.22f, 0.02f, 0.22f, 0.24f, 0.28f)
        addBeveledBox(m, 2.8f, 6.3f, 0f, 5.8f, 0.20f, 0.20f, 0.02f, 0.24f, 0.26f, 0.30f)
        addBeveledBox(m, 4.8f, 6.1f, 0f, 0.56f, 1.42f, 0.44f, 0.04f, 0.08f, 0.09f, 0.11f)
        return m.toGlMesh()
    }

    fun buildBoxUnit(): GlMesh {
        val m = MeshData()
        addBeveledBox(m, 0f, 0f, 0f, 1f, 1f, 1f, 0.04f)
        return m.toGlMesh()
    }

    fun buildSkyDome(): GlMesh {
        val m = MeshData()
        val stacks = 14
        val slices = 24
        val r = 1f
        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = (v - 0.5f) * PI.toFloat()
            val y = sin(phi) * r
            val cp = cos(phi)
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * 2f * PI.toFloat()
                val x = cos(theta) * cp * r
                val z = sin(theta) * cp * r
                m.addVertex(Vec3(x, y, z), Vec3(-x, -y, -z), u, v)
            }
        }
        val ring = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = i * ring + j
                val b = a + 1
                val c = (i + 1) * ring + j
                val d = c + 1
                m.addQuad(a, c, d, b)
            }
        }
        return m.toGlMesh()
    }

    fun buildGroundPlane(): GlMesh {
        val m = MeshData()
        val s = 1400f
        val y = -0.55f
        val i0 = m.addVertex(Vec3(-s, y, -s), Vec3(0f, 1f, 0f), 0f, 0f, 0.10f, 0.12f, 0.14f)
        val i1 = m.addVertex(Vec3(s, y, -s), Vec3(0f, 1f, 0f), 20f, 0f, 0.10f, 0.12f, 0.14f)
        val i2 = m.addVertex(Vec3(s, y, s), Vec3(0f, 1f, 0f), 20f, 20f, 0.10f, 0.12f, 0.14f)
        val i3 = m.addVertex(Vec3(-s, y, s), Vec3(0f, 1f, 0f), 0f, 20f, 0.10f, 0.12f, 0.14f)
        m.addQuad(i0, i3, i2, i1)
        return m.toGlMesh()
    }
}
