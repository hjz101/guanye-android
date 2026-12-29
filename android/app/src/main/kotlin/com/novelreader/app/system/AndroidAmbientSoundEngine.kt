package com.novelreader.app.system

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.novelreader.app.core.reader.tts.AmbientMixerState
import com.novelreader.app.core.reader.tts.AmbientSoundTrackKind
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.sin

/**
 * Pure procedural Android [AudioTrack] synthesizer for the 5 ambient soundscape layers
 * (Night Rain, Fireplace, Library, Ocean Wave, Breeze Leaves) — zero audio asset bloat, zero GMS.
 * Uses a monotonic session ID so rapid toggle on/off/on can never let an exiting thread clobber
 * or silence a newly started session.
 */
class AndroidAmbientSoundEngine {

    private val latestState = AtomicReference(AmbientMixerState())
    private val activeSessionId = AtomicLong(0L)
    private val lifecycleLock = Any()

    @Volatile
    private var renderThread: Thread? = null

    val currentSessionId: Long get() = activeSessionId.get()

    fun update(state: AmbientMixerState) {
        latestState.set(state)
        if (state.activeTrackCount > 0) {
            ensureRunning()
        } else {
            stop()
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            activeSessionId.incrementAndGet()
            renderThread?.interrupt()
            renderThread = null
        }
    }

    private fun ensureRunning() {
        synchronized(lifecycleLock) {
            val existing = renderThread
            if (existing != null && existing.isAlive) return
            val mySession = activeSessionId.incrementAndGet()
            val thread = Thread({ runSynthesisLoop(mySession) }, "Guanye-AmbientAudio-$mySession").apply {
                isDaemon = true
                start()
            }
            renderThread = thread
        }
    }

    private fun runSynthesisLoop(mySession: Long) {
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES * 2)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        val synth = ProceduralAmbientMixerDsp()
        val buffer = ShortArray(FRAME_SAMPLES)

        try {
            track.play()
            while (activeSessionId.get() == mySession && !Thread.currentThread().isInterrupted) {
                val state = latestState.get()
                if (state.activeTrackCount <= 0) break
                synth.fillPcm16(buffer, state)
                val written = track.write(buffer, 0, buffer.size)
                if (written < 0) break
            }
        } catch (_: Throwable) {
            // Interrupted or AudioTrack stopped cleanly
        } finally {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.release() }
        }
    }

    companion object {
        const val SAMPLE_RATE = 22_050
        const val FRAME_SAMPLES = 2_048
    }
}

/**
 * Pure JVM-testable procedural PCM-16 synthesizer backing [AndroidAmbientSoundEngine].
 */
internal class ProceduralAmbientMixerDsp(
    private val sampleRate: Int = AndroidAmbientSoundEngine.SAMPLE_RATE
) {
    private val rngSeeds = longArrayOf(
        0x5DEECE66DL,
        0x123456789ABCL,
        0x7F4A7C15L,
        0x3C6EF372L,
        0x9E3779B9L
    )

    private var rainLp = 0.0
    private var fireLp = 0.0
    private var libLp = 0.0
    private var oceanLp = 0.0
    private var breezeLp1 = 0.0
    private var breezeLp2 = 0.0
    private var sampleCursor = 0L

    fun fillPcm16(out: ShortArray, state: AmbientMixerState) {
        val vRain = state.effectiveVolume(AmbientSoundTrackKind.NIGHT_RAIN).toDouble()
        val vFire = state.effectiveVolume(AmbientSoundTrackKind.FIREPLACE).toDouble()
        val vLib = state.effectiveVolume(AmbientSoundTrackKind.LIBRARY).toDouble()
        val vOcean = state.effectiveVolume(AmbientSoundTrackKind.OCEAN_WAVE).toDouble()
        val vBreeze = state.effectiveVolume(AmbientSoundTrackKind.BREEZE_LEAVES).toDouble()

        val invRate = 1.0 / sampleRate.toDouble()
        for (i in out.indices) {
            val t = sampleCursor++ * invRate
            var mix = 0.0

            if (vRain > 0.001) {
                val white = nextNoise(0)
                rainLp = rainLp * 0.82 + white * 0.18
                mix += rainLp * 0.45 * vRain
            }
            if (vFire > 0.001) {
                val white = nextNoise(1)
                fireLp = fireLp * 0.96 + white * 0.04
                val crackle = if (white > 0.994) (white - 0.994) * 55.0 else 0.0
                mix += (fireLp * 0.70 + crackle * 0.25) * vFire
            }
            if (vLib > 0.001) {
                val white = nextNoise(2)
                libLp = libLp * 0.985 + white * 0.015
                mix += libLp * 0.35 * vLib
            }
            if (vOcean > 0.001) {
                val white = nextNoise(3)
                oceanLp = oceanLp * 0.90 + white * 0.10
                val swell = 0.35 + 0.65 * (0.5 + 0.5 * sin(2.0 * PI * 0.11 * t))
                mix += oceanLp * swell * 0.55 * vOcean
            }
            if (vBreeze > 0.001) {
                val white = nextNoise(4)
                breezeLp1 = breezeLp1 * 0.75 + white * 0.25
                breezeLp2 = breezeLp2 * 0.94 + breezeLp1 * 0.06
                val band = breezeLp1 - breezeLp2
                val gust = 0.40 + 0.60 * (0.5 + 0.5 * sin(2.0 * PI * 0.27 * t))
                mix += band * gust * 0.48 * vBreeze
            }

            val clamped = mix.coerceIn(-0.95, 0.95)
            out[i] = (clamped * 32767.0).toInt().toShort()
        }
    }

    private fun nextNoise(channel: Int): Double {
        val next = rngSeeds[channel] * 6364136223846793005L + 1442695040888963407L
        rngSeeds[channel] = next
        return ((next ushr 33).toInt() / 1073741824.0) - 1.0
    }
}
