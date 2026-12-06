package com.andreschardong.moneymonkey.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.HISTORY_RANGES
import com.andreschardong.moneymonkey.ui.formatShortDay
import java.time.LocalDate

/** One day's reading on a chart. */
data class ChartPoint(val date: LocalDate, val value: Double)

/** A line through [points], in date order. [stepped] holds each value until the next one, like a balance. */
class ChartLine(val points: List<ChartPoint>, val color: Color, val filled: Boolean = false, val stepped: Boolean = false)

/** A triangle on the chart: pointing up for something bought, down for something sold. */
class ChartMark(val date: LocalDate, val value: Double, val color: Color, val up: Boolean)

/** How dates and values map onto the drawing: the days and the values the chart spans. */
internal data class ChartScale(val firstDay: Long, val lastDay: Long, val low: Double, val high: Double) {
    fun x(date: LocalDate, width: Float): Float =
        if (lastDay == firstDay) width / 2 else ((date.toEpochDay() - firstDay).toFloat() / (lastDay - firstDay)) * width

    fun y(value: Double, height: Float): Float = (height - ((value - low) / (high - low)) * height).toFloat()

    /** The date under a touch at [x]. */
    fun dayAt(x: Float, width: Float): Long =
        if (width <= 0f) firstDay else firstDay + Math.round((x / width).coerceIn(0f, 1f) * (lastDay - firstDay).toDouble())
}

/**
 * The span of everything drawn, with a little air above and below so the line never runs along an edge. A flat
 * line gets a band around it instead of a span of zero.
 */
internal fun chartScale(points: List<ChartPoint>): ChartScale? {
    if (points.isEmpty()) return null
    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    val air = if (high > low) (high - low) * 0.08 else maxOf(kotlin.math.abs(high) * 0.02, 1.0)
    return ChartScale(points.minOf { it.date.toEpochDay() }, points.maxOf { it.date.toEpochDay() }, low - air, high + air)
}

/** The index of the point nearest [day]; [points] are in date order. */
internal fun nearestPoint(points: List<ChartPoint>, day: Long): Int {
    var low = 0
    var high = points.lastIndex
    while (low < high) {
        val middle = (low + high) / 2
        if (points[middle].date.toEpochDay() < day) low = middle + 1 else high = middle
    }
    // "low" is the first point on or after the day; the one before it may be closer.
    return if (low > 0 && day - points[low - 1].date.toEpochDay() <= points[low].date.toEpochDay() - day) low - 1 else low
}

/**
 * Lines over time. The first line is the one a touch follows: tapping or dragging across the chart calls
 * [onSelect] with the date of its nearest point, and the screen shows that day's numbers. [formatAxis] labels the
 * three grid lines; [description] is what a screen reader says in place of the drawing.
 */
@Composable
fun LineChart(
    lines: List<ChartLine>,
    formatAxis: (Double) -> String,
    description: String,
    selected: LocalDate?,
    onSelect: (LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
    marks: List<ChartMark> = emptyList(),
) {
    val main = lines.firstOrNull()?.points.orEmpty()
    val scale = remember(lines, marks) {
        chartScale(lines.flatMap { it.points } + marks.map { ChartPoint(it.date, it.value) })
    } ?: return
    val grid = MaterialTheme.colorScheme.outlineVariant
    val guide = MaterialTheme.colorScheme.outline
    val surface = MaterialTheme.colorScheme.surface
    val labelStyle = MaterialTheme.typography.labelSmall.merge(Numeric).copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val currentMain by rememberUpdatedState(main)
    val currentScale by rememberUpdatedState(scale)
    val currentOnSelect by rememberUpdatedState(onSelect)

    fun pick(x: Float, width: Float) {
        if (currentMain.isEmpty()) return
        currentOnSelect(currentMain[nearestPoint(currentMain, currentScale.dayAt(x, width))].date)
    }

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .semantics { contentDescription = description }
                // Sideways drags scrub the chart; up-and-down ones are left to the page, so it still scrolls.
                .pointerInput(Unit) {
                    detectTapGestures { pick(it.x, size.width.toFloat()) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { pick(it.x, size.width.toFloat()) },
                        onHorizontalDrag = { change, _ -> pick(change.position.x, size.width.toFloat()) },
                    )
                },
        ) {
            val width = size.width
            val height = size.height

            // Three grid lines with their values, so the heights can be read.
            for (step in 1..3) {
                val value = scale.low + (scale.high - scale.low) * step / 4
                val y = scale.y(value, height)
                drawLine(grid, Offset(0f, y), Offset(width, y), strokeWidth = 1.dp.toPx())
                drawText(measurer, formatAxis(value), Offset(0f, y - 14.dp.toPx()), labelStyle)
            }

            for (line in lines.asReversed()) {
                if (line.points.size < 2) continue
                val path = Path()
                line.points.forEachIndexed { index, point ->
                    val x = scale.x(point.date, width)
                    val y = scale.y(point.value, height)
                    when {
                        index == 0 -> path.moveTo(x, y)
                        line.stepped -> {
                            path.lineTo(x, scale.y(line.points[index - 1].value, height))
                            path.lineTo(x, y)
                        }
                        else -> path.lineTo(x, y)
                    }
                }
                if (line.filled) {
                    val area = Path().apply {
                        addPath(path)
                        lineTo(scale.x(line.points.last().date, width), height)
                        lineTo(scale.x(line.points.first().date, width), height)
                        close()
                    }
                    drawPath(area, line.color.copy(alpha = 0.10f))
                }
                drawPath(path, line.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            val side = 5.dp.toPx()
            for (mark in marks) {
                val x = scale.x(mark.date, width)
                val y = scale.y(mark.value, height)
                val direction = if (mark.up) 1f else -1f
                val triangle = Path().apply {
                    moveTo(x, y - side * direction)
                    lineTo(x - side, y + side * direction)
                    lineTo(x + side, y + side * direction)
                    close()
                }
                drawPath(triangle, mark.color)
                drawPath(triangle, surface, style = Stroke(1.dp.toPx()))
            }

            if (selected != null) {
                val x = scale.x(selected, width)
                drawLine(guide, Offset(x, 0f), Offset(x, height), strokeWidth = 1.dp.toPx())
                for (line in lines) {
                    val point = line.points.lastOrNull { it.date <= selected } ?: continue
                    val centre = Offset(x, scale.y(point.value, height))
                    drawCircle(surface, 5.dp.toPx(), centre)
                    drawCircle(line.color, 3.5.dp.toPx(), centre)
                }
            }
        }
        if (main.size >= 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatShortDay(main.first().date) + ", " + main.first().date.year, style = labelStyle)
                Text(formatShortDay(main.last().date) + ", " + main.last().date.year, style = labelStyle)
            }
        }
    }
}

/**
 * The stretch of time a chart covers: one month back to everything. The chips wrap onto a second line on a
 * narrow phone, so none is hidden; [trailing] sits after the last one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RangeChips(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (range in HISTORY_RANGES) {
            FilterChip(
                selected = range == selected,
                onClick = { onSelect(range) },
                label = { Text(if (range == "ALL") "All" else range) },
            )
        }
        trailing()
    }
}

/** A coloured dash and what its line stands for. */
@Composable
fun LegendKey(color: Color, text: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 14.dp, height = 3.dp).background(color))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
