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
        // Implemented in Task 5.
    }

    fun observeProgress(bookId: String, progress: Float, format: String) {
        // Implemented in Task 5.
    }

    fun backfill(books: List<LibraryBook>) {
        // Implemented in Task 5.
    }

    fun retry() {
        synchronized(stateLock) {
            loadFailed = false
            saveFailed = false
        }
        notifyChanged()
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
            notifyChanged()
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
