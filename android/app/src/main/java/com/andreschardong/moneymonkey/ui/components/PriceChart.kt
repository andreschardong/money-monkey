package com.andreschardong.moneymonkey.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.PricePoint
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.formatCompactMoney
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatQuantity
import com.andreschardong.moneymonkey.ui.formatWeekday
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate

/** A buy, sale or transfer in, with its price restated in today's shares. */
internal data class ChartTrade(val transaction: Transaction, val chartPrice: BigDecimal)

/**
 * What every split after [date] multiplied the share count by. Old prices are divided by it, so a 4-for-1 split
 * doesn't show as a cliff in the line.
 */
internal fun splitFactorAfter(date: LocalDate, transactions: List<Transaction>): BigDecimal =
    transactions
        .filter { it.type == TransactionType.SPLIT && it.splitFrom.signum() > 0 && it.splitTo.signum() > 0 && it.date > date }
        .fold(BigDecimal.ONE) { factor, split -> factor * split.splitTo.divide(split.splitFrom, MathContext.DECIMAL64) }

/** The trades to mark on the chart: buys, sales and transfers in. */
internal fun chartTrades(transactions: List<Transaction>): List<ChartTrade> =
    transactions
        .filter { it.type == TransactionType.BUY || it.type == TransactionType.SELL || it.type == TransactionType.TRANSFER_IN }
        .map { ChartTrade(it, it.price.divide(splitFactorAfter(it.date, transactions), MathContext.DECIMAL64)) }

/** "Bought 10 at $34.56", for the day under the finger. */
internal fun describeTrade(trade: Transaction): String {
    val verb = when (trade.type) {
        TransactionType.SELL -> "Sold"
        TransactionType.TRANSFER_IN -> "Transferred in"
        else -> "Bought"
    }
    return "$verb ${formatQuantity(trade.quantity)} at ${formatPrice(trade.price, trade.currency)}"
}

/**
 * Daily closes, with the person's own buys and sales marked, restated for splits so the line has no cliffs.
 * Touching the chart shows that day's close and what was traded then.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PriceChart(
    points: List<PricePoint>,
    transactions: List<Transaction>,
    currency: String,
    range: String,
    onRangeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    var selected by remember(points) { mutableStateOf<LocalDate?>(null) }
    val lineColor = MaterialTheme.colorScheme.primary
    val buyColor = MaterialTheme.colorScheme.primary
    val sellColor = MaterialTheme.colorScheme.secondary
    val adjusted = remember(transactions) { transactions.any { it.type == TransactionType.SPLIT } }
    val closes = remember(points, transactions) {
        points.map { ChartPoint(it.date, it.close.divide(splitFactorAfter(it.date, transactions), MathContext.DECIMAL64).toDouble()) }
    }
    val trades = remember(points, transactions) {
        val first = points.firstOrNull()?.date
        if (first == null) emptyList() else chartTrades(transactions).filter { it.transaction.date >= first }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RangeChips(range, onRangeChange)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (points.size < 2) {
            Muted("No price history yet.")
            return@Column
        }

        val day = selected?.let { date -> closes.lastOrNull { it.date <= date } }
        if (day == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendKey(lineColor, "Close")
                if (trades.any { it.transaction.type != TransactionType.SELL }) LegendKey(buyColor, "▲ Your buys")
                if (trades.any { it.transaction.type == TransactionType.SELL }) LegendKey(sellColor, "▼ Your sales")
                if (adjusted) Small("Adjusted for splits")
            }
        } else {
            Column {
                Small(formatWeekday(day.date) + ", " + day.date.year)
                Text(
                    formatPrice(BigDecimal.valueOf(day.value), currency) + " close",
                    style = MaterialTheme.typography.bodyMedium.merge(Numeric),
                )
                for (trade in trades.filter { it.transaction.date == day.date }) Small(describeTrade(trade.transaction))
            }
        }
        LineChart(
            lines = remember(closes, lineColor) { listOf(ChartLine(closes, lineColor, filled = true)) },
            formatAxis = { formatCompactMoney(it, currency) },
            description = "Closing prices from ${formatDay(points.first().date)} to ${formatDay(points.last().date)}: " +
                "${formatPrice(points.first().close, currency)} to ${formatPrice(points.last().close, currency)}.",
            selected = day?.date,
            onSelect = { selected = it },
            marks = remember(trades, buyColor, sellColor) {
                trades.map {
                    val sale = it.transaction.type == TransactionType.SELL
                    ChartMark(it.transaction.date, it.chartPrice.toDouble(), if (sale) sellColor else buyColor, up = !sale)
                }
            },
        )
    }
}
