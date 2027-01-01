package com.example.engine.track

import com.example.data.TrackSpec
import com.example.engine.gl.MeshData
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.math.catmullRom
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class TrackSample(
    val pos: Vec3,
    val forward: Vec3,
    val left: Vec3, // Screen-left when looking along forward (+Y up)
    val up: Vec3,
    val distance: Float,
    val fraction: Float,
    val isTunnel: Boolean,
    val isBridge: Boolean
)

data class TrackGeometry(
    val road: MeshData,
    val curbs: MeshData,
    val barriers: MeshData,
    val tunnels: MeshData,
    val tunnelLights: MeshData,
    val bridgePillars: MeshData,
    val buildingInstances: FloatArray,
    val buildingCount: Int,
    val treeInstances: FloatArray,
    val treeCount: Int,
    val lampInstances: FloatArray,
    val lampCount: Int,
    val lampHeadInstances: FloatArray,
    val lampHeadCount: Int,
    val trafficLightPositions: List<Pair<Vec3, Float>>
)

class TrackData(
    val spec: TrackSpec,
    val samples: List<TrackSample>,
    val totalLength: Float,
    val minimapPoints: List<Pair<Float, Float>>,
    val minX: Float, val maxX: Float, val minZ: Float, val maxZ: Float
) {
    fun sampleAtDistance(dist: Float): TrackSample {
        var d = dist % totalLength
        if (d < 0f) d += totalLength
        // Binary search for fast lookup
        var lo = 0
        var hi = samples.size - 1
        while (lo < hi - 1) {
            val mid = (lo + hi) ushr 1
            if (samples[mid].distance <= d) lo = mid else hi = mid
        }
        return samples[lo]
    }

    /**
     * Finds the nearest sample index on the track to a world position.
     * Returns Pair(index, signedLateralOffset) where positive lateral = screen-LEFT of track forward!
     */
    fun findNearest(pos: Vec3, hintIndex: Int = -1): Pair<Int, Float> {
        val n = samples.size
        var bestIdx = 0
        var bestDistSq = Float.MAX_VALUE

        if (hintIndex in 0 until n) {
            // Fast local window search
            for (offset in -26..26) {
                val i = ((hintIndex + offset) % n + n) % n
                val s = samples[i]
                val dx = pos.x - s.pos.x
                val dz = pos.z - s.pos.z
                val dsq = dx * dx + dz * dz
                if (dsq < bestDistSq) {
                    bestDistSq = dsq
                    bestIdx = i
                }
            }
        }
        // Fallback global search if drifted far
        if (bestDistSq > 45f * 45f || hintIndex !in 0 until n) {
            for (i in 0 until n) {
                val s = samples[i]
                val dx = pos.x - s.pos.x
                val dz = pos.z - s.pos.z
                val dsq = dx * dx + dz * dz
                if (dsq < bestDistSq) {
                    bestDistSq = dsq
                    bestIdx = i
                }
            }
        }
        val nearest = samples[bestIdx]
        val delta = Vec3(pos.x - nearest.pos.x, 0f, pos.z - nearest.pos.z)
        val lateral = delta.dot(nearest.left)
        return bestIdx to lateral
    }

    fun toMinimap(pos: Vec3): Pair<Float, Float> {
        val spanX = max(1f, maxX - minX)
        val spanZ = max(1f, maxZ - minZ)
        val span = max(spanX, spanZ) * 1.12f
        val cx = (minX + maxX) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val nx = 0.5f - (pos.x - cx) / span // flip X to match screen-right = -X
        val nz = 0.5f - (pos.z - cz) / span
        return nx.coerceIn(0.05f, 0.95f) to nz.coerceIn(0.05f, 0.95f)
    }
}

object TrackBuilder {

    fun buildTrackData(spec: TrackSpec): TrackData {
        val controlPoints = when (spec.id) {
            "metro_night" -> listOf(
                Vec3(0f, 0f, 0f),
                Vec3(0f, 0f, 180f),
                Vec3(-85f, 5.5f, 310f),
                Vec3(-230f, 7.5f, 330f),
                Vec3(-335f, 2.0f, 220f),
                Vec3(-310f, 0f, 60f),
                Vec3(-200f, 0f, -60f),
                Vec3(-90f, 0f, -110f)
            )
            "coastal_sunset" -> listOf(
                Vec3(0f, 0f, 0f),
                Vec3(20f, 0f, 210f),
                Vec3(-60f, 9.0f, 390f),
                Vec3(-220f, 11.5f, 440f),
                Vec3(-380f, 6.0f, 330f),
                Vec3(-410f, 0f, 120f),
                Vec3(-260f, 0f, -50f),
                Vec3(-110f, 0f, -120f)
            )
            "apex_circuit" -> listOf(
                Vec3(0f, 0f, 0f),
                Vec3(0f, 0f, 220f),
                Vec3(-110f, 4.0f, 360f),
                Vec3(-290f, 3.0f, 320f),
                Vec3(-210f, 0f, 150f),
                Vec3(-340f, 0f, 10f),
                Vec3(-230f, 0f, -140f),
                Vec3(-80f, 0f, -130f)
            )
            else -> listOf( // rainy_express
                Vec3(0f, 0f, 0f),
                Vec3(10f, 0f, 200f),
                Vec3(-70f, 1.0f, 370f),
                Vec3(-240f, 0f, 380f),
                Vec3(-370f, 6.5f, 250f),
                Vec3(-340f, 8.5f, 50f),
                Vec3(-200f, 1.0f, -90f),
                Vec3(-80f, 0f, -120f)
            )
        }

        val subSteps = 34
        val rawPoints = ArrayList<Vec3>(controlPoints.size * subSteps)
        val n = controlPoints.size
        for (i in 0 until n) {
            val p0 = controlPoints[(i - 1 + n) % n]
            val p1 = controlPoints[i]
            val p2 = controlPoints[(i + 1) % n]
            val p3 = controlPoints[(i + 2) % n]
            for (s in 0 until subSteps) {
                val t = s.toFloat() / subSteps
                rawPoints.add(catmullRom(p0, p1, p2, p3, t))
            }
        }

        val totalPts = rawPoints.size
        val distances = FloatArray(totalPts)
        var acc = 0f
        for (i in 1 until totalPts) {
            acc += (rawPoints[i] - rawPoints[i - 1]).length()
            distances[i] = acc
        }
        val totalLen = acc + (rawPoints[0] - rawPoints[totalPts - 1]).length()

        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        val samples = ArrayList<TrackSample>(totalPts)
        for (i in 0 until totalPts) {
            val p = rawPoints[i]
            val next = rawPoints[(i + 1) % totalPts]
            val prev = rawPoints[(i - 1 + totalPts) % totalPts]
            val fwd = (next - prev).normalized()
            val worldUp = Vec3(0f, 1f, 0f)
            // right-handed: up x forward = screen-LEFT when looking along forward!
            val left = worldUp.cross(fwd).normalized()
            val up = fwd.cross(left).normalized()
            val frac = distances[i] / totalLen
            val inTunnel = frac in spec.tunnelStartFrac..spec.tunnelEndFrac
            val inBridge = frac in spec.bridgeStartFrac..spec.bridgeEndFrac
            samples.add(TrackSample(p, fwd, left, up, distances[i], frac, inTunnel, inBridge))
            minX = min(minX, p.x); maxX = max(maxX, p.x)
            minZ = min(minZ, p.z); maxZ = max(maxZ, p.z)
        }

        val tmpTrack = TrackData(spec, samples, totalLen, emptyList(), minX, maxX, minZ, maxZ)
        val minimap = ArrayList<Pair<Float, Float>>()
        val step = max(1, totalPts / 72)
        for (i in 0 until totalPts step step) {
            minimap.add(tmpTrack.toMinimap(samples[i].pos))
        }
        return TrackData(spec, samples, totalLen, minimap, minX, maxX, minZ, maxZ)
    }

    /**
     * Generates all 3D track geometry + GPU Instanced city prop buffers
     */
    fun buildTrackGeometry(track: TrackData): TrackGeometry {
        val road = MeshData()
        val curbs = MeshData()
        val barriers = MeshData()
        val tunnels = MeshData()
        val tunnelLights = MeshData()
        val bridgePillars = MeshData()

        val halfRoad = track.spec.roadWidth * 0.5f
        val curbW = 0.85f
        val barrierOffset = halfRoad + curbW + 0.35f
        val barrierH = 1.05f
        val samples = track.samples
        val n = samples.size

        for (i in 0 until n) {
            val s0 = samples[i]
            val s1 = samples[(i + 1) % n]
            val v0 = s0.distance * 0.25f
            val v1 = if (i == n - 1) track.totalLength * 0.25f else s1.distance * 0.25f

            // Multi-lane asphalt quad
            val rL0 = s0.pos + s0.left * halfRoad
            val rR0 = s0.pos - s0.left * halfRoad
            val rL1 = s1.pos + s1.left * halfRoad
            val rR1 = s1.pos - s1.left * halfRoad

            val ri0 = road.addVertex(rL0, s0.up, 0f, v0)
            val ri1 = road.addVertex(rR0, s0.up, 1f, v0)
            val ri2 = road.addVertex(rR1, s1.up, 1f, v1)
            val ri3 = road.addVertex(rL1, s1.up, 0f, v1)
            road.addQuad(ri0, ri1, ri2, ri3)

            // Raised beveled red/white racing curbs (left & right)
            for (side in floatArrayOf(1f, -1f)) {
                val inner0 = s0.pos + s0.left * (side * halfRoad)
                val outer0 = s0.pos + s0.left * (side * (halfRoad + curbW)) + s0.up * 0.14f
                val inner1 = s1.pos + s1.left * (side * halfRoad)
                val outer1 = s1.pos + s1.left * (side * (halfRoad + curbW)) + s1.up * 0.14f
                val c0 = curbs.addVertex(inner0, s0.up, 0f, v0)
                val c1 = curbs.addVertex(outer0, s0.up, 1f, v0)
                val c2 = curbs.addVertex(outer1, s1.up, 1f, v1)
                val c3 = curbs.addVertex(inner1, s1.up, 0f, v1)
                if (side > 0f) curbs.addQuad(c1, c0, c3, c2) else curbs.addQuad(c0, c1, c2, c3)

                // Concrete safety barriers / guardrails
                val bBot0 = s0.pos + s0.left * (side * barrierOffset)
                val bTop0 = bBot0 + s0.up * barrierH
                val bBot1 = s1.pos + s1.left * (side * barrierOffset)
                val bTop1 = bBot1 + s1.up * barrierH
                val wallNormal = (s0.left * (-side)).normalized()
                val bw0 = barriers.addVertex(bBot0, wallNormal, 0f, v0, 0.36f, 0.39f, 0.44f)
                val bw1 = barriers.addVertex(bTop0, wallNormal, 1f, v0, 0.56f, 0.58f, 0.64f)
                val bw2 = barriers.addVertex(bTop1, wallNormal, 1f, v1, 0.56f, 0.58f, 0.64f)
                val bw3 = barriers.addVertex(bBot1, wallNormal, 0f, v1, 0.36f, 0.39f, 0.44f)
                if (side > 0f) barriers.addQuad(bw0, bw3, bw2, bw1) else barriers.addQuad(bw3, bw0, bw1, bw2)

                // Top cap rail
                val bOutTop0 = bTop0 + s0.left * (side * 0.45f)
                val bOutTop1 = bTop1 + s1.left * (side * 0.45f)
                val tc0 = barriers.addVertex(bTop0, s0.up, 0f, v0, 0.72f, 0.16f, 0.22f)
                val tc1 = barriers.addVertex(bOutTop0, s0.up, 1f, v0, 0.72f, 0.16f, 0.22f)
                val tc2 = barriers.addVertex(bOutTop1, s1.up, 1f, v1, 0.72f, 0.16f, 0.22f)
                val tc3 = barriers.addVertex(bTop1, s1.up, 0f, v1, 0.72f, 0.16f, 0.22f)
                if (side > 0f) barriers.addQuad(tc1, tc0, tc3, tc2) else barriers.addQuad(tc0, tc1, tc2, tc3)
            }

            // Illuminated Concrete Tunnel Walls + Overhead Arch Ceiling + LED Light Strips
            if (s0.isTunnel && s1.isTunnel) {
                val tw = barrierOffset + 0.4f
                val th = 7.4f
                val wL0 = s0.pos + s0.left * tw
                val wL0T = wL0 + s0.up * th
                val wR0 = s0.pos - s0.left * tw
                val wR0T = wR0 + s0.up * th
                val wL1 = s1.pos + s1.left * tw
                val wL1T = wL1 + s1.up * th
                val wR1 = s1.pos - s1.left * tw
                val wR1T = wR1 + s1.up * th

                // Left inner wall
                val lw0 = tunnels.addVertex(wL0, s0.left * -1f, 0f, v0, 0.24f, 0.26f, 0.30f)
                val lw1 = tunnels.addVertex(wL0T, s0.left * -1f, 1f, v0, 0.20f, 0.22f, 0.26f)
                val lw2 = tunnels.addVertex(wL1T, s1.left * -1f, 1f, v1, 0.20f, 0.22f, 0.26f)
                val lw3 = tunnels.addVertex(wL1, s1.left * -1f, 0f, v1, 0.24f, 0.26f, 0.30f)
                tunnels.addQuad(lw0, lw3, lw2, lw1)

                // Right inner wall
                val rw0 = tunnels.addVertex(wR0, s0.left, 0f, v0, 0.24f, 0.26f, 0.30f)
                val rw1 = tunnels.addVertex(wR0T, s0.left, 1f, v0, 0.20f, 0.22f, 0.26f)
                val rw2 = tunnels.addVertex(wR1T, s1.left, 1f, v1, 0.20f, 0.22f, 0.26f)
                val rw3 = tunnels.addVertex(wR1, s1.left, 0f, v1, 0.24f, 0.26f, 0.30f)
                tunnels.addQuad(rw3, rw0, rw1, rw2)

                // Tunnel Ceiling
                val cl0 = tunnels.addVertex(wL0T, s0.up * -1f, 0f, v0, 0.14f, 0.16f, 0.20f)
                val cl1 = tunnels.addVertex(wR0T, s0.up * -1f, 1f, v0, 0.14f, 0.16f, 0.20f)
                val cl2 = tunnels.addVertex(wR1T, s1.up * -1f, 1f, v1, 0.14f, 0.16f, 0.20f)
                val cl3 = tunnels.addVertex(wL1T, s1.up * -1f, 0f, v1, 0.14f, 0.16f, 0.20f)
                tunnels.addQuad(cl3, cl2, cl1, cl0)

                // Neon ceiling light strips every 2nd segment
                if (i % 2 == 0) {
                    val stripL0 = wL0T - s0.left * 1.4f - s0.up * 0.12f
                    val stripL1 = wL1T - s1.left * 1.4f - s1.up * 0.12f
                    val stripR0 = wR0T + s0.left * 1.4f - s0.up * 0.12f
                    val stripR1 = wR1T + s1.left * 1.4f - s1.up * 0.12f
                    val sl0 = tunnelLights.addVertex(stripL0, s0.up * -1f, 0f, 0f, 1.0f, 0.15f, 0.28f)
                    val sl1 = tunnelLights.addVertex(stripL0 - s0.left * 0.45f, s0.up * -1f, 1f, 0f, 1.0f, 0.15f, 0.28f)
                    val sl2 = tunnelLights.addVertex(stripL1 - s1.left * 0.45f, s1.up * -1f, 1f, 1f, 1.0f, 0.15f, 0.28f)
                    val sl3 = tunnelLights.addVertex(stripL1, s1.up * -1f, 0f, 1f, 1.0f, 0.15f, 0.28f)
                    tunnelLights.addQuad(sl3, sl2, sl1, sl0)

                    val sr0 = tunnelLights.addVertex(stripR0, s0.up * -1f, 0f, 0f, 0.0f, 0.90f, 1.0f)
                    val sr1 = tunnelLights.addVertex(stripR0 + s0.left * 0.45f, s0.up * -1f, 1f, 0f, 0.0f, 0.90f, 1.0f)
                    val sr2 = tunnelLights.addVertex(stripR1 + s1.left * 0.45f, s1.up * -1f, 1f, 1f, 0.0f, 0.90f, 1.0f)
                    val sr3 = tunnelLights.addVertex(stripR1, s1.up * -1f, 0f, 1f, 0.0f, 0.90f, 1.0f)
                    tunnelLights.addQuad(sr0, sr1, sr2, sr3)
                }
            }

            // Highway Bridge deck skirts & concrete pillars
            if (s0.isBridge && i % 6 == 0 && s0.pos.y > 0.8f) {
                for (side in floatArrayOf(-0.6f, 0.6f)) {
                    val top = s0.pos + s0.left * (halfRoad * side)
                    val pillarH = top.y + 1.2f
                    val pw = 1.6f
                    val base = Vec3(top.x, top.y - pillarH * 0.5f, top.z)
                    com.example.engine.gl.MeshBuilder.addBeveledBox(
                        bridgePillars, base.x, base.y, base.z, pw, pillarH, pw, 0.1f, 0.34f, 0.36f, 0.40f
                    )
                }
            }
        }

        // Start / Finish Checkered Gantry Arch at sample 0
        val sStart = samples[0]
        val yawStart = atan2(sStart.forward.x, sStart.forward.z)
        val archSpan = halfRoad + curbW + 1.2f
        val leftPillar = sStart.pos + sStart.left * archSpan + sStart.up * 4.4f
        val rightPillar = sStart.pos - sStart.left * archSpan + sStart.up * 4.4f
        com.example.engine.gl.MeshBuilder.addBeveledBox(barriers, leftPillar.x, leftPillar.y, leftPillar.z, 1.0f, 8.8f, 1.0f, 0.08f, 0.15f, 0.17f, 0.22f)
        com.example.engine.gl.MeshBuilder.addBeveledBox(barriers, rightPillar.x, rightPillar.y, rightPillar.z, 1.0f, 8.8f, 1.0f, 0.08f, 0.15f, 0.17f, 0.22f)
        val gantryMid = sStart.pos + sStart.up * 8.2f
        // Glowing red gantry cross-banner
        val gL = gantryMid + sStart.left * archSpan
        val gR = gantryMid - sStart.left * archSpan
        val g0 = tunnelLights.addVertex(gL - sStart.up * 0.6f, sStart.forward * -1f, 0f, 0f, 1.0f, 0.14f, 0.24f)
        val g1 = tunnelLights.addVertex(gR - sStart.up * 0.6f, sStart.forward * -1f, 1f, 0f, 1.0f, 0.14f, 0.24f)
        val g2 = tunnelLights.addVertex(gR + sStart.up * 0.6f, sStart.forward * -1f, 1f, 1f, 1.0f, 0.14f, 0.24f)
        val g3 = tunnelLights.addVertex(gL + sStart.up * 0.6f, sStart.forward * -1f, 0f, 1f, 1.0f, 0.14f, 0.24f)
        tunnelLights.addQuad(g0, g1, g2, g3)
        tunnelLights.addQuad(g1, g0, g3, g2) // double-sided

        // Populate GPU Instanced arrays for Skyscrapers, Trees, Street Lights, and Traffic Signals
        val rng = Random(track.spec.id.hashCode())
        val buildings = ArrayList<Float>()
        val trees = ArrayList<Float>()
        val lamps = ArrayList<Float>()
        val lampHeads = ArrayList<Float>()
        val trafficLights = ArrayList<Pair<Vec3, Float>>()
        val mat = FloatArray(16)

        fun pushInstance(list: MutableList<Float>, m: FloatArray, r: Float, g: Float, b: Float, a: Float = 1f) {
            for (v in m) list.add(v)
            list.add(r); list.add(g); list.add(b); list.add(a)
        }

        fun tooCloseToTrack(x: Float, z: Float, minDist: Float): Boolean {
            val mdSq = minDist * minDist
            for (k in 0 until n step 2) {
                val p = samples[k].pos
                val dx = x - p.x; val dz = z - p.z
                if (dx * dx + dz * dz < mdSq) return true
            }
            return false
        }

        // City Skyscrapers along both sides of the circuit (avoiding road & tunnel overlap)
        var bCount = 0
        for (i in 0 until n step 3) {
            val s = samples[i]
            if (s.isTunnel || s.isBridge) continue
            val yaw = atan2(s.forward.x, s.forward.z)
            for (side in floatArrayOf(1f, -1f)) {
                val distOut = halfRoad + 22f + rng.nextFloat() * 34f
                val bx = s.pos.x + s.left.x * side * distOut
                val bz = s.pos.z + s.left.z * side * distOut
                if (tooCloseToTrack(bx, bz, halfRoad + 14f)) continue
                val bw = 12f + rng.nextFloat() * 14f
                val bd = 12f + rng.nextFloat() * 14f
                val bh = 26f + rng.nextFloat() * 78f
                Mat4.fromTRS(mat, Vec3(bx, -0.55f, bz), yaw + rng.nextFloat() * 0.25f, 0f, 0f, bw, bh, bd)
                val tint = 0.22f + rng.nextFloat() * 0.34f
                pushInstance(buildings, mat, tint, tint * 1.06f, tint * 1.22f)
                bCount++
            }
        }

        // Boulevard Trees lining outer edge
        var tCount = 0
        for (i in 0 until n step 4) {
            val s = samples[i]
            if (s.isTunnel || s.isBridge) continue
            for (side in floatArrayOf(1f, -1f)) {
                val distOut = halfRoad + 5.8f + rng.nextFloat() * 4.5f
                val tx = s.pos.x + s.left.x * side * distOut
                val tz = s.pos.z + s.left.z * side * distOut
                if (tooCloseToTrack(tx, tz, halfRoad + 4.4f)) continue
                val sc = 0.85f + rng.nextFloat() * 0.65f
                Mat4.fromTRS(mat, Vec3(tx, s.pos.y - 0.1f, tz), rng.nextFloat() * 6.28f, 0f, 0f, sc, sc, sc)
                val g = 0.72f + rng.nextFloat() * 0.28f
                pushInstance(trees, mat, 0.75f, g, 0.72f)
                tCount++
            }
        }

        // Street Light Poles & glowing heads along both sides
        var lCount = 0
        for (i in 0 until n step 7) {
            val s = samples[i]
            if (s.isTunnel) continue
            val yaw = atan2(s.forward.x, s.forward.z)
            for (side in floatArrayOf(1f, -1f)) {
                val lx = s.pos.x + s.left.x * side * (barrierOffset + 0.8f)
                val lz = s.pos.z + s.left.z * side * (barrierOffset + 0.8f)
                val armYaw = if (side > 0f) yaw + PI.toFloat() else yaw
                Mat4.fromTRS(mat, Vec3(lx, s.pos.y, lz), armYaw, 0f, 0f, 1f, 1f, 1f)
                pushInstance(lamps, mat, 0.75f, 0.78f, 0.85f)
                pushInstance(lampHeads, mat, 1.0f, 0.90f, 0.72f)
                lCount++
            }
        }

        // Traffic lights placed at key boulevard sections
        for (i in intArrayOf(n / 8, (n * 3) / 8, (n * 6) / 8)) {
            val s = samples[i % n]
            if (!s.isTunnel) {
                val p = s.pos - s.left * (barrierOffset + 0.7f)
                val yaw = atan2(s.forward.x, s.forward.z)
                trafficLights.add(p to yaw)
            }
        }

        return TrackGeometry(
            road = road,
            curbs = curbs,
            barriers = barriers,
            tunnels = tunnels,
            tunnelLights = tunnelLights,
            bridgePillars = bridgePillars,
            buildingInstances = buildings.toFloatArray(),
            buildingCount = bCount,
            treeInstances = trees.toFloatArray(),
            treeCount = tCount,
            lampInstances = lamps.toFloatArray(),
            lampCount = lCount,
            lampHeadInstances = lampHeads.toFloatArray(),
            lampHeadCount = lCount,
            trafficLightPositions = trafficLights
        )
    }
}
