package com.pageswipe.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * "Late-night lo-fi jazz café" background loop, synthesised on the device (no bundled audio file).
 *
 * Port of working/audio/compose_jazz.py (phone-balanced mix). Verified numerically against
 * working/audio/kotlin_port_reference.py, which mirrors this file stage by stage.
 *
 * Music: 16 bars, 72 BPM, swung eighths (0.62), Eb major, extended jazz harmony.
 * Rhodes (FM), walking upright bass (additive), vibes phrases, brushed drums + ride,
 * vinyl crackle + very low hiss, Freeverb room, bus compression, tape saturation, wow/flutter.
 * Output: 1 280 000 stereo frames (53.333 s), seamless when looped.
 */
object JazzCafeSynth {
    const val SAMPLE_RATE: Int = 24000
    const val CHANNELS: Int = 2

    private const val SR: Int = SAMPLE_RATE
    private const val SRD: Double = 24000.0
    private const val BEAT: Int = 20000                    // 72 BPM -> exactly 20 000 samples per beat
    private const val BARS: Int = 16
    private const val L: Int = BEAT * 4 * BARS             // 1 280 000 frames
    private const val TAIL: Int = 6 * SR                   // render tail, folded onto the loop start
    private const val SWING: Double = 0.62
    private const val SPB: Double = 60.0 / 72.0            // seconds per beat
    private const val LSEC: Double = L / 24000.0
    private const val WARM: Int = SR                       // warm-up for seamless (circular) IIR filtering
    private const val REV_WARM: Int = 4 * SR
    private const val WORK_N: Int = 5 * SR                 // longest single note (vibes) is 112 400 samples
    private const val SEED: Long = 20261202L
    private const val CUT: Double = 11.5                   // ln(1e5): stop a decaying partial at -100 dB

    // splitmix64 constants (0x9E3779B97F4A7C15, 0xBF58476D1CE4E5B9, 0x94D049BB133111EB as signed Long)
    private const val GOLD: Long = -7046029254386353131L
    private const val MIX1: Long = -4658895280553007687L
    private const val MIX2: Long = -7723592293110705685L
    private const val TWO_M53: Double = 1.0 / 9007199254740992.0
    private const val SQRT3: Double = 1.7320508075688772

    // filter kinds
    private const val LP: Int = 0
    private const val HP: Int = 1
    private const val PEAK: Int = 2
    private const val LSH: Int = 3
    private const val HSH: Int = 4
    private const val Q_BW: Double = 0.7071067811865476

    // reverb (Freeverb, tunings scaled from 44.1 kHz to 24 kHz)
    private val COMB_L: IntArray = intArrayOf(607, 647, 695, 738, 774, 811, 847, 880)
    private val AP_L: IntArray = intArrayOf(303, 240, 186, 122)
    private const val SPREAD: Int = 13
    private const val COMB_FB: Double = 0.87
    private const val COMB_DAMP: Double = 0.35
    private const val AP_FB: Double = 0.5
    private const val PREDELAY: Int = 432
    private const val REV_NORM: Double = 0.0486813478      // 1/sqrt(IR energy), computed by the reference
    private const val WET_GAIN: Double = 0.42169650342858224 // -7.5 dB

    private const val LIM_H: Int = 96                      // limiter window = 2*96+1 samples (8 ms)
    private const val WOW_D0: Double = 64.0

    // ------------------------------------------------------------------ lookup tables
    private const val SIN_N: Int = 4096
    private val SIN_TAB: DoubleArray = DoubleArray(SIN_N + 1) { i -> sin(2.0 * PI * i.toDouble() / SIN_N.toDouble()) }
    private const val TANH_N: Int = 8192
    private const val TANH_X: Double = 8.0
    private val TANH_TAB: DoubleArray = DoubleArray(TANH_N + 1) { i ->
        tanh(-TANH_X + 2.0 * TANH_X * i.toDouble() / TANH_N.toDouble())
    }

    // ------------------------------------------------------------------ music data
    // chord segments: start beat, length in beats, Rhodes rootless voicing (MIDI)
    private val SEG_START: IntArray = intArrayOf(0, 4, 8, 12, 14, 16, 18, 20, 24, 26, 28, 30, 32, 36, 38, 40, 42, 44, 48, 50, 52, 54, 56, 58, 60, 62)
    private val SEG_LEN: IntArray = intArrayOf(4, 4, 4, 2, 2, 2, 2, 4, 2, 2, 2, 2, 4, 2, 2, 2, 2, 4, 2, 2, 2, 2, 2, 2, 2, 2)
    private val SEG_V: Array<IntArray> = arrayOf(
        intArrayOf(50, 53, 55, 58),   // 1  Ebmaj9
        intArrayOf(51, 55, 58, 62),   // 2  Cm9
        intArrayOf(51, 55, 56, 60),   // 3  Fm9
        intArrayOf(50, 55, 56, 60),   // 4  Bb13
        intArrayOf(50, 55, 56, 59),   //    Bb7b9
        intArrayOf(53, 57, 58, 62),   // 5  Gm9
        intArrayOf(52, 57, 58, 63),   //    C7#9
        intArrayOf(51, 56, 58, 60),   // 6  Fm11
        intArrayOf(51, 55, 56, 60),   // 7  Bb13sus
        intArrayOf(50, 55, 56, 60),   //    Bb13
        intArrayOf(50, 53, 55, 58),   // 8  Ebmaj9
        intArrayOf(52, 57, 58, 61),   //    C7b9
        intArrayOf(55, 58, 60, 63),   // 9  Abmaj9
        intArrayOf(54, 58, 59, 63),   // 10 Abm9
        intArrayOf(53, 58, 59, 63),   //    Db13
        intArrayOf(53, 57, 58, 62),   // 11 Gm9
        intArrayOf(52, 56, 58, 63),   //    Gb13
        intArrayOf(51, 56, 58, 60),   // 12 Fm11
        intArrayOf(53, 57, 58, 62),   // 13 Gm9
        intArrayOf(52, 57, 58, 61),   //    C7b9
        intArrayOf(51, 55, 56, 60),   // 14 Fm9
        intArrayOf(50, 55, 56, 60),   //    Bb13
        intArrayOf(50, 53, 55, 58),   // 15 Ebmaj9
        intArrayOf(51, 55, 58, 62),   //    Cm9
        intArrayOf(51, 55, 56, 60),   // 16 Fm9
        intArrayOf(50, 54, 56, 61)    //    E13
    )

    // walking bass, one note per beat (leaps in bars 11 and 14 smoothed)
    private val BASS: IntArray = intArrayOf(
        39, 43, 46, 47, 48, 46, 43, 40, 41, 39, 36, 35, 34, 35, 34, 32,
        31, 35, 36, 40, 41, 39, 36, 35, 34, 33, 34, 38, 39, 37, 36, 34,
        32, 36, 39, 43, 44, 39, 37, 38, 43, 41, 42, 43, 41, 39, 36, 32,
        31, 34, 36, 40, 41, 45, 46, 41, 39, 35, 36, 39, 41, 39, 40, 41
    )

    // Rhodes comping: bar, pos (straight-eighth grid), dur (beats), velocity, anticipate (1 = next chord)
    private val COMP: Array<DoubleArray> = arrayOf(
        doubleArrayOf(1.0, 0.0, 1.4, 0.62, 0.0), doubleArrayOf(1.0, 1.5, 2.3, 0.50, 0.0),
        doubleArrayOf(2.0, 0.0, 0.9, 0.55, 0.0), doubleArrayOf(2.0, 2.5, 0.9, 0.48, 0.0), doubleArrayOf(2.0, 3.5, 1.9, 0.58, 1.0),
        doubleArrayOf(3.0, 1.5, 0.45, 0.40, 0.0), doubleArrayOf(3.0, 2.5, 1.4, 0.50, 0.0),
        doubleArrayOf(4.0, 0.0, 1.5, 0.55, 0.0), doubleArrayOf(4.0, 2.0, 1.2, 0.60, 0.0), doubleArrayOf(4.0, 3.5, 1.9, 0.56, 1.0),
        doubleArrayOf(5.0, 1.5, 1.8, 0.58, 1.0),
        doubleArrayOf(6.0, 0.0, 2.2, 0.55, 0.0), doubleArrayOf(6.0, 2.5, 0.4, 0.36, 0.0), doubleArrayOf(6.0, 3.0, 0.9, 0.45, 0.0),
        doubleArrayOf(7.0, 0.0, 1.8, 0.50, 0.0), doubleArrayOf(7.0, 2.0, 1.2, 0.56, 0.0), doubleArrayOf(7.0, 3.5, 1.9, 0.60, 1.0),
        doubleArrayOf(8.0, 1.0, 0.45, 0.36, 0.0), doubleArrayOf(8.0, 2.0, 0.9, 0.60, 0.0), doubleArrayOf(8.0, 3.5, 2.8, 0.55, 1.0),
        doubleArrayOf(9.0, 2.0, 0.4, 0.38, 0.0), doubleArrayOf(9.0, 2.5, 1.3, 0.50, 0.0),
        doubleArrayOf(10.0, 0.0, 1.5, 0.55, 0.0), doubleArrayOf(10.0, 2.0, 1.2, 0.52, 0.0), doubleArrayOf(10.0, 3.5, 1.9, 0.56, 1.0),
        doubleArrayOf(11.0, 1.0, 0.45, 0.40, 0.0), doubleArrayOf(11.0, 1.5, 1.8, 0.58, 1.0),
        doubleArrayOf(12.0, 0.0, 1.2, 0.55, 0.0), doubleArrayOf(12.0, 1.5, 1.8, 0.46, 0.0), doubleArrayOf(12.0, 3.5, 1.9, 0.52, 1.0),
        doubleArrayOf(13.0, 1.0, 0.4, 0.34, 0.0), doubleArrayOf(13.0, 2.0, 1.0, 0.60, 0.0), doubleArrayOf(13.0, 3.0, 0.4, 0.40, 0.0),
        doubleArrayOf(14.0, 0.0, 1.3, 0.55, 0.0), doubleArrayOf(14.0, 1.5, 1.8, 0.55, 1.0), doubleArrayOf(14.0, 3.5, 1.9, 0.58, 1.0),
        doubleArrayOf(15.0, 1.0, 0.45, 0.40, 0.0), doubleArrayOf(15.0, 2.0, 1.5, 0.55, 0.0),
        doubleArrayOf(16.0, 0.0, 1.2, 0.55, 0.0), doubleArrayOf(16.0, 1.5, 2.3, 0.60, 1.0)
    )

    // vibes melody: bar, pos, dur (beats), MIDI note, velocity
    private val MEL: Array<DoubleArray> = arrayOf(
        doubleArrayOf(2.0, 1.5, 0.45, 70.0, 0.50), doubleArrayOf(2.0, 2.0, 0.45, 72.0, 0.55),
        doubleArrayOf(2.0, 2.5, 0.9, 75.0, 0.60), doubleArrayOf(2.0, 3.5, 1.6, 74.0, 0.55),
        doubleArrayOf(7.0, 2.5, 0.45, 77.0, 0.50), doubleArrayOf(7.0, 3.0, 0.45, 75.0, 0.50), doubleArrayOf(7.0, 3.5, 0.45, 72.0, 0.50),
        doubleArrayOf(8.0, 0.0, 0.9, 70.0, 0.55), doubleArrayOf(8.0, 1.0, 1.0, 74.0, 0.55), doubleArrayOf(8.0, 2.5, 0.45, 73.0, 0.50),
        doubleArrayOf(8.0, 3.0, 0.45, 70.0, 0.45), doubleArrayOf(8.0, 3.5, 2.0, 72.0, 0.55),
        doubleArrayOf(11.0, 0.5, 0.45, 70.0, 0.45), doubleArrayOf(11.0, 1.0, 0.45, 74.0, 0.50),
        doubleArrayOf(11.0, 1.5, 0.45, 77.0, 0.55), doubleArrayOf(11.0, 2.0, 1.0, 75.0, 0.55),
        doubleArrayOf(15.0, 1.5, 0.45, 67.0, 0.45), doubleArrayOf(15.0, 2.0, 0.45, 70.0, 0.50),
        doubleArrayOf(15.0, 2.5, 0.9, 74.0, 0.55), doubleArrayOf(15.0, 3.5, 0.45, 75.0, 0.50),
        doubleArrayOf(16.0, 0.0, 0.9, 72.0, 0.55), doubleArrayOf(16.0, 1.0, 0.45, 68.0, 0.45),
        doubleArrayOf(16.0, 2.0, 0.45, 68.0, 0.50), doubleArrayOf(16.0, 2.5, 0.45, 71.0, 0.50),
        doubleArrayOf(16.0, 3.0, 0.45, 73.0, 0.55), doubleArrayOf(16.0, 3.5, 0.45, 78.0, 0.55),
        doubleArrayOf(1.0, 0.0, 2.5, 79.0, 0.55)
    )

    private val KICK_EXTRA_BARS: IntArray = intArrayOf(4, 7, 10, 12, 14, 16)
    private val RIDE_POS: DoubleArray = doubleArrayOf(0.0, 1.0, 1.5, 2.0, 3.0, 3.5)
    private val RIDE_VEL: DoubleArray = doubleArrayOf(0.55, 0.75, 0.40, 0.55, 0.75, 0.40)
    private const val N_RIDE: Int = 6
    private const val N_TAP: Int = 6
    private const val N_CHICK: Int = 4

    /** One scheduled sound. idx = MIDI note for pitched voices, or sample-variant index for drums. */
    private class Ev(val t: Double, val idx: Int, val vel: Double, val dur: Double, val seed: Long, val gain: Double)

    // ================================================================== public API
    /** Renders the full seamless loop once (interleaved stereo 16-bit PCM, L,R,L,R…). Heavy: call off the main thread. */
    fun render(): ShortArray {
        val st = longArrayOf(SEED)

        // ---------------- events (all humanisation drawn from one deterministic RNG stream)
        val rhEv = ArrayList<Ev>()
        for (row in COMP) {
            val bar = row[0].toInt()
            val pos = row[1]
            val dur = row[2]
            val vel = row[3]
            val ant = row[4] > 0.5
            val absBeat = (bar - 1) * 4.0 + pos + (if (ant) 0.5 else 0.0)
            val voicing = voicingAt(absBeat)
            val t0 = barTime(bar, pos) + 0.008 + clip(rGauss(st) * 0.007, -0.015, 0.015)
            val c = rUni(st)
            val roll = if (c < 0.55) rRange(st, 0.004, 0.011) else 0.0
            val notes = ArrayList<Int>()
            for (m in voicing) notes.add(m)
            if (dur < 0.6) {
                if (rUni(st) < 0.5) notes.removeAt(rIndex(st, notes.size - 1))
            }
            for (i in 0 until notes.size) {
                val top = if (i == notes.size - 1) 0.06 else 0.0
                val v = clip(vel + rGauss(st) * 0.04 + top, 0.15, 0.95)
                val d = dur * SPB * rRange(st, 0.9, 1.0)
                val tj = rGauss(st) * 0.002
                rhEv.add(Ev(t0 + i * roll + tj, notes[i], v, d, rNext(st), 1.0))
            }
        }
        val bassEv = ArrayList<Ev>()
        for (ab in 0 until 64) {
            val m = BASS[ab]
            val acc = if (ab % 4 == 1 || ab % 4 == 3) 0.06 else 0.0
            val vel = clip(0.72 + acc + rGauss(st) * 0.05, 0.4, 0.95)
            val t0 = ab * SPB + clip(rGauss(st) * 0.006, -0.012, 0.012)
            val d = SPB * rRange(st, 0.88, 0.97)
            bassEv.add(Ev(t0, m, vel, d, rNext(st), 1.0))
        }
        for (bar in intArrayOf(4, 8, 12, 16)) {
            val m = BASS[(bar - 1) * 4 + 3]
            bassEv.add(Ev(barTime(bar, 3.5), m, 0.35, 0.12, rNext(st), 0.5))
        }
        val vibEv = ArrayList<Ev>()
        for (row in MEL) {
            val bar = row[0].toInt()
            val t0 = barTime(bar, row[1]) + 0.006 + clip(rGauss(st) * 0.007, -0.014, 0.014)
            val v = clip(row[4] + rGauss(st) * 0.03, 0.2, 0.9)
            vibEv.add(Ev(t0, row[3].toInt(), v, row[2] * SPB, rNext(st), 1.0))
        }
        val tapSeeds = LongArray(N_TAP)
        for (i in 0 until N_TAP) tapSeeds[i] = rNext(st)
        val chickSeeds = LongArray(N_CHICK)
        for (i in 0 until N_CHICK) chickSeeds[i] = rNext(st)
        val kickEv = ArrayList<Ev>()
        val tapEv = ArrayList<Ev>()
        val chickEv = ArrayList<Ev>()
        val rideEv = ArrayList<Ev>()
        for (bar in 1..BARS) {
            val tk = barTime(bar, 0.0) + rGauss(st) * 0.004
            val vk = 0.75 + rGauss(st) * 0.04
            kickEv.add(Ev(tk, 0, vk, 0.0, rNext(st), 1.0))
            if (bar in KICK_EXTRA_BARS) {
                val tk2 = barTime(bar, 2.5) + rGauss(st) * 0.004
                kickEv.add(Ev(tk2, 0, 0.42, 0.0, rNext(st), 1.0))
            }
            for (pos in doubleArrayOf(1.0, 3.0)) {
                val v = 0.7 + rGauss(st) * 0.05
                val t = barTime(bar, pos) + rGauss(st) * 0.004
                tapEv.add(Ev(t, rIndex(st, N_TAP), 0.0, 0.0, 0L, v))
                val tc = barTime(bar, pos) + 0.004 + rGauss(st) * 0.003
                val ci = rIndex(st, N_CHICK)
                val cv = 0.6 + rGauss(st) * 0.05
                chickEv.add(Ev(tc, ci, 0.0, 0.0, 0L, cv))
            }
            for (pos in doubleArrayOf(1.5, 3.5)) {
                if (rUni(st) < 0.3) {
                    val t = barTime(bar, pos) + rGauss(st) * 0.005
                    tapEv.add(Ev(t, rIndex(st, N_TAP), 0.0, 0.0, 0L, 0.22))
                }
            }
            for (k in 0 until RIDE_POS.size) {
                val pos = RIDE_POS[k]
                if (pos == 1.5 || pos == 3.5) {
                    if (rUni(st) < 0.12) continue
                }
                val vv = clip(RIDE_VEL[k] + rGauss(st) * 0.05, 0.2, 0.9)
                val t = barTime(bar, pos) - 0.003 + rGauss(st) * 0.004
                rideEv.add(Ev(t, rIndex(st, N_RIDE), 0.0, 0.0, 0L, vv))
            }
        }
        val swirlSeedA = rNext(st)
        val swirlSeedB = rNext(st)

        // ---------------- buffers (~31 MB peak incl. the 5 MB output and ride samples)
        val track = FloatArray(L + TAIL)
        val dryL = FloatArray(L)
        val dryR = FloatArray(L)
        val send = FloatArray(L)
        val work = DoubleArray(WORK_N)
        val work2 = DoubleArray(WORK_N)

        // ---------------- Rhodes: FM tines, chorus + slow auto-pan
        for (ev in rhEv) {
            val n = rhodesNote(ev.idx, ev.vel, ev.dur, ev.seed, work)
            addToTrack(track, ev.t, work, n, 1.0)
        }
        fold(track)
        circFilter(track, arrayOf(rbj(LP, 8000.0, 0.0, Q_BW), rbj(PEAK, 2500.0, 5.0, 0.6)))
        scaleStem(track, true, -21.5)
        val kRh = 0.97 / 1.35 * sqrt(0.5)
        for (n in 0 until L) {
            val d1 = (0.009 + 0.0016 * lfo(48, n, 0.0)) * SRD
            val d2 = (0.011 + 0.0016 * lfo(48, n, 0.5)) * SRD
            val tr = lfo(32, n, 0.0)
            val x = track[n].toDouble()
            val wl = x + 0.35 * readFrac(track, n - d1)
            val wr = x + 0.35 * readFrac(track, n - d2)
            dryL[n] += (wl * (1.0 - 0.18 * (0.5 + 0.5 * tr)) * kRh).toFloat()
            dryR[n] += (wr * (1.0 - 0.18 * (0.5 - 0.5 * tr)) * kRh).toFloat()
            send[n] += (0.38 * x).toFloat()
        }

        // ---------------- Upright bass
        track.fill(0f)
        for (ev in bassEv) {
            val n = bassNote(ev.idx, ev.vel, ev.dur, ev.seed, work, work2)
            addToTrack(track, ev.t, work, n, ev.gain)
        }
        fold(track)
        circFilter(track, arrayOf(rbj(HP, 40.0, 0.0, Q_BW), rbj(LP, 2600.0, 0.0, Q_BW)))
        var bPk = 1e-12
        for (n in 0 until L) bPk = max(bPk, abs(track[n].toDouble()))
        for (n in 0 until L) track[n] = (ftanh(2.2 * track[n] / bPk) / 2.2).toFloat()
        circFilter(track, arrayOf(rbj(PEAK, 900.0, 4.0, 0.9), rbj(LSH, 90.0, -3.0, Q_BW)))
        scaleStem(track, true, -23.0)
        mixStem(track, dryL, dryR, send, 0.0, 0.06)

        // ---------------- Vibes
        track.fill(0f)
        for (ev in vibEv) {
            val n = vibeNote(ev.idx, ev.vel, ev.dur, ev.seed, work)
            addToTrack(track, ev.t, work, n, 1.0)
        }
        fold(track)
        circFilter(track, arrayOf(rbj(LP, 8000.0, 0.0, Q_BW), rbj(PEAK, 2500.0, 4.0, 0.6)))
        scaleStem(track, true, -28.0)
        mixStem(track, dryL, dryR, send, -0.38, 0.55)

        // ---------------- Felt kick
        track.fill(0f)
        for (ev in kickEv) {
            val n = kickSample(ev.vel, ev.seed, work)
            addToTrack(track, ev.t, work, n, 1.0)
        }
        fold(track)
        circFilter(track, arrayOf(rbj(LP, 1800.0, 0.0, Q_BW)))
        scaleStem(track, false, -17.5)
        mixStem(track, dryL, dryR, send, 0.0, 0.04)

        // ---------------- Ride cymbal
        track.fill(0f)
        val rides = Array(N_RIDE) { i -> rideVariant((100 + i).toLong()) }
        for (ev in rideEv) addFloatToTrack(track, ev.t, rides[ev.idx], ev.gain)
        fold(track)
        circFilter(track, arrayOf(rbj(PEAK, 3000.0, 3.0, 0.7)))
        scaleStem(track, false, -18.5)
        mixStem(track, dryL, dryR, send, 0.32, 0.32)

        // ---------------- Brush taps on 2 & 4
        track.fill(0f)
        val taps = Array(N_TAP) { i -> tapVariant(tapSeeds[i]) }
        for (ev in tapEv) addFloatToTrack(track, ev.t, taps[ev.idx], ev.gain)
        fold(track)
        scaleStem(track, false, -20.0)
        mixStem(track, dryL, dryR, send, -0.08, 0.35)

        // ---------------- Hi-hat foot "chick"
        track.fill(0f)
        val chicks = Array(N_CHICK) { i -> chickVariant(chickSeeds[i]) }
        for (ev in chickEv) addFloatToTrack(track, ev.t, chicks[ev.idx], ev.gain)
        fold(track)
        scaleStem(track, false, -30.0)
        mixStem(track, dryL, dryR, send, 0.22, 0.0)

        // ---------------- Brush swirl: two noise bands with per-beat circular swells
        track.fill(0f)
        val cA = bp(350.0, 1500.0)
        val zA = DoubleArray(4)
        for (j in L - WARM until L) biquadTick(cA, zA, white(swirlSeedA, j))
        for (j in 0 until L) {
            val phi = (j % BEAT).toDouble() / BEAT.toDouble()
            val s = fsin(phi * 0.5)
            track[j] = (biquadTick(cA, zA, white(swirlSeedA, j)) * (0.25 + 0.75 * s * s)).toFloat()
        }
        val cB = bp(1500.0, 3800.0)
        val zB = DoubleArray(4)
        for (j in L - WARM until L) biquadTick(cB, zB, white(swirlSeedB, j))
        for (j in 0 until L) {
            val phi = (j % BEAT).toDouble() / BEAT.toDouble()
            val s = fsin((phi + 0.35) * 0.5)
            val nb = biquadTick(cB, zB, white(swirlSeedB, j)) * (0.25 + 0.75 * s * s)
            val bphi = (j % (4 * BEAT)).toDouble() / (4 * BEAT).toDouble()
            track[j] = ((track[j] + 0.6 * nb) * (0.85 + 0.15 * fsin(bphi))).toFloat()
        }
        circFilter(track, arrayOf(rbj(LP, 4500.0, 0.0, Q_BW)))
        scaleStem(track, true, -44.0)
        mixStem(track, dryL, dryR, send, -0.05, 0.3)

        // ---------------- Room reverb on the send bus
        reverbInto(send, dryL, dryR)

        // ---------------- Master: HP 35 -> level -> glue comp -> tape tanh -> wow/flutter -> EQ -> DC
        val hp35 = arrayOf(rbj(HP, 35.0, 0.0, Q_BW))
        circFilter(dryL, hp35)
        circFilter(dryR, hp35)
        val g20 = 10.0.pow((-20.0 - rmsDbStereo(dryL, dryR, 1.0, null)) / 20.0)
        for (n in 0 until L) {
            dryL[n] = (dryL[n] * g20).toFloat()
            dryR[n] = (dryR[n] * g20).toFloat()
        }
        compress(dryL, dryR, -21.5, 2.0)
        for (n in 0 until L) {
            dryL[n] = (ftanh(1.6 * dryL[n]) / 1.6).toFloat()
            dryR[n] = (ftanh(1.6 * dryR[n]) / 1.6).toFloat()
        }
        wowFlutter(dryL, dryR)
        val q4a = 0.5411961001461970
        val q4b = 1.3065629648763766
        val master = arrayOf(
            rbj(LP, 10000.0, 0.0, q4a), rbj(LP, 10000.0, 0.0, q4b), rbj(LSH, 100.0, -3.5, Q_BW),
            rbj(PEAK, 400.0, -4.0, 0.8), rbj(HSH, 1500.0, 6.0, Q_BW)
        )
        circFilter(dryL, master)
        circFilter(dryR, master)
        removeDc(dryL)
        removeDc(dryR)

        // ---------------- Loudness: RMS -16 dBFS, gentle look-around limiter at -1.6 dBFS
        val ceil = 10.0.pow(-1.6 / 20.0)
        var gain = 1.0
        for (iter in 0 until 6) {
            limiterGains(dryL, dryR, gain, ceil, track, send)
            val r = rmsDbStereo(dryL, dryR, gain, send)
            gain *= 10.0.pow((-16.0 - r) / 20.0)
        }
        limiterGains(dryL, dryR, gain, ceil, track, send)
        for (n in 0 until L) {
            dryL[n] = (dryL[n] * gain * send[n]).toFloat()
            dryR[n] = (dryR[n] * gain * send[n]).toFloat()
        }
        val musicRms = rmsDbStereo(dryL, dryR, 1.0, null)

        // ---------------- Texture: sparse vinyl crackle + barely-audible tape hiss (-46 dB)
        track.fill(0f)
        val clickC = bp(900.0, 5500.0)
        val popC = bp(250.0, 1800.0)
        val ker = DoubleArray(1200)
        for (c in 0 until 160) {
            val pos = rIndex(st, L)
            val klen = 3 + rIndex(st, 7)
            ker.fill(0.0)
            for (j in 0 until klen) ker[j] = rGauss(st) * exp(-j / 2.0)
            val amp = -ln(1.0 - rUni(st))
            val sgn = if (rUni(st) < 0.5) -1.0 else 1.0
            val z = DoubleArray(4)
            for (j in 0 until 720) {
                val y = biquadTick(clickC, z, ker[j])
                val idx = (pos + j) % L
                track[idx] += (y * (amp * sgn)).toFloat()
            }
        }
        for (c in 0 until 11) {
            val pos = rIndex(st, L)
            val klen = 30 + rIndex(st, 40)
            ker.fill(0.0)
            for (j in 0 until klen) ker[j] = rGauss(st) * exp(-j / 12.0)
            val amp = rRange(st, 1.5, 3.0)
            val z = DoubleArray(4)
            for (j in 0 until 1200) {
                val y = biquadTick(popC, z, ker[j])
                val idx = (pos + j) % L
                track[idx] += (y * amp).toFloat()
            }
        }
        var cPk = 1e-12
        for (n in 0 until L) cPk = max(cPk, abs(track[n].toDouble()))
        val cScale = 10.0.pow(-38.0 / 20.0) / cPk
        for (n in 0 until L) track[n] = (track[n] * cScale).toFloat()
        val hissSeedL = rNext(st)
        val hissSeedR = rNext(st)
        val dithSeed1 = rNext(st)
        val dithSeed2 = rNext(st)
        val ssL = hissPass(hissSeedL, null, 0.0, track, 0.0)
        val ssR = hissPass(hissSeedR, null, 0.0, track, 0.0)
        val hissRms = 10.0 * log10((ssL + ssR) / (2.0 * L) + 1e-20)
        val hg = 10.0.pow((musicRms - 46.0 - hissRms) / 20.0)
        hissPass(hissSeedL, dryL, hg, track, 0.9)
        hissPass(hissSeedR, dryR, hg, track, 0.8)

        // ---------------- final safety limiter (-1.7 dBFS), DC, TPDF dither, interleave
        val any = limiterGains(dryL, dryR, 1.0, 10.0.pow(-1.7 / 20.0), track, send)
        if (any) {
            for (n in 0 until L) {
                dryL[n] = (dryL[n] * send[n]).toFloat()
                dryR[n] = (dryR[n] * send[n]).toFloat()
            }
        }
        removeDc(dryL)
        removeDc(dryR)
        val out = ShortArray(2 * L)
        for (n in 0 until L) {
            for (ch in 0 until 2) {
                val x: Double = if (ch == 0) dryL[n].toDouble() else dryR[n].toDouble()
                val ii = 2 * n + ch
                val dth = noiseU(dithSeed1, ii) + noiseU(dithSeed2, ii) - 1.0
                var v = floor(x * 32767.0 + dth + 0.5)
                if (v > 32767.0) v = 32767.0
                if (v < -32767.0) v = -32767.0
                out[ii] = v.toInt().toShort()
            }
        }
        return out
    }

    // ================================================================== RNG (splitmix64)
    private fun mix64(z0: Long): Long {
        var z = z0
        z = (z xor (z ushr 30)) * MIX1
        z = (z xor (z ushr 27)) * MIX2
        return z xor (z ushr 31)
    }

    private fun rNext(st: LongArray): Long {
        st[0] = st[0] + GOLD
        return mix64(st[0])
    }

    private fun toUnit(z: Long): Double = (z ushr 11).toDouble() * TWO_M53

    private fun rUni(st: LongArray): Double = toUnit(rNext(st))

    private fun rRange(st: LongArray, a: Double, b: Double): Double = a + (b - a) * rUni(st)

    private fun rIndex(st: LongArray, n: Int): Int = (rUni(st) * n).toInt()

    private fun rGauss(st: LongArray): Double {
        val u1 = 1.0 - rUni(st)
        val u2 = rUni(st)
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    /** Counter-based noise: value depends only on (seed, index) -> random access for circular warm-up. */
    private fun noiseU(seed: Long, i: Int): Double = toUnit(mix64(seed + (i.toLong() + 1L) * GOLD))

    private fun white(seed: Long, i: Int): Double = (noiseU(seed, i) * 2.0 - 1.0) * SQRT3

    // ================================================================== math helpers
    private fun fsin(c: Double): Double {
        var x = c - floor(c)
        if (x >= 1.0) x = 0.0
        val p = x * SIN_N
        var i = p.toInt()
        if (i > SIN_N - 1) i = SIN_N - 1
        val f = p - i
        val a = SIN_TAB[i]
        return a + (SIN_TAB[i + 1] - a) * f
    }

    private fun ftanh(x: Double): Double {
        val p = (x + TANH_X) * (TANH_N.toDouble() / (2.0 * TANH_X))
        if (p <= 0.0) return TANH_TAB[0]
        if (p >= TANH_N.toDouble()) return TANH_TAB[TANH_N]
        var i = p.toInt()
        if (i > TANH_N - 1) i = TANH_N - 1
        val f = p - i
        val a = TANH_TAB[i]
        return a + (TANH_TAB[i + 1] - a) * f
    }

    private fun clip(x: Double, lo: Double, hi: Double): Double = if (x < lo) lo else if (x > hi) hi else x

    private fun wrapIndex(i: Int): Int {
        var r = i % L
        if (r < 0) r += L
        return r
    }

    private fun mtof(m: Int): Double = 440.0 * 2.0.pow((m - 69) / 12.0)

    private fun swung(p: Double): Double {
        val b = floor(p)
        val f = p - b
        return if (f <= 0.5) b + f * 2.0 * SWING else b + SWING + (f - 0.5) * 2.0 * (1.0 - SWING)
    }

    private fun barTime(bar: Int, pos: Double): Double = ((bar - 1) * 4.0 + swung(pos)) * SPB

    private fun voicingAt(absBeat: Double): IntArray {
        var ab = absBeat % 64.0
        if (ab < 0.0) ab += 64.0
        for (k in SEG_START.indices) {
            val s = SEG_START[k].toDouble()
            if (ab >= s && ab < s + SEG_LEN[k].toDouble()) return SEG_V[k]
        }
        return SEG_V[0]
    }

    /** Loop-locked LFO: sin(2*pi*(cycles*n/L + phase)); integer cycles per loop -> continuous across the wrap. */
    private fun lfo(cycles: Int, n: Int, phaseCycles: Double): Double =
        fsin(((cycles.toLong() * n.toLong()) % L.toLong()).toDouble() / L.toDouble() + phaseCycles)

    /** Circular linear-interpolated read at fractional position. */
    private fun readFrac(buf: FloatArray, pos: Double): Double {
        val i0 = floor(pos).toInt()
        val fr = pos - i0
        val a = buf[wrapIndex(i0)].toDouble()
        val b = buf[wrapIndex(i0 + 1)].toDouble()
        return a * (1.0 - fr) + b * fr
    }

    // ================================================================== filters (RBJ biquads, DF2T)
    /** Returns {b0, b1, b2, a1, a2} normalised by a0. */
    private fun rbj(kind: Int, f0: Double, gainDb: Double, q: Double): DoubleArray {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * f0 / SRD
        val cw = cos(w0)
        val sw = sin(w0)
        val al = sw / (2.0 * q)
        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double
        when (kind) {
            LP -> {
                b0 = (1.0 - cw) / 2.0; b1 = 1.0 - cw; b2 = (1.0 - cw) / 2.0
                a0 = 1.0 + al; a1 = -2.0 * cw; a2 = 1.0 - al
            }
            HP -> {
                b0 = (1.0 + cw) / 2.0; b1 = -(1.0 + cw); b2 = (1.0 + cw) / 2.0
                a0 = 1.0 + al; a1 = -2.0 * cw; a2 = 1.0 - al
            }
            PEAK -> {
                b0 = 1.0 + al * a; b1 = -2.0 * cw; b2 = 1.0 - al * a
                a0 = 1.0 + al / a; a1 = -2.0 * cw; a2 = 1.0 - al / a
            }
            LSH -> {
                val sA = 2.0 * sqrt(a) * al
                b0 = a * ((a + 1.0) - (a - 1.0) * cw + sA)
                b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cw)
                b2 = a * ((a + 1.0) - (a - 1.0) * cw - sA)
                a0 = (a + 1.0) + (a - 1.0) * cw + sA
                a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cw)
                a2 = (a + 1.0) + (a - 1.0) * cw - sA
            }
            else -> {
                val sA = 2.0 * sqrt(a) * al
                b0 = a * ((a + 1.0) + (a - 1.0) * cw + sA)
                b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cw)
                b2 = a * ((a + 1.0) + (a - 1.0) * cw - sA)
                a0 = (a + 1.0) - (a - 1.0) * cw + sA
                a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cw)
                a2 = (a + 1.0) - (a - 1.0) * cw - sA
            }
        }
        return doubleArrayOf(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun bp(lo: Double, hi: Double): Array<DoubleArray> =
        arrayOf(rbj(HP, lo, 0.0, Q_BW), rbj(LP, hi, 0.0, Q_BW))

    /** One sample through a cascade of DF2T biquads; z holds 2 state values per section. */
    private fun biquadTick(c: Array<DoubleArray>, z: DoubleArray, x: Double): Double {
        var y = x
        for (s in c.indices) {
            val k = c[s]
            val o = k[0] * y + z[2 * s]
            z[2 * s] = k[1] * y - k[3] * o + z[2 * s + 1]
            z[2 * s + 1] = k[2] * y - k[4] * o
            y = o
        }
        return y
    }

    /** Seamless filtering of the loop buf[0 until L]: warm the state on the loop's last second, then filter in place. */
    private fun circFilter(buf: FloatArray, c: Array<DoubleArray>) {
        val z = DoubleArray(c.size * 2)
        for (j in L - WARM until L) biquadTick(c, z, buf[j].toDouble())
        for (j in 0 until L) buf[j] = biquadTick(c, z, buf[j].toDouble()).toFloat()
    }

    private fun filterInPlace(x: DoubleArray, n: Int, c: Array<DoubleArray>) {
        val z = DoubleArray(c.size * 2)
        for (i in 0 until n) x[i] = biquadTick(c, z, x[i])
    }

    // ================================================================== track helpers
    private fun addToTrack(track: FloatArray, tSec: Double, sig: DoubleArray, n: Int, gain: Double) {
        val s = wrapIndex(floor(tSec * SRD + 0.5).toInt())
        val cnt = min(n, L + TAIL - s)
        for (j in 0 until cnt) track[s + j] += (sig[j] * gain).toFloat()
    }

    private fun addFloatToTrack(track: FloatArray, tSec: Double, sig: FloatArray, gain: Double) {
        val s = wrapIndex(floor(tSec * SRD + 0.5).toInt())
        val cnt = min(sig.size, L + TAIL - s)
        for (j in 0 until cnt) track[s + j] += (sig[j] * gain).toFloat()
    }

    /** Circular overlap-add: everything that rang past the loop end is added onto the start. */
    private fun fold(track: FloatArray) {
        for (j in 0 until TAIL) {
            track[j] += track[L + j]
            track[L + j] = 0f
        }
    }

    private fun scaleStem(track: FloatArray, byRms: Boolean, targetDb: Double) {
        var ss = 0.0
        var pk = 1e-12
        for (n in 0 until L) {
            val v = track[n].toDouble()
            ss += v * v
            pk = max(pk, abs(v))
        }
        val level: Double = if (byRms) 10.0 * log10(ss / L + 1e-20) else 20.0 * log10(pk)
        val g = 10.0.pow((targetDb - level) / 20.0)
        for (n in 0 until L) track[n] = (track[n] * g).toFloat()
    }

    private fun mixStem(track: FloatArray, dryL: FloatArray, dryR: FloatArray, send: FloatArray, pan: Double, sendAmt: Double) {
        val a = (pan + 1.0) * PI / 4.0
        val gl = cos(a)
        val gr = sin(a)
        for (n in 0 until L) {
            val x = track[n].toDouble()
            dryL[n] += (x * gl).toFloat()
            dryR[n] += (x * gr).toFloat()
            send[n] += (x * sendAmt).toFloat()
        }
    }

    private fun rmsDbStereo(l: FloatArray, r: FloatArray, gain: Double, gs: FloatArray?): Double {
        var ss = 0.0
        for (n in 0 until L) {
            val g = if (gs == null) gain else gain * gs[n]
            val a = l[n] * g
            val b = r[n] * g
            ss += a * a + b * b
        }
        return 10.0 * log10(ss / (2.0 * L) + 1e-20)
    }

    private fun removeDc(x: FloatArray) {
        var s = 0.0
        for (n in 0 until L) s += x[n]
        val m = s / L
        for (n in 0 until L) x[n] = (x[n] - m).toFloat()
    }

    // ================================================================== instruments
    /** FM Rhodes: 1:1 modulator for the body + fast-decaying 14:1 modulator for the tine "ping". */
    private fun rhodesNote(midi: Int, vel: Double, dur: Double, seed: Long, out: DoubleArray): Int {
        val st = longArrayOf(seed)
        val f = mtof(midi) * 2.0.pow(rGauss(st) * 2.0 / 1200.0)
        val n = min(((dur + 1.0) * SRD).toInt(), out.size)
        val tau = 1.7 * (220.0 / f).pow(0.45)
        val rA = exp(-1.0 / (tau * SRD))
        val rB = exp(-1.0 / (0.2 * SRD))
        val rAt = exp(-1.0 / ((0.0012 + 0.002 * (1.0 - vel)) * SRD))
        val relK = exp(dur / 0.11)
        val rR = exp(-1.0 / (0.11 * SRD))
        val rI1 = exp(-1.0 / (0.35 * SRD))
        val rI2 = exp(-1.0 / (0.013 * SRD))
        var eA = 1.0
        var eB = 1.0
        var eAt = 1.0
        var eR = 1.0
        var eI1 = 1.0
        var eI2 = 1.0
        val i1a = 0.45 + 1.5 * vel
        val i2a = 0.3 + 1.3 * vel
        val inv2pi = 1.0 / (2.0 * PI)
        val norm = 1.0 / tanh(1.4)
        val outG = 0.3 + 0.7 * vel
        for (i in 0 until n) {
            val t = i / SRD
            val ph = f * t
            val s1 = fsin(ph)
            val body = fsin(ph + i1a * (0.3 + 0.7 * eI1) * s1 * inv2pi)
            val tine = fsin(ph + i2a * eI2 * fsin(14.0 * ph) * inv2pi)
            val env = (0.72 * eA + 0.28 * eB) * (1.0 - eAt) * min(1.0, relK * eR)
            out[i] = ftanh(1.4 * ((0.62 * body + 0.38 * tine) * env)) * norm * outG
            eA *= rA; eB *= rB; eAt *= rAt; eR *= rR; eI1 *= rI1; eI2 *= rI2
        }
        return n
    }

    /** Additive plucked upright bass with finger noise ("wood") for small speakers. */
    private fun bassNote(midi: Int, vel: Double, dur: Double, seed: Long, out: DoubleArray, phase: DoubleArray): Int {
        val st = longArrayOf(seed)
        val f0 = mtof(midi) * 2.0.pow(rGauss(st) * 3.0 / 1200.0)
        val n = min(((dur + 0.45) * SRD).toInt(), out.size)
        val rG = exp(-1.0 / (0.04 * SRD))
        var eG = 1.0
        var acc = 0.0
        for (i in 0 until n) {
            acc += f0 * (1.0 + 0.006 * eG)
            phase[i] = acc / SRD
            eG *= rG
            out[i] = 0.0
        }
        val p = 0.13 + rRange(st, -0.02, 0.02)
        val bInh = 0.00015
        for (k in 1 until 40) {
            val kd = k.toDouble()
            val stretch = kd * sqrt(1.0 + bInh * kd * kd)
            if (stretch * f0 > 4200.0) break
            val a = abs(sin(PI * kd * p)) / kd.pow(0.95) * vel.pow(0.08 * (kd - 1.0))
            val tau = 1.5 / (1.0 + 0.33 * (kd - 1.0).pow(1.15))
            val ph0 = rUni(st)
            val nk = min(n, (tau * SRD * CUT).toInt())
            val r = exp(-1.0 / (tau * SRD))
            var e = 1.0
            for (i in 0 until nk) {
                out[i] += a * fsin(stretch * phase[i] + ph0) * e
                e *= r
            }
        }
        val thumpSeed = rNext(st)
        val fingerSeed = rNext(st)
        val cT = arrayOf(rbj(LP, 220.0, 0.0, Q_BW))
        val zT = DoubleArray(2)
        val cF = bp(650.0, 1500.0)
        val zF = DoubleArray(4)
        val rT = exp(-1.0 / (0.018 * SRD))
        val rF = exp(-1.0 / (0.015 * SRD))
        val rAt = exp(-1.0 / (0.003 * SRD))
        val relK = exp(dur / 0.06)
        val rR = exp(-1.0 / (0.06 * SRD))
        var eT = 1.0
        var eF = 1.0
        var eAt = 1.0
        var eR = 1.0
        val g = 0.45 + 0.55 * vel
        for (i in 0 until n) {
            val th = biquadTick(cT, zT, white(thumpSeed, i)) * eT * 0.4
            val fi = biquadTick(cF, zF, white(fingerSeed, i)) * eF * 0.35 * vel
            out[i] = (out[i] + th + fi) * (1.0 - eAt) * min(1.0, relK * eR) * g
            eT *= rT; eF *= rF; eAt *= rAt; eR *= rR
        }
        return n
    }

    private fun vibeNote(midi: Int, vel: Double, dur: Double, seed: Long, out: DoubleArray): Int {
        val st = longArrayOf(seed)
        val f = mtof(midi)
        val n = min(((dur + 2.6) * SRD).toInt(), out.size)
        for (i in 0 until n) out[i] = 0.0
        val ratios = doubleArrayOf(1.0, 3.93, 9.86)
        val amps = doubleArrayOf(1.0, 0.26 * (0.5 + vel), 0.08 * vel)
        val taus = doubleArrayOf(2.4 * (440.0 / f).pow(0.3), 0.42, 0.09)
        for (k in 0 until 3) {
            if (ratios[k] * f > 10500.0) continue
            val ph = rUni(st)
            val fr = ratios[k] * f
            val r = exp(-1.0 / (taus[k] * SRD))
            var e = 1.0
            for (i in 0 until n) {
                out[i] += amps[k] * fsin(fr * (i / SRD) + ph) * e
                e *= r
            }
        }
        val tph = rUni(st)
        val malletSeed = rNext(st)
        val cM = arrayOf(rbj(LP, 2500.0, 0.0, Q_BW))
        val zM = DoubleArray(2)
        val rM = exp(-1.0 / (0.004 * SRD))
        val rAt = exp(-1.0 / (0.0015 * SRD))
        val relK = exp((dur + 0.5) / 0.3)
        val rR = exp(-1.0 / (0.3 * SRD))
        var eM = 1.0
        var eAt = 1.0
        var eR = 1.0
        val g = 0.35 + 0.65 * vel
        for (i in 0 until n) {
            val t = i / SRD
            val trem = 1.0 - 0.24 * (0.5 + 0.5 * fsin(5.3 * t + tph))
            val mallet = biquadTick(cM, zM, white(malletSeed, i)) * eM * 0.12
            out[i] = (out[i] * trem + mallet) * (1.0 - eAt) * min(1.0, relK * eR) * g
            eM *= rM; eAt *= rAt; eR *= rR
        }
        return n
    }

    private fun kickSample(vel: Double, seed: Long, out: DoubleArray): Int {
        val st = longArrayOf(seed)
        val n = (0.55 * SRD).toInt()
        val feltSeed = rNext(st)
        val cK = arrayOf(rbj(LP, 900.0, 0.0, Q_BW))
        val zK = DoubleArray(2)
        val rP = exp(-1.0 / (0.032 * SRD))
        val rB = exp(-1.0 / (0.2 * SRD))
        val rA = exp(-1.0 / (0.004 * SRD))
        var eP = 1.0
        var eB = 1.0
        var eA = 1.0
        var acc = 0.0
        for (i in 0 until n) {
            acc += 50.0 + 42.0 * eP
            val body = fsin(acc / SRD) * eB * (1.0 - eA)
            val felt = biquadTick(cK, zK, white(feltSeed, i)) * eA * 0.12
            out[i] = (body + felt) * vel
            eP *= rP; eB *= rB; eA *= rA
        }
        return n
    }

    private fun normalisePeak(x: DoubleArray): FloatArray {
        var pk = 1e-12
        for (v in x) pk = max(pk, abs(v))
        val o = FloatArray(x.size)
        for (i in x.indices) o[i] = (x[i] / pk).toFloat()
        return o
    }

    private fun tapVariant(seed: Long): FloatArray {
        val st = longArrayOf(seed)
        val n = (0.4 * SRD).toInt()
        val noise = DoubleArray(n)
        val wires = DoubleArray(n)
        val sN = rNext(st)
        for (i in 0 until n) noise[i] = white(sN, i)
        filterInPlace(noise, n, bp(500.0, 3800.0))
        val sW = rNext(st)
        for (i in 0 until n) wires[i] = white(sW, i)
        filterInPlace(wires, n, bp(1800.0, 4200.0))
        val s = DoubleArray(n)
        for (i in 0 until n) {
            val t = i / SRD
            val env = (1.0 - exp(-t / 0.006)) * (exp(-t / 0.07) + 0.15 * exp(-t / 0.22))
            val head = fsin(188.0 * t) * exp(-t / 0.05) * 0.35 * (1.0 - exp(-t / 0.002))
            s[i] = noise[i] * env + head + wires[i] * exp(-t / 0.11) * 0.15
        }
        return normalisePeak(s)
    }

    private fun chickVariant(seed: Long): FloatArray {
        val st = longArrayOf(seed)
        val n = (0.12 * SRD).toInt()
        val s = DoubleArray(n)
        val sN = rNext(st)
        for (i in 0 until n) s[i] = white(sN, i)
        filterInPlace(s, n, bp(2000.0, 5000.0))
        for (i in 0 until n) {
            val t = i / SRD
            s[i] = s[i] * (1.0 - exp(-t / 0.003)) * exp(-t / 0.025)
        }
        return normalisePeak(s)
    }

    /** Ride: 40 inharmonic, slowly beating partials + filtered wash + stick ping; mellow (HP 320, LP 6.5k). */
    private fun rideVariant(seed: Long): FloatArray {
        val st = longArrayOf(seed)
        val n = (3.6 * SRD).toInt()
        val out = DoubleArray(n)
        val lo = ln(380.0)
        val hi = ln(9000.0)
        for (k in 0 until 40) {
            val fq = exp(rRange(st, lo, hi))
            val a = (600.0 / fq).pow(0.4) * rRange(st, 0.3, 1.0)
            val tau = clip(2.6 * (600.0 / fq).pow(0.75), 0.12, 2.8)
            val amf = rRange(st, 0.5, 3.0)
            val amph = rUni(st)
            val ph = rUni(st)
            val nk = min(n, (tau * SRD * CUT).toInt())
            val r = exp(-1.0 / (tau * SRD))
            var e = 1.0
            for (i in 0 until nk) {
                val t = i / SRD
                val am = 1.0 + 0.15 * fsin(amf * t + amph)
                out[i] += a * am * fsin(fq * t + ph) * e
                e *= r
            }
        }
        val inv = 1.0 / sqrt(40.0)
        val sWash = rNext(st)
        val sPing = rNext(st)
        val cW = bp(2800.0, 8000.0)
        val zW = DoubleArray(4)
        val cP = bp(2500.0, 7000.0)
        val zP = DoubleArray(4)
        for (i in 0 until n) {
            val t = i / SRD
            val wash = biquadTick(cW, zW, white(sWash, i)) * exp(-t / 0.45) * 0.25
            val ping = biquadTick(cP, zP, white(sPing, i)) * exp(-t / 0.005) * 0.6
            out[i] = (0.7 * (out[i] * inv) + wash + ping) * (1.0 - exp(-t / 0.0008))
        }
        filterInPlace(out, n, arrayOf(rbj(HP, 320.0, 0.0, Q_BW), rbj(LP, 6500.0, 0.0, Q_BW)))
        return normalisePeak(out)
    }

    // ================================================================== reverb / dynamics / tape
    /** Stereo Freeverb (8 damped combs + 4 allpasses per side, R detuned by SPREAD), darkened, added to the dry bus. */
    private fun reverbInto(send: FloatArray, dryL: FloatArray, dryR: FloatArray) {
        for (ch in 0 until 2) {
            val off = SPREAD * ch
            val cb = Array(8) { k -> DoubleArray(COMB_L[k] + off) }
            val ci = IntArray(8)
            val cfs = DoubleArray(8)
            val ab = Array(4) { k -> DoubleArray(AP_L[k] + off) }
            val ai = IntArray(4)
            val wf = arrayOf(rbj(HP, 180.0, 0.0, Q_BW), rbj(LP, 4500.0, 0.0, Q_BW))
            val z = DoubleArray(4)
            val dst = if (ch == 0) dryL else dryR
            val total = REV_WARM + L
            for (j in 0 until total) {
                val i = (j + L - REV_WARM) % L
                val x = send[wrapIndex(i - PREDELAY)].toDouble()
                var acc = 0.0
                for (k in 0 until 8) {
                    val buf = cb[k]
                    val idx = ci[k]
                    val o = buf[idx]
                    cfs[k] = o * (1.0 - COMB_DAMP) + cfs[k] * COMB_DAMP
                    buf[idx] = x + cfs[k] * COMB_FB
                    ci[k] = if (idx + 1 >= buf.size) 0 else idx + 1
                    acc += o
                }
                var y = acc
                for (k in 0 until 4) {
                    val buf = ab[k]
                    val idx = ai[k]
                    val bo = buf[idx]
                    val o = -y + bo
                    buf[idx] = y + bo * AP_FB
                    ai[k] = if (idx + 1 >= buf.size) 0 else idx + 1
                    y = o
                }
                val w = biquadTick(wf, z, y * REV_NORM)
                if (j >= REV_WARM) dst[i] += (w * WET_GAIN).toFloat()
            }
        }
    }

    /** Stereo-linked RMS compressor (30 ms detector, 60 ms gain smoothing), circular via warm-up. */
    private fun compress(l: FloatArray, r: FloatArray, thrDb: Double, ratio: Double) {
        val a = exp(-1.0 / (0.03 * SRD))
        val b = exp(-1.0 / (0.06 * SRD))
        val mk = 1.0 - 1.0 / ratio
        var pw = 0.0
        var grs = 0.0
        val total = WARM + L
        for (j in 0 until total) {
            val i = (j + L - WARM) % L
            val xl = l[i].toDouble()
            val xr = r[i].toDouble()
            pw = (1.0 - a) * (0.5 * (xl * xl + xr * xr)) + a * pw
            val lvl = 10.0 * log10(pw + 1e-12)
            val gr = -max(lvl - thrDb, 0.0) * mk
            grs = (1.0 - b) * gr + b * grs
            if (j >= WARM) {
                val g = 10.0.pow(grs / 20.0)
                l[i] = (xl * g).toFloat()
                r[i] = (xr * g).toFloat()
            }
        }
    }

    /** Wow + flutter: loop-locked modulated delay (14..115 samples), in place with a 256-sample history ring. */
    private fun wowFlutter(l: FloatArray, r: FloatArray) {
        val a1 = 0.0012 / (2.0 * PI * (27.0 / LSEC))
        val a2 = 0.0010 / (2.0 * PI * (5.0 / LSEC))
        val a3 = 0.0004 / (2.0 * PI * (320.0 / LSEC))
        val p2 = 1.1 / (2.0 * PI)
        val p3 = 0.3 / (2.0 * PI)
        val ringL = DoubleArray(256)
        val ringR = DoubleArray(256)
        for (n in 0 until L) {
            val d = WOW_D0 + SRD * (a1 * lfo(27, n, 0.0) + a2 * lfo(5, n, p2) + a3 * lfo(320, n, p3))
            ringL[n and 255] = l[n].toDouble()
            ringR[n and 255] = r[n].toDouble()
            val pos = n - d
            val i0 = floor(pos).toInt()
            val fr = pos - i0
            val i1 = i0 + 1
            // i0 < 0 only for n < 116: those reads come from the untouched loop end (i0 + L > n)
            val l0 = if (i0 < 0) l[i0 + L].toDouble() else ringL[i0 and 255]
            val l1 = if (i1 < 0) l[i1 + L].toDouble() else ringL[i1 and 255]
            val r0 = if (i0 < 0) r[i0 + L].toDouble() else ringR[i0 and 255]
            val r1 = if (i1 < 0) r[i1 + L].toDouble() else ringR[i1 and 255]
            l[n] = (l0 * (1.0 - fr) + l1 * fr).toFloat()
            r[n] = (r0 * (1.0 - fr) + r1 * fr).toFloat()
        }
    }

    /**
     * Look-around peak limiter gains (circular): gmin = running min of the per-sample gain over 193 samples,
     * gs = box average of gmin over 193 samples (never exceeds the needed gain). Returns false if nothing is over.
     * gmin uses scratch (size >= L), result goes to gs.
     */
    private fun limiterGains(l: FloatArray, r: FloatArray, gain: Double, ceil: Double, gmin: FloatArray, gs: FloatArray): Boolean {
        gmin.fill(1f, 0, L)
        var any = false
        for (n in 0 until L) {
            val pk = max(abs(l[n]), abs(r[n])).toDouble() * gain
            if (pk > ceil) {
                any = true
                val g = (ceil / pk).toFloat()
                for (j in -LIM_H..LIM_H) {
                    var idx = n + j
                    if (idx < 0) {
                        idx += L
                    } else if (idx >= L) {
                        idx -= L
                    }
                    if (g < gmin[idx]) gmin[idx] = g
                }
            }
        }
        if (!any) {
            gs.fill(1f, 0, L)
            return false
        }
        val w = 2 * LIM_H + 1
        var sum = 0.0
        for (j in -LIM_H..LIM_H) sum += gmin[wrapIndex(j)]
        for (n in 0 until L) {
            gs[n] = (sum / w).toFloat()
            sum += gmin[wrapIndex(n + LIM_H + 1)] - gmin[wrapIndex(n - LIM_H)]
        }
        return true
    }

    /**
     * Tape hiss: pink (Kellet) noise, HP 150 / LP 5 kHz, circular via warm-up. With dst == null only measures
     * (returns the sum of squares); otherwise adds hiss * g + crackle * crkAmt into dst.
     */
    private fun hissPass(seed: Long, dst: FloatArray?, g: Double, crk: FloatArray, crkAmt: Double): Double {
        var b0 = 0.0
        var b1 = 0.0
        var b2 = 0.0
        val c = arrayOf(rbj(HP, 150.0, 0.0, Q_BW), rbj(LP, 5000.0, 0.0, Q_BW))
        val z = DoubleArray(4)
        var ss = 0.0
        val total = WARM + L
        for (j in 0 until total) {
            val i = (j + L - WARM) % L
            val w = white(seed, i)
            b0 = 0.99765 * b0 + w * 0.0990460
            b1 = 0.96300 * b1 + w * 0.2965164
            b2 = 0.57000 * b2 + w * 1.0526913
            val h = biquadTick(c, z, b0 + b1 + b2 + w * 0.1848)
            if (j >= WARM) {
                ss += h * h
                if (dst != null) dst[i] = (dst[i] + h * g + crk[i] * crkAmt).toFloat()
            }
        }
        return ss
    }
}
