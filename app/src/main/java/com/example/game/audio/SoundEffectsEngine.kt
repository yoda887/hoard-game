package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.game.engine.SoundEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure-Kotlin procedural acoustic sound synthesizer using Android AudioTrack.
 * Produces charming game feedback: ascending combo chimes, alpine Golden Horn, Swift Gallop,
 * dog bark, shepherd whistle, wolf howl, and victory fanfare.
 */
class SoundEffectsEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var isMuted: Boolean = false

    fun play(event: SoundEvent) {
        if (isMuted) return
        scope.launch {
            runCatching {
                val pcm = when (event) {
                    SoundEvent.BARK -> synthesizeBark()
                    SoundEvent.WHISTLE -> synthesizeWhistle()
                    SoundEvent.SHEEP_PENNED -> synthesizeChime(587.33f, 880.0f)
                    SoundEvent.COMBO_X2 -> synthesizeChime(659.25f, 987.77f)
                    SoundEvent.COMBO_X3 -> synthesizeTripleChime(783.99f, 987.77f, 1174.66f)
                    SoundEvent.COMBO_MEGA -> synthesizeTripleChime(880.0f, 1174.66f, 1567.98f)
                    SoundEvent.GOLDEN_HORN -> synthesizeGoldenHorn()
                    SoundEvent.SWIFT_GALLOP -> synthesizeSwiftGallop()
                    SoundEvent.WOLF_HOWL -> synthesizeWolfHowl()
                    SoundEvent.WOLF_FLED -> synthesizeChime(523.25f, 783.99f)
                    SoundEvent.SHEEP_LOST -> synthesizeLowAlert()
                    SoundEvent.VICTORY -> synthesizeVictoryFanfare()
                    SoundEvent.DEFEAT -> synthesizeDefeatCue()
                }
                playPcm(pcm)
            }
        }
    }

    fun release() {
        scope.cancel()
    }

    private fun playPcm(samples: ShortArray) {
        val sampleRate = 22050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(samples.size * 2)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(samples, 0, samples.size)
        track.play()
        val durationMs = (samples.size * 1000L) / sampleRate + 60L
        Thread.sleep(durationMs)
        track.stop()
        track.release()
    }

    private fun synthesizeBark(): ShortArray {
        val sr = 22050
        val total = (sr * 0.24f).toInt()
        val out = ShortArray(total)
        val rng = Random(12)
        for (i in 0 until total) {
            val t = i.toFloat() / sr
            val burst = if (t < 0.09f) t / 0.09f else if (t > 0.12f && t < 0.22f) (t - 0.12f) / 0.10f else -1f
            if (burst >= 0f) {
                val env = sin(burst * PI).toFloat() * exp(-burst * 1.4f)
                val freq = 340f - burst * 150f
                val tone = sin(2.0 * PI * freq * t).toFloat() * 0.65f +
                    sin(2.0 * PI * freq * 2.1 * t).toFloat() * 0.25f +
                    (rng.nextFloat() * 2f - 1f) * 0.18f
                out[i] = (tone * env * 12500f).toInt().coerceIn(-32000, 32000).toShort()
            }
        }
        return out
    }

    private fun synthesizeWhistle(): ShortArray {
        val sr = 22050
        val total = (sr * 0.34f).toInt()
        val out = ShortArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val p = i.toFloat() / total
            val env = sin(p * PI).toFloat()
            val freq = 1280f + sin(p * PI * 1.6f).toFloat() * 480f
            phase += 2.0 * PI * freq / sr
            out[i] = (sin(phase) * env * 9000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeChime(f1: Float, f2: Float): ShortArray {
        val sr = 22050
        val total = (sr * 0.30f).toInt()
        val out = ShortArray(total)
        for (i in 0 until total) {
            val t = i.toFloat() / sr
            val freq = if (t < 0.11f) f1 else f2
            val localT = if (t < 0.11f) t else t - 0.11f
            val env = exp(-localT * 10f)
            val s = sin(2.0 * PI * freq * t).toFloat() * 0.7f + sin(4.0 * PI * freq * t).toFloat() * 0.2f
            out[i] = (s * env * 10500f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeTripleChime(f1: Float, f2: Float, f3: Float): ShortArray {
        val sr = 22050
        val step = (sr * 0.095f).toInt()
        val out = ShortArray(step * 3)
        val freqs = floatArrayOf(f1, f2, f3)
        for (n in freqs.indices) {
            val f = freqs[n]
            for (j in 0 until step) {
                val t = j.toFloat() / sr
                val env = exp(-t * 9.0f)
                val s = sin(2.0 * PI * f * t).toFloat() * 0.72f + sin(4.0 * PI * f * t).toFloat() * 0.24f
                out[n * step + j] = (s * env * 11500f).toInt().coerceIn(-32000, 32000).toShort()
            }
        }
        return out
    }

    private fun synthesizeGoldenHorn(): ShortArray {
        val sr = 22050
        val total = (sr * 0.56f).toInt()
        val out = ShortArray(total)
        for (i in 0 until total) {
            val t = i.toFloat() / sr
            val p = i.toFloat() / total
            val env = sin(p * PI).toFloat().coerceAtLeast(0f)
            val f1 = 293.66f // D4 alpine horn
            val f2 = 440.00f // A4 perfect fifth
            val f3 = 587.33f // D5 warm overtone
            val s = sin(2.0 * PI * f1 * t).toFloat() * 0.45f +
                sin(2.0 * PI * f2 * t).toFloat() * 0.35f +
                sin(2.0 * PI * f3 * t).toFloat() * 0.20f
            out[i] = (s * env * 12500f).toInt().coerceIn(-32000, 32000).toShort()
        }
        return out
    }

    private fun synthesizeSwiftGallop(): ShortArray {
        val sr = 22050
        val total = (sr * 0.34f).toInt()
        val out = ShortArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val p = i.toFloat() / total
            val env = sin(p * PI).toFloat()
            val freq = 420f + p * 740f
            phase += 2.0 * PI * freq / sr
            val s = sin(phase).toFloat() * 0.65f + sin(phase * 1.5).toFloat() * 0.25f
            out[i] = (s * env * 10500f).toInt().coerceIn(-32000, 32000).toShort()
        }
        return out
    }

    private fun synthesizeWolfHowl(): ShortArray {
        val sr = 22050
        val total = (sr * 0.65f).toInt()
        val out = ShortArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val p = i.toFloat() / total
            val env = sin(p * PI).toFloat()
            val freq = 230f + sin(p * PI).toFloat() * 165f - p * 40f
            phase += 2.0 * PI * freq / sr
            val s = sin(phase).toFloat() * 0.65f + sin(phase * 2.0).toFloat() * 0.25f
            out[i] = (s * env * 10500f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeLowAlert(): ShortArray {
        val sr = 22050
        val total = (sr * 0.28f).toInt()
        val out = ShortArray(total)
        for (i in 0 until total) {
            val t = i.toFloat() / sr
            val env = exp(-t * 6.5f)
            val freq = 260f - t * 220f
            out[i] = (sin(2.0 * PI * freq * t) * env * 11000f).toInt().toShort()
        }
        return out
    }

    private fun synthesizeVictoryFanfare(): ShortArray {
        val sr = 22050
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f)
        val noteLen = (sr * 0.12f).toInt()
        val out = ShortArray(noteLen * notes.size)
        for (n in notes.indices) {
            val freq = notes[n]
            for (j in 0 until noteLen) {
                val t = j.toFloat() / sr
                val env = exp(-t * 6.0f)
                val s = sin(2.0 * PI * freq * t).toFloat() * 0.75f + sin(4.0 * PI * freq * t).toFloat() * 0.18f
                out[n * noteLen + j] = (s * env * 11000f).toInt().toShort()
            }
        }
        return out
    }

    private fun synthesizeDefeatCue(): ShortArray {
        val sr = 22050
        val notes = floatArrayOf(392.0f, 349.23f, 293.66f)
        val noteLen = (sr * 0.18f).toInt()
        val out = ShortArray(noteLen * notes.size)
        for (n in notes.indices) {
            val freq = notes[n]
            for (j in 0 until noteLen) {
                val t = j.toFloat() / sr
                val env = exp(-t * 5.0f)
                out[n * noteLen + j] = (sin(2.0 * PI * freq * t) * env * 10000f).toInt().toShort()
            }
        }
        return out
    }
}
