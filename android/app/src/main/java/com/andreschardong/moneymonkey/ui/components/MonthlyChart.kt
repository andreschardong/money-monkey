package com.andreschardong.moneymonkey.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.MonthPerformance
import com.andreschardong.moneymonkey.ui.formatAxisPercent
import com.andreschardong.moneymonkey.ui.formatMonth
import com.andreschardong.moneymonkey.ui.theme.MoneyTheme
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** The span of a bar chart, zero always included since bars grow from it, and where its grid lines go. */
internal data class BarScale(val low: Double, val high: Double, val steps: List<Double>) {
    fun y(value: Double, height: Float): Float = (height - ((value - low) / (high - low)) * height).toFloat()
}

/** Fits [values] with a little air past the longest bars, and round numbers (1, 2 or 5 times a power of ten) as steps. */
internal fun barScale(values: List<Double>): BarScale {
    val lowest = minOf(0.0, values.minOrNull() ?: 0.0)
    val highest = maxOf(0.0, values.maxOrNull() ?: 0.0)
    // Months that all came out at zero still need a height to draw the zero line in.
    val (low, high) = if (lowest == highest) -0.01 to 0.01 else lowest * 1.08 to highest * 1.08
    // The smallest round step that keeps it to about six lines, so that zero is never the only one labelled.
    val smallest = (high - low) / 6.5
    val power = 10.0.pow(floor(log10(smallest)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).map { it * power }.first { it >= smallest * 0.999 }
    val steps = (ceil(low / step).toInt()..floor(high / step).toInt()).map { it * step }
    return BarScale(low, high, steps)
}

/** The index of the bar whose slot is under a touch at [x], for [count] bars sharing [width] equally. */
internal fun barAt(x: Float, width: Float, count: Int): Int =
    if (width <= 0f) 0 else (x / width * count).toInt().coerceIn(0, count - 1)

/**
 * One bar per month: up from zero for a gain, down for a loss, so the direction never depends on colour alone.
 * Tapping or dragging across it calls [onSelect] with the month under the finger, and the screen shows that
 * month's numbers. [months] are oldest first and not empty.
 */
@Composable
fun MonthlyChart(
    months: List<MonthPerformance>,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale = remember(months) { barScale(months.mapNotNull { it.gainPercent?.toDouble() }) }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val zero = MaterialTheme.colorScheme.outline
    val gain = MoneyTheme.colors.gain
    val loss = MoneyTheme.colors.loss
    val labelStyle = MaterialTheme.typography.labelSmall.merge(Numeric).copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labels = remember(scale, labelStyle, density) {
        scale.steps.map { it to measurer.measure(formatAxisPercent(it, scale.steps), labelStyle, density = density) }
    }
    // The percentages have a column of their own, so the first bars don't run through them.
    val gutter = labels.maxOf { it.second.size.width } + with(density) { 8.dp.toPx() }
    val currentMonths by rememberUpdatedState(months)
    val currentGutter by rememberUpdatedState(gutter)
    val currentOnSelect by rememberUpdatedState(onSelect)

    fun pick(x: Float, width: Float) =
        currentOnSelect(currentMonths[barAt(x - currentGutter, width - currentGutter, currentMonths.size)].month)

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .semantics {
                    contentDescription = "Return per month, ${formatMonth(months.first().month)} to " +
                        "${formatMonth(months.last().month)}. The list below has the figures."
                }
                // Sideways drags move along the months; up-and-down ones are left to the page, so it still scrolls.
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
            val slot = (size.width - gutter) / months.size
            val barWidth = (slot * 0.72f).coerceAtMost(28.dp.toPx())
            val zeroY = scale.y(0.0, size.height)

            // With one month there is nothing to tell it apart from.
            months.indexOfFirst { it.month == selected }.takeIf { it >= 0 && months.size > 1 }?.let { index ->
                drawRect(grid, Offset(gutter + index * slot, 0f), Size(slot, size.height), alpha = 0.6f)
            }
            for ((step, label) in labels) {
                val y = scale.y(step, size.height)
                drawLine(grid, Offset(gutter, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                val top = (y - label.size.height / 2f).coerceIn(0f, size.height - label.size.height)
                drawText(label, topLeft = Offset(gutter - 8.dp.toPx() - label.size.width, top))
            }
            months.forEachIndexed { index, month ->
                val value = month.gainPercent?.toDouble() ?: return@forEachIndexed
                val left = gutter + index * slot + (slot - barWidth) / 2
                val end = scale.y(value, size.height)
                val corner = CornerRadius(minOf(3.dp.toPx(), barWidth / 2))
                val bar = if (value < 0) {
                    RoundRect(left, zeroY, left + barWidth, end, bottomLeftCornerRadius = corner, bottomRightCornerRadius = corner)
                } else {
                    RoundRect(left, end, left + barWidth, zeroY, topLeftCornerRadius = corner, topRightCornerRadius = corner)
                }
                drawPath(Path().apply { addRoundRect(bar) }, if (value < 0) loss else gain)
            }
            drawLine(zero, Offset(gutter, zeroY), Offset(size.width, zeroY), strokeWidth = 1.dp.toPx())
        }
        Row(
            Modifier.fillMaxWidth().padding(start = with(density) { gutter.toDp() }, top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatMonth(months.first().month), style = labelStyle)
            if (months.size > 1) Text(formatMonth(months.last().month), style = labelStyle)
        }
    }
}
