package com.localreader.twinleaf

import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.localreader.twinleaf.data.LibraryRepository
import com.localreader.twinleaf.stats.BookReadingStats
import com.localreader.twinleaf.stats.ReadingStatsCodec
import com.localreader.twinleaf.ui.ReaderController
import com.localreader.twinleaf.ui.ReaderState
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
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

    private fun pdfFixture(): File {
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, "stats-controller-${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(400f, 600f))
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font.HELVETICA, 18f)
                stream.newLineAtOffset(40f, 550f)
                stream.showText("Stats controller fixture")
                stream.endText()
            }
            doc.save(file)
        }
        return file
    }

    @Test fun backgroundDuringOpenDoesNotStartTimer() {
        val pdf = pdfFixture()
        val uri = Uri.fromFile(pdf)
        val c = ReaderController(context)
        c.onAppBackground()
        runBlocking { c.open(uri) }
        assertTrue(c.state is ReaderState.Ready)
        val bookId = (c.state as ReaderState.Ready).record.id
        SystemClock.sleep(1_000)
        c.closeBook()
        val file = File(context.filesDir, "stats/v1/$bookId.json")
        val end = SystemClock.uptimeMillis() + 1_000
        while (!file.exists() && SystemClock.uptimeMillis() < end) SystemClock.sleep(20)
        assertFalse(file.exists())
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
