package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Real-time procedural motorsport audio synthesizer using Android AudioTrack:
 *  - Dynamic RPM engine harmonic note
 *  - Drift tire screech hiss
 *  - Nitro jet whoosh
 *  - Collision impact thud
 * Zero external MP3 dependencies, works instantly offline!
 */
class SoundEngine {
    @Volatile private var running = false
    @Volatile private var enabled = true
    @Volatile private var rpm = 0.16f
    @Volatile private var drifting = false
    @Volatile private var nitro = false
    @Volatile private var impactBurst = 0f

    private var audioThread: Thread? = null

    fun setEnabled(isEnabled: Boolean) {
        enabled = isEnabled
    }

    fun updateTelemetry(rpmRatio: Float, isDrifting: Boolean, isNitro: Boolean) {
        rpm = rpmRatio.coerceIn(0.12f, 1.0f)
        drifting = isDrifting
        nitro = isNitro
    }

    fun triggerCollision(intensity: Float) {
        impactBurst = intensity.coerceIn(0.25f, 1.0f)
    }

    fun start() {
        if (running) return
        running = true
        audioThread = thread(isDaemon = true, name = "NegmAudioSynth") {
            val sampleRate = 22050
            val bufSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1024)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: run {
                running = false
                return@thread
            }

            runCatching { track.play() }
            val chunk = ShortArray(512)
            var phase = 0.0
            var phase2 = 0.0
            val rng = Random(7)

            while (running) {
                if (!enabled) {
                    chunk.fill(0)
                    runCatching { track.write(chunk, 0, chunk.size) }
                    Thread.sleep(25)
                    continue
                }
                val baseFreq = 58.0 + rpm * 195.0 + if (nitro) 48.0 else 0.0
                for (i in chunk.indices) {
                    phase += (2.0 * PI * baseFreq) / sampleRate
                    phase2 += (2.0 * PI * baseFreq * 2.01) / sampleRate
                    // Warm V8-style dual harmonic engine tone
                    var sample = (sin(phase) * 0.42 + sin(phase2) * 0.28 + sin(phase * 0.5) * 0.16) * (0.14 + rpm * 0.14)
                    if (drifting) {
                        val screech = (rng.nextFloat() * 2f - 1f) * 0.09 + sin(phase * 9.5) * 0.05
                        sample += screech
                    }
                    if (nitro) {
                        sample += (rng.nextFloat() * 2f - 1f) * 0.10
                    }
                    if (impactBurst > 0.02f) {
                        sample += (rng.nextFloat() * 2f - 1f) * impactBurst * 0.55
                        impactBurst *= 0.996f
                    }
                    chunk[i] = (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
                }
                runCatching { track.write(chunk, 0, chunk.size) }
            }
            runCatching {
                track.stop()
                track.release()
            }
        }
    }

    fun stop() {
        running = false
        audioThread?.join(200)
        audioThread = null
    }
}
