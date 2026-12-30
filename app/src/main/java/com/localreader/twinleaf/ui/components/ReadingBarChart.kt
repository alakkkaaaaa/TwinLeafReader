package com.localreader.twinleaf.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localreader.twinleaf.stats.DayReading
import com.localreader.twinleaf.stats.ReadingStatsFormat
import com.localreader.twinleaf.stats.ReadingStatsMath
import com.localreader.twinleaf.stats.StatsPeriod
import com.localreader.twinleaf.ui.theme.LocalReaderDark
import java.time.LocalDate

@Composable
fun ReadingBarChart(
    days: List<DayReading>,
    period: StatsPeriod,
    today: LocalDate,
    selectedDate: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    barHeight: Dp = 120.dp,
) {
    val dark = LocalReaderDark.current
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val todayColor = if (dark) Color(0xFFD8B36A) else Color(0xFFC59A4A)
    val maxMs = days.maxOfOrNull { it.ms } ?: 0L
    val totalMs = days.fold(0L) { total, day -> ReadingStatsMath.saturatingAdd(total, day.ms) }
    val allZero = days.isEmpty() || days.all { it.ms <= 0L }
    val gap = if (period == StatsPeriod.WEEK) 8.dp else 2.dp
    val lastDay = days.lastOrNull()?.date?.dayOfMonth
    val monthRoot = if (period == StatsPeriod.MONTH) {
        Modifier.semantics { contentDescription = "本月阅读 ${ReadingStatsFormat.formatDuration(totalMs)}" }
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxWidth().height(barHeight).then(monthRoot)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEach { day ->
                    val isToday = day.date == today
                    val isSelected = day.date == selectedDate
                    val fraction by animateFloatAsState(
                        targetValue = ReadingStatsMath.barFraction(day.ms, maxMs),
                        animationSpec = tween(250, easing = FastOutSlowInEasing),
                        label = "readingBar-${day.date}",
                    )
                    val barShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp)
                    val barModifier = Modifier
                        .width(if (period == StatsPeriod.WEEK) 24.dp else 8.dp)
                        .fillMaxHeight(fraction)
                        .clip(barShape)
                        .background(
                            if (isToday) {
                                Brush.verticalGradient(
                                    listOf(todayColor.copy(alpha = 0.85f), todayColor)
                                )
                            } else {
                                Brush.verticalGradient(
                                    listOf(primary.copy(alpha = 0.82f), primary)
                                )
                            }
                        )
                        .then(
                            if (isSelected) Modifier.border(2.dp, primary, barShape) else Modifier
                        )

                    val description = if (period == StatsPeriod.WEEK) {
                        val label = ReadingStatsFormat.weekdayLabel(day.date)
                        val value = if (day.ms <= 0L) "0 分钟" else ReadingStatsFormat.formatDuration(day.ms)
                        "$label，阅读 $value"
                    } else {
                        ""
                    }
                    val columnModifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(day.date) }
                        .then(
                            if (period == StatsPeriod.WEEK) {
                                Modifier.semantics { contentDescription = description }
                            } else {
                                Modifier.clearAndSetSemantics { }
                            }
                        )

                    Column(
                        modifier = columnModifier,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (period == StatsPeriod.WEEK) {
                            Text(
                                text = ReadingStatsFormat.formatBarValue(day.ms),
                                color = onSurfaceVariant,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(3.dp))
                        }
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (day.ms > 0L) {
                                Box(barModifier)
                            }
                        }
                    }
                }
            }
            if (allZero) {
                Text(
                    text = "这段时间还没有阅读",
                    color = onSurfaceVariant,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(surfaceVariant))
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            days.forEach { day ->
                val label = when (period) {
                    StatsPeriod.WEEK -> ReadingStatsFormat.weekdayLabel(day.date).removePrefix("周")
                    StatsPeriod.MONTH -> {
                        val d = day.date.dayOfMonth
                        if (d == 1 || d == 5 || d == 10 || d == 15 || d == 20 || d == 25 || d == lastDay) {
                            d.toString()
                        } else {
                            null
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (label != null) {
                        Text(
                            text = label,
                            color = if (day.date == today) primary else onSurfaceVariant,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 1.dp),
                        )
                    }
                }
            }
        }
    }
}
