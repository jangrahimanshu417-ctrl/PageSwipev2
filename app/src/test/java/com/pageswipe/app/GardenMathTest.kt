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
