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
}
