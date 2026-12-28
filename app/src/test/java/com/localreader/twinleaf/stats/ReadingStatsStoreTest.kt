package com.localreader.twinleaf.stats

import com.localreader.twinleaf.data.LibraryBook
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.CoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

class ReadingStatsStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private fun dir() = File(temp.root, "stats/v1")
    private fun wall(date: LocalDate = LocalDate.of(2026, 12, 6)) =
        date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun newStore(directory: File, now: Long = wall()) =
        ReadingStatsStore(directory, wallClock = { now }, zone = ZoneOffset.UTC)
    private fun book(id: String, progress: Float = 0f, format: String = "PDF") =
        LibraryBook(id, "file:///$id.pdf", id, format, null, progress = progress, lastOpenedAt = 1234L)
    private fun ready(store: ReadingStatsStore, books: List<LibraryBook> = emptyList()) =
        runBlocking { store.start(books); store.awaitReady() }

    @Test fun persistsTimeAndReloadsSnapshot() {
        val d = dir()
        val store = newStore(d)
        ready(store)
        val day = LocalDate.of(2026, 12, 6)
        runBlocking {
            store.addTime("b1", mapOf(day to 90_000))
            store.flushNow()
        }
        assertEquals(90_000L, store.snapshot().totalMs)
        val reopened = newStore(d)
        ready(reopened)
        assertEquals(90_000L, reopened.snapshot().totalMs)
    }

    @Test fun pendingTimeBeforeReadyMergesWithExistingFile() {
        val d = dir().apply { mkdirs() }
        val day = LocalDate.of(2026, 12, 6)
        File(d, "b1.json").writeText(
            ReadingStatsCodec.encode(BookReadingStats("b1", days = mapOf(day to 60_000), totalMs = 60_000))
        )
        val store = newStore(d) // not started yet
        store.addTime("b1", mapOf(day to 30_000))
        ready(store, listOf(book("b1")))
        runBlocking { store.flushNow() }
        assertEquals(90_000L, store.snapshot().totalMs)
    }

    @Test fun removeBookBeforeReadyIsAppliedAfterLoad() {
        val d = dir().apply { mkdirs() }
        File(d, "b1.json").writeText(
            ReadingStatsCodec.encode(BookReadingStats("b1", days = mapOf(LocalDate.of(2026, 12, 6) to 60_000)))
        )
        val store = newStore(d)
        store.removeBook("b1")
        ready(store, listOf(book("b1")))
        runBlocking { store.flushNow() }
        assertTrue(store.snapshot().books.isEmpty())
        assertFalse(File(d, "b1.json").exists())
    }

    @Test fun orphanFilesAreRemovedWhenLibraryLoaded() {
        val d = dir().apply { mkdirs() }
        val orphan = File(d, "orphan.json").apply { writeText(ReadingStatsCodec.encode(BookReadingStats("orphan"))) }
        val store = newStore(d)
        ready(store, listOf(book("b1")))
        runBlocking { store.flushNow() }
        assertFalse(orphan.exists())
    }

    @Test fun corruptAndUnsupportedFilesAreQuarantined() {
        val d = dir().apply { mkdirs() }
        File(d, "bad.json").writeText("not json")
        File(d, "future.json").writeText("""{"version":2,"bookId":"future","totalMs":0,"days":{}}""")
        val store = newStore(d)
        ready(store, listOf(book("bad"), book("future")))
        val snap = store.snapshot()
        assertTrue(snap.loadFailed)
        assertTrue(snap.books.isEmpty())
        val names = d.listFiles()!!.map { it.name }
        assertTrue(names.any { it.startsWith("bad.corrupt-") })
        assertTrue(names.any { it.startsWith("future.unsupported-v2-") })
    }

    @Test fun writeFailureKeepsDirtyDataUntilRetry() {
        val blocked = File(temp.root, "blocked").apply { writeText("x") }
        val store = newStore(blocked)
        ready(store)
        val day = LocalDate.of(2026, 12, 6)
        runBlocking {
            store.addTime("b1", mapOf(day to 60_000))
            store.flushNow()
        }
        assertTrue(store.snapshot().saveFailed)
        assertEquals(60_000L, store.snapshot().totalMs)
        blocked.delete()
        blocked.mkdirs()
        store.retry()
        runBlocking { store.flushNow() }
        assertFalse(store.snapshot().saveFailed)
        assertTrue(File(blocked, "b1.json").exists())
    }

    private class QueueDispatcher : CoroutineDispatcher() {
        val queue = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.addLast(block)
        }
        fun runAll() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }

    @Test fun mutationNotifiesAsynchronously() {
        val dispatcher = QueueDispatcher()
        var notifications = 0
        val store = ReadingStatsStore(
            dir(),
            wallClock = { wall() },
            zone = ZoneOffset.UTC,
            ioDispatcher = dispatcher,
            onChanged = { notifications++ },
        )
        store.start(emptyList())
        var guard = 0
        while (!store.snapshot().loaded && guard++ < 1_000) dispatcher.runAll()
        assertTrue(store.snapshot().loaded)
        val before = notifications
        store.addTime("b1", mapOf(LocalDate.of(2026, 12, 6) to 60_000))
        assertEquals(before, notifications)
        var guard2 = 0
        while (notifications == before && guard2++ < 1_000) dispatcher.runAll()
        assertTrue(notifications > before)
    }

    @Test fun snapshotAggregatesReadingDaysStreakAndAverage() {
        val store = newStore(dir())
        ready(store)
        runBlocking {
            store.addTime(
                "b1",
                mapOf(LocalDate.of(2026, 12, 6) to 120_000, LocalDate.of(2026, 12, 5) to 60_000),
            )
        }
        val snap = store.snapshot()
        assertEquals(180_000L, snap.totalMs)
        assertEquals(2, snap.readingDays)
        assertEquals(90_000L, snap.averagePerReadingDayMs)
        assertEquals(2, snap.currentStreak)
        assertEquals(0, snap.finishedCount)
    }
}
