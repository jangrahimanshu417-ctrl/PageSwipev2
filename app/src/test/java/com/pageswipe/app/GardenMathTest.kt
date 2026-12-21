package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.3.0 Lighter days garden: fixed flower places, what each flower remembers, time of day. Pure logic only. */
class GardenMathTest {

    @Test
    fun flowersKeepTheirPlacesAsTheGardenGrows() {
        val small = GardenLayout.build(12, null)
        val big = GardenLayout.build(60, small)
        val fresh = GardenLayout.build(60, null)
        for (i in 0 until 12) {
            assertEquals(small.x[i], big.x[i], 0f)
            assertEquals(small.y[i], big.y[i], 0f)
            assertEquals(small.kind[i], big.kind[i])
        }
        for (i in 0 until 60) {
            assertEquals(fresh.x[i], big.x[i], 0f)
            assertEquals(fresh.y[i], big.y[i], 0f)
            assertEquals(fresh.lean[i], big.lean[i], 0f)
            assertEquals(fresh.flip[i], big.flip[i])
        }
    }

    @Test
    fun flowersStayInTheMeadowAndOffTheMilestones() {
        val lay = GardenLayout.build(320, null)
        for (i in 0 until lay.n) {
            assertTrue("flower $i outside the meadow", GardenMath.inMeadow(lay.x[i], lay.y[i]))
            assertFalse("flower $i on a milestone", GardenMath.inFootprint(lay.x[i], lay.y[i]))
            assertTrue(lay.x[i] <= 0.80f && lay.x[i] >= GardenMath.VIEW_LO)
            assertTrue(lay.kind[i] in 0 until GardenMath.KINDS)
            assertTrue(lay.tuft[i] in 0 until GardenMath.TUFTS)
            assertTrue(lay.lean[i] >= -6f && lay.lean[i] <= 6f)
        }
        // Every flower and every milestone piece is drawn exactly once, back to front.
        assertEquals(lay.n + GardenLayout.EXTRAS, lay.order.size)
        assertEquals(lay.order.size, lay.order.toSet().size)
        assertEquals(GardenMath.STONES, GardenLayout.EXTRA_LANTERN)
        assertEquals(GardenMath.STONES, GardenMath.STONE_X.size)
        assertEquals(GardenMath.STONES, GardenMath.STONE_Y.size)
        assertEquals(GardenMath.STONES, GardenMath.STONE_ROT.size)
    }

    @Test
    fun theFirstFlowersFillTheOpeningView() {
        val lay = GardenLayout.build(38, null)
        var inHeart = 0
        for (i in 0 until lay.n) if (lay.x[i] > 0.545f && lay.x[i] < 0.835f) inHeart++
        assertTrue("only $inHeart of 38 in the heart", inHeart >= 25)
        for (i in 0 until 20) assertTrue(lay.x[i] >= 0.548f)
    }

    @Test
    fun furtherUpTheSlopeIsSmaller() {
        assertEquals(0.18615f, GardenMath.flowerH(0.98f), 0.0001f)
        assertEquals(0.03f, GardenMath.flowerH(0.3f), 0.0001f)
        assertTrue(GardenMath.flowerH(0.5f) < GardenMath.flowerH(0.9f))
        assertTrue(GardenMath.depth(0.6f, 0.5f) < GardenMath.depth(0.6f, 0.9f))
    }

    @Test
    fun eachFlowerRemembersItsDayAndTitleFromTheNewestEnd() {
        // Five flowers; only the last four days were kept, and titles began with the newest two.
        val days = longArrayOf(100L, 101L, 102L, 103L)
        val titles = listOf("Seven Down, Four Letters", "  ")
        assertEquals(-1L, GardenMath.dayOf(0, 5, days))
        assertEquals(100L, GardenMath.dayOf(1, 5, days))
        assertEquals(103L, GardenMath.dayOf(4, 5, days))
        assertNull(GardenMath.titleOf(2, 5, titles))
        assertEquals("Seven Down, Four Letters", GardenMath.titleOf(3, 5, titles))
        assertNull(GardenMath.titleOf(4, 5, titles))
        assertEquals(-1L, GardenMath.dayOf(5, 5, days))
    }

    @Test
    fun phoneLandscapeCoversTheWidthAndCropsTheSkyFirst() {
        // Portrait and tablets: the plate fills the height, no vertical pan.
        assertEquals(2400f, GardenMath.plateH(1080f, 2400f), 0.01f)
        assertEquals(0f, GardenMath.windowTopMax(2400f, 2400f), 0f)
        val tab = GardenMath.plateH(2560f, 1600f)
        assertEquals(GardenMath.windowTopMin(1600f, tab), GardenMath.windowTopMax(1600f, tab), 0f)
        assertEquals(1f, GardenMath.plateZoom(2560f, 1600f), 0f)
        assertEquals(1f, GardenMath.plateZoom(1600f, 2560f), 0f)
        // Phone landscape: closer than cover-fit; the window moves between the sky cut and the bottom edge.
        val zoom = GardenMath.plateZoom(2400f, 1080f)
        assertTrue("zoom $zoom", zoom >= 1.35f && zoom <= 1.5f)
        val ph = GardenMath.plateH(2400f, 1080f)
        assertEquals(1600f * zoom, ph, 0.01f)
        assertTrue(GardenMath.isZoomed(1080f, ph))
        assertEquals(GardenMath.SKY_CUT, GardenMath.windowTopMin(1080f, ph), 0.0001f)
        assertEquals(1f - 1080f / ph, GardenMath.windowTopMax(1080f, ph), 0.0001f)
        val open = GardenMath.openTop(1080f, ph, -1f)
        assertEquals(GardenMath.OPEN_TOP_ZOOMED, open, 0.0001f)
        assertTrue(open >= GardenMath.windowTopMin(1080f, ph) && open <= GardenMath.windowTopMax(1080f, ph))
        // Gliding to the can (the can chip) brings it into the window.
        val withCan = GardenMath.openTop(1080f, ph, GardenMath.CAN_Y)
        assertTrue(GardenMath.CAN_Y <= withCan + 1080f / ph)
    }

    @Test
    fun theCanStaysOnTheMeadowAndItsSpotRoundTrips() {
        assertTrue(GardenMath.canOnMeadow(GardenMath.CAN_X, GardenMath.CAN_Y))
        // Let go in the sky, the stream or off the plate: it lands back on the meadow.
        val tries = floatArrayOf(0.5f, 0.05f, 0.95f, 0.7f, 0.0f, 1.2f, 0.4f, 0.99f, 0.72f, 0.45f)
        var k = 0
        while (k < tries.size) {
            val x = GardenMath.canClampX(tries[k], tries[k + 1])
            val y = GardenMath.canClampY(x, tries[k + 1])
            assertTrue("($x, $y) off the meadow", GardenMath.canOnMeadow(x, y))
            assertTrue(x <= 0.80f && y < 1f)
            k += 2
        }
        val raw = GardenMath.formatCanPos(0.61234f, 0.88f)
        assertEquals("0.6123,0.88", raw)
        val back = GardenMath.parseCanPos(raw)!!
        assertEquals(0.6123f, back[0], 0.0001f)
        assertEquals(0.88f, back[1], 0.0001f)
        assertNull(GardenMath.parseCanPos(null))
        assertNull(GardenMath.parseCanPos("garden"))
        assertNull(GardenMath.parseCanPos("0.5"))
        val fixed = GardenMath.parseCanPos("0.95,0.10")!!
        assertTrue(GardenMath.canOnMeadow(fixed[0], fixed[1]))
    }

    @Test
    fun theCanIsBiggerAndScalesWithTheScreen() {
        // Phone portrait (411 x 891 dp; the plate fills the height): 1.5 x the 3.4 can.
        val phone = GardenMath.canScale(411f, 891f, GardenMath.plateH(411f, 891f))
        assertEquals(GardenMath.CAN_SCALE_PHONE, phone, 0.0001f)
        assertEquals(1.5f * GardenMath.canH(GardenMath.CAN_Y), GardenMath.canSize(GardenMath.CAN_Y, phone), 0.0001f)
        // A foldable's cover screen is a phone too; unfolded (840 x 900 dp) and tablets it grows, never past the cap.
        assertEquals(GardenMath.CAN_SCALE_PHONE, GardenMath.canScale(360f, 800f, GardenMath.plateH(360f, 800f)), 0.0001f)
        val unfolded = GardenMath.canScale(840f, 900f, GardenMath.plateH(840f, 900f))
        val tabletP = GardenMath.canScale(800f, 1280f, GardenMath.plateH(800f, 1280f))
        val tabletL = GardenMath.canScale(1280f, 800f, GardenMath.plateH(1280f, 800f))
        assertTrue(unfolded > 1.75f && unfolded <= GardenMath.CAN_SCALE_WIDE)
        assertTrue(tabletP > phone && tabletP < unfolded)
        assertEquals(GardenMath.CAN_SCALE_WIDE, tabletL, 0.0001f)
        // A short landscape window never gets a can taller than a quarter of its height (and never smaller than 3.4).
        val shortPh = GardenMath.plateH(891f, 411f)
        val short = GardenMath.canScale(891f, 411f, shortPh)
        assertTrue(short >= 1f)
        assertTrue(GardenMath.canSize(0.975f, short) * shortPh <= GardenMath.CAN_MAX_SCREEN * 411f + 0.01f)
        // High on the hill it stops shrinking, so it stays easy to see and grab.
        assertEquals(GardenMath.CAN_MIN_H * phone, GardenMath.canSize(0.42f, phone), 0.0001f)
        assertTrue(GardenMath.canSize(0.6f, phone) > GardenMath.canSize(0.45f, phone))
    }

    @Test
    fun aCarriedCanStaysExactlyUnderTheFinger() {
        val ay = 0.965f
        val hover = 0.85f
        val ph = 2400f
        val ys = floatArrayOf(-200f, 150f, 700f, 1100f, 1500f, 1900f, 2300f, 2600f)
        val gvs = floatArrayOf(-0.2f, 0.1f, 0.5f, 0.9f, 1.25f)
        val lifts = floatArrayOf(0f, 0.3f, 0.77f, 1f)
        val scales = floatArrayOf(1f, 1.5f, 1.85f)
        for (fy in ys) for (gv in gvs) for (lift in lifts) for (scale in scales) {
            val by = GardenMath.canCarryBaseY(fy, gv, lift, ay, hover, scale, ph)
            // Mirrors drawGardenCan: the drawn top, then the grabbed point on it.
            val ground = GardenMath.canSizePx(by, scale, ph)
            val ch = ground * (1f + 0.08f * lift)
            val grabbed = by - lift * hover * ground - ay * ch + gv * ch
            assertEquals("fy $fy gv $gv lift $lift scale $scale", fy, grabbed, 0.05f)
        }
    }

    @Test
    fun timeOfDayMilestonesAndVisitors() {
        assertEquals(GardenMath.BAND_NIGHT, GardenMath.band(4))
        assertEquals(GardenMath.BAND_MORNING, GardenMath.band(5))
        assertEquals(GardenMath.BAND_MIDDAY, GardenMath.band(10))
        assertEquals(GardenMath.BAND_GOLDEN, GardenMath.band(15))
        assertEquals(GardenMath.BAND_NIGHT, GardenMath.band(19))
        assertEquals(0, GardenMath.level(6))
        assertEquals(GardenMath.LEVEL_PATH, GardenMath.level(7))
        assertEquals(GardenMath.LEVEL_LANTERN, GardenMath.level(21))
        assertEquals(GardenMath.LEVEL_TREE, GardenMath.level(50))
        assertEquals(GardenMath.LEVEL_BIRDBATH, GardenMath.level(100))
        assertEquals(0, GardenMath.butterflies(0))
        assertEquals(1, GardenMath.butterflies(14))
        assertEquals(4, GardenMath.butterflies(200))
        assertEquals(8, GardenMath.fireflies(0))
        assertEquals(14, GardenMath.fireflies(10))
        assertEquals(27, GardenMath.fireflies(38))
        assertEquals(40, GardenMath.fireflies(500))
    }

    @Test
    fun aWateredBunnyFindsADrySpotNearby() {
        val lay = GardenLayout.build(40, null)
        val out = FloatArray(2)
        // Watered from the can at its right: it goes left, 0.06-0.10 away, onto the meadow, clear of the pieces.
        for (seed in 0 until 6) {
            val fx = GardenMath.BUNNY_X
            val fy = GardenMath.BUNNY_Y
            assertTrue(GardenMath.bunnyDrySpot(fx, fy, fx + 0.08f, fy + 0.05f, lay, lay.n, GardenMath.CAN_X, GardenMath.CAN_Y, seed, out))
            val d = kotlin.math.sqrt((out[0] - fx) * (out[0] - fx) + (out[1] - fy) * (out[1] - fy))
            assertTrue("distance $d", d >= GardenMath.BUNNY_HOP_MIN - 0.0001f && d <= GardenMath.BUNNY_HOP_MAX + 0.0001f)
            assertTrue("x ${out[0]} not away from the water", out[0] < fx)
            assertTrue(GardenMath.bunnyOk(out[0], out[1]))
            assertFalse(GardenMath.bunnyBlocked(out[0], out[1]))
            assertTrue("on a flower", GardenMath.bunnyClearance(out[0], out[1], lay, lay.n) >= 1f)
        }
        // Watered from the left: it goes right. From its night spots it always finds a place on the meadow too.
        assertTrue(GardenMath.bunnyDrySpot(GardenMath.BUNNY_X, GardenMath.BUNNY_Y, GardenMath.BUNNY_X - 0.1f, GardenMath.BUNNY_Y, lay, lay.n, -1f, -1f, 0, out))
        assertTrue(out[0] > GardenMath.BUNNY_X)
        val big = GardenLayout.build(320, null)
        val starts = floatArrayOf(
            GardenMath.sleepX(GardenMath.LEVEL_TREE), GardenMath.sleepY(GardenMath.LEVEL_TREE),
            GardenMath.sleepX(GardenMath.LEVEL_LANTERN), GardenMath.sleepY(GardenMath.LEVEL_LANTERN),
            0.45f, 0.8f, 0.7f, 0.93f,
        )
        var k = 0
        while (k < starts.size) {
            val fx = starts[k]
            val fy = starts[k + 1]
            for (seed in 0 until 3) {
                assertTrue(GardenMath.bunnyDrySpot(fx, fy, fx + 0.05f, fy, big, big.n, -1f, -1f, seed, out))
                assertTrue("($fx, $fy) -> (${out[0]}, ${out[1]})", GardenMath.bunnyOk(out[0], out[1]))
                val d = kotlin.math.sqrt((out[0] - fx) * (out[0] - fx) + (out[1] - fy) * (out[1] - fy))
                assertTrue(d >= GardenMath.BUNNY_HOP_MIN - 0.0001f && d <= GardenMath.BUNNY_HOP_MAX + 0.0001f)
                // Mostly sideways (within 48 degrees of level).
                assertTrue(kotlin.math.abs(out[1] - fy) <= 0.75f * d)
            }
            k += 2
        }
        // Off the meadow and on the pieces is never a dry spot.
        assertFalse(GardenMath.bunnyOk(0.9f, 0.5f))
        assertFalse(GardenMath.bunnyOk(GardenMath.BIRDBATH_X, GardenMath.BIRDBATH_Y))
        assertFalse(GardenMath.bunnyOk(GardenMath.STONE_X[4], GardenMath.STONE_Y[4]))
        assertEquals(2, GardenMath.bunnyHops(0.06f))
        assertEquals(3, GardenMath.bunnyHops(0.1f))
    }

    @Test
    fun theBunnyKeepsItsSizeAcrossPosesAndDepth() {
        // One bunny, day and night: the day bunny is unchanged at its spot; asleep it is the same bunny curled up.
        assertEquals(GardenMath.bunnyH(), GardenMath.bunnyH(GardenMath.BUNNY_Y), 0f)
        assertEquals(0.6f * GardenMath.flowerH(GardenMath.BUNNY_Y), GardenMath.bunnyH(), 0.00001f)
        assertEquals(GardenMath.BUNNY_SLEEP_PER_SIT * GardenMath.bunnyH(0.8f), GardenMath.sleepH(0.8f), 0.00001f)
        // v3.6.4: the same size wherever it stands (day or night, on the same spot or any other).
        for (i in 0..100) {
            val y = 0.3f + 0.7f * i / 100f
            val h = GardenMath.bunnyH(y)
            assertTrue(h > 0f && !h.isNaN())
            assertEquals("y $y", GardenMath.bunnyH(), h, 0.00001f)
        }
        // Asleep by the lantern or the bench it is back to its 3.5.1 size on screen (3.5.1 drew the sleeping sprite
        // 0.9 x a flower tall there; 3.5.2 had shrunk it to 0.71-0.79x of that).
        for (level in intArrayOf(GardenMath.LEVEL_LANTERN, GardenMath.LEVEL_TREE)) {
            val y = GardenMath.sleepY(level)
            val was351 = 0.9f * GardenMath.flowerH(y)
            val r = GardenMath.sleepH(y) / was351
            assertTrue("level $level: $r of 3.5.1", r >= 0.9f && r <= 1.1f)
        }
    }

    @Test
    fun dayAndNightBunnyNeverShowAtOnce() {
        assertEquals(1f, GardenMath.bunnyDayWeight(0f), 0f)
        assertEquals(0f, GardenMath.bunnyNightWeight(0f), 0f)
        assertEquals(0f, GardenMath.bunnyDayWeight(1f), 0f)
        assertEquals(1f, GardenMath.bunnyNightWeight(1f), 0f)
        var prevDay = 1f
        var prevNight = 0f
        for (i in 0..200) {
            val n = i / 200f
            val d = GardenMath.bunnyDayWeight(n)
            val k = GardenMath.bunnyNightWeight(n)
            // Through a day <-> night cross-fade one pose fades out before the other fades in: no double bunny.
            assertTrue("night $n: day $d, night $k", d == 0f || k == 0f)
            assertTrue(d <= prevDay && k >= prevNight)
            prevDay = d
            prevNight = k
        }
    }

    @Test
    fun aHopIsASoftArc() {
        assertEquals(0f, GardenMath.hopLift(0f), 0f)
        assertEquals(0f, GardenMath.hopLift(1f), 0f)
        assertEquals(1f, GardenMath.hopLift(0.5f), 0.0001f)
        assertEquals(0f, GardenMath.hopAlong(0f), 0f)
        assertEquals(1f, GardenMath.hopAlong(1f), 0.0001f)
        var prev = 0f
        for (i in 1..100) {
            val a = GardenMath.hopAlong(i / 100f)
            assertTrue(a >= prev)
            prev = a
        }
        // v3.6.4: the landing squash springs back (a touch deeper, a tiny overshoot) and ends exactly at rest; a whole
        // hop's squash (crouch, take-off, landing) is continuous, never deeper than ~0.94 and back to 0 at the end.
        assertEquals(1f, GardenMath.hopSpring(0f), 0f)
        assertEquals(0f, GardenMath.hopSpring(1f), 0f)
        var deepest = 0f
        var over = 0f
        var last = 0f
        for (i in 0..1000) {
            val c = GardenMath.HOP_CYCLE * i / 1000f
            val q = GardenMath.hopSquash(c, GardenMath.HOP_CROUCH, GardenMath.HOP_AIR, GardenMath.HOP_LAND, GardenMath.HOP_SQUASH)
            assertTrue("squash jumps at $c", kotlin.math.abs(q - last) < 0.005f)
            deepest = kotlin.math.max(deepest, q)
            over = kotlin.math.min(over, q)
            last = q
        }
        assertTrue(deepest >= GardenMath.HOP_SQUASH && deepest < 0.07f)
        assertTrue(over > -0.01f)
        assertEquals(0f, last, 0.0001f)
        // Turning round: a squash flip, full width at both ends, thinnest (never zero) half way, a tiny stretch.
        assertEquals(1f, GardenMath.bunnyTurnScaleX(0f), 0.0001f)
        assertEquals(1f, GardenMath.bunnyTurnScaleX(1f), 0.0001f)
        assertEquals(0.1f, GardenMath.bunnyTurnScaleX(0.5f), 0.0001f)
        assertEquals(1f, GardenMath.bunnyTurnScaleY(0f), 0f)
        assertEquals(1f, GardenMath.bunnyTurnScaleY(1f), 0f)
        for (i in 0..100) {
            assertTrue(GardenMath.bunnyTurnScaleX(i / 100f) >= 0.1f)
            assertTrue(GardenMath.bunnyTurnScaleY(i / 100f) >= 1f)
        }
    }

    @Test
    fun sittingAndLeapingSwapWithoutADoubleImage() {
        val pose = FloatArray(GardenMath.POSE_SIZE)
        for (night in booleanArrayOf(true, false)) {
            val len = GardenMath.bunnyReactionLength(night, 3, false)
            var prevHop = 0f
            var swaps = 0
            for (i in 0..(len * 1000f).toInt()) {
                GardenMath.bunnyPose(i / 1000f, night, 3, false, pose)
                val h = pose[GardenMath.POSE_HOP]
                // Never both at once: sitting or leaping.
                assertTrue("hop $h", h == 0f || h == 1f)
                if (h != prevHop) {
                    swaps++
                    // On the ground, at a squash peak.
                    assertTrue("lift ${pose[GardenMath.POSE_LIFT]}", pose[GardenMath.POSE_LIFT] < 0.02f)
                    assertTrue("sy ${pose[GardenMath.POSE_SY]}", pose[GardenMath.POSE_SY] < 0.95f)
                }
                prevHop = h
            }
            // Take-off and landing for each of the three hops.
            assertEquals(6, swaps)
        }
    }

    @Test
    fun theBunnysReactionNeverJumps() {
        val pose = FloatArray(GardenMath.POSE_SIZE)
        val prev = FloatArray(GardenMath.POSE_SIZE)
        // Largest change allowed per 1/240 s for each slot (path, lift, awake, hop, sx, sy, rot, turn, alpha, shade);
        // the asleep <-> awake and sitting <-> leaping swaps are clean cuts on purpose (no double image; checked
        // below and in sittingAndLeapingSwapWithoutADoubleImage), the rest are eased.
        val limit = floatArrayOf(0.02f, 0.02f, 1f, 1f, 0.01f, 0.015f, 1.2f, 0.04f, 0.02f, 0.05f)
        assertEquals(GardenMath.POSE_SIZE, limit.size)
        for (night in booleanArrayOf(true, false)) for (hops in 2..3) for (calm in booleanArrayOf(false, true)) {
            val len = GardenMath.bunnyReactionLength(night, hops, calm)
            GardenMath.bunnyRestPose(prev)
            GardenMath.bunnyPose(0f, night, hops, calm, pose)
            for (s in 0 until GardenMath.POSE_SIZE) assertEquals("start slot $s", prev[s], pose[s], 0.0001f)
            var lifted = false
            var leapt = false
            val steps = (len * 240f).toInt() + 24
            for (i in 1..steps) {
                GardenMath.bunnyPose(i / 240f, night, hops, calm, pose)
                for (s in 0 until GardenMath.POSE_SIZE) {
                    val jump = kotlin.math.abs(pose[s] - prev[s])
                    // calmMotion moves (and turns) it only while it is faded out.
                    val hidden = calm && pose[GardenMath.POSE_ALPHA] == 0f && prev[GardenMath.POSE_ALPHA] == 0f
                    if (!hidden) assertTrue("night $night hops $hops calm $calm slot $s at ${i / 240f}: $jump", jump <= limit[s])
                }
                val aw = pose[GardenMath.POSE_AWAKE]
                assertTrue("awake $aw", aw == 0f || aw == 1f)
                // By night asleep <-> sitting swap at a squash (it curls tighter, then pops up; it crouches, then lies down).
                if (night && aw != prev[GardenMath.POSE_AWAKE]) assertTrue("sy ${pose[GardenMath.POSE_SY]}", pose[GardenMath.POSE_SY] < 0.95f)
                if (pose[GardenMath.POSE_LIFT] > 0.15f) lifted = true
                if (pose[GardenMath.POSE_HOP] > 0.99f) leapt = true
                System.arraycopy(pose, 0, prev, 0, GardenMath.POSE_SIZE)
            }
            // It ends at rest on its new spot, facing its way.
            assertEquals(1f, pose[GardenMath.POSE_PATH], 0f)
            assertEquals(0f, pose[GardenMath.POSE_AWAKE], 0.0001f)
            assertEquals(0f, pose[GardenMath.POSE_LIFT], 0f)
            assertEquals(1f, pose[GardenMath.POSE_ALPHA], 0f)
            assertEquals(1f, pose[GardenMath.POSE_TURN], 0f)
            assertEquals(1f, pose[GardenMath.POSE_SY], 0.0001f)
            assertEquals(0f, pose[GardenMath.POSE_SHADE], 0f)
            assertEquals(!calm, lifted)
            assertEquals(!calm, leapt)
        }
    }
}
