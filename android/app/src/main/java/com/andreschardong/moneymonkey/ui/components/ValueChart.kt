package com.andreschardong.moneymonkey.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.HistoryPoint
import com.andreschardong.moneymonkey.ui.formatCompactMoney
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatWeekday
import com.andreschardong.moneymonkey.ui.toneOf
import java.time.LocalDate

/** The last day of each month in [points], and the latest day, newest first: the rows of the table view. */
internal fun monthEnds(points: List<HistoryPoint>): List<HistoryPoint> =
    points.filterIndexed { index, point ->
        val next = points.getOrNull(index + 1)
        next == null || next.date.year != point.date.year || next.date.month != point.date.month
    }.reversed()

/** A deposit, withdrawal or transfer has been recorded, so net deposits mean something. */
internal fun hasContributions(points: List<HistoryPoint>): Boolean = points.any { it.netContributions.signum() != 0 }

/**
 * Value against net deposits over time: the gap between the two lines is what the money has earned. Without any
 * deposit recorded the net-deposits line would be a flat zero that squashes the value line, so it is left out
 * until there is one. Touching the chart shows that day's numbers; "Table" lists the month ends instead.
 */
@Composable
fun ValueChart(
    points: List<HistoryPoint>,
    currency: String,
    range: String,
    onRangeChange: (String) -> Unit,
    loading: Boolean,
    showGains: Boolean,
    modifier: Modifier = Modifier,
) {
    var showTable by rememberSaveable { mutableStateOf(false) }
    var selected by remember(points) { mutableStateOf<LocalDate?>(null) }
    val withDeposits = remember(points) { hasContributions(points) }
    val valueColor = MaterialTheme.colorScheme.primary
    val depositsColor = MaterialTheme.colorScheme.secondary

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RangeChips(range, onRangeChange) {
            TextButton(onClick = { showTable = !showTable }) { Text(if (showTable) "Chart" else "Table") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        when {
            points.size < 2 -> Muted("The chart starts once there are at least two days of history.")

            showTable -> Column {
                for (row in remember(points) { monthEnds(points) }) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(formatDay(row.date), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatMoney(row.value, currency), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                            if (withDeposits) {
                                Small("${formatMoney(row.netContributions, currency)} net deposits")
                                if (showGains) Earned(row, currency)
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }

            else -> {
                val day = selected?.let { date -> points.lastOrNull { it.date <= date } }
                if (day == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        LegendKey(valueColor, "Value")
                        if (withDeposits) LegendKey(depositsColor, "Net deposits")
                    }
                } else {
                    Column {
                        Small(formatWeekday(day.date) + ", " + day.date.year)
                        Text(
                            formatMoney(day.value, currency) + if (withDeposits) " value" else "",
                            style = MaterialTheme.typography.bodyMedium.merge(Numeric),
                        )
                        if (withDeposits) {
                            Small("${formatMoney(day.netContributions, currency)} net deposits")
                            if (showGains) Earned(day, currency)
                        }
                    }
                }
                LineChart(
                    lines = remember(points, withDeposits, valueColor, depositsColor) {
                        buildList {
                            add(ChartLine(points.map { ChartPoint(it.date, it.value.toDouble()) }, valueColor, filled = true))
                            if (withDeposits) {
                                add(ChartLine(points.map { ChartPoint(it.date, it.netContributions.toDouble()) }, depositsColor, stepped = true))
                            }
                        }
                    },
                    formatAxis = { formatCompactMoney(it, currency) },
                    description = "Value from ${formatDay(points.first().date)} to ${formatDay(points.last().date)}: " +
                        "${formatMoney(points.first().value, currency)} to ${formatMoney(points.last().value, currency)}. " +
                        "The Table button lists the month ends.",
                    selected = day?.date,
                    onSelect = { selected = it },
                )
            }
        }
    }
}

@Composable
private fun Earned(point: HistoryPoint, currency: String) {
    val earned = point.value - point.netContributions
    Text(
        "${formatMoney(earned, currency, signed = true)} earned",
        style = MaterialTheme.typography.bodySmall.merge(Numeric),
        color = toneColor(toneOf(earned)),
    )
}
