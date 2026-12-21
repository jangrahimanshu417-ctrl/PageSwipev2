package com.pageswipe.app

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------------------------
// v3.3.0 "Lighter days" hillside garden: the pure geometry (no android.* here, so it is unit-tested on the JVM).
//
// Everything is in PLATE-NORMALISED coordinates: x 0..1 across the 1536x1024 hillside plate, y 0..1 down it.
// The plates (a close view, like the approved concepts) share one composition: the horizon ~15–20 % from the top,
// a meadow rising to the left that fills the rest, a stream with mossy rocks down the right (x > ~0.72 at the top,
// > ~0.80 at the bottom; a little further right on the midday and night plates). Flowers only ever stand in the
// meadow, never on the stream, the rocks or in the trees. The opening view (the "heart", centred on [HEART_X]) is
// framed like concept 1: the path rises from the bottom centre to the bench and cherry tree in the upper-left
// middle ground, the lantern beside the path's top, the stream at the right.
// ---------------------------------------------------------------------------------------------------------------

internal object GardenMath {
    const val KINDS = 12
    const val TUFTS = 6

    /** Individually placed flowers; past this the count still grows but no more flowers are drawn. */
    const val MAX_PLACED = 900

    /** Lowest flower base (a little below the screen's bottom edge hides the very front stems in the grass). */
    const val BOTTOM = 0.99f

    /** The part of the plate he can wander over (left and right screen edges), and the heart's centre. */
    const val VIEW_LO = 0.30f
    const val VIEW_HI = 0.93f
    const val HEART_X = 0.69f

    /** Where the first flowers gather (the opening view's meadow) before the bed spreads left. */
    private const val OPEN_LO = 0.548f
    private const val OPEN_HI = 0.82f

    /** Ground-plane perspective: a flower's height is proportional to its distance below this line. */
    private const val HORIZON = 0.25f

    // Time-of-day bands (real clock).
    const val BAND_MORNING = 0
    const val BAND_MIDDAY = 1
    const val BAND_GOLDEN = 2
    const val BAND_NIGHT = 3

    /** 05–10 morning, 10–15 midday, 15–19 golden, 19–05 night. */
    fun band(hour: Int): Int = when (hour) {
        in 5..9 -> BAND_MORNING
        in 10..14 -> BAND_MIDDAY
        in 15..18 -> BAND_GOLDEN
        else -> BAND_NIGHT
    }

    /** The meadow's visible top edge (where grass meets the far trees). */
    fun edgeY(x: Float): Float = 0.21f + 0.24f * x

    /** Highest base y a flower may stand on at [x]. */
    fun minY(x: Float): Float = edgeY(x) + 0.04f

    /** Furthest right a flower may stand at base height [y]: the stream and its rocks bend away lower down. */
    fun maxX(y: Float): Float = if (y < 0.6f) 0.69f else 0.69f + 0.11f * clamp01((y - 0.6f) / 0.37f)

    /** Depth 0 (top of the meadow, far) … 1 (bottom of the plate, near). */
    fun depth(x: Float, y: Float): Float {
        val top = minY(x)
        return clamp01((y - top) / (BOTTOM - top))
    }

    /** A flower's height (fraction of the plate height) for a base at [y]: ≈19 % at the front, ≈5 % at the back. */
    fun flowerH(y: Float): Float {
        val v = 0.255f * (y - HORIZON)
        return if (v < 0.03f) 0.03f else v
    }

    fun inMeadow(x: Float, y: Float): Boolean =
        x >= VIEW_LO + 0.01f && y <= BOTTOM && y >= minY(x) && x <= maxX(y)

    // ---- Milestones -------------------------------------------------------------------------------------------

    const val LEVEL_PATH = 1
    const val LEVEL_LANTERN = 2
    const val LEVEL_TREE = 3
    const val LEVEL_BIRDBATH = 4

    private val THRESHOLDS = intArrayOf(7, 21, 50, 100)

    fun milestoneThreshold(level: Int): Int = THRESHOLDS[(level - 1).coerceIn(0, THRESHOLDS.size - 1)]

    /** 0 = none yet, 1 path (7), 2 lantern (21), 3 cherry tree and bench (50), 4 birdbath (100). */
    fun level(count: Int): Int {
        var l = 0
        for (i in THRESHOLDS.indices) if (count >= THRESHOLDS[i]) l = i + 1
        return l
    }

    fun milestoneCaption(level: Int): String = when (level) {
        LEVEL_PATH -> "A little path appeared, stone by stone."
        LEVEL_LANTERN -> "A lantern, lit for you."
        LEVEL_TREE -> "A bench under a cherry tree, for resting."
        else -> "A birdbath, and the sparrows found it."
    }

    /**
     * Stepping stones (base centres), from the bottom centre of the heart winding up to the bench. Spaced so a
     * strip of grass shows between neighbours (each step is 0.85 × the stone's width; a stone is ~0.63 as deep).
     */
    const val STONES = 12
    val STONE_X = floatArrayOf(
        0.7055f, 0.6779f, 0.6819f, 0.6545f, 0.6601f, 0.6393f, 0.6460f, 0.6348f, 0.6478f, 0.6347f, 0.6402f, 0.6260f
    )
    val STONE_Y = floatArrayOf(
        0.9850f, 0.9193f, 0.8594f, 0.8050f, 0.7553f, 0.7102f, 0.6690f, 0.6315f, 0.5974f, 0.5664f, 0.5381f, 0.5123f
    )
    val STONE_ROT = floatArrayOf(-6f, 4f, -2f, 7f, -5f, 3f, -7f, 5f, -3f, 6f, -4f, 2f)

    /** A stone's width (plate-height units) for a stone at [y]. */
    fun stoneW(y: Float): Float = 0.4125f * flowerH(y)

    // Fixed spots (base points). Heights are in plate-height units.
    const val LANTERN_X = 0.668f
    const val LANTERN_Y = 0.488f
    const val TREE_X = 0.562f
    const val TREE_Y = 0.432f
    const val BENCH_X = 0.598f
    const val BENCH_Y = 0.462f
    const val BIRDBATH_X = 0.714f
    const val BIRDBATH_Y = 0.655f
    const val BUNNY_X = 0.585f
    const val BUNNY_Y = 0.720f

    fun lanternH(): Float = 2.9f * flowerH(LANTERN_Y)
    fun treeH(): Float = 0.43f
    fun benchH(): Float = 2.4f * flowerH(BENCH_Y)
    fun birdbathH(): Float = 1.6f * flowerH(BIRDBATH_Y)
    fun bunnyH(): Float = bunnyH(BUNNY_Y)

    /**
     * How much of the flowers' perspective the bunny follows (1 = all of it). One bunny, day and night: the sitting,
     * leaping and sleeping sprites all derive from [bunnyH]. v3.6.4: 0, one size everywhere. The approved day bunny is
     * unchanged at its spot, and asleep by the bench / lantern it is back to its 3.5.1 size on screen (1.04x / 0.92x
     * of it; 3.5.2's 0.15 had shrunk it to 0.79x / 0.71x), the same bunny as by day on the same spot.
     */
    const val BUNNY_DEPTH_POW = 0f

    /** The sitting bunny's height (plate-height units) for a base at [y]: 0.6 x a flower at its day spot ([BUNNY_DEPTH_POW]: the same everywhere). */
    fun bunnyH(y: Float): Float {
        val ref = flowerH(BUNNY_Y)
        return 0.6f * ref * (flowerH(y) / ref).pow(BUNNY_DEPTH_POW)
    }

    /** Where the bunny sleeps at night (base point): by the bench, else by the lantern. */
    fun sleepX(level: Int): Float = if (level >= LEVEL_TREE) BENCH_X + 0.03f else LANTERN_X - 0.03f
    fun sleepY(level: Int): Float = if (level >= LEVEL_TREE) BENCH_Y + 0.008f else LANTERN_Y + 0.01f

    /** The sleeping bunny's height for a base at [y]: the same bunny as the sitting one ([bunnyH]), curled up. */
    fun sleepH(y: Float): Float = BUNNY_SLEEP_PER_SIT * bunnyH(y)

    // ---- v3.5.1 the bunny hops away from the water ------------------------------------------------------------

    /**
     * The sleeping sprite's (lw_g_bunny_sleep, 223 x 176) drawn height for the same bunny as a sitting sprite
     * (lw_g_bunny_sit, 143 x 240) 1 tall. v3.6.4: measured on the painted body, not the canvas: the inner ear is the
     * same size in both sprites' pixels (length 62.4 vs 63.4 px, area 910 vs 871 px), so 176 / 240 = 0.73 (was 0.62,
     * which drew the sleeping head ~15 % smaller than the sitting one).
     */
    const val BUNNY_SLEEP_PER_SIT = 0.73f

    /**
     * The mid-leap sprite's (lw_g_bunny_hop, 384 x 250) drawn height for the same bunny as a sitting sprite 1 tall.
     * v3.6.4: measured on the body: its eye and inner ear are 1.20-1.26x (mean 1.235x) the sitting sprite's in pixels,
     * so 250 / 1.235 / 240 = 0.84 (was 0.77, ~9 % small).
     */
    const val BUNNY_HOP_PER_SIT = 0.84f

    /** How high a hop rises at its top (fraction of the sitting height). */
    const val BUNNY_HOP_LIFT = 0.22f

    /** How far a watered bunny goes (plate fractions, x and y alike). */
    const val BUNNY_HOP_MIN = 0.06f
    const val BUNNY_HOP_MAX = 0.10f

    /**
     * The bunny's sprite weights for the night level [night] (0 day … 1 night) of a plate cross-fade: the day pose
     * fades out over the first half and the night pose in over the second (never both at once: no double bunny).
     */
    fun bunnyDayWeight(night: Float): Float {
        val c = clamp01((0.5f - night) / 0.5f)
        return c * c * (3f - 2f * c)
    }

    fun bunnyNightWeight(night: Float): Float {
        val c = clamp01((night - 0.5f) / 0.5f)
        return c * c * (3f - 2f * c)
    }

    /** A place the bunny may sit or sleep: well on the meadow, off the milestone pieces and the plate's rocks. */
    fun bunnyOk(x: Float, y: Float): Boolean {
        if (!inMeadow(x, y)) return false
        if (x < VIEW_LO + 0.03f || x > maxX(y) - 0.02f || y < minY(x) + 0.02f || y > 0.95f) return false
        return !bunnyBlocked(x, y)
    }

    /** The milestone pieces (grown or not) and the plate's rocks, with room for the bunny's body. */
    fun bunnyBlocked(x: Float, y: Float): Boolean {
        for (i in 0 until STONES) {
            if (near(x, y, STONE_X[i], STONE_Y[i], 0.75f * stoneW(STONE_Y[i]) + 0.012f)) return true
        }
        if (near(x, y, LANTERN_X, LANTERN_Y, 0.045f)) return true
        if (near(x, y, TREE_X, TREE_Y, 0.05f)) return true
        if (x > BENCH_X - 0.08f && x < BENCH_X + 0.08f && y > BENCH_Y - 0.04f && y < BENCH_Y + 0.025f) return true
        if (near(x, y, BIRDBATH_X, BIRDBATH_Y, 0.07f)) return true
        var r = 0
        while (r < ROCKS.size) {
            if (near(x, y, ROCKS[r], ROCKS[r + 1], ROCKS[r + 2] + 0.015f)) return true
            r += 3
        }
        return false
    }

    /** How clear of the flower stems a bunny at ([x], [y]) sits: the nearest base in units of the room it needs (>= 1: clear). */
    fun bunnyClearance(x: Float, y: Float, lay: GardenLayout?, shown: Int): Float {
        if (lay == null) return 9f
        val need = 0.02f + 0.25f * flowerH(y)
        val n = min(shown, lay.n)
        var best = 9f
        for (i in 0 until n) {
            val dx = (x - lay.x[i]) * 1.5f
            val dy = (y - lay.y[i]) * 2f
            val d = sqrt(dx * dx + dy * dy) / need
            if (d < best) best = d
        }
        return best
    }

    /**
     * A dry spot for a bunny watered at ([fromX], [fromY]) by water coming from ([wetX], [wetY]) (the can): a meadow
     * point [BUNNY_HOP_MIN]..[BUNNY_HOP_MAX] away, mostly sideways (within 48 degrees of level), away from the water,
     * clear of the flowers ([shown] of [lay]), the milestone pieces, the rocks and the can at ([avoidX], [avoidY]) (< 0:
     * none). [seed] varies the choice between equally good spots. Writes x, y to [out]; false when there is none.
     */
    fun bunnyDrySpot(
        fromX: Float,
        fromY: Float,
        wetX: Float,
        wetY: Float,
        lay: GardenLayout?,
        shown: Int,
        avoidX: Float,
        avoidY: Float,
        seed: Int,
        out: FloatArray,
    ): Boolean {
        var ax = (fromX - wetX) * 1.5f
        var ay = fromY - wetY
        val al = sqrt(ax * ax + ay * ay)
        if (al < 1e-4f) {
            // Nothing to go by: towards the open meadow (left).
            ax = -1f
            ay = 0f
        } else {
            ax /= al
            ay /= al
        }
        var bestScore = -Float.MAX_VALUE
        var found = false
        for (d in 0 until 3) {
            val dist = BUNNY_HOP_MIN + (BUNNY_HOP_MAX - BUNNY_HOP_MIN) * d * 0.5f
            for (a in 0 until 18) {
                val side = if (a < 9) -1f else 1f
                val r = ((a % 9) - 4) * 12f * 0.017453292f
                val ux = side * cos(r)
                val uy = sin(r)
                val x = fromX + ux * dist
                val y = fromY + uy * dist
                if (!bunnyOk(x, y)) continue
                val vx = ux * 1.5f
                val vl = sqrt(vx * vx + uy * uy)
                val away = (vx * ax + uy * ay) / vl
                val clear = bunnyClearance(x, y, lay, shown)
                var score = 1.2f * away + 0.8f * min(clear, 1.5f) + (if (clear >= 1f) 0.6f else 0f) -
                    2f * abs(uy * dist) + 0.3f * hash01(seed * 131 + d * 31 + a)
                if (avoidX >= 0f && near(x, y, avoidX, avoidY, 0.06f)) score -= 1.5f
                if (score > bestScore) {
                    bestScore = score
                    out[0] = x
                    out[1] = y
                    found = true
                }
            }
        }
        return found
    }

    /** Two small hops, or three for the longer ways. */
    fun bunnyHops(dist: Float): Int = if (dist > 0.085f) 3 else 2

    /**
     * How far along its hop the bunny is at [p] (0..1 of the hop's time in the air): eased, never backwards. Mostly an
     * ease-in-out (it gathers speed after take-off and slows into the landing), with a little steady drift so it never
     * hangs on the spot in the air.
     */
    fun hopAlong(p: Float): Float {
        val c = clamp01(p)
        return 0.3f * c + 0.7f * c * c * (3f - 2f * c)
    }

    /** How high it is at [p] (0 on the ground at both ends, 1 at the top): a soft arc, easing out as it rises and in as it falls. */
    fun hopLift(p: Float): Float {
        val c = clamp01(p)
        return 4f * c * (1f - c)
    }

    // The bunny's pose at a moment of its reaction (see [bunnyPose]); slots of its out array.
    const val POSE_PATH = 0
    const val POSE_LIFT = 1
    const val POSE_AWAKE = 2
    const val POSE_HOP = 3
    const val POSE_SX = 4
    const val POSE_SY = 5
    const val POSE_ROT = 6
    const val POSE_TURN = 7
    const val POSE_ALPHA = 8
    /** v3.6.4: the soft shade under the bunny while it is up and about (eased; AWAKE itself is a clean swap). */
    const val POSE_SHADE = 9
    const val POSE_SIZE = 10

    // One hop (v3.6.4): an ~80 ms anticipation crouch, the leap, the landing (a squash that springs back).
    const val HOP_CROUCH = 0.08f
    const val HOP_AIR = 0.42f
    const val HOP_LAND = 0.22f
    const val HOP_CYCLE = HOP_CROUCH + HOP_AIR + HOP_LAND

    /** How deep the crouch and the landing squash go (sy 1 -> 0.94 -> 1); sprites swap at that squash, on the ground. */
    const val HOP_SQUASH = 0.06f

    /** The first part of the leap (fraction of the air time) in which the crouch lets go: a quick ease-out. */
    private const val HOP_RELEASE = 0.2f

    /** The last part of the leap in which it reaches for the ground (easing into the landing squash). */
    private const val HOP_REACH = 0.12f

    /** Night: it curls a little tighter this long, then pops up sitting (a clean swap at the squash). */
    const val BUNNY_WAKE_AT = 0.12f

    /** How long the squash takes to spring back after waking. */
    private const val BUNNY_WAKE_SETTLE = 0.3f

    /** Night: when the ear shake starts and how long it lasts. */
    private const val BUNNY_EARS_AT = 0.42f
    private const val BUNNY_EARS = 0.45f

    /** By night it lies down this long before its reaction ends (then breathes again). */
    const val BUNNY_LIE_AT = 0.5f

    /** Lying down: the curled pose settles out of its squash over this long (within [BUNNY_LIE_AT]). */
    private const val BUNNY_LIE_SETTLE = 0.45f

    // Day: startled, a little jump on the spot (sitting): crouch, air, landing.
    private const val STARTLE_CROUCH = 0.06f
    private const val STARTLE_AIR = 0.26f
    private const val STARTLE_LAND = 0.22f
    private const val STARTLE_LIFT = 0.1f
    private const val STARTLE_SQUASH = 0.05f

    /** By day it is awake until this long before the end (sitting either way: the swap does not show). */
    private const val BUNNY_DAY_REST_AT = 0.3f

    /** How long the shade under it takes to come and go. */
    private const val BUNNY_SHADE_FADE = 0.25f

    /** Turning round: a quick squash flip about its feet, only while it sits still (never mid-leap). */
    const val BUNNY_TURN = 0.18f

    /**
     * The horizontal scale while turning ([turn] 0..1, eased): 1 -> 0.1 at half way (where the sprite is mirrored) -> 1.
     */
    fun bunnyTurnScaleX(turn: Float): Float = max(0.1f, abs(cos(clamp01(turn) * 3.1415927f)))

    /** A tiny stretch while turning (1 at both ends). */
    fun bunnyTurnScaleY(turn: Float): Float = 1f + 0.04f * bell(turn)

    /**
     * When the first hop starts: after waking and a little ear shake (night), after the startle has landed (day); the
     * turn (if any) ends just before.
     */
    fun bunnyHopStart(night: Boolean): Float =
        if (night) 1.1f else STARTLE_CROUCH + STARTLE_AIR + STARTLE_LAND + 0.04f + BUNNY_TURN

    /** The whole reaction (s): wake / startle, [hops] hops, and (night) lying down again; calm: a fade out and in. */
    fun bunnyReactionLength(night: Boolean, hops: Int, calm: Boolean): Float =
        if (calm) 2f else bunnyHopStart(night) + max(hops, 1) * HOP_CYCLE + (if (night) 0.95f else BUNNY_DAY_REST_AT)

    /** The resting pose (asleep at night, sitting by day), on the spot it started from. */
    fun bunnyRestPose(out: FloatArray) {
        out[POSE_PATH] = 0f
        out[POSE_LIFT] = 0f
        out[POSE_AWAKE] = 0f
        out[POSE_HOP] = 0f
        out[POSE_SX] = 1f
        out[POSE_SY] = 1f
        out[POSE_ROT] = 0f
        out[POSE_TURN] = 0f
        out[POSE_ALPHA] = 1f
        out[POSE_SHADE] = 0f
    }

    /**
     * The squash (1 - scaleY) of one hop [c] s in: an eased crouch over [crouch] s to [depth], let go with an ease-out
     * as it leaves the ground, reaching for the ground at the end of the [air] s leap, then a spring back over [land] s
     * ([hopSpring]). 0 before and after; continuous throughout.
     */
    fun hopSquash(c: Float, crouch: Float, air: Float, land: Float, depth: Float): Float {
        if (c <= 0f) return 0f
        if (c < crouch) return depth * smooth(c / crouch)
        val a = c - crouch
        if (a < air) {
            val p = a / air
            val off = 1f - clamp01(p / HOP_RELEASE)
            val q = (p - (1f - HOP_REACH)) / HOP_REACH
            return depth * off * off + (if (q > 0f) depth * q * q else 0f)
        }
        return depth * hopSpring((a - air) / land)
    }

    /**
     * A landing's squash (1 at [u] 0, a fraction of its full depth) springing back to 0 at [u] 1: it gives a touch
     * more, comes back up with a tiny overshoot and settles exactly at rest. A damped spring with a small correction so
     * it ends at exactly 0.
     */
    fun hopSpring(u: Float): Float {
        if (u <= 0f) return 1f
        if (u >= 1f) return 0f
        return springAt(u) - u * springAt(1f)
    }

    private fun springAt(u: Float): Float = exp(-SPRING_K * u) * (cos(SPRING_W * u) + SPRING_B * sin(SPRING_W * u))

    private const val SPRING_K = 3.5f
    private const val SPRING_W = 5.0265484f
    private const val SPRING_B = 1f

    /**
     * The bunny's pose [tau] s into its reaction to water (pure; nothing allocated), written to [out] ([POSE_SIZE]):
     * PATH how far along its way (0..1), LIFT how high off the ground (fraction of the sitting height), AWAKE the awake
     * pose (sitting / leaping) instead of the resting one, HOP the leaping sprite instead of the sitting one, SX / SY
     * squash about its feet, ROT nose-up degrees, TURN how far it has turned to face its way, ALPHA (calm: the fade),
     * SHADE the shade under it. [night]: it starts and ends asleep (curls tighter, pops up, shakes its ears, hops,
     * crouches and lies down); by day it startles (a little jump), hops and sits.
     * v3.6.4: AWAKE and HOP are clean 0/1 swaps (never two bunnies at once), each at a squash on the ground; every other
     * value is continuous in [tau], and the pose at 0 and at [bunnyReactionLength] is the resting one.
     */
    fun bunnyPose(tau: Float, night: Boolean, hops: Int, calm: Boolean, out: FloatArray) {
        bunnyRestPose(out)
        if (calm) {
            if (tau < 1f) {
                out[POSE_ALPHA] = 1f - smooth(tau / 0.9f)
            } else {
                out[POSE_PATH] = 1f
                out[POSE_TURN] = 1f
                out[POSE_ALPHA] = smooth((tau - 1.1f) / 0.9f)
            }
            return
        }
        val n = max(hops, 1)
        val start = bunnyHopStart(night)
        val end = bunnyReactionLength(night, n, false)
        val wakeAt = if (night) BUNNY_WAKE_AT else 0f
        val restAt = end - (if (night) BUNNY_LIE_AT else BUNNY_DAY_REST_AT)
        out[POSE_AWAKE] = if ((if (night) tau >= wakeAt else tau > 0f) && tau < restAt) 1f else 0f
        out[POSE_SHADE] = smooth((tau - wakeAt) / BUNNY_SHADE_FADE) * (1f - smooth((tau - (restAt - BUNNY_SHADE_FADE)) / BUNNY_SHADE_FADE))
        var sq = 0f
        var stretch = 0f
        var rot = 0f
        var lift = 0f
        if (night) {
            if (tau < BUNNY_WAKE_AT) {
                // Waking: it curls a little tighter (the sleeping sprite) ...
                sq = HOP_SQUASH * smooth(tau / BUNNY_WAKE_AT)
            } else if (tau < BUNNY_WAKE_AT + BUNNY_WAKE_SETTLE) {
                // ... and pops up sitting at that squash, springing back.
                sq = HOP_SQUASH * hopSpring((tau - BUNNY_WAKE_AT) / BUNNY_WAKE_SETTLE)
            }
            val sp = (tau - BUNNY_EARS_AT) / BUNNY_EARS
            if (sp > 0f && sp < 1f) {
                rot = 4f * sin(sp * 3f * TAU) * bell(sp)
                stretch = 0.025f * bell(sp)
            }
            // Lying down: it crouches, swaps to the curled pose at the squash and settles into it.
            val lc = tau - (restAt - BUNNY_WAKE_AT)
            if (lc > 0f) {
                sq = if (tau < restAt) HOP_SQUASH * smooth(lc / BUNNY_WAKE_AT) else HOP_SQUASH * hopSpring((tau - restAt) / BUNNY_LIE_SETTLE)
            }
        } else if (tau < STARTLE_CROUCH + STARTLE_AIR + STARTLE_LAND) {
            // Startled: a quick little jump on the spot (sitting), a twitch, a soft landing.
            sq = hopSquash(tau, STARTLE_CROUCH, STARTLE_AIR, STARTLE_LAND, STARTLE_SQUASH)
            val p = (tau - STARTLE_CROUCH) / STARTLE_AIR
            if (p > 0f && p < 1f) {
                lift = STARTLE_LIFT * hopLift(p)
                rot = 5f * sin(p * TAU)
            }
        }
        // The turn (a squash flip, see [bunnyTurnScaleX]) ends just before the first crouch: it only turns sitting still.
        out[POSE_TURN] = smooth((tau - (start - 0.04f - BUNNY_TURN)) / BUNNY_TURN)
        val hk = tau - start
        if (hk >= n * HOP_CYCLE) {
            out[POSE_PATH] = 1f
        } else if (hk >= 0f) {
            var k = (hk / HOP_CYCLE).toInt()
            if (k > n - 1) k = n - 1
            val c = hk - k * HOP_CYCLE
            // Sitting <-> leaping: a clean swap (never a double image) at the squash, on the ground: the end of the
            // crouch and the moment it lands. Both sprites stand on the same foot line there and are size-matched.
            out[POSE_HOP] = if (c >= HOP_CROUCH && c < HOP_CROUCH + HOP_AIR) 1f else 0f
            sq = hopSquash(c, HOP_CROUCH, HOP_AIR, HOP_LAND, HOP_SQUASH)
            if (c < HOP_CROUCH) {
                out[POSE_PATH] = k.toFloat() / n
            } else if (c < HOP_CROUCH + HOP_AIR) {
                val p = (c - HOP_CROUCH) / HOP_AIR
                out[POSE_PATH] = (k + hopAlong(p)) / n
                lift = BUNNY_HOP_LIFT * hopLift(p)
                rot = 6f * sin(p * TAU)
            } else {
                out[POSE_PATH] = (k + 1f) / n
            }
        }
        out[POSE_LIFT] = lift
        // Squash keeps its volume roughly: half as much wider as it is shorter.
        out[POSE_SX] = 1f + 0.5f * sq
        out[POSE_SY] = 1f - sq + stretch
        out[POSE_ROT] = rot
    }

    private const val TAU = 6.2831855f

    private fun smooth(v: Float): Float {
        val c = clamp01(v)
        return c * c * (3f - 2f * c)
    }

    /** 0 -> 1 -> 0 over [0, 1]. */
    private fun bell(v: Float): Float = if (v <= 0f || v >= 1f) 0f else sin(v * 3.1415927f)

    private fun hash01(i: Int): Float {
        var h = i * 0x27d4eb2d
        h = h xor (h ushr 15)
        h *= 0x165667b1
        h = h xor (h ushr 13)
        return (h and 0xffff) / 65535f
    }

    /** The plate's own mossy rocks that flowers keep off: x, y, radius. */
    private val ROCKS = floatArrayOf(
        0.745f, 0.530f, 0.034f,
        0.822f, 0.600f, 0.05f,
        0.820f, 0.740f, 0.055f,
        0.885f, 0.815f, 0.05f,
        0.215f, 0.690f, 0.045f,
        0.105f, 0.600f, 0.05f,
        0.625f, 0.415f, 0.02f,
        0.395f, 0.485f, 0.02f,
        0.345f, 0.42f, 0.018f,
    )

    /** Places a flower never takes (milestones, the bunny's spot, rocks), whether or not the milestone has grown. */
    fun inFootprint(x: Float, y: Float): Boolean {
        for (i in 0 until STONES) {
            if (near(x, y, STONE_X[i], STONE_Y[i], 0.75f * stoneW(STONE_Y[i]))) return true
        }
        if (near(x, y, LANTERN_X, LANTERN_Y, 0.03f)) return true
        if (near(x, y, TREE_X, TREE_Y, 0.035f)) return true
        if (x > BENCH_X - 0.07f && x < BENCH_X + 0.07f && y > BENCH_Y - 0.035f && y < BENCH_Y + 0.02f) return true
        if (near(x, y, BIRDBATH_X, BIRDBATH_Y, 0.06f)) return true
        if (near(x, y, BUNNY_X, BUNNY_Y, 0.035f)) return true
        var r = 0
        while (r < ROCKS.size) {
            if (near(x, y, ROCKS[r], ROCKS[r + 1], ROCKS[r + 2])) return true
            r += 3
        }
        return false
    }

    private fun near(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean {
        val dx = (x - cx) * 1.5f
        val dy = y - cy
        return dx * dx + dy * dy < r * r
    }

    /** Left edge of where flower [i] may stand: the first ones fill the heart, then the bed spreads left. */
    fun placeLo(i: Int): Float = OPEN_LO - (OPEN_LO - VIEW_LO - 0.01f) * clamp01((i - 20) / 90f)

    fun placeHi(): Float = OPEN_HI

    /** Grass tufts in front of the stems: width as a fraction of the flower's height (wide tufts / tall tufts). */
    val TUFT_W = floatArrayOf(0.42f, 0.22f, 0.40f, 0.22f, 0.26f, 0.42f)

    // ---- Visitors --------------------------------------------------------------------------------------------

    fun butterflies(count: Int): Int = if (count <= 0) 0 else minOf(1 + count / 15, 4)

    /** Night fireflies: 8 + count / 2 (at least 14 from 10 flowers), up to [MAX_FIREFLIES]. */
    fun fireflies(count: Int): Int {
        var n = 8 + minOf(count, 64) / 2
        if (count >= 10 && n < 14) n = 14
        return minOf(n, MAX_FIREFLIES)
    }

    const val MAX_FIREFLIES = 40

    /** 1 = drifting cherry petals (Mar–Apr), 2 = autumn leaves (Oct–Nov), 0 = none. [month] is 1..12. */
    fun season(month: Int): Int = when (month) {
        3, 4 -> 1
        10, 11 -> 2
        else -> 0
    }

    // ---- What each flower remembers -------------------------------------------------------------------------

    /**
     * Epoch day of flower [i] (0 = first ever) among [count] flowers, aligning [days] (newest last) to the newest
     * end; -1 when the flower is older than what was kept.
     */
    fun dayOf(i: Int, count: Int, days: LongArray): Long {
        val k = count - 1 - i
        if (i < 0 || k < 0) return -1L
        val idx = days.size - 1 - k
        return if (idx >= 0) days[idx] else -1L
    }

    /** Story title of flower [i], aligned the same way; null when none was kept (flowers before v3.3). */
    fun titleOf(i: Int, count: Int, titles: List<String>): String? {
        val k = count - 1 - i
        if (i < 0 || k < 0) return null
        val idx = titles.size - 1 - k
        if (idx < 0) return null
        val t = titles[idx].trim()
        return if (t.isEmpty()) null else t
    }

    // ---- v3.4 viewport: phones, phone landscape, tablets ---------------------------------------------------

    /** The plates are 1536 x 1024. */
    const val PLATE_ASPECT = 1.5f

    /** The highest plate y the window's top edge may show when the plate is taller than the window (the far hills stay). */
    const val SKY_CUT = 0.16f

    /** Where a short (landscape) window opens: its top edge on the plate, the horizon just below the screen's top. */
    const val OPEN_TOP = 0.2f

    /** Where a zoomed phone-landscape window opens: a sliver of horizon under the header, the flowers mid-to-low. */
    const val OPEN_TOP_ZOOMED = 0.315f

    /** Extra zoom for a phone held sideways (window ~2.2:1), so the flower bed fills the middle of the screen. */
    const val LANDSCAPE_ZOOM = 1.45f

    /**
     * How much closer than cover-fit a [w] x [h] window sees the plate: 1 up to 1.75:1 (portrait, foldables, tablets
     * at ~1.6:1 stay exactly as they were), easing to [LANDSCAPE_ZOOM] by 2.1:1 (phone landscape).
     */
    fun plateZoom(w: Float, h: Float): Float {
        if (h <= 0f) return 1f
        return 1f + (LANDSCAPE_ZOOM - 1f) * clamp01((w / h - 1.75f) / 0.35f)
    }

    /**
     * The plate's drawn height (px) for a [w] x [h] px window: the full height (portrait, foldables, tablets), or the
     * full width when the window is wider than the plate, zoomed further in phone landscape ([plateZoom]).
     */
    fun plateH(w: Float, h: Float): Float = if (w / PLATE_ASPECT > h) w / PLATE_ASPECT * plateZoom(w, h) else h

    /** A zoomed window (phone landscape) sees less than 60 % of the plate's height. */
    fun isZoomed(h: Float, ph: Float): Boolean = ph > 0f && h / ph < 0.6f

    /** Lowest plate y the window's top edge may reach (the window then sits on the plate's bottom edge). */
    fun windowTopMax(h: Float, ph: Float): Float = if (ph <= h) 0f else 1f - h / ph

    /** Highest plate y the window's top edge may reach: the sky is cropped first, never more of the meadow than needed. */
    fun windowTopMin(h: Float, ph: Float): Float {
        val hi = windowTopMax(h, ph)
        return if (SKY_CUT < hi) SKY_CUT else hi
    }

    /** The opening window's top edge on the plate: the horizon near the top; lower when [needY] (a plate y that should
     *  be on screen, e.g. the watering can; < 0 = none) would otherwise fall below the window. */
    fun openTop(h: Float, ph: Float, needY: Float): Float {
        val lo = windowTopMin(h, ph)
        val hi = windowTopMax(h, ph)
        val open = if (isZoomed(h, ph)) OPEN_TOP_ZOOMED else OPEN_TOP
        var y0 = if (open < lo) lo else if (open > hi) hi else open
        if (needY >= 0f && ph > 0f) {
            val need = needY + 0.012f - h / ph
            if (need > y0) y0 = if (need > hi) hi else need
        }
        return y0
    }

    // ---- v3.4 the watering can: picked up, carried, left wherever he likes on the meadow ---------------------

    /** Where the can rests before he ever moves it (base point, plate coords): beside the path at the front of the heart,
     *  clear of the first flowers, in view in every orientation. */
    const val CAN_X = 0.715f
    const val CAN_Y = 0.875f
    private const val CAN_MIN_X = VIEW_LO + 0.02f
    private const val CAN_MAX_Y = 0.975f

    /** The can's height (plate-height units) when it stands with its base at [y]: perspective, like the flowers. */
    fun canH(y: Float): Float = 0.48f * flowerH(y)

    // ---- v3.5 a bigger can that scales with the screen, carried exactly under the finger -----------------

    /** The can's scale on a phone in portrait (1.5 x its 3.4 size). */
    const val CAN_SCALE_PHONE = 1.5f

    /** The can's scale on wide windows (an unfolded foldable, a tablet in landscape). */
    const val CAN_SCALE_WIDE = 1.85f

    /** Smallest can height (plate units, before the scale): high on the hill it stops shrinking (still easy to grab). */
    const val CAN_MIN_H = 0.03f

    /** The tallest the can may be drawn at the front of the meadow (fraction of the window height). */
    const val CAN_MAX_SCREEN = 0.24f

    /** Below this the perspective size of a carried can stops following its base (mirrors GardenSim.canGroundH). */
    const val CAN_PERSPECTIVE_LO = 0.42f
    const val CAN_PERSPECTIVE_HI = 0.99f

    /**
     * The can's scale for a [w] x [h] window showing a plate [ph] tall (any one unit): [CAN_SCALE_PHONE] while the
     * window shows half the plate's height or less across (phones, a foldable's cover screen), growing to
     * [CAN_SCALE_WIDE] as more of the meadow shows across (unfolded foldables, tablets), so it keeps its presence
     * relative to the screen; capped so that at the front it is never taller than [CAN_MAX_SCREEN] of the window
     * (but never below its 3.4 size).
     */
    fun canScale(w: Float, h: Float, ph: Float): Float {
        if (w <= 0f || h <= 0f || ph <= 0f) return CAN_SCALE_PHONE
        val across = w / ph
        var s = CAN_SCALE_PHONE + (CAN_SCALE_WIDE - CAN_SCALE_PHONE) * clamp01((across - 0.5f) / 0.4f)
        val cap = CAN_MAX_SCREEN * h / (canH(CAN_MAX_Y) * ph)
        if (s > cap) s = cap
        return if (s < 1f) 1f else s
    }

    /** The can's height (plate-height units) with its base at [y], at [scale]: perspective, with a floor. */
    fun canSize(y: Float, scale: Float): Float {
        val v = canH(y)
        return scale * (if (v < CAN_MIN_H) CAN_MIN_H else v)
    }

    /** [canSize] for a base point [by] px down a plate [ph] px tall, clamped like a carried can's perspective. */
    fun canSizePx(by: Float, scale: Float, ph: Float): Float {
        if (ph <= 0f) return 0f
        val y = (by / ph).coerceIn(CAN_PERSPECTIVE_LO, CAN_PERSPECTIVE_HI)
        return canSize(y, scale) * ph
    }

    /**
     * Carrying (v3.5): the base y (px) that puts the point at fraction [gv] of the can's drawn height (0 its top,
     * 1 its bottom) exactly at [fy] (px, same space), when the drawn can is `ground * (1 + 0.08 * lift)` tall,
     * anchored at [ay] of its height and floating `lift * hover * ground` above its base, where ground =
     * [canSizePx] at that base. Solved exactly (the size is piecewise linear in the base), so there is no lag and no
     * drift while the perspective changes under the finger.
     */
    fun canCarryBaseY(fy: Float, gv: Float, lift: Float, ay: Float, hover: Float, scale: Float, ph: Float): Float {
        if (ph <= 0f) return fy
        // by = fy + k * ground(by)
        val k = lift * hover + (ay - gv) * (1f + 0.08f * lift)
        // 1) the floor / the top clamp: ground is constant.
        val lowGround = canSizePx(0f, scale, ph)
        val byLow = fy + k * lowGround
        val yKnee = max(CAN_PERSPECTIVE_LO, 0.25f + CAN_MIN_H / (0.48f * 0.255f))
        if (byLow / ph <= yKnee) return byLow
        val highGround = canSizePx(ph, scale, ph)
        val byHigh = fy + k * highGround
        if (byHigh / ph >= CAN_PERSPECTIVE_HI) return byHigh
        // 2) the slope: ground = a * (by - b).
        val a = scale * 0.48f * 0.255f
        val b = 0.25f * ph
        val d = 1f - k * a
        if (abs(d) < 1e-4f) return byLow
        val by = (fy - k * a * b) / d
        return by.coerceIn(yKnee * ph, CAN_PERSPECTIVE_HI * ph)
    }

    /** Highest base y the can may stand on at [x]: well down on the grass, never against the trees. */
    fun canMinY(x: Float): Float = minY(x) + 0.08f

    /** Furthest right the can may stand at base height [y]: never on the stream or its rocks. */
    fun canMaxX(y: Float): Float = maxX(y)

    /** The nearest place on the meadow for a can let go at ([x], [y]): its x. Use with [canClampY]. */
    fun canClampX(x: Float, y: Float): Float {
        val y1 = canClampY(x.coerceIn(CAN_MIN_X, 0.8f), y)
        return x.coerceIn(CAN_MIN_X, canMaxX(y1))
    }

    /** The nearest place on the meadow for a can let go at ([x], [y]): its y (pass the x from [canClampX]). */
    fun canClampY(x: Float, y: Float): Float {
        val cx = x.coerceIn(CAN_MIN_X, 0.8f)
        return y.coerceIn(canMinY(cx), CAN_MAX_Y)
    }

    fun canOnMeadow(x: Float, y: Float): Boolean =
        x >= CAN_MIN_X - 0.0001f && x <= canMaxX(y) + 0.0001f && y >= canMinY(x) - 0.0001f && y <= CAN_MAX_Y + 0.0001f

    /** "x,y" plate fractions, locale-independent (the pref pharm_garden_can_pos). */
    fun formatCanPos(x: Float, y: Float): String {
        val xi = (x * 10000f).roundToInt()
        val yi = (y * 10000f).roundToInt()
        return (xi / 10000.0).toString() + "," + (yi / 10000.0).toString()
    }

    /** Parses [formatCanPos]; the result is put back on the meadow. Null when missing or unreadable. */
    fun parseCanPos(raw: String?): FloatArray? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(',')
        if (parts.size != 2) return null
        val x = parts[0].trim().toFloatOrNull() ?: return null
        val y = parts[1].trim().toFloatOrNull() ?: return null
        if (x.isNaN() || y.isNaN() || x.isInfinite() || y.isInfinite()) return null
        val cx = canClampX(x, y)
        val cy = canClampY(cx, y)
        return floatArrayOf(cx, cy)
    }

    fun clamp01(v: Float): Float = if (v < 0f) 0f else if (v > 1f) 1f else v
}

/**
 * Fixed places for the first [n] flowers. Flower i depends only on its index and on flowers 0..i-1, so it never
 * moves when more flowers grow (a bigger layout extends a smaller one). [order] draws flowers and milestone pieces
 * back to front: values >= 0 are flowers, -1 - k is extra piece k (see [GardenLayout.EXTRA_*]).
 */
internal class GardenLayout(val n: Int) {
    val x = FloatArray(n)
    val y = FloatArray(n)
    /** Height in plate-height units. */
    val h = FloatArray(n)
    val lean = FloatArray(n)
    val kind = IntArray(n)
    val flip = BooleanArray(n)
    val phase = FloatArray(n)
    /** The grass tuft in front of each stem: which one, its width (fraction of the flower's height), mirrored. */
    val tuft = IntArray(n)
    val tuftW = FloatArray(n)
    val tuftFlip = BooleanArray(n)
    var order: IntArray = IntArray(0)

    companion object {
        /** Extra pieces drawn in depth order with the flowers: the stones (GardenMath.STONES), then these. */
        const val EXTRA_LANTERN = 12
        const val EXTRA_TREE = 13
        const val EXTRA_BENCH = 14
        const val EXTRA_BIRDBATH = 15
        const val EXTRA_BUNNY = 16
        const val EXTRAS = 17

        fun extraY(e: Int): Float = when {
            e < EXTRA_LANTERN -> GardenMath.STONE_Y[e] - 0.004f
            e == EXTRA_LANTERN -> GardenMath.LANTERN_Y
            e == EXTRA_TREE -> GardenMath.TREE_Y
            e == EXTRA_BENCH -> GardenMath.BENCH_Y
            e == EXTRA_BIRDBATH -> GardenMath.BIRDBATH_Y
            else -> GardenMath.BUNNY_Y
        }

        /** Builds [count] places, reusing [previous] (a smaller or equal layout) so earlier places stay identical. */
        fun build(count: Int, previous: GardenLayout?): GardenLayout {
            val n = count.coerceIn(0, GardenMath.MAX_PLACED)
            val out = GardenLayout(n)
            var start = 0
            if (previous != null && previous.n <= n) {
                start = previous.n
                System.arraycopy(previous.x, 0, out.x, 0, start)
                System.arraycopy(previous.y, 0, out.y, 0, start)
                System.arraycopy(previous.h, 0, out.h, 0, start)
                System.arraycopy(previous.lean, 0, out.lean, 0, start)
                System.arraycopy(previous.kind, 0, out.kind, 0, start)
                System.arraycopy(previous.flip, 0, out.flip, 0, start)
                System.arraycopy(previous.phase, 0, out.phase, 0, start)
                System.arraycopy(previous.tuft, 0, out.tuft, 0, start)
                System.arraycopy(previous.tuftW, 0, out.tuftW, 0, start)
                System.arraycopy(previous.tuftFlip, 0, out.tuftFlip, 0, start)
            }
            for (i in start until n) out.place(i)
            out.order = out.sortOrder()
            return out
        }

        /** Minimum spacing (in flower heights) for flower [i]: the first flowers stand apart, later ones fill in. */
        private fun spacing(i: Int): Float = when {
            i < 40 -> 0.56f
            i < 100 -> 0.52f
            i < 200 -> 0.42f
            i < 320 -> 0.32f
            else -> 0.18f
        }

        private fun frac(v: Double): Double = v - Math.floor(v)
    }

    private fun place(i: Int) {
        val rnd = java.util.Random(0x2545F491L * (i + 1) + 977L)
        val need = spacing(i)
        var bestX = 0.62f
        var bestY = 0.80f
        var bestScore = -1f
        val lo = GardenMath.placeLo(i)
        val hi = GardenMath.placeHi()
        for (a in 0 until 48) {
            // R2 low-discrepancy sequence, jittered: even cover without clumps or grid lines.
            val k = (i + a * 1031).toDouble()
            val ju = (rnd.nextFloat() - 0.5f) * 0.05f
            val jv = (rnd.nextFloat() - 0.5f) * 0.05f
            val u = frac(0.5 + k * 0.7548776662466927 + ju).toFloat()
            val v = frac(0.5 + k * 0.5698402909980532 + jv).toFloat()
            // The first flowers fill the heart (the opening view), more of them in front; then the bed spreads left.
            val px = lo + u * (hi - lo)
            val top = GardenMath.minY(px)
            val py = top + Math.pow(v.toDouble(), 0.75).toFloat() * (GardenMath.BOTTOM - top)
            if (!GardenMath.inMeadow(px, py) || GardenMath.inFootprint(px, py)) continue
            val ph = GardenMath.flowerH(py)
            var score = Float.MAX_VALUE
            for (j in 0 until i) {
                val dx = (px - x[j]) * 1.5f
                val dy = py - y[j]
                val req = need * 0.5f * (ph + h[j])
                val s = sqrt(dx * dx + dy * dy) / req
                if (s < score) score = s
                if (score < bestScore) break
            }
            if (score > bestScore) {
                bestScore = score
                bestX = px
                bestY = py
            }
            if (score >= 1f) break
        }
        x[i] = bestX
        y[i] = bestY
        h[i] = GardenMath.flowerH(bestY) * (0.9f + 0.2f * rnd.nextFloat())
        lean[i] = (rnd.nextFloat() - 0.5f) * 12f
        var kd = rnd.nextInt(GardenMath.KINDS)
        if (i > 0 && kd == kind[i - 1]) kd = rnd.nextInt(GardenMath.KINDS)
        kind[i] = kd
        flip[i] = rnd.nextBoolean()
        phase[i] = rnd.nextFloat() * 6.2831855f
        val tk = rnd.nextInt(GardenMath.TUFTS)
        tuft[i] = tk
        tuftW[i] = GardenMath.TUFT_W[tk] * (0.85f + 0.3f * rnd.nextFloat())
        tuftFlip[i] = rnd.nextBoolean()
    }

    private fun sortOrder(): IntArray {
        val total = n + EXTRAS
        val keys = FloatArray(total)
        val ids = IntArray(total)
        for (i in 0 until n) {
            keys[i] = y[i]
            ids[i] = i
        }
        for (e in 0 until EXTRAS) {
            keys[n + e] = extraY(e)
            ids[n + e] = -1 - e
        }
        val idx = (0 until total).sortedWith(compareBy<Int>({ keys[it] }, { ids[it] })).toIntArray()
        val out = IntArray(total)
        for (k in 0 until total) out[k] = ids[idx[k]]
        return out
    }
}

/** One process-wide layout, extended as the garden grows (computing it is cheap, but never twice). */
internal object GardenLayouts {
    @Volatile
    private var last: GardenLayout? = null

    fun peek(count: Int): GardenLayout? {
        val l = last
        val n = count.coerceIn(0, GardenMath.MAX_PLACED)
        return if (l != null && l.n == n) l else null
    }

    /** Blocking (call off the main thread for big gardens). */
    fun get(count: Int): GardenLayout {
        val n = count.coerceIn(0, GardenMath.MAX_PLACED)
        synchronized(this) {
            val l = last
            if (l != null && l.n == n) return l
            val built = GardenLayout.build(n, if (l != null && l.n <= n) l else null)
            if (l == null || built.n >= l.n) last = built
            return built
        }
    }
}
