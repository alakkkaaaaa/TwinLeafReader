package com.localreader.twinleaf.stats

import java.time.LocalDate

enum class StatsPeriod { WEEK, MONTH }

enum class BookStatsFilter { ALL, READING, FINISHED }

data class BookReadingStats(
    val bookId: String,
    val totalMs: Long = 0L,
    val days: Map<LocalDate, Long> = emptyMap(),
    val lastReadAt: Long = 0L,
    val finished: Boolean = false,
    val finishedAt: Long? = null,
    val finishOverride: Boolean? = null,
)

data class DayReading(val date: LocalDate, val ms: Long)

data class ReadingStatsSnapshot(
    val books: Map<String, BookReadingStats> = emptyMap(),
    val totalMs: Long = 0L,
    val byDay: Map<LocalDate, Long> = emptyMap(),
    val finishedCount: Int = 0,
    val readingDays: Int = 0,
    val averagePerReadingDayMs: Long = 0L,
    val currentStreak: Int = 0,
    val lastFinishedBookId: String? = null,
    val loaded: Boolean = false,
    val loadFailed: Boolean = false,
    val saveFailed: Boolean = false,
)
