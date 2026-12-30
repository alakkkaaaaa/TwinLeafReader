package com.localreader.twinleaf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.localreader.twinleaf.data.LibraryBook
import com.localreader.twinleaf.stats.BookReadingStats
import com.localreader.twinleaf.stats.ReadingStatsSnapshot
import com.localreader.twinleaf.stats.StatsPeriod
import com.localreader.twinleaf.ui.ReadingStatsScreen
import com.localreader.twinleaf.ui.ReadingStatsUiState
import com.localreader.twinleaf.ui.theme.LocalReaderDark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ReadingStatsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.now()
    private val finishedBook = LibraryBook("b1", "file:///b1.pdf", "置身事内", "PDF", null, progress = 1f)
    private val readingBook = LibraryBook("b2", "file:///b2.epub", "人类简史", "EPUB", null, progress = .82f)

    private fun snapshot(total: Long = 152_280_000) = ReadingStatsSnapshot(
        books = mapOf(
            "b1" to BookReadingStats(
                "b1", totalMs = 22_320_000, days = mapOf(today to 22_320_000),
                lastReadAt = 2, finished = true, finishedAt = 2,
            ),
            "b2" to BookReadingStats(
                "b2", totalMs = 10_800_000, days = mapOf(today to 10_800_000),
                lastReadAt = 1,
            ),
        ),
        totalMs = total,
        byDay = mapOf(today to 3_600_000),
        finishedCount = 1,
        readingDays = 86,
        averagePerReadingDayMs = 1_770_000,
        currentStreak = 7,
        lastFinishedBookId = "b1",
        loaded = true,
    )

    private val ui = mutableStateOf(ReadingStatsUiState())
    private var back = false
    private var marked: Pair<String, Boolean>? = null
    private var retried = 0

    private fun show(
        snapshot: ReadingStatsSnapshot = snapshot(),
        loading: Boolean = false,
        readFailed: Boolean = false,
    ) {
        compose.setContent {
            MaterialTheme {
                ReadingStatsScreen(
                    books = listOf(finishedBook, readingBook),
                    stats = snapshot,
                    loading = loading,
                    readFailed = readFailed,
                    saveFailed = false,
                    uiState = ui.value,
                    onUiStateChange = { ui.value = it },
                    listState = rememberLazyListState(),
                    onBack = { back = true },
                    onOpenBook = {},
                    onMarkFinished = { id, value -> marked = id to value },
                    onRetry = { retried++ },
                    onRefresh = {},
                )
            }
        }
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNode(hasScrollAction()).performScrollToNode(matcher)
    }

    @Test fun emptyStateShowsCopyAndBackButton() {
        show(ReadingStatsSnapshot(loaded = true))
        scrollTo(hasText("翻开一本书，阅读时长会记录在这里"))
        compose.onNodeWithText("翻开一本书，阅读时长会记录在这里").assertIsDisplayed()
        compose.onNodeWithText("去书架挑一本").performClick()
        compose.runOnIdle { assertTrue(back) }
    }

    @Test fun rendersHeroMetricsAndBookList() {
        show()
        listOf("42 小时 18 分", "已读完", "最近：置身事内", "阅读天数", "29 分钟")
            .forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("最近：置身事内").assertIsDisplayed()
        scrollTo(hasText("每本书阅读时长"))
        compose.onNodeWithText("每本书阅读时长").assertIsDisplayed()
        scrollTo(hasContentDescription("管理《置身事内》"))
        compose.onNodeWithText("置身事内").assertExists()
        compose.onNodeWithText("6 小时 12 分").assertExists()
    }

    @Test fun periodSwitchResetsSelectedDay() {
        ui.value = ReadingStatsUiState(selectedDayEpochDay = today.minusDays(1).toEpochDay())
        show()
        scrollTo(hasTestTag("stats-period-MONTH"))
        compose.onNodeWithTag("stats-period-MONTH").performClick()
        compose.runOnIdle {
            assertEquals(StatsPeriod.MONTH, ui.value.period)
            assertNull(ui.value.selectedDayEpochDay)
        }
    }

    @Test fun filterChipsShowOnlyFinishedBooks() {
        show()
        scrollTo(hasTestTag("stats-filter-FINISHED"))
        compose.onNodeWithTag("stats-filter-FINISHED").performClick()
        scrollTo(hasText("置身事内"))
        compose.onNodeWithText("人类简史").assertDoesNotExist()
        compose.onNodeWithText("置身事内").assertExists()
    }

    @Test fun bookMenuCallsMarkFinished() {
        show()
        scrollTo(hasContentDescription("管理《置身事内》"))
        compose.onNodeWithContentDescription("管理《置身事内》").performClick()
        compose.onNodeWithText("取消读完").performClick()
        compose.runOnIdle { assertEquals("b1" to false, marked) }
    }

    @Test fun failureBannersInvokeRetry() {
        show(readFailed = true)
        compose.onNodeWithText("部分统计记录读取失败，已重新开始记录。").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(1, retried) }
    }

    @Test fun migrationNoteShowsWhenFinishedButNoTime() {
        show(snapshot(total = 0).copy(finishedCount = 1, readingDays = 0, averagePerReadingDayMs = 0, currentStreak = 0))
        scrollTo(hasText("阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。"))
        compose.onNodeWithText("阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。").assertIsDisplayed()
    }

    @Test fun largeFontLayoutKeepsHeroAndMetricSubtextVisible() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                MaterialTheme {
                    Box(Modifier.width(600.dp)) {
                        ReadingStatsScreen(
                            books = listOf(finishedBook, readingBook),
                            stats = snapshot(),
                            loading = false,
                            readFailed = false,
                            saveFailed = false,
                            uiState = ui.value,
                            onUiStateChange = { ui.value = it },
                            listState = rememberLazyListState(),
                            onBack = {},
                            onOpenBook = {},
                            onMarkFinished = { _, _ -> },
                            onRetry = {},
                            onRefresh = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("累计阅读").assertIsDisplayed()
        compose.onNodeWithText("最近：置身事内").assertIsDisplayed()
    }

    @Test fun darkAndNarrowLayoutRenderContent() {
        compose.setContent {
            CompositionLocalProvider(LocalReaderDark provides true) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.width(600.dp)) {
                        ReadingStatsScreen(
                            books = listOf(finishedBook),
                            stats = snapshot(),
                            loading = false,
                            readFailed = false,
                            saveFailed = false,
                            uiState = ui.value,
                            onUiStateChange = { ui.value = it },
                            listState = rememberLazyListState(),
                            onBack = {},
                            onOpenBook = {},
                            onMarkFinished = { _, _ -> },
                            onRetry = {},
                            onRefresh = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("累计阅读").assertIsDisplayed()
        scrollTo(hasText("每本书阅读时长"))
        compose.onNodeWithText("每本书阅读时长").assertIsDisplayed()
    }
}
