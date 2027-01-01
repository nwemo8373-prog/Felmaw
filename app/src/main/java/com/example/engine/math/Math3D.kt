package com.example.engine.math

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float) = Vec3(x / s, y / s, z / s)
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
    fun lengthSq(): Float = x * x + y * y + z * z
    fun length(): Float = sqrt(lengthSq())
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }
    fun horizontalNormalized(): Vec3 {
        val len = sqrt(x * x + z * z)
        return if (len > 1e-6f) Vec3(x / len, 0f, z / len) else Vec3(0f, 0f, 1f)
    }
}

object Mat4 {
    fun identity(out: FloatArray = FloatArray(16)): FloatArray {
        out.fill(0f)
        out[0] = 1f; out[5] = 1f; out[10] = 1f; out[15] = 1f
        return out
    }

    fun copy(src: FloatArray, dst: FloatArray) {
        System.arraycopy(src, 0, dst, 0, 16)
    }

    fun multiply(out: FloatArray, a: FloatArray, b: FloatArray) {
        val res = FloatArray(16)
        for (col in 0..3) {
            val b0 = b[col * 4]
            val b1 = b[col * 4 + 1]
            val b2 = b[col * 4 + 2]
            val b3 = b[col * 4 + 3]
            res[col * 4] = a[0] * b0 + a[4] * b1 + a[8] * b2 + a[12] * b3
            res[col * 4 + 1] = a[1] * b0 + a[5] * b1 + a[9] * b2 + a[13] * b3
            res[col * 4 + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3
            res[col * 4 + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3
        }
        System.arraycopy(res, 0, out, 0, 16)
    }

    fun translate(m: FloatArray, x: Float, y: Float, z: Float) {
        m[12] += m[0] * x + m[4] * y + m[8] * z
        m[13] += m[1] * x + m[5] * y + m[9] * z
        m[14] += m[2] * x + m[6] * y + m[10] * z
        m[15] += m[3] * x + m[7] * y + m[11] * z
    }

    fun scale(m: FloatArray, sx: Float, sy: Float, sz: Float) {
        for (i in 0..3) {
            m[i] *= sx
            m[4 + i] *= sy
            m[8 + i] *= sz
        }
    }

    fun rotateY(m: FloatArray, radians: Float) {
        val c = cos(radians)
        val s = sin(radians)
        val tmp = FloatArray(16)
        identity(tmp)
        tmp[0] = c; tmp[2] = -s
        tmp[8] = s; tmp[10] = c
        multiply(m, m, tmp)
    }

    fun rotateX(m: FloatArray, radians: Float) {
        val c = cos(radians)
        val s = sin(radians)
        val tmp = FloatArray(16)
        identity(tmp)
        tmp[5] = c; tmp[6] = s
        tmp[9] = -s; tmp[10] = c
        multiply(m, m, tmp)
    }

    fun rotateZ(m: FloatArray, radians: Float) {
        val c = cos(radians)
        val s = sin(radians)
        val tmp = FloatArray(16)
        identity(tmp)
        tmp[0] = c; tmp[1] = s
        tmp[4] = -s; tmp[5] = c
        multiply(m, m, tmp)
    }

    fun perspective(out: FloatArray, fovDeg: Float, aspect: Float, near: Float, far: Float) {
        out.fill(0f)
        val f = 1f / kotlin.math.tan((fovDeg * PI / 360.0)).toFloat()
        out[0] = f / aspect.coerceAtLeast(0.1f)
        out[5] = f
        out[10] = (far + near) / (near - far)
        out[11] = -1f
        out[14] = (2f * far * near) / (near - far)
    }

    fun lookAt(out: FloatArray, eye: Vec3, center: Vec3, up: Vec3) {
        val f = (center - eye).normalized()
        val s = f.cross(up).normalized()
        val u = s.cross(f)
        out[0] = s.x; out[4] = s.y; out[8] = s.z; out[12] = -s.dot(eye)
        out[1] = u.x; out[5] = u.y; out[9] = u.z; out[13] = -u.dot(eye)
        out[2] = -f.x; out[6] = -f.y; out[10] = -f.z; out[14] = f.dot(eye)
        out[3] = 0f; out[7] = 0f; out[11] = 0f; out[15] = 1f
    }

    fun fromTRS(out: FloatArray, pos: Vec3, yaw: Float, pitch: Float = 0f, roll: Float = 0f, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f) {
        identity(out)
        translate(out, pos.x, pos.y, pos.z)
        if (yaw != 0f) rotateY(out, yaw)
        if (pitch != 0f) rotateX(out, pitch)
        if (roll != 0f) rotateZ(out, roll)
        if (sx != 1f || sy != 1f || sz != 1f) scale(out, sx, sy, sz)
    }
}

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
fun clamp(v: Float, min: Float, max: Float): Float = when {
    v < min -> min
    v > max -> max
    else -> v
}

fun wrapAngle(rad: Float): Float {
    var a = rad
    val twoPi = (PI * 2.0).toFloat()
    while (a > PI.toFloat()) a -= twoPi
    while (a < -PI.toFloat()) a += twoPi
    return a
}

fun catmullRom(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
    val t2 = t * t
    val t3 = t2 * t
    return Vec3(
        x = 0.5f * ((2f * p1.x) + (-p0.x + p2.x) * t + (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 + (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3),
        y = 0.5f * ((2f * p1.y) + (-p0.y + p2.y) * t + (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 + (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3),
        z = 0.5f * ((2f * p1.z) + (-p0.z + p2.z) * t + (2f * p0.z - 5f * p1.z + 4f * p2.z - p3.z) * t2 + (-p0.z + 3f * p1.z - 3f * p2.z + p3.z) * t3)
    )
}
