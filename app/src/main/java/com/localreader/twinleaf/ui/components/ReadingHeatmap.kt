package com.localreader.twinleaf.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localreader.twinleaf.stats.DayReading
import com.localreader.twinleaf.stats.ReadingStatsFormat
import com.localreader.twinleaf.stats.ReadingStatsMath
import java.time.LocalDate

private val heatAlphas = floatArrayOf(0f, 0.12f, 0.30f, 0.55f, 0.80f)
private val weekdayHeaders = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
fun ReadingHeatmap(
    days: List<DayReading>,
    today: LocalDate,
    selectedDate: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val maxMs = days.maxOfOrNull { it.ms } ?: 0L
    val byDate = days.associateBy { it.date }
    val leading = days.firstOrNull()?.date?.dayOfWeek?.value?.minus(1) ?: 0
    val cells = buildList<LocalDate?> {
        repeat(leading) { add(null) }
        days.forEach { add(it.date) }
    }
    val rows = cells.chunked(7).map { row -> row + List(7 - row.size) { null } }
    val shape = RoundedCornerShape(5.dp)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            weekdayHeaders.forEach { header ->
                Text(
                    text = header,
                    color = onSurfaceVariant,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                row.forEach { date ->
                    if (date == null) {
                        Spacer(Modifier.weight(1f).height(20.dp))
                    } else {
                        val ms = byDate[date]?.ms ?: 0L
                        val future = date > today
                        val level = ReadingStatsMath.heatLevel(ms, maxMs)
                        val background = when {
                            future -> Color.Transparent
                            level == 0 -> surfaceVariant
                            else -> primary.copy(alpha = heatAlphas[level])
                        }
                        val description = if (future) {
                            "${ReadingStatsFormat.formatMonthDay(date)}，无阅读"
                        } else {
                            ReadingStatsFormat.formatHeatDescription(date, ms)
                        }
                        var cellModifier = Modifier
                            .weight(1f)
                            .height(20.dp)
                            .clip(shape)
                            .background(background)
                        if (date == selectedDate) {
                            cellModifier = cellModifier.border(2.dp, primary, shape)
                        }
                        if (!future) {
                            cellModifier = cellModifier.clickable { onSelect(date) }
                        }
                        cellModifier = cellModifier.semantics { contentDescription = description }
                        Box(cellModifier)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
