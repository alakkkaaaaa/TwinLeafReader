package com.localreader.twinleaf.stats

import com.localreader.twinleaf.data.LibraryBook
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

class FinishedBookTest {
    @get:Rule val temp = TemporaryFolder()
    private val today = LocalDate.of(2026, 12, 6)

    private fun wall() = today.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun newStore() = ReadingStatsStore(File(temp.root, "stats/v1"), wallClock = { wall() }, zone = ZoneOffset.UTC)
    private fun book(id: String, progress: Float = 0f, format: String = "PDF") =
        LibraryBook(id, "file:///$id.pdf", id, format, null, progress = progress, lastOpenedAt = 1234L)
    private fun ready(store: ReadingStatsStore, books: List<LibraryBook> = emptyList()) =
        runBlocking {
            store.start(books)
            store.awaitReady()
        }

    @Test fun autoFinishesAt999ProgressWith60Seconds() {
        val s = newStore()
        ready(s, listOf(book("b1")))
        runBlocking {
            s.addTime("b1", mapOf(today to 60_000))
            s.flushNow()
        }
        s.observeProgress("b1", 0.999f, "PDF")
        assertTrue(s.snapshot().books["b1"]!!.finished)
        assertNull(s.snapshot().books["b1"]!!.finishOverride)
    }

    @Test fun doesNotAutoFinishWith59Seconds() {
        val s = newStore()
        ready(s, listOf(book("b1")))
        runBlocking {
            s.addTime("b1", mapOf(today to 59_000))
            s.flushNow()
        }
        s.observeProgress("b1", 1f, "PDF")
        assertFalse(s.snapshot().books["b1"]!!.finished)
    }

    @Test fun manualUnfinishBlocksAutoFinish() {
        val s = newStore()
        ready(s, listOf(book("b1")))
        runBlocking {
            s.addTime("b1", mapOf(today to 60_000))
            s.flushNow()
        }
        s.setFinished("b1", false, manual = true)
        s.observeProgress("b1", 1f, "PDF")
        assertFalse(s.snapshot().books["b1"]!!.finished)
        assertEquals(false, s.snapshot().books["b1"]!!.finishOverride)
    }

    @Test fun manualFinishCreatesRecordWithoutTime() {
        val s = newStore()
        ready(s, listOf(book("b1")))
        s.setFinished("b1", true, manual = true, at = 999L)
        val record = s.snapshot().books["b1"]!!
        assertTrue(record.finished)
        assertEquals(999L, record.finishedAt)
        assertEquals(true, record.finishOverride)
        assertEquals(0L, record.totalMs)
    }

    @Test fun backfillMarksOnlyFullProgressNonNoteBooks() {
        val s = newStore()
        ready(s, listOf(book("pdf", 1f), book("note", 1f, "NOTE"), book("epub", .5f, "EPUB")))
        assertEquals(setOf("pdf"), s.snapshot().books.keys)
        assertTrue(s.snapshot().books["pdf"]!!.finished)
        assertEquals(1234L, s.snapshot().books["pdf"]!!.finishedAt)
        assertEquals(1, s.snapshot().finishedCount)
    }

    @Test fun zeroTimeFinishedRecordSurvivesUnfinish() {
        val s = newStore()
        ready(s, listOf(book("pdf", 1f)))
        s.setFinished("pdf", false, manual = true)
        assertTrue(s.snapshot().books.containsKey("pdf"))
        assertFalse(s.snapshot().books["pdf"]!!.finished)
    }

    @Test fun backfillIsIdempotentAndKeepsExistingOverride() {
        val d = File(temp.root, "stats/v1").apply { mkdirs() }
        File(d, "pdf.json").writeText(
            ReadingStatsCodec.encode(BookReadingStats("pdf", finished = false, finishOverride = false))
        )
        val s = ReadingStatsStore(d, wallClock = { wall() }, zone = ZoneOffset.UTC)
        ready(s, listOf(book("pdf", 1f)))
        assertFalse(s.snapshot().books["pdf"]!!.finished)
        assertEquals(false, s.snapshot().books["pdf"]!!.finishOverride)
    }

    @Test fun pendingSetFinishedBeforeReadyIsApplied() {
        val s = newStore()
        s.setFinished("pdf", true, manual = true)
        ready(s, listOf(book("pdf", 0f)))
        assertTrue(s.snapshot().books["pdf"]!!.finished)
        assertTrue(s.snapshot().books["pdf"]!!.finishOverride == true)
    }

    @Test fun pendingRemoveWinsOverBackfillForFullProgressBook() {
        val s = newStore()
        s.removeBook("pdf")
        ready(s, listOf(book("pdf", 1f)))
        runBlocking { s.flushNow() }
        assertFalse(s.snapshot().books.containsKey("pdf"))
        assertFalse(File(temp.root, "stats/v1/pdf.json").exists())
    }

    @Test fun pendingTimeBeforeReadyKeepsLegacyFinishedState() {
        val s = newStore()
        s.addTime("pdf", mapOf(today to 60_000))
        ready(s, listOf(book("pdf", 1f)))
        runBlocking { s.flushNow() }
        val record = s.snapshot().books["pdf"]!!
        assertTrue(record.finished)
        assertEquals(60_000L, record.totalMs)
    }

    @Test fun pendingObserveProgressBeforeReadyIsApplied() {
        val s = newStore()
        s.addTime("pdf", mapOf(today to 60_000))
        s.observeProgress("pdf", 1f, "PDF")
        ready(s, listOf(book("pdf", 1f)))
        assertTrue(s.snapshot().books["pdf"]!!.finished)
    }
}
