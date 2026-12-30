package com.localreader.twinleaf.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ReadingStatsFormatTest {
    @Test fun formatsDurationsAtMinuteAndHourBoundaries() {
        assertEquals("0 分钟", ReadingStatsFormat.formatDuration(0))
        assertEquals("不到 1 分钟", ReadingStatsFormat.formatDuration(59_999))
        assertEquals("1 分钟", ReadingStatsFormat.formatDuration(60_000))
        assertEquals("1 小时 0 分", ReadingStatsFormat.formatDuration(3_600_000))
        assertEquals("42 小时 18 分", ReadingStatsFormat.formatDuration(152_280_000))
    }

    @Test fun formatsCompactBarValuesAndEmptyState() {
        assertEquals("—", ReadingStatsFormat.formatBarValue(0))
        assertEquals("32m", ReadingStatsFormat.formatBarValue(1_920_000))
    }

    @Test fun formatsSelectedDayAndCalendarLabels() {
        val day = LocalDate.of(2026, 12, 5) // Saturday
        assertEquals("周六 · 48 分钟", ReadingStatsFormat.formatSelectedDay(day, 2_880_000))
        assertEquals("周六 · 无阅读", ReadingStatsFormat.formatSelectedDay(day, 0))
        assertEquals("12月5日 · 1 小时 12 分", ReadingStatsFormat.formatCalendarSelection(day, 4_320_000))
        assertEquals("2026 年 12 月", ReadingStatsFormat.formatMonthLabel(YearMonth.of(2026, 12)))
        assertEquals("12月5日", ReadingStatsFormat.formatMonthDay(day))
    }

    @Test fun formatsAccessibilityHeatText() {
        val day = LocalDate.of(2026, 12, 5)
        assertEquals("12月5日，阅读1小时12分", ReadingStatsFormat.formatHeatDescription(day, 4_320_000))
        assertEquals("12月5日，无阅读", ReadingStatsFormat.formatHeatDescription(day, 0))
    }
}
