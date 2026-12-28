package com.localreader.twinleaf

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.localreader.twinleaf.stats.DayReading
import com.localreader.twinleaf.stats.StatsPeriod
import com.localreader.twinleaf.ui.components.ReadingBarChart
import com.localreader.twinleaf.ui.components.ReadingHeatmap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ReadingStatsComponentsTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 12, 6)

    @Test fun weekBarChartExposesBarsAndSelectsDay() {
        val days = (0..6).map { i ->
            DayReading(
                LocalDate.of(2026, 11, 30).plusDays(i.toLong()),
                listOf(0L, 18_000L, 48_000L, 0L, 41_000L, 63_000L, 20_000L)[i] * 60_000L,
            )
        }
        var selected: LocalDate? = null
        compose.setContent {
            MaterialTheme {
                ReadingBarChart(days, StatsPeriod.WEEK, today, today.minusDays(1), onSelect = { selected = it })
            }
        }
        compose.onNodeWithContentDescription("周三，阅读 48 分钟").performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 12, 2), selected) }
    }

    @Test fun emptyMonthBarChartShowsEmptyMessage() {
        val days = (1..31).map { DayReading(LocalDate.of(2026, 12, it), 0L) }
        compose.setContent {
            MaterialTheme {
                ReadingBarChart(days, StatsPeriod.MONTH, today, today, onSelect = {})
            }
        }
        compose.onNodeWithText("这段时间还没有阅读").assertIsDisplayed()
    }

    @Test fun heatmapSelectsPastDayAndDescribesIt() {
        val days = (1..31).map { DayReading(LocalDate.of(2026, 12, it), if (it == 5) 4_320_000L else 0L) }
        var selected: LocalDate? = null
        compose.setContent {
            MaterialTheme {
                ReadingHeatmap(days, today, today, onSelect = { selected = it })
            }
        }
        compose.onNodeWithContentDescription("12月5日，阅读1小时12分").performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 12, 5), selected) }
        compose.onNodeWithContentDescription("12月8日，无阅读").assertExists()
    }
}
