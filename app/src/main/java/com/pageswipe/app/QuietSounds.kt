package com.pageswipe.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v3.1.0 Quiet sounds: soft rain or a fireplace, made on the phone while you read (no audio files).
// The sound is synthesised in small buffers on its own audio thread and streamed to an AudioTrack,
// fades in and out over 1.2 s, and stops when the reader closes or the app leaves the screen.
// ---------------------------------------------------------------------------

/** Stored by name in prefs ("quiet_sound_choice"). Append-only. */
internal enum class QuietSound { OFF, RAIN, FIREPLACE }

private object QuietSoundPrefs {
    private const val PREFS = "pageswipe_quiet_sounds"
    private const val KEY_CHOICE = "quiet_sound_choice"

    /** The last sound chosen (never OFF); Rain when nothing was chosen yet. */
    fun load(context: Context): QuietSound = runCatching {
        val name = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CHOICE, null)
        QuietSound.values().firstOrNull { it.name == name && it != QuietSound.OFF } ?: QuietSound.RAIN
    }.getOrDefault(QuietSound.RAIN)

    fun save(context: Context, sound: QuietSound) {
        if (sound == QuietSound.OFF) return
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_CHOICE, sound.name).apply()
        }
    }
}

private const val QS_RATE = 22050
private const val QS_BUFFER = 2048
private const val QS_FADE_SAMPLES = 26460 // 1.2 s
private const val QS_QUICK_FADE_SAMPLES = 5512 // 0.25 s: leaving the reader or the app
private const val QS_MASTER = 0.35f
private const val QS_TWO_PI = 6.2831855f

private fun onePole(cutoffHz: Float): Float = 1f - exp(-QS_TWO_PI * cutoffHz / QS_RATE.toFloat())

/**
 * The audio thread. [play] may be called from the main thread at any time; the thread fades the current
 * sound out, switches, fades the new one in, and ends itself (releasing the track) once the target is OFF.
 */
private class QuietSoundPlayer {
    private val lock = Any()

    @Volatile
    private var target: QuietSound = QuietSound.OFF

    @Volatile
    private var fadeSamples: Int = QS_FADE_SAMPLES

    // Guarded by [lock].
    private var worker: Thread? = null

    fun play(sound: QuietSound, quick: Boolean) {
        synchronized(lock) {
            target = sound
            fadeSamples = if (quick) QS_QUICK_FADE_SAMPLES else QS_FADE_SAMPLES
            if (sound != QuietSound.OFF && worker == null) {
                val t = Thread(Runnable { runLoop() }, "LeafwhirlQuietSounds")
                t.isDaemon = true
                worker = t
                t.start()
            }
        }
    }

    private fun endWorker() {
        synchronized(lock) {
            if (worker === Thread.currentThread()) worker = null
        }
    }

    private fun createTrack(): AudioTrack? {
        val track = runCatching {
            val min = AudioTrack.getMinBufferSize(QS_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val bytes = maxOf(if (min > 0) min * 2 else 0, QS_BUFFER * 2 * 2)
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(QS_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return null
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return null
        }
        return track
    }

    private fun runLoop() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
        val track = createTrack()
        if (track == null) {
            endWorker()
            return
        }
        val synth = QuietSynth()
        val buffer = ShortArray(QS_BUFFER)
        var current = QuietSound.OFF
        var gain = 0f
        try {
            track.play()
            while (true) {
                if (current == QuietSound.OFF || (target != current && gain <= 0f)) {
                    var exit = false
                    synchronized(lock) {
                        val wanted = target
                        if (wanted == QuietSound.OFF) {
                            if (worker === Thread.currentThread()) worker = null
                            exit = true
                        } else {
                            current = wanted
                        }
                    }
                    if (exit) break
                    gain = 0f
                }
                val goal = if (target == current) 1f else 0f
                gain = synth.fill(current, buffer, gain, goal, 1f / fadeSamples.toFloat())
                if (track.write(buffer, 0, buffer.size) < 0) break
            }
            // Let the faded tail play out on silence before stopping, so there is no click.
            buffer.fill(0.toShort())
            var silence = runCatching { track.bufferSizeInFrames }.getOrDefault(QS_BUFFER).coerceIn(QS_BUFFER, QS_RATE)
            while (silence > 0) {
                if (track.write(buffer, 0, buffer.size) < 0) break
                silence -= buffer.size
            }
        } catch (e: Throwable) {
            // Audio is a nicety: never crash the reader.
        } finally {
            endWorker()
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}

/** Rain and fireplace synthesis. Only touched by the audio thread; no allocation per sample. */
private class QuietSynth {
    private var seed: Int = (System.nanoTime().toInt() or 1)

    private fun white(): Float {
        var x = seed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        seed = x
        return (x ushr 8).toFloat() / 8388608f - 1f
    }

    private fun uniform(): Float = (white() + 1f) * 0.5f

    // Shared noise colours.
    private var p0 = 0f
    private var p1 = 0f
    private var p2 = 0f
    private var brown = 0f

    // Rain.
    private val rainLpA = onePole(3200f)
    private val bandHiA = onePole(2200f)
    private val bandLoA = onePole(500f)
    private var rainLp = 0f
    private var bandHi = 0f
    private var bandLo = 0f
    private var drift = 0.85f
    private var driftTarget = 0.85f
    private var driftCount = 0
    private val dropS = FloatArray(MAX_DROPS)
    private val dropC = FloatArray(MAX_DROPS)
    private val dropCos = FloatArray(MAX_DROPS)
    private val dropSin = FloatArray(MAX_DROPS)
    private val dropAmp = FloatArray(MAX_DROPS)
    private val dropDecay = FloatArray(MAX_DROPS)

    // Fireplace.
    private val rumbleA = onePole(180f)
    private val hissA = onePole(5000f)
    private val crackleHpA = onePole(700f)
    private var rumble = 0f
    private var hiss = 0f
    private var flicker = 0.8f
    private var flickerTarget = 0.8f
    private var flickerCount = 0
    private var burst = 0
    private var crackleLp = 0f
    private val crackAmp = FloatArray(MAX_CRACKLES)
    private val crackDecay = FloatArray(MAX_CRACKLES)

    /** Fills [out] with [sound], moving the fade gain from [startGain] towards [goal]; returns the end gain. */
    fun fill(sound: QuietSound, out: ShortArray, startGain: Float, goal: Float, step: Float): Float {
        var gain = startGain
        for (n in out.indices) {
            if (gain < goal) {
                gain += step
                if (gain > goal) gain = goal
            } else if (gain > goal) {
                gain -= step
                if (gain < goal) gain = goal
            }
            val x = when (sound) {
                QuietSound.RAIN -> rainSample()
                QuietSound.FIREPLACE -> fireSample()
                QuietSound.OFF -> 0f
            }
            val shaped = gain * gain * (3f - 2f * gain)
            var y = x * shaped * QS_MASTER
            if (y > 0.98f) y = 0.98f else if (y < -0.98f) y = -0.98f
            out[n] = (y * 32767f).toInt().toShort()
        }
        return gain
    }

    private fun noiseColours(w: Float) {
        p0 = 0.99765f * p0 + w * 0.0990460f
        p1 = 0.96300f * p1 + w * 0.2965164f
        p2 = 0.57000f * p2 + w * 1.0526913f
        brown = (brown + 0.02f * w) / 1.02f
    }

    private fun rainSample(): Float {
        val w = white()
        noiseColours(w)
        val pink = (p0 + p1 + p2 + w * 0.1848f) * 0.22f
        rainLp += rainLpA * (pink - rainLp)
        bandHi += bandHiA * (pink - bandHi)
        bandLo += bandLoA * (pink - bandLo)
        var x = 0.55f * rainLp + 0.5f * (bandHi - bandLo) + 1.225f * brown
        driftCount--
        if (driftCount <= 0) {
            driftTarget = 0.7f + 0.3f * uniform()
            driftCount = (QS_RATE * (1.5f + 2.5f * uniform())).toInt()
        }
        drift += (driftTarget - drift) * 0.00005f
        x *= drift
        if (uniform() < DROP_CHANCE) startDrop()
        for (i in 0 until MAX_DROPS) {
            val a = dropAmp[i]
            if (a > 0.0005f) {
                val s = dropS[i]
                val c = dropC[i]
                val ns = s * dropCos[i] + c * dropSin[i]
                dropC[i] = c * dropCos[i] - s * dropSin[i]
                dropS[i] = ns
                x += ns * a
                dropAmp[i] = a * dropDecay[i]
            } else if (a != 0f) {
                dropAmp[i] = 0f
            }
        }
        return x
    }

    private fun startDrop() {
        for (i in 0 until MAX_DROPS) {
            if (dropAmp[i] == 0f) {
                val freq = 1800f + 2400f * uniform()
                val theta = QS_TWO_PI * freq / QS_RATE.toFloat()
                val tau = (0.003f + 0.006f * uniform()) * QS_RATE.toFloat()
                dropS[i] = 0f
                dropC[i] = 1f
                dropCos[i] = cos(theta)
                dropSin[i] = sin(theta)
                dropDecay[i] = exp(-1f / tau)
                dropAmp[i] = 0.05f + 0.11f * uniform()
                return
            }
        }
    }

    private fun fireSample(): Float {
        val w = white()
        noiseColours(w)
        rumble += rumbleA * (brown * 3.5f - rumble)
        hiss += hissA * (w - hiss)
        flickerCount--
        if (flickerCount <= 0) {
            flickerTarget = 0.55f + 0.45f * uniform()
            flickerCount = (QS_RATE * (0.08f + 0.35f * uniform())).toInt()
        }
        flicker += (flickerTarget - flicker) * 0.0004f
        var x = rumble * 1.6f * flicker + hiss * 0.05f * flicker

        val rate: Float
        if (burst > 0) {
            burst--
            rate = BURST_RATE
        } else {
            rate = CALM_RATE
            if (uniform() < BURST_CHANCE) burst = (QS_RATE * (0.25f + 0.8f * uniform())).toInt()
        }
        if (uniform() < rate / QS_RATE.toFloat()) {
            if (uniform() < 0.12f) {
                startCrackle(0.5f + 0.3f * uniform(), (0.006f + 0.01f * uniform()) * QS_RATE.toFloat())
            } else {
                startCrackle(0.15f + 0.4f * uniform(), (0.0006f + 0.0035f * uniform()) * QS_RATE.toFloat())
            }
        }
        if (uniform() < MICRO_CHANCE) startCrackle(0.03f + 0.05f * uniform(), 0.0003f * QS_RATE.toFloat())

        var c = 0f
        for (i in 0 until MAX_CRACKLES) {
            val a = crackAmp[i]
            if (a > 0.0005f) {
                c += a * white()
                crackAmp[i] = a * crackDecay[i]
            } else if (a != 0f) {
                crackAmp[i] = 0f
            }
        }
        crackleLp += crackleHpA * (c - crackleLp)
        x += c - crackleLp
        return x
    }

    private fun startCrackle(amp: Float, tauSamples: Float) {
        for (i in 0 until MAX_CRACKLES) {
            if (crackAmp[i] == 0f) {
                crackAmp[i] = amp
                crackDecay[i] = exp(-1f / tauSamples.coerceAtLeast(1f))
                return
            }
        }
    }

    companion object {
        const val MAX_DROPS = 4
        const val MAX_CRACKLES = 6
        const val DROP_CHANCE = 5f / QS_RATE
        const val BURST_RATE = 16f
        const val CALM_RATE = 2.5f
        const val BURST_CHANCE = 0.25f / QS_RATE
        const val MICRO_CHANCE = 14f / QS_RATE
    }
}

// ---------------------------------------------------------------------------
// The pill
// ---------------------------------------------------------------------------

/**
 * A small pill that cycles Off → Rain → Fireplace → Off. The first tap of a visit starts the last sound
 * chosen (it never starts by itself). Stops when it leaves the screen or the app is put away.
 */
@Composable
fun QuietSoundsControl(palette: ThemePalette, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val calmMotion = LocalRoomEffects.current.calmMotion
    val player = remember { QuietSoundPlayer() }
    var playing by remember { mutableStateOf(QuietSound.OFF) }
    var remembered by remember { mutableStateOf(QuietSound.RAIN) }
    var tappedThisVisit by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val saved = withContext(Dispatchers.IO) { QuietSoundPrefs.load(context) }
        if (!tappedThisVisit) remembered = saved
    }
    DisposableEffect(player) {
        onDispose { player.play(QuietSound.OFF, quick = true) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.play(QuietSound.OFF, quick = true)
                playing = QuietSound.OFF
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val active = playing != QuietSound.OFF
    val shape = RoundedCornerShape(50)
    val label = when (playing) {
        QuietSound.OFF -> "Quiet sounds"
        QuietSound.RAIN -> "Rain"
        QuietSound.FIREPLACE -> "Fireplace"
    }
    val icon = when (playing) {
        QuietSound.OFF -> Icons.Rounded.Spa
        QuietSound.RAIN -> Icons.Rounded.Umbrella
        QuietSound.FIREPLACE -> Icons.Rounded.LocalFireDepartment
    }
    val sizing = if (calmMotion) {
        Modifier
    } else {
        Modifier.animateContentSize(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
    }
    Row(
        modifier
            .then(sizing)
            .clip(shape)
            .background(if (active) palette.accentGold.copy(alpha = 0.10f) else Color.Transparent)
            .border(1.dp, palette.accentGold.copy(alpha = if (active) 0.75f else 0.5f), shape)
            .clickable(onClickLabel = "Change quiet sound", role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val next = when (playing) {
                    QuietSound.OFF -> if (tappedThisVisit) QuietSound.RAIN else remembered
                    QuietSound.RAIN -> QuietSound.FIREPLACE
                    QuietSound.FIREPLACE -> QuietSound.OFF
                }
                tappedThisVisit = true
                playing = next
                player.play(next, quick = false)
                if (next != QuietSound.OFF) {
                    remembered = next
                    val app = context.applicationContext
                    scope.launch(Dispatchers.IO) { QuietSoundPrefs.save(app, next) }
                }
            }
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) palette.accentGold else palette.accentGold.copy(alpha = 0.8f),
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            color = if (active) palette.accentGold else palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontSize = 13.sp,
            maxLines = 1
        )
    }
}
