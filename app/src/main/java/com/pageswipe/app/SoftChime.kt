package com.pageswipe.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * A soft, synthesized bell arpeggio (G major: G4 B4 D5 G5), about 1.6 s, played quietly.
 * Silent unless the phone's ringer is on normal (silent and vibrate stay silent).
 * The sound is generated in code: three bell partials per note with exponential decay. No audio assets.
 */
internal object SoftChime {
    private const val RATE = 44_100
    private const val SECONDS = 1.6f
    private const val VOLUME = 0.35f

    @Volatile
    private var cached: ShortArray? = null

    /** Builds the sample buffer ahead of time (off the main thread) so the chime starts on cue. */
    suspend fun prepare() {
        if (cached != null) return
        val built = withContext(Dispatchers.Default) { runCatching { synthesize() }.getOrNull() }
        if (built != null) cached = built
    }

    suspend fun play(context: Context) {
        val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val normal = runCatching { audio.ringerMode == AudioManager.RINGER_MODE_NORMAL }.getOrDefault(false)
        if (!normal) return
        val samples: ShortArray = cached ?: (withContext(Dispatchers.Default) { runCatching { synthesize() }.getOrNull() } ?: return)
        cached = samples
        val track: AudioTrack = withContext(Dispatchers.Default) { runCatching { buildTrack(samples) }.getOrNull() } ?: return
        // Let the bell ring out and release the track even if the screen closes meanwhile.
        withContext(NonCancellable) {
            try {
                track.play()
                delay((SECONDS * 1000f).toLong() + 300L)
            } catch (_: Exception) {
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    private fun buildTrack(samples: ShortArray): AudioTrack? {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        // Any failure after the track exists releases it here (the caller only releases a track it got back).
        val ok = try {
            val written = track.write(samples, 0, samples.size)
            val ready = written == samples.size && track.state == AudioTrack.STATE_INITIALIZED
            if (ready) track.setVolume(VOLUME)
            ready
        } catch (_: Exception) {
            false
        }
        if (!ok) {
            runCatching { track.release() }
            return null
        }
        return track
    }

    private fun synthesize(): ShortArray {
        val total = (RATE * SECONDS).toInt()
        val mix = FloatArray(total)
        val notes = doubleArrayOf(392.00, 493.88, 587.33, 783.99)
        val onsets = doubleArrayOf(0.0, 0.14, 0.28, 0.46)
        val gains = doubleArrayOf(0.9, 0.78, 0.72, 0.62)
        val twoPi = 2.0 * PI
        val attack = (0.006 * RATE).toInt()
        for (n in notes.indices) {
            val start = (onsets[n] * RATE).toInt()
            val w1 = twoPi * notes[n] / RATE
            val w2 = w1 * 2.0
            val w3 = w1 * 2.76
            val d1 = exp(-2.8 / RATE)
            val d2 = exp(-4.6 / RATE)
            val d3 = exp(-7.5 / RATE)
            var e1 = gains[n]
            var e2 = gains[n] * 0.3
            var e3 = gains[n] * 0.12
            for (i in start until total) {
                val k = i - start
                val a = if (k < attack) k.toDouble() / attack else 1.0
                val v = sin(w1 * k) * e1 + sin(w2 * k) * e2 + sin(w3 * k) * e3
                mix[i] += (v * a).toFloat()
                e1 *= d1
                e2 *= d2
                e3 *= d3
            }
        }
        var peak = 0f
        for (v in mix) {
            val m = abs(v)
            if (m > peak) peak = m
        }
        val scale = if (peak > 0f) 0.6f / peak else 0f
        val fade = (0.15f * RATE).toInt()
        val out = ShortArray(total)
        for (i in 0 until total) {
            val tail = total - i
            val f = if (tail < fade) tail.toFloat() / fade else 1f
            out[i] = (mix[i] * scale * f * 32767f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }
}
