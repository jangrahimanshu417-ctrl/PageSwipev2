package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.6 Pip's tour: bubble and Pip placement around a spotlighted target, clamping, fallbacks. Pure logic only. */
class PipLayoutTest {

    // A 1080 x 2340 px phone with 40 px insets top and bottom and a 30 px edge margin.
    private val sl = 30f
    private val st = 110f
    private val sr = 1050f
    private val sb = 2230f

    private fun overlaps(ax: Float, ay: Float, aw: Float, ah: Float, bl: Float, bt: Float, br: Float, bb: Float): Boolean =
        ax < br && ax + aw > bl && ay < bb && ay + ah > bt

    private fun assertInsideSafe(p: PipLayout.Placement, bw: Float, bh: Float, pw: Float, ph: Float) {
        assertTrue(p.bubbleX >= sl - 0.01f && p.bubbleX + bw <= sr + 0.01f)
        assertTrue(p.bubbleY >= st - 0.01f && p.bubbleY + bh <= sb + 0.01f)
        assertTrue(p.pipX >= sl - 0.01f && p.pipX + pw <= sr + 0.01f)
        assertTrue(p.pipY >= st - 0.01f && p.pipY + ph <= sb + 0.01f)
    }

    @Test
    fun noTargetCentresPipAndBubbleSideBySide() {
        val p = PipLayout.placeBubble(sl, st, sr, sb, false, 0f, 0f, 0f, 0f, 600f, 400f, 250f, 300f, 40f, 0.36f)
        assertEquals(PipLayout.SIDE_CENTRE, p.side)
        assertTrue(p.fits)
        // Group of 250 + 40 + 600 = 890 px centred in 1020 px.
        assertEquals(sl + 65f, p.pipX, 0.01f)
        assertEquals(p.pipX + 250f + 40f, p.bubbleX, 0.01f)
        assertEquals((st + sb) / 2f, p.bubbleY + 200f, 0.01f)
        assertTrue(p.tailOnLeft)
        assertFalse(p.mirror)
        assertInsideSafe(p, 600f, 400f, 250f, 300f)
    }

    @Test
    fun zeroSizeTargetFallsBackToCentre() {
        val p = PipLayout.placeBubble(sl, st, sr, sb, true, 500f, 500f, 500f, 500f, 600f, 400f, 250f, 300f, 40f, 0.36f)
        assertEquals(PipLayout.SIDE_CENTRE, p.side)
    }

    @Test
    fun bottomBarPutsTheGroupAboveIt() {
        // Full-width tab bar at the bottom.
        val p = PipLayout.placeBubble(sl, st, sr, sb, true, 40f, 2040f, 1040f, 2210f, 640f, 420f, 220f, 300f, 40f, 0.36f)
        assertEquals(PipLayout.SIDE_ABOVE, p.side)
        assertTrue(p.fits)
        assertFalse(overlaps(p.bubbleX, p.bubbleY, 640f, 420f, 40f, 2040f, 1040f, 2210f))
        assertFalse(overlaps(p.pipX, p.pipY, 220f, 300f, 40f, 2040f, 1040f, 2210f))
        assertEquals(2040f - 40f, p.bubbleY + 420f, 0.01f)
        assertInsideSafe(p, 640f, 420f, 220f, 300f)
    }

    @Test
    fun topRightButtonOnAPhoneGoesBelowWithPipNearestIt() {
        // The settings button in the top-right corner; the group cannot fit to its left.
        val p = PipLayout.placeBubble(sl, st, sr, sb, true, 900f, 150f, 1020f, 270f, 640f, 420f, 220f, 300f, 40f, 0.36f)
        assertEquals(PipLayout.SIDE_BELOW, p.side)
        assertTrue(p.fits)
        assertTrue(p.pipX > p.bubbleX)
        assertTrue(p.mirror)
        assertFalse(p.tailOnLeft)
        assertEquals(sr, p.pipX + 220f, 0.01f)
        assertFalse(overlaps(p.bubbleX, p.bubbleY, 640f, 420f, 900f, 150f, 1020f, 270f))
        assertInsideSafe(p, 640f, 420f, 220f, 300f)
    }

    @Test
    fun wideCardGetsPipBesideItPointingLeft() {
        // A two-pane screen: the card in the left column, lots of room to its right.
        val l = 40f
        val r = 2400f
        val p = PipLayout.placeBubble(l, 80f, r, 1700f, true, 80f, 400f, 800f, 1400f, 800f, 500f, 260f, 360f, 40f, 0.27f)
        assertEquals(PipLayout.SIDE_RIGHT, p.side)
        assertTrue(p.mirror)
        assertEquals(840f, p.pipX, 0.01f)
        // Fingertip levelled with the upper part of the card.
        assertEquals(400f + 1000f * 0.3f, p.pipY + 0.27f * 360f, 0.01f)
        assertTrue(p.tailOnLeft)
        assertTrue(p.bubbleX >= p.pipX + 260f)
    }

    @Test
    fun railOnTheLeftKeepsTheBubbleOffIt() {
        val p = PipLayout.placeBubble(sl, st, 2300f, 1000f, true, 30f, 300f, 250f, 1000f, 700f, 400f, 200f, 260f, 40f, 0.27f)
        assertEquals(PipLayout.SIDE_RIGHT, p.side)
        assertFalse(overlaps(p.bubbleX, p.bubbleY, 700f, 400f, 30f, 300f, 250f, 1000f))
        assertFalse(overlaps(p.pipX, p.pipY, 200f, 260f, 30f, 300f, 250f, 1000f))
    }

    @Test
    fun bigCardWithNoRoomAnywhereIsClampedInsideTheSafeArea() {
        // A phone card filling nearly the whole screen: nothing fits, the group is clamped on screen.
        val p = PipLayout.placeBubble(sl, st, sr, sb, true, 50f, 300f, 1030f, 2000f, 640f, 420f, 220f, 300f, 40f, 0.27f)
        assertFalse(p.fits)
        assertInsideSafe(p, 640f, 420f, 220f, 300f)
        // It settles at the bottom, over the card's lower part: the top of the card stays in view.
        assertEquals(PipLayout.SIDE_BELOW, p.side)
        assertEquals(sb, p.bubbleY + 420f, 0.01f)
        assertEquals(sb, p.pipY + 300f, 0.01f)
        assertTrue(p.bubbleY > 300f + 1700f * 0.6f)
    }

    @Test
    fun tallCardNearTheBottomStillKeepsItsTopInView() {
        // More room above than below, but neither fits: the group still goes to the bottom of the safe area.
        val p = PipLayout.placeBubble(sl, st, sr, sb, true, 50f, 400f, 1030f, 2150f, 640f, 420f, 220f, 300f, 40f, 0.27f)
        assertFalse(p.fits)
        assertEquals(PipLayout.SIDE_BELOW, p.side)
        assertEquals(sb, p.bubbleY + 420f, 0.01f)
        assertInsideSafe(p, 640f, 420f, 220f, 300f)
    }

    @Test
    fun nothingFitsButAboveBarelyOverlapsGoesAbove() {
        // Above would cover only 20 px of the target, below would cover 420 px: above wins.
        val p = PipLayout.placeBubble(sl, st, sr, sb, true, 50f, 550f, 1030f, 2210f, 640f, 420f, 220f, 300f, 40f, 0.27f)
        assertFalse(p.fits)
        assertEquals(PipLayout.SIDE_ABOVE, p.side)
        assertInsideSafe(p, 640f, 420f, 220f, 300f)
    }

    @Test
    fun oversizedBubbleStartsAtTheSafeEdge() {
        val p = PipLayout.placeBubble(sl, st, sr, sb, false, 0f, 0f, 0f, 0f, 5000f, 5000f, 220f, 300f, 40f, 0.36f)
        assertEquals(sl, p.bubbleX, 0.01f)
        assertEquals(st, p.bubbleY, 0.01f)
        assertFalse(p.tailY.isNaN())
    }

    @Test
    fun tailStaysOnTheBubble() {
        val p = PipLayout.placeBubble(sl, st, sr, sb, true, 40f, 2040f, 1040f, 2210f, 640f, 60f, 220f, 300f, 40f, 0.36f)
        assertTrue(p.tailY >= 0f && p.tailY <= 60f)
    }

    @Test
    fun clampHandlesTooLargeItemsAndNaN() {
        assertEquals(10f, PipLayout.clamp(50f, 10f, 5f), 0f)
        assertEquals(10f, PipLayout.clamp(Float.NaN, 10f, 20f), 0f)
        assertEquals(20f, PipLayout.clamp(25f, 10f, 20f), 0f)
    }

    @Test
    fun bubbleWidthLeavesRoomForPip() {
        assertEquals(800f, PipLayout.bubbleMaxWidth(2000f, 260f, 40f, 800f, 400f), 0f)
        assertEquals(700f, PipLayout.bubbleMaxWidth(1000f, 260f, 40f, 800f, 400f), 0f)
        // A very narrow cover screen still gets a readable bubble.
        assertEquals(400f, PipLayout.bubbleMaxWidth(600f, 260f, 40f, 800f, 400f), 0f)
        assertEquals(300f, PipLayout.bubbleMaxWidth(300f, 260f, 40f, 800f, 400f), 0f)
    }

    @Test
    fun targetUsabilityRejectsTinyOffscreenAndNaN() {
        assertTrue(PipLayout.targetUsable(100f, 100f, 500f, 900f, 1080f, 2340f, 96f))
        assertFalse(PipLayout.targetUsable(0f, 0f, 0f, 0f, 1080f, 2340f, 96f))
        assertFalse(PipLayout.targetUsable(100f, 100f, 150f, 900f, 1080f, 2340f, 96f))
        assertFalse(PipLayout.targetUsable(100f, 2300f, 500f, 3300f, 1080f, 2340f, 96f))
        assertFalse(PipLayout.targetUsable(Float.NaN, 0f, 500f, 900f, 1080f, 2340f, 96f))
    }

    @Test
    fun tabCentresSpreadAlongABarAndStackOnARail() {
        val first = PipLayout.tabCentre(0, 5, 0f, 0f, 1000f, 100f, 0f, 0f)
        val last = PipLayout.tabCentre(4, 5, 0f, 0f, 1000f, 100f, 0f, 0f)
        assertEquals(100f, first.first, 0.01f)
        assertEquals(900f, last.first, 0.01f)
        assertEquals(50f, first.second, 0.01f)
        val rail = PipLayout.tabCentre(2, 5, 0f, 100f, 200f, 1000f, 20f, 150f)
        assertEquals(100f, rail.first, 0.01f)
        assertEquals(100f + 20f + 375f, rail.second, 0.01f)
        // Out-of-range index is clamped, never off the bar.
        val clamped = PipLayout.tabCentre(9, 5, 0f, 100f, 200f, 400f, 20f, 150f)
        assertTrue(clamped.second <= 400f)
    }

    @Test
    fun flightArcStartsAndEndsOnItsPointsAndRises() {
        val lift = PipLayout.arcLift(0f, 1000f, 500f, 1000f)
        assertEquals(140f, lift, 0.5f)
        // Long flights arc no higher than 260 px.
        assertEquals(260f, PipLayout.arcLift(0f, 1000f, 2000f, 1000f), 0.01f)
        assertEquals(1000f, PipLayout.arcY(1000f, 1000f, 0f, lift), 0.01f)
        assertEquals(1000f, PipLayout.arcY(1000f, 1000f, 1f, lift), 0.01f)
        assertTrue(PipLayout.arcY(1000f, 1000f, 0.5f, lift) < 1000f)
        assertEquals(500f, PipLayout.arcX(0f, 1000f, 0.5f), 0.01f)
        assertEquals(1000f, PipLayout.arcX(0f, 1000f, 3f), 0.01f)
    }
}
