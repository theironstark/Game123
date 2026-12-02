package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure-Kotlin synthesized game sound effect engine using Android [AudioTrack].
 * Generates crisp PCM waveforms in memory with zero external audio dependencies,
 * unlocks cleanly on touch, and respects the Mute toggle instantaneously.
 */
object SoundEffectPlayer {

    private const val SAMPLE_RATE = 44_100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val muted = AtomicBoolean(false)
    private val unlocked = AtomicBoolean(false)

    private val tapPcm: ShortArray by lazy { synthesizeTapClick() }
    private val whooshPcm: ShortArray by lazy { synthesizeEscapeWhoosh() }
    private val thudPcm: ShortArray by lazy { synthesizeCollisionThud() }
    private val winPcm: ShortArray by lazy { synthesizeStageWinChime() }
    private val failPcm: ShortArray by lazy { synthesizeStageFailTone() }

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
    }

    fun isMuted(): Boolean = muted.get()

    /**
     * Warm-loads PCM buffers on first user interaction so audio triggers with zero latency.
     */
    fun unlockOnTouch() {
        if (unlocked.compareAndSet(false, true)) {
            scope.launch {
                // Force lazy initialization on background thread
                tapPcm.size
                whooshPcm.size
                thudPcm.size
                winPcm.size
                failPcm.size
            }
        }
    }

    /** Light, crisp tap/click played on every arrow tap. */
    fun playTap() = playBuffer(tapPcm)

    /** Smooth whoosh played when an arrow has a clear path and exits the board. */
    fun playEscapeWhoosh() = playBuffer(whooshPcm)

    /** Dull, punchy impact thud played when an arrow collides with an obstacle. */
    fun playCollisionThud() = playBuffer(thudPcm)

    /** Uplifting clear chime played when all arrows escape and the stage is cleared. */
    fun playStageWin() = playBuffer(winPcm)

    /** Distinct game-over / fail sound effect played when hearts reach 0. */
    fun playStageFail() = playBuffer(failPcm)

    private fun playBuffer(pcm: ShortArray) {
        if (muted.get()) return
        scope.launch {
            var track: AudioTrack? = null
            try {
                val byteSize = pcm.size * 2
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(byteSize)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.write(pcm, 0, pcm.size)
                    track.play()
                    val durationMs = ((pcm.size.toLong() * 1000L) / SAMPLE_RATE) + 60L
                    delay(durationMs)
                }
            } catch (_: Throwable) {
                // Safely ignore audio unavailability in headless/unit-test environments
            } finally {
                try {
                    track?.stop()
                } catch (_: Throwable) {
                }
                try {
                    track?.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun synthesizeTapClick(): ShortArray {
        val durationSec = 0.032
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val freq = 1040.0 - 420.0 * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = exp(-t * 115.0) * (1.0 - exp(-t * 2800.0))
            val sample = (sin(phase) * 0.72 + sin(phase * 2.1) * 0.28) * env * 0.45
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeEscapeWhoosh(): ShortArray {
        val durationSec = 0.19
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        val rng = Random(42)
        var lpState = 0.0
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val env = sin(PI * progress) * exp(-t * 4.5)
            // Soft rising whistle + smooth low-pass filtered air noise
            val freq = 340.0 + 520.0 * (progress * progress)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val white = rng.nextDouble(-1.0, 1.0)
            val alpha = 0.06 + 0.14 * progress
            lpState += alpha * (white - lpState)
            val sample = (sin(phase) * 0.36 + lpState * 0.64) * env * 0.55
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeCollisionThud(): ShortArray {
        val durationSec = 0.15
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        val rng = Random(99)
        var lpNoise = 0.0
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val freq = 158.0 * exp(-t * 16.0) + 46.0
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val thudEnv = exp(-t * 26.0) * (1.0 - exp(-t * 1800.0))
            val crunchEnv = exp(-t * 95.0)
            lpNoise += 0.12 * (rng.nextDouble(-1.0, 1.0) - lpNoise)
            val sample = (sin(phase) * 0.80 * thudEnv + lpNoise * 0.45 * crunchEnv) * 0.78
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeStageWinChime(): ShortArray {
        val durationSec = 0.62
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        // Uplifting C major arpeggio: C5, E5, G5, C6
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
        val starts = doubleArrayOf(0.0, 0.085, 0.17, 0.255)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var mix = 0.0
            for (n in notes.indices) {
                val nt = t - starts[n]
                if (nt >= 0.0) {
                    val env = exp(-nt * 7.5) * (1.0 - exp(-nt * 320.0))
                    val fundamental = sin(2.0 * PI * notes[n] * nt)
                    val bellHarmonic = sin(2.0 * PI * notes[n] * 2.0 * nt) * 0.24
                    mix += (fundamental + bellHarmonic) * env
                }
            }
            val sample = (mix * 0.28).coerceIn(-0.95, 0.95)
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeStageFailTone(): ShortArray {
        val durationSec = 0.58
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        // Distinct descending minor game-over motif: E4 -> C4 -> A3
        val notes = doubleArrayOf(329.63, 261.63, 220.00)
        val starts = doubleArrayOf(0.0, 0.16, 0.32)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var mix = 0.0
            for (n in notes.indices) {
                val nt = t - starts[n]
                if (nt >= 0.0) {
                    val decay = if (n == notes.lastIndex) 5.5 else 10.5
                    val env = exp(-nt * decay) * (1.0 - exp(-nt * 220.0))
                    val f = notes[n] * (1.0 - 0.025 * nt)
                    val tone = sin(2.0 * PI * f * nt) * 0.72 +
                        sin(2.0 * PI * f * 1.5 * nt) * 0.16 +
                        sin(2.0 * PI * f * 0.5 * nt) * 0.22
                    mix += tone * env
                }
            }
            val sample = (mix * 0.34).coerceIn(-0.95, 0.95)
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
