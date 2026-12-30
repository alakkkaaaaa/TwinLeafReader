package com.localreader.twinleaf.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localreader.twinleaf.data.LibraryBook
import com.localreader.twinleaf.stats.BookReadingStats
import com.localreader.twinleaf.stats.BookStatsFilter
import com.localreader.twinleaf.stats.DayReading
import com.localreader.twinleaf.stats.ReadingStatsFormat
import com.localreader.twinleaf.stats.ReadingStatsMath
import com.localreader.twinleaf.stats.ReadingStatsSnapshot
import com.localreader.twinleaf.stats.StatsPeriod
import com.localreader.twinleaf.ui.components.ReadingBarChart
import com.localreader.twinleaf.ui.components.ReadingHeatmap
import com.localreader.twinleaf.ui.theme.LocalReaderDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

data class ReadingStatsUiState(
    val period: StatsPeriod = StatsPeriod.WEEK,
    val filter: BookStatsFilter = BookStatsFilter.ALL,
    val selectedDayEpochDay: Long? = null,
)

private data class BookStatsItem(
    val book: LibraryBook,
    val stats: BookReadingStats,
)

@Composable
fun ReadingStatsScreen(
    books: List<LibraryBook>,
    stats: ReadingStatsSnapshot,
    loading: Boolean,
    readFailed: Boolean,
    saveFailed: Boolean,
    uiState: ReadingStatsUiState,
    onUiStateChange: (ReadingStatsUiState) -> Unit,
    listState: LazyListState,
    onBack: () -> Unit,
    onOpenBook: (LibraryBook) -> Unit,
    onMarkFinished: (String, Boolean) -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
) {
    val dark = LocalReaderDark.current
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = java.time.ZonedDateTime.now()
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli()
            delay((nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000L))
            today = LocalDate.now()
        }
    }
    LaunchedEffect(today) { onRefresh() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp && !largeFont
        Column(Modifier.fillMaxSize()) {
            StatsTopBar(today, onBack)
            if (loading) {
                StatsSkeleton(wide, Modifier.fillMaxSize())
            } else {
                val weekDays = ReadingStatsMath.weekDays(today)
                val monthDays = ReadingStatsMath.monthDays(today)
                val weekTotal = ReadingStatsMath.periodTotal(stats.byDay, weekDays)
                val periodDays = if (uiState.period == StatsPeriod.WEEK) weekDays else monthDays
                val periodReadings = periodDays.map { DayReading(it, stats.byDay[it] ?: 0L) }
                val periodTotal = ReadingStatsMath.periodTotal(stats.byDay, periodDays)
                val explicitSelected = uiState.selectedDayEpochDay?.let(LocalDate::ofEpochDay)
                val effectiveSelected = explicitSelected ?: today
                val monthReadings = monthDays.map { DayReading(it, stats.byDay[it] ?: 0L) }
                val monthReadingDays = monthDays.count {
                    (stats.byDay[it] ?: 0L) >= ReadingStatsMath.READING_DAY_THRESHOLD_MS
                }
                val allItems = statsItems(books, stats)
                val filteredItems = filterItems(allItems, uiState.filter)
                val lastFinishedBook = stats.lastFinishedBookId?.let { id -> books.firstOrNull { it.id == id } }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = if (wide) 24.dp else 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (readFailed) {
                        item {
                            StatsBanner("部分统计记录读取失败，已重新开始记录。", onRetry)
                        }
                    }
                    if (saveFailed) {
                        item {
                            StatsBanner("部分阅读时长尚未保存", onRetry)
                        }
                    }
                    item {
                        HeroAndMetrics(
                            stats = stats,
                            weekTotal = weekTotal,
                            lastFinishedBook = lastFinishedBook,
                            today = today,
                            wide = wide,
                            largeFont = largeFont,
                            dark = dark,
                        )
                    }
                    item {
                        ChartsRow(
                            wide = wide,
                            uiState = uiState,
                            periodReadings = periodReadings,
                            periodTotal = periodTotal,
                            explicitSelected = explicitSelected,
                            effectiveSelected = effectiveSelected,
                            today = today,
                            monthReadings = monthReadings,
                            monthReadingDays = monthReadingDays,
                            onUiStateChange = onUiStateChange,
                        )
                    }
                    item {
                        BookListHeader(
                            filter = uiState.filter,
                            count = filteredItems.size,
                            onFilterChange = { onUiStateChange(uiState.copy(filter = it)) },
                        )
                    }
                    if (allItems.isEmpty()) {
                        item { EmptyBooksCard(onBack) }
                    } else if (filteredItems.isEmpty()) {
                        item { FilterEmptyCard() }
                    } else {
                        val columns = if (wide) 2 else 1
                        val chunks = filteredItems.chunked(columns)
                        itemsIndexed(chunks) { _, chunk ->
                            BookChunk(
                                chunk = chunk,
                                columns = columns,
                                dark = dark,
                                onOpenBook = onOpenBook,
                                onMarkFinished = onMarkFinished,
                            )
                        }
                    }
                    if (stats.totalMs == 0L && stats.finishedCount > 0) {
                        item {
                            Text(
                                text = "阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    item { Spacer(Modifier.height(4.dp)) }
                }
            }
        }
    }
}

@Composable
private fun StatsTopBar(today: LocalDate, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回书架")
        }
        Text(
            text = "阅读统计",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = ReadingStatsFormat.formatMonthLabel(YearMonth.from(today)),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            modifier = Modifier
                .padding(end = 8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun StatsBanner(message: String, onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
private fun HeroAndMetrics(
    stats: ReadingStatsSnapshot,
    weekTotal: Long,
    lastFinishedBook: LibraryBook?,
    today: LocalDate,
    wide: Boolean,
    largeFont: Boolean,
    dark: Boolean,
) {
    val finishedSubtext = lastFinishedBook?.let { "最近：${displayTitle(it)}" } ?: "还没有读完的书"
    val daysSubtext = "本周 ${ReadingStatsMath.weekReadingDays(stats.byDay, today)} 天"
    val averageText = if (stats.averagePerReadingDayMs == 0L) "—" else ReadingStatsFormat.formatDuration(stats.averagePerReadingDayMs)
    val averageSubtext = "本周 ${ReadingStatsFormat.formatDuration(weekTotal)}"
    if (wide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            HeroCard(stats, weekTotal, dark, compact = false, modifier = Modifier.weight(1f).heightIn(min = 156.dp))
            Column(
                modifier = Modifier.width(300.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                MetricTile(
                    value = "${stats.finishedCount} 本",
                    label = "已读完",
                    subtext = finishedSubtext,
                    compact = false,
                    modifier = Modifier.fillMaxWidth().testTag("stats-metric-finished"),
                )
                MetricTile(
                    value = "${stats.readingDays} 天",
                    label = "阅读天数",
                    subtext = daysSubtext,
                    compact = false,
                    modifier = Modifier.fillMaxWidth().testTag("stats-metric-days"),
                )
                MetricTile(
                    value = averageText,
                    label = "日均时长",
                    subtext = averageSubtext,
                    compact = false,
                    modifier = Modifier.fillMaxWidth().testTag("stats-metric-average"),
                )
            }
        }
    } else if (largeFont) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HeroCard(stats, weekTotal, dark, compact = true, modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp))
            MetricTile(
                value = "${stats.finishedCount} 本",
                label = "已读完",
                subtext = finishedSubtext,
                compact = false,
                modifier = Modifier.fillMaxWidth(),
            )
            MetricTile(
                value = "${stats.readingDays} 天",
                label = "阅读天数",
                subtext = daysSubtext,
                compact = false,
                modifier = Modifier.fillMaxWidth(),
            )
            MetricTile(
                value = averageText,
                label = "日均时长",
                subtext = averageSubtext,
                compact = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HeroCard(stats, weekTotal, dark, compact = true, modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    value = "${stats.finishedCount} 本",
                    label = "已读完",
                    subtext = "",
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = "${stats.readingDays} 天",
                    label = "阅读天数",
                    subtext = "",
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    value = averageText,
                    label = "日均时长",
                    subtext = "",
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroCard(
    stats: ReadingStatsSnapshot,
    weekTotal: Long,
    dark: Boolean,
    compact: Boolean,
    modifier: Modifier,
) {
    val colors = if (dark) {
        listOf(Color(0xFF2E4573), Color(0xFF3E5A8E), Color(0xFF5674A8))
    } else {
        listOf(Color(0xFF5270B3), Color(0xFF6C86C7), Color(0xFF8FA6D8))
    }
    val subline = if (stats.totalMs == 0L) {
        "开始阅读后，这里会记录你的时间"
    } else {
        val avg = if (stats.averagePerReadingDayMs == 0L) {
            "—"
        } else {
            ReadingStatsFormat.formatDuration(stats.averagePerReadingDayMs)
        }
        "本周 ${ReadingStatsFormat.formatDuration(weekTotal)} · 日均 $avg · 阅读 ${stats.readingDays} 天"
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(colors))
            .padding(if (compact) 20.dp else 24.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(end = if (compact) 82.dp else 92.dp)) {
            Text(
                text = "累计阅读",
                color = Color.White.copy(alpha = 0.80f),
                fontSize = 12.sp,
                letterSpacing = 1.5.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = ReadingStatsFormat.formatDuration(stats.totalMs),
                color = Color.White,
                fontSize = if (compact) 34.sp else 44.sp,
                fontWeight = FontWeight.Bold,
                maxLines = if (compact) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subline,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StreakRing(
            streak = stats.currentStreak,
            modifier = Modifier.align(Alignment.TopEnd).size(88.dp),
        )
    }
}

@Composable
private fun StreakRing(streak: Int, modifier: Modifier = Modifier) {
    val progress = (streak / 7f).coerceIn(0f, 1f)
    Box(
        modifier = modifier.semantics { contentDescription = "连续阅读 $streak 天" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 4.dp.toPx()
            drawArc(
                color = Color.White.copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (progress > 0f) {
                drawArc(
                    color = Color.White,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$streak", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("连续天数", color = Color.White.copy(alpha = 0.82f), fontSize = 9.sp)
        }
    }
}

@Composable
private fun MetricTile(
    value: String,
    label: String,
    subtext: String,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = value,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        text = subtext,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = value,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = label,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ChartsRow(
    wide: Boolean,
    uiState: ReadingStatsUiState,
    periodReadings: List<DayReading>,
    periodTotal: Long,
    explicitSelected: LocalDate?,
    effectiveSelected: LocalDate,
    today: LocalDate,
    monthReadings: List<DayReading>,
    monthReadingDays: Int,
    onUiStateChange: (ReadingStatsUiState) -> Unit,
) {
    val onSelectDay: (LocalDate) -> Unit = {
        onUiStateChange(uiState.copy(selectedDayEpochDay = it.toEpochDay()))
    }
    if (wide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ChartCard(
                period = uiState.period,
                readings = periodReadings,
                total = periodTotal,
                explicitSelected = explicitSelected,
                effectiveSelected = effectiveSelected,
                today = today,
                onPeriodChange = { onUiStateChange(uiState.copy(period = it, selectedDayEpochDay = null)) },
                onSelectDay = onSelectDay,
                barHeight = 120.dp,
                modifier = Modifier.weight(1.24f),
            )
            CalendarCard(
                monthReadings = monthReadings,
                monthReadingDays = monthReadingDays,
                explicitSelected = explicitSelected,
                effectiveSelected = effectiveSelected,
                today = today,
                onSelectDay = onSelectDay,
                modifier = Modifier.weight(1f),
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChartCard(
                period = uiState.period,
                readings = periodReadings,
                total = periodTotal,
                explicitSelected = explicitSelected,
                effectiveSelected = effectiveSelected,
                today = today,
                onPeriodChange = { onUiStateChange(uiState.copy(period = it, selectedDayEpochDay = null)) },
                onSelectDay = onSelectDay,
                barHeight = 104.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            CalendarCard(
                monthReadings = monthReadings,
                monthReadingDays = monthReadingDays,
                explicitSelected = explicitSelected,
                effectiveSelected = effectiveSelected,
                today = today,
                onSelectDay = onSelectDay,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ChartCard(
    period: StatsPeriod,
    readings: List<DayReading>,
    total: Long,
    explicitSelected: LocalDate?,
    effectiveSelected: LocalDate,
    today: LocalDate,
    onPeriodChange: (StatsPeriod) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    barHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier,
) {
    val subtitle = if (explicitSelected == null) {
        "共 ${ReadingStatsFormat.formatDuration(total)}"
    } else {
        ReadingStatsFormat.formatSelectedDay(
            explicitSelected,
            readings.firstOrNull { it.date == explicitSelected }?.ms ?: 0L,
        )
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "阅读",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    StatsPeriod.entries.forEach { item ->
                        val selected = item == period
                        val label = if (item == StatsPeriod.WEEK) "本周" else "本月"
                        Text(
                            text = label,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                                .clickable { onPeriodChange(item) }
                                .testTag("stats-period-${item.name}")
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            ReadingBarChart(
                days = readings,
                period = period,
                today = today,
                selectedDate = effectiveSelected,
                onSelect = onSelectDay,
                barHeight = barHeight,
            )
        }
    }
}

@Composable
private fun CalendarCard(
    monthReadings: List<DayReading>,
    monthReadingDays: Int,
    explicitSelected: LocalDate?,
    effectiveSelected: LocalDate,
    today: LocalDate,
    onSelectDay: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val rightText = if (explicitSelected == null) {
        "已读 $monthReadingDays 天"
    } else {
        val ms = monthReadings.firstOrNull { it.date == explicitSelected }?.ms ?: 0L
        ReadingStatsFormat.formatCalendarSelection(explicitSelected, ms)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "阅读日历",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = ReadingStatsFormat.formatMonthLabel(YearMonth.from(today)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = rightText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            ReadingHeatmap(
                days = monthReadings,
                today = today,
                selectedDate = effectiveSelected,
                onSelect = onSelectDay,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("少", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
                listOf(0.12f, 0.30f, 0.55f, 0.80f).forEach { alpha ->
                    Box(
                        Modifier
                            .padding(start = 4.dp)
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha)),
                    )
                }
                Text(
                    "多",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BookListHeader(
    filter: BookStatsFilter,
    count: Int,
    onFilterChange: (BookStatsFilter) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "每本书阅读时长",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "按累计时长排序",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "共 $count 本",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BookStatsFilter.entries.forEach { item ->
                val selected = item == filter
                val label = when (item) {
                    BookStatsFilter.ALL -> "全部"
                    BookStatsFilter.READING -> "在读"
                    BookStatsFilter.FINISHED -> "读完"
                }
                Text(
                    text = label,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(999.dp),
                        )
                        .clickable { onFilterChange(item) }
                        .testTag("stats-filter-${item.name}")
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun BookChunk(
    chunk: List<BookStatsItem>,
    columns: Int,
    dark: Boolean,
    onOpenBook: (LibraryBook) -> Unit,
    onMarkFinished: (String, Boolean) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            chunk.forEach { item ->
                BookRow(
                    item = item,
                    dark = dark,
                    onOpenBook = onOpenBook,
                    onMarkFinished = onMarkFinished,
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(columns - chunk.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BookRow(
    item: BookStatsItem,
    dark: Boolean,
    onOpenBook: (LibraryBook) -> Unit,
    onMarkFinished: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val book = item.book
    val record = item.stats
    var menuOpen by remember(book.id) { mutableStateOf(false) }
    val title = displayTitle(book)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onOpenBook(book) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatsBookCover(book)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            if (record.finished) {
                FinishedBadge(dark)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(book.progress.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${(book.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.5.sp,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (record.totalMs == 0L) "—" else ReadingStatsFormat.formatDuration(record.totalMs),
            color = MaterialTheme.colorScheme.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable { menuOpen = true }
                .semantics { contentDescription = "管理《$title》" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("打开书籍") },
                    onClick = {
                        menuOpen = false
                        onOpenBook(book)
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (record.finished) "取消读完" else "标记为读完") },
                    onClick = {
                        menuOpen = false
                        onMarkFinished(book.id, !record.finished)
                    },
                )
            }
        }
    }
}

@Composable
private fun FinishedBadge(dark: Boolean) {
    val background = if (dark) Color(0xFF3A3222) else Color(0xFFFBF4E5)
    val content = if (dark) Color(0xFFE3C98F) else Color(0xFF8A6A25)
    val border = if (dark) Color(0xFF5A4A2E) else Color(0xFFEAD7AE)
    Text(
        text = "读完",
        color = content,
        fontSize = 9.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun StatsBookCover(book: LibraryBook) {
    val coverPath = book.customCoverPath ?: book.coverPath
    val bitmap by produceState<Bitmap?>(initialValue = null, coverPath) {
        value = withContext(Dispatchers.IO) {
            coverPath?.let(::File)?.takeIf(File::isFile)?.let { BitmapFactory.decodeFile(it.absolutePath) }
        }
    }
    val palette = listOf(0xFF697DAC, 0xFF76958F, 0xFFAD917C, 0xFF8982A5)
    val color = Color(palette[Math.floorMod(book.id.hashCode(), palette.size)])
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 56.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.75f)))),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "${book.title}封面",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = displayTitle(book).take(2),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(3.dp),
            )
        }
    }
}

@Composable
private fun EmptyBooksCard(onBack: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "翻开一本书，阅读时长会记录在这里",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onBack) { Text("去书架挑一本") }
        }
    }
}

@Composable
private fun FilterEmptyCard() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "没有符合条件的书",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StatsSkeleton(wide: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = if (wide) 24.dp else 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonBox(Modifier.weight(1f).height(172.dp))
                Column(modifier = Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    repeat(3) { SkeletonBox(Modifier.fillMaxWidth().height(50.dp)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonBox(Modifier.weight(1.24f).height(200.dp))
                SkeletonBox(Modifier.weight(1f).height(200.dp))
            }
        } else {
            SkeletonBox(Modifier.fillMaxWidth().height(160.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { SkeletonBox(Modifier.weight(1f).height(64.dp)) }
            }
            SkeletonBox(Modifier.fillMaxWidth().height(190.dp))
            SkeletonBox(Modifier.fillMaxWidth().height(190.dp))
        }
        SkeletonBox(Modifier.fillMaxWidth().height(200.dp))
    }
}

@Composable
private fun SkeletonBox(modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

private fun statsItems(books: List<LibraryBook>, stats: ReadingStatsSnapshot): List<BookStatsItem> =
    books.mapNotNull { book ->
        if (book.format.equals("NOTE", true)) return@mapNotNull null
        val record = stats.books[book.id] ?: return@mapNotNull null
        BookStatsItem(book, record)
    }

private fun filterItems(items: List<BookStatsItem>, filter: BookStatsFilter): List<BookStatsItem> {
    val filtered = when (filter) {
        BookStatsFilter.ALL -> items
        BookStatsFilter.READING -> items.filter { !it.stats.finished }
        BookStatsFilter.FINISHED -> items.filter { it.stats.finished }
    }
    return filtered.sortedWith(
        compareByDescending<BookStatsItem> { it.stats.totalMs }
            .thenByDescending { it.stats.finished }
            .thenByDescending { it.stats.lastReadAt }
            .thenBy { it.book.title.lowercase() }
    )
}
