package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.5 room-view magic: the shuffled cycle of moments and its calm gaps. Pure logic only. */
class MagicDirectorTest {

    private class Play(val moment: Int, val start: Float)

    private fun run(moments: IntArray, visit: Int, seconds: Float): List<Play> {
        val d = MagicDirector()
        d.reset(visit)
        val plays = ArrayList<Play>()
        var t = 0f
        var current = -1
        while (t < seconds) {
            d.update(moments, t)
            if (d.moment >= 0 && (current < 0 || d.startAt != plays.last().start)) {
                plays.add(Play(d.moment, d.startAt))
            }
            current = d.moment
            t += 0.05f
        }
        return plays
    }

    @Test
    fun firstMomentComesSoonAndNeverRepeatsBackToBack() {
        for (visit in 0 until 6) {
            val plays = run(intArrayOf(MAGIC_BOOK, MAGIC_QUILL, MAGIC_LIGHT, MAGIC_LETTERS), visit, 900f)
            assertTrue(plays.size > 20)
            assertTrue(plays[0].start >= 4f && plays[0].start < 4.2f)
            for (i in 1 until plays.size) {
                assertNotEquals(plays[i - 1].moment, plays[i].moment)
                val gap = plays[i].start - (plays[i - 1].start + magicMomentLength(plays[i - 1].moment))
                assertTrue("gap $gap", gap >= 4.9f && gap <= 12.2f)
            }
        }
    }

    @Test
    fun everyCycleOfFourPlaysEachMomentOnce() {
        val plays = run(intArrayOf(MAGIC_BOOK, MAGIC_QUILL, MAGIC_LIGHT, MAGIC_LETTERS), 1, 900f)
        var c = 0
        while (c + 4 <= plays.size) {
            val seen = BooleanArray(4)
            for (i in c until c + 4) seen[plays[i].moment] = true
            for (k in 0 until 4) assertTrue(seen[k])
            c += 4
        }
    }

    @Test
    fun aRoomWithOneMomentStillPlaysIt() {
        val plays = run(intArrayOf(MAGIC_LIGHT), 0, 120f)
        assertTrue(plays.size >= 3)
        for (p in plays) assertEquals(MAGIC_LIGHT, p.moment)
    }
}
