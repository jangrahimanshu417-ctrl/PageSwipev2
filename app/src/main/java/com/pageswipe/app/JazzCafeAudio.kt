package com.pageswipe.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

// ---------------------------------------------------------------------------
// Music settings (persisted in their own small SharedPreferences file)
// ---------------------------------------------------------------------------

enum class MusicStation(val label: String, val footerLabel: String) {
    JAZZ_CAFE("Jazz Café", "JAZZ CAFÉ"),
    MY_TRACK("My own track", "MY TRACK")
}

data class MusicSettings(
    val enabled: Boolean = false,
    val station: MusicStation = MusicStation.JAZZ_CAFE,
    val customTrackUri: String? = null,
    val customTrackName: String? = null
) {
    /** The station that will actually play: "My own track" needs a chosen file. */
    val effectiveStation: MusicStation
        get() = if (station == MusicStation.MY_TRACK && !customTrackUri.isNullOrBlank()) {
            MusicStation.MY_TRACK
        } else {
            MusicStation.JAZZ_CAFE
        }
}

object MusicPreferences {
    private const val PREFS = "pageswipe_audio"
    private const val KEY_ENABLED = "music_enabled"
    private const val KEY_STATION = "music_station"
    private const val KEY_URI = "custom_track_uri"
    private const val KEY_NAME = "custom_track_name"

    fun load(context: Context): MusicSettings = runCatching {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        MusicSettings(
            enabled = p.getBoolean(KEY_ENABLED, false),
            station = runCatching { MusicStation.valueOf(p.getString(KEY_STATION, null) ?: "JAZZ_CAFE") }
                .getOrDefault(MusicStation.JAZZ_CAFE),
            customTrackUri = p.getString(KEY_URI, null)?.takeIf { it.isNotBlank() },
            customTrackName = p.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
        )
    }.getOrDefault(MusicSettings())

    fun save(context: Context, settings: MusicSettings) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, settings.enabled)
                .putString(KEY_STATION, settings.station.name)
                .putString(KEY_URI, settings.customTrackUri ?: "")
                .putString(KEY_NAME, settings.customTrackName ?: "")
                .apply()
        }
    }
}

/** Friendly file name (without extension) for a picked audio document, if the provider offers one. */
fun displayNameForAudioUri(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
        } else {
            null
        }
    }
}.getOrNull()?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotBlank() }

// ---------------------------------------------------------------------------
// Jazz Café loop: synthesised on the device by JazzCafeSynth (no bundled audio file)
// ---------------------------------------------------------------------------

class PcmLoop(val samples: ShortArray, val channels: Int, val sampleRate: Int)

/** Renders the loop once per process; also remembers where playback paused so it resumes there. */
object JazzCafeLoopCache {
    @Volatile
    private var cached: PcmLoop? = null

    @Volatile
    var resumeSample: Int = 0

    private val lock = Any()

    val isReady: Boolean
        get() = cached != null

    /** Heavy on first call (renders the whole loop). Always call off the main thread. */
    fun load(): PcmLoop? {
        cached?.let { return it }
        synchronized(lock) {
            cached?.let { return it }
            val channels = JazzCafeSynth.CHANNELS
            val loaded = runCatching {
                val pcm = JazzCafeSynth.render()
                val aligned = pcm.size - pcm.size % channels.coerceAtLeast(1)
                if (aligned <= 0 || channels !in 1..2 || JazzCafeSynth.SAMPLE_RATE <= 0) {
                    null
                } else {
                    PcmLoop(if (aligned == pcm.size) pcm else pcm.copyOf(aligned), channels, JazzCafeSynth.SAMPLE_RATE)
                }
            }.getOrNull()
            cached = loaded
            return loaded
        }
    }
}

private const val JAZZ_VOLUME = 0.55f
private const val CUSTOM_TRACK_VOLUME = 0.6f

/**
 * Streams the bundled loop gaplessly on its own thread: ~1.5 s fade-in, ~0.4 s fade-out on stop.
 * stop() returns immediately; the thread fades out, then releases the AudioTrack itself.
 */
private class JazzLoopPlayer(private val volume: Float) {
    private val stopRequested = AtomicBoolean(false)

    fun start() {
        Thread({ runLoop() }, "PageSwipe-JazzCafe").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        stopRequested.set(true)
    }

    private fun runLoop() {
        val loop = JazzCafeLoopCache.load() ?: return
        if (stopRequested.get()) return
        val channels = loop.channels
        val channelMask = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val minBuf = AudioTrack.getMinBufferSize(loop.sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return
        val bufferBytes = maxOf(minBuf * 2, loop.sampleRate * channels * 2 / 5)

        val track = try {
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
                        .setSampleRate(loop.sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferBytes)
                .build()
        } catch (_: Throwable) {
            return
        }
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return
        }

        val src = loop.samples
        val chunk = ShortArray(1024 * channels)
        val start = JazzCafeLoopCache.resumeSample
        var pos = if (start in src.indices) start - start % channels else 0
        val fadeInStep = 1f / (loop.sampleRate * 1.5f)
        val fadeOutStep = 1f / (loop.sampleRate * 0.4f)
        var ramp = 0f

        try {
            track.play()
            while (true) {
                val stopping = stopRequested.get()
                if (stopping && ramp <= 0f) break
                var i = 0
                while (i < chunk.size) {
                    if (stopping) {
                        ramp -= fadeOutStep
                        if (ramp < 0f) ramp = 0f
                    } else if (ramp < 1f) {
                        ramp += fadeInStep
                        if (ramp > 1f) ramp = 1f
                    }
                    val gain = volume * ramp * ramp
                    for (c in 0 until channels) {
                        chunk[i + c] = (src[pos + c] * gain).toInt().toShort()
                    }
                    i += channels
                    pos += channels
                    if (pos >= src.size) pos = 0
                }
                if (track.write(chunk, 0, chunk.size) < 0) break
            }
            // Pad with silence so releasing never cuts the tail of the fade.
            java.util.Arrays.fill(chunk, 0.toShort())
            var padded = 0
            while (padded < bufferBytes / 2) {
                if (track.write(chunk, 0, chunk.size) < 0) break
                padded += chunk.size
            }
        } catch (_: Throwable) {
        } finally {
            JazzCafeLoopCache.resumeSample = pos
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}

private object CustomTrackMemory {
    @Volatile
    var uri: String? = null

    @Volatile
    var positionMs: Int = 0
}

/** Plays a user-chosen audio file on a loop with a gentle volume ramp. Calls [onFailed] if it cannot play. */
private suspend fun playCustomTrack(context: Context, uriString: String, volume: Float, onFailed: () -> Unit) {
    val player = MediaPlayer()
    var started = false
    try {
        val ready = CompletableDeferred<Boolean>()
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        player.setOnPreparedListener { ready.complete(true) }
        player.setOnErrorListener { _, _, _ ->
            // An error before preparation fails the start; a later one hands back to Jazz Café.
            if (!ready.complete(false)) onFailed()
            true
        }
        player.setDataSource(context, Uri.parse(uriString))
        player.isLooping = true
        player.prepareAsync()
        if (!ready.await()) {
            onFailed()
            return
        }
        val resumeAt = if (CustomTrackMemory.uri == uriString) CustomTrackMemory.positionMs else 0
        val duration = runCatching { player.duration }.getOrDefault(0)
        if (resumeAt > 0 && duration > 0 && resumeAt < duration) player.seekTo(resumeAt)
        player.setVolume(0f, 0f)
        player.start()
        started = true
        val steps = 30
        for (s in 1..steps) {
            delay(50L)
            val f = s.toFloat() / steps
            val v = volume * f * f
            player.setVolume(v, v)
        }
        awaitCancellation()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        onFailed()
    } finally {
        withContext(NonCancellable) {
            if (started) {
                runCatching {
                    CustomTrackMemory.uri = uriString
                    CustomTrackMemory.positionMs = player.currentPosition
                }
                for (s in 7 downTo 0) {
                    val f = s / 8f
                    runCatching { player.setVolume(volume * f * f, volume * f * f) }
                    delay(50L)
                }
                runCatching { player.stop() }
            }
            runCatching { player.release() }
        }
    }
}

enum class JazzWarmup { STARTED, READY, FAILED, CANCELLED }

/**
 * Background music for the reading room. Plays only while [MusicSettings.enabled] is on and the app
 * is in the foreground (ON_STOP pauses, ON_START resumes from the same spot).
 */
@Composable
fun JazzCafeMusicEffect(
    settings: MusicSettings,
    onCustomTrackFailed: () -> Unit,
    onJazzWarmup: (JazzWarmup) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var inForeground by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> inForeground = true
                Lifecycle.Event.ON_STOP -> inForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val latestOnFailed by rememberUpdatedState(onCustomTrackFailed)
    val latestOnWarmup by rememberUpdatedState(onJazzWarmup)
    val shouldPlay = settings.enabled && inForeground
    val station = settings.effectiveStation

    if (shouldPlay && station == MusicStation.JAZZ_CAFE) {
        // First play renders the loop (a few seconds); report progress so the UI can say so.
        LaunchedEffect(Unit) {
            if (!JazzCafeLoopCache.isReady) {
                latestOnWarmup(JazzWarmup.STARTED)
                var outcome = JazzWarmup.CANCELLED
                try {
                    val loop = withContext(Dispatchers.Default) { JazzCafeLoopCache.load() }
                    outcome = if (loop != null) JazzWarmup.READY else JazzWarmup.FAILED
                } finally {
                    latestOnWarmup(outcome)
                }
            }
        }
        DisposableEffect(Unit) {
            val player = JazzLoopPlayer(JAZZ_VOLUME)
            player.start()
            onDispose { player.stop() }
        }
    }

    if (shouldPlay && station == MusicStation.MY_TRACK) {
        val uriString = settings.customTrackUri.orEmpty()
        LaunchedEffect(uriString) {
            playCustomTrack(context.applicationContext, uriString, CUSTOM_TRACK_VOLUME) { latestOnFailed() }
        }
    }
}
