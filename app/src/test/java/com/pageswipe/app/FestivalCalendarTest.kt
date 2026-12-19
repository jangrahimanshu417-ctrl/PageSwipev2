package com.pageswipe.app

import org.junit.Assert.assertEquals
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
}
