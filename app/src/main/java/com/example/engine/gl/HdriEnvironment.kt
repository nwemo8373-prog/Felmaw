package com.example.engine.gl

import android.opengl.GLES30
import com.example.data.TimeOfDay
import com.example.data.WeatherType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

data class LightingPreset(
    val sunDir: FloatArray,
    val sunColor: FloatArray,
    val skyTop: FloatArray,
    val skyHorizon: FloatArray,
    val fogColor: FloatArray,
    val fogDensity: Float,
    val exposure: Float,
    val isNight: Float
)

object HdriEnvironment {

    fun presetFor(time: TimeOfDay, weather: WeatherType): LightingPreset {
        val rainDim = if (weather == WeatherType.RAIN) 0.72f else 1.0f
        return when (time) {
            TimeOfDay.DAY -> LightingPreset(
                sunDir = normalizeVec(0.45f, 0.78f, 0.38f),
                sunColor = floatArrayOf(1.15f * rainDim, 1.08f * rainDim, 0.98f * rainDim),
                skyTop = floatArrayOf(0.14f * rainDim, 0.36f * rainDim, 0.72f * rainDim),
                skyHorizon = floatArrayOf(0.58f * rainDim, 0.68f * rainDim, 0.80f * rainDim),
                fogColor = floatArrayOf(0.52f * rainDim, 0.62f * rainDim, 0.74f * rainDim),
                fogDensity = if (weather == WeatherType.RAIN) 0.0055f else 0.0028f,
                exposure = if (weather == WeatherType.RAIN) 1.05f else 1.12f,
                isNight = 0.0f
            )
            TimeOfDay.SUNSET -> LightingPreset(
                sunDir = normalizeVec(0.68f, 0.22f, 0.62f),
                sunColor = floatArrayOf(1.45f * rainDim, 0.68f * rainDim, 0.28f * rainDim),
                skyTop = floatArrayOf(0.14f * rainDim, 0.12f * rainDim, 0.28f * rainDim),
                skyHorizon = floatArrayOf(0.95f * rainDim, 0.42f * rainDim, 0.18f * rainDim),
                fogColor = floatArrayOf(0.68f * rainDim, 0.32f * rainDim, 0.20f * rainDim),
                fogDensity = if (weather == WeatherType.RAIN) 0.0062f else 0.0036f,
                exposure = 1.18f,
                isNight = 0.45f
            )
            TimeOfDay.NIGHT -> LightingPreset(
                sunDir = normalizeVec(-0.35f, 0.42f, 0.55f),
                sunColor = floatArrayOf(0.45f, 0.55f, 0.82f),
                skyTop = floatArrayOf(0.02f, 0.03f, 0.08f),
                skyHorizon = floatArrayOf(0.09f, 0.08f, 0.17f),
                fogColor = floatArrayOf(0.05f, 0.06f, 0.12f),
                fogDensity = if (weather == WeatherType.RAIN) 0.0068f else 0.0042f,
                exposure = 1.38f,
                isNight = 1.0f
            )
        }
    }

    /**
     * Generates a procedural HDRI Equirectangular Environment Map texture in OpenGL ES 3.0
     * Encoding sky irradiance, sun/moon disk, and glowing city neon skyline bands.
     */
    fun generateHdriTexture(time: TimeOfDay, weather: WeatherType): Int {
        val w = 64
        val h = 32
        val preset = presetFor(time, weather)
        val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())

        for (y in 0 until h) {
            val v = (y + 0.5f) / h
            val lat = (v - 0.5f) * PI.toFloat()
            val dirY = sin(lat)
            val cosLat = cos(lat)
            val elev = (dirY * 0.5f + 0.5f).coerceIn(0f, 1f)

            for (x in 0 until w) {
                val u = (x + 0.5f) / w
                val lon = (u - 0.5f) * 2f * PI.toFloat()
                val dirX = cos(lon) * cosLat
                val dirZ = sin(lon) * cosLat

                var r = lerp(preset.skyHorizon[0], preset.skyTop[0], elev.pow(0.65f))
                var g = lerp(preset.skyHorizon[1], preset.skyTop[1], elev.pow(0.65f))
                var b = lerp(preset.skyHorizon[2], preset.skyTop[2], elev.pow(0.65f))

                // Ground bounce
                if (dirY < 0f) {
                    val gb = (-dirY).coerceIn(0f, 1f)
                    r = lerp(r, preset.fogColor[0] * 0.32f, gb)
                    g = lerp(g, preset.fogColor[1] * 0.32f, gb)
                    b = lerp(b, preset.fogColor[2] * 0.32f, gb)
                }

                // Sun / Moon specular lobe
                val dotSun = max(0f, dirX * preset.sunDir[0] + dirY * preset.sunDir[1] + dirZ * preset.sunDir[2])
                val sunGlow = dotSun.pow(24f) * 1.4f + dotSun.pow(4f) * 0.25f
                r += preset.sunColor[0] * sunGlow
                g += preset.sunColor[1] * sunGlow
                b += preset.sunColor[2] * sunGlow

                // City neon skyline band for authentic car paint clear-coat reflections!
                if (dirY in -0.05f..0.24f) {
                    val skyline = (sin(lon * 9f) * 0.5f + 0.5f) * (cos(lon * 17f) * 0.5f + 0.5f)
                    val glow = ((1f - kotlin.math.abs(dirY - 0.06f) / 0.19f).coerceIn(0f, 1f)) * skyline
                    val cityWeight = if (time == TimeOfDay.NIGHT) 0.9f else if (time == TimeOfDay.SUNSET) 0.45f else 0.18f
                    r += glow * cityWeight * 1.1f
                    g += glow * cityWeight * 0.38f
                    b += glow * cityWeight * 0.85f
                }

                pixels.put((r.coerceIn(0f, 1f) * 255).toInt().toByte())
                pixels.put((g.coerceIn(0f, 1f) * 255).toInt().toByte())
                pixels.put((b.coerceIn(0f, 1f) * 255).toInt().toByte())
                pixels.put(255.toByte())
            }
        }
        pixels.position(0)

        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex[0]
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun normalizeVec(x: Float, y: Float, z: Float): FloatArray {
        val len = kotlin.math.sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / len, y / len, z / len)
    }
}
