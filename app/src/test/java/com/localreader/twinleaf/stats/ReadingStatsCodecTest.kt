package com.localreader.twinleaf.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadingStatsCodecTest {
    private val today = LocalDate.of(2026, 12, 6)
    private val day = LocalDate.of(2026, 12, 5)
    private val stats = BookReadingStats(
        bookId = "book-1", totalMs = 180_000, days = mapOf(day to 180_000),
        lastReadAt = 1_000, finished = true, finishedAt = 2_000, finishOverride = null,
    )

    @Test fun roundTripsAllFields() {
        val result = ReadingStatsCodec.decode(ReadingStatsCodec.encode(stats), "book-1", today)
        assertEquals(ReadingStatsDecodeResult.Success(stats), result)
    }

    @Test fun recomputesTotalFromDays() {
        val json = """{"version":1,"bookId":"book-1","totalMs":999,"days":{"2026-12-05":60000,"2026-12-04":120000},"lastReadAt":0,"finished":false}"""
        val result = ReadingStatsCodec.decode(json, "book-1", today) as ReadingStatsDecodeResult.Success
        assertEquals(180_000L, result.stats.totalMs)
    }

    @Test fun damagedJsonReturnsCorrupt() {
        assertEquals(ReadingStatsDecodeResult.Corrupt, ReadingStatsCodec.decode("{", "book-1", today))
    }

    @Test fun ignoresInvalidAndFutureDays() {
        val json = """{"version":1,"bookId":"book-1","totalMs":0,"days":{"2026-12-01":60000,"bad":1000,"2026-12-02":-5,"2026-12-20":1000},"lastReadAt":0,"finished":false}"""
        val result = ReadingStatsCodec.decode(json, "book-1", today) as ReadingStatsDecodeResult.Success
        assertEquals(mapOf(LocalDate.of(2026, 12, 1) to 60_000L), result.stats.days)
        assertEquals(60_000L, result.stats.totalMs)
    }

    @Test fun unsupportedVersionIsReported() {
        val json = """{"version":2,"bookId":"book-1","totalMs":0,"days":{},"lastReadAt":0,"finished":false}"""
        assertEquals(ReadingStatsDecodeResult.UnsupportedVersion(2), ReadingStatsCodec.decode(json, "book-1", today))
    }

    @Test fun preservesFalseFinishOverride() {
        val result = ReadingStatsCodec.decode(
            ReadingStatsCodec.encode(stats.copy(finished = false, finishedAt = null, finishOverride = false)),
            "book-1", today,
        ) as ReadingStatsDecodeResult.Success
        assertEquals(false, result.stats.finishOverride)
    }
}
