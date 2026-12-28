package com.localreader.twinleaf.stats

import java.time.LocalDate
import java.time.YearMonth

object ReadingStatsFormat {
    private val weekdays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "0 分钟"
        val totalMinutes = ms / 60_000L
        if (totalMinutes == 0L) return "不到 1 分钟"
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "$hours 小时 $minutes 分" else "$totalMinutes 分钟"
    }

    fun formatBarValue(ms: Long): String {
        if (ms <= 0L) return "—"
        return "${ms / 60_000L}m"
    }

    fun formatSelectedDay(day: LocalDate, ms: Long): String {
        val value = if (ms <= 0L) "无阅读" else formatDuration(ms)
        return "${weekdayLabel(day)} · $value"
    }

    fun formatCalendarSelection(day: LocalDate, ms: Long): String {
        val value = if (ms <= 0L) "无阅读" else formatDuration(ms)
        return "${formatMonthDay(day)} · $value"
    }

    fun formatMonthLabel(month: YearMonth): String = "${month.year} 年 ${month.monthValue} 月"

    fun formatMonthDay(day: LocalDate): String = "${day.monthValue}月${day.dayOfMonth}日"

    fun weekdayLabel(day: LocalDate): String = weekdays[day.dayOfWeek.value - 1]

    fun formatHeatDescription(day: LocalDate, ms: Long): String {
        val value = if (ms <= 0L) "无阅读" else "阅读" + formatDuration(ms).replace(" ", "")
        return "${formatMonthDay(day)}，$value"
    }
}
