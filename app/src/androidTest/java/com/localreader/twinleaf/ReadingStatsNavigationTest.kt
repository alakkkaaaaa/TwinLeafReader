package com.localreader.twinleaf

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.localreader.twinleaf.data.BookSessionFactory
import com.localreader.twinleaf.data.LibraryRepository
import com.localreader.twinleaf.stats.BookReadingStats
import com.localreader.twinleaf.stats.ReadingStatsCodec
import com.localreader.twinleaf.ui.TwinLeafApp
import com.localreader.twinleaf.ui.theme.TwinLeafTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ReadingStatsNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun clear() {
        File(context.filesDir, "stats").deleteRecursively()
        context.getSharedPreferences("twinleaf_library", 0).edit().clear().commit()
    }

    private fun pdfFixture(context: Context): File {
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, "stats-nav-${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(400f, 600f))
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font.HELVETICA, 18f)
                stream.newLineAtOffset(40f, 550f)
                stream.showText("Stats fixture")
                stream.endText()
            }
            doc.save(file)
        }
        return file
    }

    @Test fun statsIconOpensStatsAndBackReturnsToShelf() {
        compose.setContent { TwinLeafTheme { TwinLeafApp() } }
        compose.onNodeWithContentDescription("阅读统计").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("累计阅读").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("返回书架").performClick()
        compose.onNodeWithText("我的书架").assertIsDisplayed()
    }

    @Test fun openingBookFromStatsReturnsToStats() {
        val pdf = pdfFixture(context)
        val uri = Uri.fromFile(pdf)
        val repo = LibraryRepository(context)
        runBlocking { BookSessionFactory.open(context, uri).use { repo.addOrRefresh(it) } }
        val book = repo.load().first { it.uri == uri.toString() }
        File(context.filesDir, "stats/v1/${book.id}.json").apply {
            parentFile!!.mkdirs()
            writeText(
                ReadingStatsCodec.encode(
                    BookReadingStats(
                        book.id,
                        totalMs = 60_000,
                        days = mapOf(LocalDate.now() to 60_000),
                    )
                )
            )
        }
        compose.setContent { TwinLeafTheme { TwinLeafApp() } }
        compose.onNodeWithContentDescription("阅读统计").performClick()
        compose.onNodeWithText(pdf.nameWithoutExtension).performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithContentDescription("返回书架").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("返回书架").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("累计阅读").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("累计阅读").assertIsDisplayed()
    }
}
