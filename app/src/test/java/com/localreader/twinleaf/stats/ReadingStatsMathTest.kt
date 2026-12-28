package com.localreader.twinleaf.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadingStatsMathTest {
    private val d = LocalDate.of(2026, 12, 6)

    @Test fun countsOnlyDaysWithAtLeastOneMinute() {
        val byDay = mapOf(d to 59_999L, d.minusDays(1) to 60_000L, d.minusDays(2) to 0L, d.minusDays(3) to 120_000L)
        assertEquals(2, ReadingStatsMath.readingDays(byDay))
    }

    @Test fun averagesOverReadingDaysAndHandlesZero() {
        assertEquals(300_000L, ReadingStatsMath.averagePerReadingDayMs(600_000L, 2))
        assertEquals(0L, ReadingStatsMath.averagePerReadingDayMs(0L, 0))
    }

    @Test fun streakAnchorsToTodayThenYesterday() {
        assertEquals(3, ReadingStatsMath.currentStreak(mapOf(d to 60_000L, d.minusDays(1) to 60_000L, d.minusDays(2) to 60_000L), d))
        assertEquals(2, ReadingStatsMath.currentStreak(mapOf(d to 59_999L, d.minusDays(1) to 60_000L, d.minusDays(2) to 60_000L), d))
        assertEquals(0, ReadingStatsMath.currentStreak(mapOf(d to 0L, d.minusDays(1) to 59_999L, d.minusDays(2) to 60_000L), d))
    }

    @Test fun weekStartsOnMondayAndHasSevenDays() {
        val week = ReadingStatsMath.weekDays(d) // 2026-12-06 is Sunday
        assertEquals(LocalDate.of(2026, 11, 30), week.first())
        assertEquals(LocalDate.of(2026, 12, 6), week.last())
        assertEquals(7, week.size)
        assertEquals(LocalDate.of(2026, 11, 30), ReadingStatsMath.weekDays(LocalDate.of(2026, 11, 30)).first())
    }

    @Test fun monthDaysMatchCalendarLength() {
        assertEquals(31, ReadingStatsMath.monthDays(LocalDate.of(2026, 12, 6)).size)
        assertEquals(28, ReadingStatsMath.monthDays(LocalDate.of(2026, 2, 10)).size)
        assertEquals(LocalDate.of(2026, 12, 1), ReadingStatsMath.monthDays(d).first())
        assertEquals(LocalDate.of(2026, 12, 31), ReadingStatsMath.monthDays(d).last())
    }

    @Test fun periodTotalAndWeekReadingDays() {
        val byDay = mapOf(d to 120_000L, d.minusDays(1) to 60_000L, d.minusDays(7) to 500_000L)
        assertEquals(180_000L, ReadingStatsMath.periodTotal(byDay, ReadingStatsMath.weekDays(d)))
        assertEquals(2, ReadingStatsMath.weekReadingDays(byDay, d))
        assertEquals(Long.MAX_VALUE, ReadingStatsMath.saturatingAdd(Long.MAX_VALUE - 1, 10))
    }
}
