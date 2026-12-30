package com.localreader.twinleaf.stats

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun interface MonotonicClock {
    fun now(): Long
}

fun interface WallClock {
    fun now(): Long
}

class ReadingTimeTracker(
    private val monotonic: MonotonicClock,
    private val wall: WallClock,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val flushIntervalMs: Long = FLUSH_MS,
    private val idleTimeoutMs: Long = IDLE_TIMEOUT_MS,
    private val onFlush: (bookId: String, days: Map<LocalDate, Long>) -> Unit,
) {
    companion object {
        const val TICK_MS = 15_000L
        const val FLUSH_MS = 30_000L
        const val IDLE_TIMEOUT_MS = 300_000L
    }

    private var bookId: String? = null
    private var counting = false
    private var lastAccountedElapsed = 0L
    private var lastAccountedWall = 0L
    private var activeUntilElapsed = 0L
    private val pendingByBook = mutableMapOf<String, MutableMap<LocalDate, Long>>()

    val activeBookId: String? get() = bookId
    val isCounting: Boolean get() = counting

    fun start(bookId: String) {
        if (this.bookId != null) {
            if (counting) account(monotonic.now())
            flush(this.bookId)
        }
        val now = monotonic.now()
        this.bookId = bookId
        lastAccountedElapsed = now
        lastAccountedWall = wall.now()
        activeUntilElapsed = now + idleTimeoutMs
        counting = true
    }

    fun pause() {
        if (!counting) return
        account(monotonic.now())
        counting = false
        flush(bookId)
    }

    fun resume() {
        if (bookId == null || counting) return
        val now = monotonic.now()
        lastAccountedElapsed = now
        lastAccountedWall = wall.now()
        activeUntilElapsed = now + idleTimeoutMs
        counting = true
    }

    fun stop() {
        val current = bookId
        if (current == null) {
            counting = false
            return
        }
        if (counting) account(monotonic.now())
        flush(current)
        counting = false
        bookId = null
    }

    fun noteInteraction() {
        if (!counting) return
        val now = monotonic.now()
        account(now)
        if (now > activeUntilElapsed) {
            lastAccountedElapsed = now
            lastAccountedWall = wall.now()
        }
        activeUntilElapsed = now + idleTimeoutMs
    }

    fun tick() {
        if (!counting) return
        account(monotonic.now())
        val pending = bookId?.let { pendingByBook[it]?.values?.fold(0L, ReadingStatsMath::saturatingAdd) } ?: 0L
        if (pending >= flushIntervalMs) flush(bookId)
    }

    private fun account(now: Long) {
        val current = bookId ?: return
        val end = minOf(now, activeUntilElapsed)
        if (end <= lastAccountedElapsed) return
        val delta = minOf(end - lastAccountedElapsed, idleTimeoutMs)
        if (delta <= 0L) {
            lastAccountedElapsed = end
            return
        }
        addSegment(current, delta, lastAccountedWall)
        lastAccountedElapsed = end
        lastAccountedWall += delta
    }

    private fun addSegment(bookId: String, deltaMs: Long, wallStart: Long) {
        val days = pendingByBook.getOrPut(bookId) { mutableMapOf() }
        var remaining = deltaMs
        var cursor = wallStart
        while (remaining > 0L) {
            val date = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
            val nextMidnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val take = if (nextMidnight > cursor) minOf(remaining, nextMidnight - cursor) else remaining
            days[date] = ReadingStatsMath.saturatingAdd(days[date] ?: 0L, take)
            remaining -= take
            cursor += take
        }
    }

    private fun flush(id: String?) {
        val key = id ?: return
        val days = pendingByBook[key] ?: return
        if (days.isEmpty()) {
            pendingByBook.remove(key)
            return
        }
        try {
            onFlush(key, days.toMap())
            pendingByBook.remove(key)
        } catch (_: Exception) {
            // Keep pending data for a later retry.
        }
    }
}
