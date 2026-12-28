package com.localreader.twinleaf.stats

import com.localreader.twinleaf.data.LibraryBook
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ReadingStatsStore(
    directory: File,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onChanged: (ReadingStatsSnapshot) -> Unit = {},
) {
    private sealed interface Mutation {
        data class AddTime(val bookId: String, val days: Map<LocalDate, Long>) : Mutation
        data class Remove(val bookId: String) : Mutation
        data class SetFinished(
            val bookId: String,
            val finished: Boolean,
            val manual: Boolean,
            val at: Long,
        ) : Mutation
        data class Backfill(val books: List<LibraryBook>) : Mutation
        data class ObserveProgress(val bookId: String, val progress: Float, val format: String) : Mutation
    }

    private val files = StatsFile(directory)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val writer = Mutex()
    private val stateLock = Any()
    private val readySignal = CompletableDeferred<Unit>()
    private val records = mutableMapOf<String, BookReadingStats>()
    private val dirty = mutableSetOf<String>()
    private val deleted = mutableSetOf<String>()
    private val pending = mutableListOf<Mutation>()
    private var started = false
    private var ready = false
    private var closed = false
    private var loadFailed = false
    private var saveFailed = false

    fun start(books: List<LibraryBook>) {
        val shouldStart = synchronized(stateLock) {
            if (started) false else {
                started = true
                true
            }
        }
        if (!shouldStart) return
        scope.launch { loadInternal(books) }
    }

    suspend fun awaitReady() {
        readySignal.await()
    }

    suspend fun flushNow() {
        withContext(ioDispatcher) {
            writer.withLock { flushDirtyInternal() }
        }
    }

    fun snapshot(): ReadingStatsSnapshot = synchronized(stateLock) {
        val byDay = mutableMapOf<LocalDate, Long>()
        var totalMs = 0L
        var finishedCount = 0
        var lastFinishedBookId: String? = null
        var lastFinishedAt = Long.MIN_VALUE
        for (record in records.values) {
            totalMs = ReadingStatsMath.saturatingAdd(totalMs, record.totalMs)
            for ((date, ms) in record.days) {
                byDay[date] = ReadingStatsMath.saturatingAdd(byDay[date] ?: 0L, ms)
            }
            if (record.finished) {
                finishedCount++
                val at = record.finishedAt ?: 0L
                if (at > lastFinishedAt) {
                    lastFinishedAt = at
                    lastFinishedBookId = record.bookId
                }
            }
        }
        val readingDays = ReadingStatsMath.readingDays(byDay)
        ReadingStatsSnapshot(
            books = records.toMap(),
            totalMs = totalMs,
            byDay = byDay,
            finishedCount = finishedCount,
            readingDays = readingDays,
            averagePerReadingDayMs = ReadingStatsMath.averagePerReadingDayMs(totalMs, readingDays),
            currentStreak = ReadingStatsMath.currentStreak(byDay, today()),
            lastFinishedBookId = lastFinishedBookId,
            loaded = ready,
            loadFailed = loadFailed,
            saveFailed = saveFailed,
        )
    }

    fun addTime(bookId: String, days: Map<LocalDate, Long>) {
        val filtered = days.filterValues { it > 0L }
        if (filtered.isEmpty()) return
        mutate(Mutation.AddTime(bookId, filtered))
    }

    fun removeBook(bookId: String) {
        mutate(Mutation.Remove(bookId))
    }

    fun setFinished(
        bookId: String,
        finished: Boolean,
        manual: Boolean = true,
        at: Long = wallClock(),
    ) {
        mutate(Mutation.SetFinished(bookId, finished, manual, at))
    }

    fun observeProgress(bookId: String, progress: Float, format: String) {
        if (format.equals("NOTE", true)) return
        if (progress < 0.999f) return
        mutate(Mutation.ObserveProgress(bookId, progress, format))
    }

    fun backfill(books: List<LibraryBook>) {
        mutate(Mutation.Backfill(books))
    }

    fun retry() {
        synchronized(stateLock) {
            loadFailed = false
            saveFailed = false
        }
        scheduleFlush()
    }

    fun close() {
        val shouldClose = synchronized(stateLock) {
            if (closed) false else {
                closed = true
                true
            }
        }
        if (!shouldClose) return
        scope.launch(NonCancellable) {
            writer.withLock { flushDirtyInternal() }
            scope.cancel()
        }
    }

    private fun mutate(mutation: Mutation) {
        val changed = synchronized(stateLock) {
            if (!ready) {
                pending += mutation
                false
            } else {
                apply(mutation)
                true
            }
        }
        if (changed) {
            scheduleFlush()
        }
    }

    private fun apply(mutation: Mutation) {
        when (mutation) {
            is Mutation.AddTime -> {
                val existing = records[mutation.bookId] ?: BookReadingStats(mutation.bookId)
                val merged = existing.days.toMutableMap()
                for ((date, ms) in mutation.days) {
                    merged[date] = ReadingStatsMath.saturatingAdd(merged[date] ?: 0L, ms)
                }
                val total = merged.values.fold(0L) { acc, ms -> ReadingStatsMath.saturatingAdd(acc, ms) }
                records[mutation.bookId] = existing.copy(
                    totalMs = total,
                    days = merged,
                    lastReadAt = wallClock(),
                )
                deleted.remove(mutation.bookId)
                dirty.add(mutation.bookId)
            }
            is Mutation.Remove -> {
                records.remove(mutation.bookId)
                dirty.remove(mutation.bookId)
                deleted.add(mutation.bookId)
            }
            is Mutation.SetFinished -> {
                val existing = records[mutation.bookId]
                if (mutation.manual) {
                    val base = existing ?: if (mutation.finished) BookReadingStats(mutation.bookId) else return
                    records[mutation.bookId] = base.copy(
                        finished = mutation.finished,
                        finishedAt = if (mutation.finished) mutation.at else null,
                        finishOverride = mutation.finished,
                    )
                    deleted.remove(mutation.bookId)
                    dirty.add(mutation.bookId)
                } else {
                    if (existing == null) return
                    if (existing.finishOverride == false || existing.finished) return
                    records[mutation.bookId] = existing.copy(
                        finished = true,
                        finishedAt = mutation.at,
                        finishOverride = null,
                    )
                    deleted.remove(mutation.bookId)
                    dirty.add(mutation.bookId)
                }
            }
            is Mutation.Backfill -> applyBackfill(mutation.books)
            is Mutation.ObserveProgress -> {
                val existing = records[mutation.bookId] ?: return
                if (existing.finishOverride == false || existing.finished || existing.totalMs < 60_000L) return
                records[mutation.bookId] = existing.copy(
                    finished = true,
                    finishedAt = wallClock(),
                    finishOverride = null,
                )
                deleted.remove(mutation.bookId)
                dirty.add(mutation.bookId)
            }
        }
    }

    private fun applyBackfill(books: List<LibraryBook>) {
        for (book in books) {
            if (book.format.equals("NOTE", true)) continue
            if (book.progress < 0.999f) continue
            if (records.containsKey(book.id)) continue
            records[book.id] = BookReadingStats(
                bookId = book.id,
                lastReadAt = book.lastOpenedAt,
                finished = true,
                finishedAt = book.lastOpenedAt.takeIf { it > 0L } ?: wallClock(),
                finishOverride = null,
            )
            deleted.remove(book.id)
            dirty.add(book.id)
        }
    }

    private suspend fun loadInternal(books: List<LibraryBook>) {
        withContext(ioDispatcher) {
            val today = today()
            val loadedRecords = mutableMapOf<String, BookReadingStats>()
            var failed = false
            try {
                for (id in files.listBookIds()) {
                    val text = runCatching { files.read(id) }.getOrNull() ?: continue
                    when (val result = ReadingStatsCodec.decode(text, id, today)) {
                        is ReadingStatsDecodeResult.Success -> loadedRecords[id] = result.stats
                        is ReadingStatsDecodeResult.UnsupportedVersion -> {
                            runCatching { files.quarantine(id, "unsupported-v${result.version}", wallClock()) }
                            failed = true
                        }
                        is ReadingStatsDecodeResult.Corrupt -> {
                            val backupText = runCatching { files.readBackup(id) }.getOrNull()
                            val backupResult = backupText?.let { ReadingStatsCodec.decode(it, id, today) }
                            if (backupResult is ReadingStatsDecodeResult.Success) {
                                loadedRecords[id] = backupResult.stats
                            } else {
                                runCatching { files.quarantine(id, "corrupt", wallClock()) }
                                failed = true
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                failed = true
            }

            val presentIds = books.map { it.id }.toSet()
            synchronized(stateLock) {
                records.putAll(loadedRecords)
                loadFailed = failed
                if (books.isNotEmpty()) {
                    val orphans = records.keys.filter { it !in presentIds }
                    for (id in orphans) {
                        records.remove(id)
                        dirty.remove(id)
                        deleted.add(id)
                    }
                }
                applyBackfill(books)
                for (mutation in pending) apply(mutation)
                pending.clear()
                ready = true
            }
            readySignal.complete(Unit)
            writer.withLock { flushDirtyInternal() }
            notifyChanged()
        }
    }

    private suspend fun flushDirtyInternal() {
        val dirtySnapshot: Map<String, BookReadingStats>
        val deleteSnapshot: Set<String>
        synchronized(stateLock) {
            dirtySnapshot = dirty.mapNotNull { id -> records[id]?.let { id to it } }.toMap()
            deleteSnapshot = deleted.toSet()
        }

        var failed = false
        for ((id, stats) in dirtySnapshot) {
            try {
                files.write(id, ReadingStatsCodec.encode(stats))
                synchronized(stateLock) {
                    if (records[id] == stats) dirty.remove(id)
                    if (!records.containsKey(id)) dirty.remove(id)
                }
            } catch (_: Exception) {
                failed = true
            }
        }
        for (id in deleteSnapshot) {
            try {
                files.delete(id)
                synchronized(stateLock) { deleted.remove(id) }
            } catch (_: Exception) {
                failed = true
            }
        }
        synchronized(stateLock) {
            saveFailed = failed || dirty.isNotEmpty() || deleted.isNotEmpty()
            if (!failed && dirty.isEmpty() && deleted.isEmpty()) saveFailed = false
        }
        notifyChanged()
    }

    private fun scheduleFlush() {
        if (closed) return
        scope.launch { writer.withLock { flushDirtyInternal() } }
    }

    private fun notifyChanged() {
        onChanged(snapshot())
    }

    private fun today(): LocalDate =
        Instant.ofEpochMilli(wallClock()).atZone(zone).toLocalDate()
}
