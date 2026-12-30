package com.localreader.twinleaf.stats

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

object ReadingStatsMath {
    const val READING_DAY_THRESHOLD_MS: Long = 60_000L

    fun saturatingAdd(a: Long, b: Long): Long {
        if (b > 0 && a > Long.MAX_VALUE - b) return Long.MAX_VALUE
        if (b < 0 && a < Long.MIN_VALUE - b) return Long.MIN_VALUE
        return a + b
    }

    fun readingDays(byDay: Map<LocalDate, Long>, thresholdMs: Long = READING_DAY_THRESHOLD_MS): Int =
        byDay.values.count { it >= thresholdMs }

    fun averagePerReadingDayMs(totalMs: Long, readingDays: Int): Long =
        if (readingDays <= 0) 0L else totalMs / readingDays

    fun currentStreak(
        byDay: Map<LocalDate, Long>,
        today: LocalDate,
        thresholdMs: Long = READING_DAY_THRESHOLD_MS,
    ): Int {
        val todayValue = byDay[today] ?: 0L
        var date = if (todayValue >= thresholdMs) today else today.minusDays(1)
        var count = 0
        while ((byDay[date] ?: 0L) >= thresholdMs) {
            count++
            date = date.minusDays(1)
        }
        return count
    }

    fun weekDays(today: LocalDate): List<LocalDate> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (0L..6L).map { monday.plusDays(it) }
    }

    fun monthDays(today: LocalDate): List<LocalDate> {
        val yearMonth = YearMonth.from(today)
        return (1..yearMonth.lengthOfMonth()).map { LocalDate.of(today.year, today.month, it) }
    }

    fun periodTotal(byDay: Map<LocalDate, Long>, days: List<LocalDate>): Long =
        days.fold(0L) { total, date -> saturatingAdd(total, byDay[date] ?: 0L) }

    fun weekReadingDays(byDay: Map<LocalDate, Long>, today: LocalDate): Int =
        weekDays(today).count { (byDay[it] ?: 0L) >= READING_DAY_THRESHOLD_MS }

    fun barFraction(dayMs: Long, maxMs: Long): Float {
        if (dayMs <= 0L || maxMs <= 0L) return 0f
        return (dayMs.toDouble() / maxMs).toFloat().coerceIn(0.04f, 1f)
    }

    fun heatLevel(dayMs: Long, maxMs: Long): Int {
        if (dayMs <= 0L || maxMs <= 0L) return 0
        val ratio = dayMs.toDouble() / maxMs
        return when {
            ratio <= 0.25 -> 1
            ratio <= 0.50 -> 2
            ratio <= 0.75 -> 3
            else -> 4
        }
    }
}
