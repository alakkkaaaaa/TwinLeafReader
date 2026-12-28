package com.localreader.twinleaf.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class ReadingTimeTrackerTest {
    private var elapsed = 0L
    private var wall = LocalDateTime.of(2026, 12, 6, 10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val flushed = mutableListOf<Pair<String, Map<LocalDate, Long>>>()

    private fun tracker() = ReadingTimeTracker(
        monotonic = { elapsed }, wall = { wall }, zone = ZoneOffset.UTC,
        onFlush = { id, days -> flushed += id to days },
    )

    private fun advance(ms: Long) {
        elapsed += ms
        wall += ms
    }

    private fun totalMs() = flushed.sumOf { (_, days) -> days.values.sum() }

    @Test fun accumulatesOnSameLocalDay() {
        val t = tracker()
        t.start("b1")
        advance(180_000)
        t.tick()
        t.stop()
        assertEquals(180_000L, totalMs())
        assertEquals(mapOf(LocalDate.of(2026, 12, 6) to 180_000L), flushed.first().second)
    }

    @Test fun idleStopsAtFiveMinutesAndInteractionRestartsWithoutBackfill() {
        val t = tracker()
        t.start("b1")
        advance(360_000)
        t.tick()
        advance(240_000)
        t.noteInteraction()
        advance(60_000)
        t.stop()
        assertEquals(360_000L, totalMs())
    }

    @Test fun pauseAndResumeDoNotDoubleCount() {
        val t = tracker()
        t.start("b1")
        advance(60_000)
        t.pause()
        advance(120_000)
        t.resume()
        advance(60_000)
        t.stop()
        assertEquals(120_000L, totalMs())
    }

    @Test fun splitsDurationAcrossMidnight() {
        wall = LocalDateTime.of(2026, 12, 6, 23, 59).toInstant(ZoneOffset.UTC).toEpochMilli()
        val t = tracker()
        t.start("b1")
        advance(120_000)
        t.stop()
        assertEquals(
            mapOf(LocalDate.of(2026, 12, 6) to 60_000L, LocalDate.of(2026, 12, 7) to 60_000L),
            flushed.first().second,
        )
    }

    @Test fun wallClockRollbackKeepsDuration() {
        val t = tracker()
        t.start("b1")
        elapsed += 60_000
        wall -= 300_000
        t.stop()
        assertEquals(60_000L, totalMs())
    }

    @Test fun singleTickLongerThanIdleIsClamped() {
        val t = tracker()
        t.start("b1")
        advance(3_600_000)
        t.tick()
        t.stop()
        assertEquals(300_000L, totalMs())
    }

    @Test fun flushFailureRetainsPendingTime() {
        var fail = true
        val t = ReadingTimeTracker({ elapsed }, { wall }, ZoneOffset.UTC, onFlush = { _, days ->
            if (fail) {
                fail = false
                error("disk busy")
            }
            flushed += "b1" to days
        })
        t.start("b1")
        advance(60_000)
        t.pause()
        advance(60_000)
        t.resume()
        advance(60_000)
        t.stop()
        assertEquals(120_000L, totalMs())
    }
}
