package com.localreader.twinleaf

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.localreader.twinleaf.data.LibraryBook
import com.localreader.twinleaf.ui.BookManagementDialog
import com.localreader.twinleaf.ui.LibraryScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadingStatsEntryTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun clear() {
        context.getSharedPreferences("twinleaf_library", 0).edit().clear().commit()
    }

    @Test fun statsIconCallsOnOpenStats() {
        var opened = false
        compose.setContent {
            MaterialTheme {
                LibraryScreen(books = emptyList(), onOpen = {}, onAdd = {}, onRemove = {}, onOpenStats = { opened = true })
            }
        }
        compose.onNodeWithContentDescription("阅读统计").performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun moreMenuContainsReadingStats() {
        var opened = false
        compose.setContent {
            MaterialTheme {
                LibraryScreen(books = emptyList(), onOpen = {}, onAdd = {}, onRemove = {}, onOpenStats = { opened = true })
            }
        }
        compose.onNodeWithContentDescription("书架更多").performClick()
        compose.onNodeWithText("阅读统计").performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun managementDialogShowsFinishedAction() {
        var marked: Boolean? = null
        compose.setContent {
            MaterialTheme {
                BookManagementDialog(
                    book = LibraryBook("b1", "file:///b1.pdf", "书", "PDF", null),
                    finished = false,
                    onChanged = {},
                    onDismiss = {},
                    onRemove = {},
                    onMarkFinished = { marked = it },
                )
            }
        }
        compose.onNodeWithText("标记为读完").performClick()
        compose.runOnIdle { assertEquals(true, marked) }
    }
}
