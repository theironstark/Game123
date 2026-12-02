package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Low-latency SoundPool manager for bundled game sound effects (`res/raw/tap.wav`,
 * `res/raw/next_level.wav`, `res/raw/game_fail.mp3`) plus smooth synthesized escape whoosh.
 *
 * Strictly obeys the top-left sound Mute/Unmute toggle and suppresses all audio while
 * any full-screen advertisement is displayed.
 */
object SoundEffectPlayer {

    private const val SAMPLE_RATE = 44_100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val muted = AtomicBoolean(false)
    private val adShowing = AtomicBoolean(false)
    private val initialized = AtomicBoolean(false)

    private var soundPool: SoundPool? = null
    private var tapSoundId: Int = 0
    private var nextLevelSoundId: Int = 0
    private var gameFailSoundId: Int = 0
    private val loadedSounds = ConcurrentHashMap.newKeySet<Int>()

    private val whooshPcm: ShortArray by lazy { synthesizeEscapeWhoosh() }

    /**
     * Preloads all raw sound effects into [SoundPool] for zero-delay playback.
     */
    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()

            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedSounds.add(sampleId)
                }
            }

            tapSoundId = pool.load(appContext, R.raw.tap, 1)
            nextLevelSoundId = pool.load(appContext, R.raw.next_level, 1)
            gameFailSoundId = pool.load(appContext, R.raw.game_fail, 1)
            soundPool = pool
        } catch (_: Throwable) {
            // Safe no-op in unit tests / headless environments
        }
    }

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
        if (isMuted) {
            try {
                soundPool?.autoPause()
            } catch (_: Throwable) {
            }
        } else if (!adShowing.get()) {
            try {
                soundPool?.autoResume()
            } catch (_: Throwable) {
            }
        }
    }

    fun isMuted(): Boolean = muted.get()

    /**
     * Suppresses all sound effects while a full-screen ad is visible.
     */
    fun setAdShowing(showing: Boolean) {
        adShowing.set(showing)
        try {
            if (showing) {
                soundPool?.autoPause()
            } else if (!muted.get()) {
                soundPool?.autoResume()
            }
        } catch (_: Throwable) {
        }
    }

    fun unlockOnTouch() {
        scope.launch {
            whooshPcm.size
        }
    }

    private fun canPlay(): Boolean = !muted.get() && !adShowing.get()

    private fun playSample(soundId: Int, volume: Float = 1.0f) {
        if (!canPlay() || soundId == 0) return
        val pool = soundPool ?: return
        if (!loadedSounds.contains(soundId)) return
        try {
            pool.play(soundId, volume, volume, 1, 0, 1.0f)
        } catch (_: Throwable) {
        }
    }

    /** Plays `res/raw/tap.wav` on any arrow, button, or tab tap. */
    fun playTap() = playSample(tapSoundId, volume = 0.9f)

    /** Plays `res/raw/next_level.wav` when a level is completed or the next level starts. */
    fun playNextLevel() = playSample(nextLevelSoundId, volume = 1.0f)

    /** Alias for stage win using `res/raw/next_level.wav`. */
    fun playStageWin() = playNextLevel()

    /** Plays `res/raw/game_fail.mp3` on wrong move, losing a heart, or game over. */
    fun playGameFail() = playSample(gameFailSoundId, volume = 1.0f)

    /** Plays `res/raw/game_fail.mp3` on blocked collision / losing a heart. */
    fun playCollisionThud() = playGameFail()

    /** Plays `res/raw/game_fail.mp3` when the player runs out of hearts (game over). */
    fun playStageFail() = playGameFail()

    /** Smooth whoosh played when an arrow has a clear path and exits the board. */
    fun playEscapeWhoosh() {
        if (!canPlay()) return
        playBuffer(whooshPcm)
    }

    private fun playBuffer(pcm: ShortArray) {
        if (!canPlay()) return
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

                if (track.state == AudioTrack.STATE_INITIALIZED && canPlay()) {
                    track.write(pcm, 0, pcm.size)
                    track.play()
                    val durationMs = ((pcm.size.toLong() * 1000L) / SAMPLE_RATE) + 60L
                    delay(durationMs)
                }
            } catch (_: Throwable) {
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

    private fun synthesizeEscapeWhoosh(): ShortArray {
        val durationSec = 0.18
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        val rng = Random(42)
        var lpState = 0.0
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val env = sin(PI * progress) * exp(-t * 4.5)
            val freq = 340.0 + 520.0 * (progress * progress)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val white = rng.nextDouble(-1.0, 1.0)
            val alpha = 0.06 + 0.14 * progress
            lpState += alpha * (white - lpState)
            val sample = (sin(phase) * 0.34 + lpState * 0.66) * env * 0.50
            out[i] = (sample * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }
}
