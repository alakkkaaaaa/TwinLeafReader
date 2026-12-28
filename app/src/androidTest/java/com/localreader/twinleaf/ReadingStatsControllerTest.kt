package com.localreader.twinleaf

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.localreader.twinleaf.data.LibraryRepository
import com.localreader.twinleaf.stats.BookReadingStats
import com.localreader.twinleaf.stats.ReadingStatsCodec
import com.localreader.twinleaf.ui.ReaderController
import com.localreader.twinleaf.ui.ReaderState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ReadingStatsControllerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun clear() {
        File(context.filesDir, "stats").deleteRecursively()
        context.getSharedPreferences("twinleaf_library", 0).edit().clear().commit()
    }

    @Test fun openStatsAndBackReturnToShelf() {
        val c = ReaderController(context)
        c.openStats()
        assertEquals(ReaderState.Stats, c.state)
        c.onBack()
        assertEquals(ReaderState.Shelf, c.state)
        c.dispose()
    }

    @Test fun noteOpenDoesNotCreateStatsFile() {
        val note = LibraryRepository(context).createNote("note", null)
        val c = ReaderController(context)
        runBlocking { c.open(note) }
        assertTrue(c.state is ReaderState.Note)
        assertFalse(File(context.filesDir, "stats/v1/${note.id}.json").exists())
        c.dispose()
    }

    @Test fun openFromStatsReturnsToStatsAfterClose() {
        val note = LibraryRepository(context).createNote("note", null)
        val c = ReaderController(context)
        runBlocking { c.openFromStats(note) }
        assertTrue(c.state is ReaderState.Note)
        c.closeBook()
        assertEquals(ReaderState.Stats, c.state)
        c.dispose()
    }

    @Test fun removeBookDeletesStatsFile() {
        val note = LibraryRepository(context).createNote("note", null)
        val file = File(context.filesDir, "stats/v1/${note.id}.json").apply {
            parentFile!!.mkdirs()
            writeText(ReadingStatsCodec.encode(BookReadingStats(note.id, days = mapOf(LocalDate.now() to 60_000))))
        }
        val c = ReaderController(context)
        c.refreshLibrary()
        c.removeBook(note)
        val end = SystemClock.uptimeMillis() + 5000
        while (file.exists() && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
        assertFalse(file.exists())
        c.dispose()
    }
}
