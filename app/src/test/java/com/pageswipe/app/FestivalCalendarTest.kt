package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class FestivalCalendarTest {

    @Test
    fun newYearSpansTheYearRollover() {
        assertEquals(SeasonDecor.NEW_YEAR, FestivalCalendar.decorFor(LocalDate.of(2026, 12, 31)))
        assertEquals(SeasonDecor.NEW_YEAR, FestivalCalendar.decorFor(LocalDate.of(2027, 1, 1)))
        assertEquals(SeasonDecor.NEW_YEAR, FestivalCalendar.decorFor(LocalDate.of(2027, 1, 2)))
        assertEquals(SeasonDecor.WINTER_FROST, FestivalCalendar.decorFor(LocalDate.of(2027, 1, 3)))
        assertEquals(SeasonDecor.CHRISTMAS, FestivalCalendar.decorFor(LocalDate.of(2026, 12, 25)))
    }

    @Test
    fun movingFestivalsBeatTheSeason() {
        assertEquals(SeasonDecor.DIWALI, FestivalCalendar.decorFor(LocalDate.of(2026, 11, 8)))
        assertEquals(SeasonDecor.EID_AL_FITR, FestivalCalendar.decorFor(LocalDate.of(2033, 12, 24)))
        assertEquals(SeasonDecor.EID_AL_FITR, FestivalCalendar.decorFor(LocalDate.of(2033, 1, 2)))
    }

    @Test
    fun theDecorIsRecheckedJustAfterMidnight() {
        assertEquals(65_000L, FestivalCalendar.millisToNextCheck(LocalDateTime.of(2026, 12, 31, 23, 59, 0)))
        assertEquals(30L * 60L * 1000L, FestivalCalendar.millisToNextCheck(LocalDateTime.of(2027, 1, 1, 0, 0, 0)))
    }

    @Test
    fun festivalLoopsAreSeamlessAtTheClockWrap() {
        // The room clock (RoomLife.kt LifeClock) wraps every 16200 s; every festival loop runs a whole number of times in it.
        assertEquals(16200f, FestivalLoop.WRAP, 0f)
        val tau = 6.2831855f
        // The rates Festivals.kt uses (cycles a second), with the particles' speeds 0.5..1.5.
        val base = floatArrayOf(
            8.3f / tau, 13.1f / tau, 2.1f / tau, 1.3f / tau, 0.25f / tau, 0.2f / tau, 1.1f / tau, 0.002f
        )
        val perSpeed = floatArrayOf(0.8f / tau, 0.008f / 1.2f, 0.035f, 0.9f / tau, 0.25f, 0.03f, 0.018f, 0.7f / tau)
        val rates = ArrayList<Float>()
        for (r in base) rates.add(r)
        for (r in perSpeed) for (k in 0..10) rates.add(r * (0.5f + k / 10f))
        for (rate in rates) {
            val n = FestivalLoop.cycles(rate)
            assertTrue(n >= 1)
            // Its period divides the wrap exactly, and it is close to the rate asked for.
            val period = 16200.0 / n
            assertEquals(0.0, 16200.0 - period * n, 1e-6)
            assertTrue("rate $rate -> $n", kotlin.math.abs(n / 16200.0 - rate) / rate < 0.015)
            // Same phase either side of the wrap (just before 16200 s and just after 0 s).
            val before = FestivalLoop.frac(16200f - 0.004f, n)
            val after = FestivalLoop.frac(0f, n)
            var gap = kotlin.math.abs(after - before)
            if (gap > 0.5f) gap = 1f - gap
            assertTrue("rate $rate: $before -> $after", gap <= n * 0.004f / 16200f + 0.002f)
            for (k in 0..50) {
                val f = FestivalLoop.frac(k * 317.3f, n)
                assertTrue(f >= 0f && f < 1f)
            }
        }
        assertEquals(0f, FestivalLoop.drift(0f, 0.035f), 0f)
        assertEquals(0f, FestivalLoop.angle(0f, 8.3f), 0f)
        assertEquals(0f, FestivalLoop.frac(16200f, 7), 0f)
    }
}
