package com.andreschardong.moneymonkey.ui.monthly

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.MonthPerformance
import com.andreschardong.moneymonkey.data.MonthlyPerformance
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.components.Fact
import com.andreschardong.moneymonkey.ui.components.FactGrid
import com.andreschardong.moneymonkey.ui.components.LoadedBox
import com.andreschardong.moneymonkey.ui.components.MonthlyChart
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Panel
import com.andreschardong.moneymonkey.ui.components.PercentChange
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.components.toneColor
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatMonth
import com.andreschardong.moneymonkey.ui.formatShortDay
import com.andreschardong.moneymonkey.ui.overview.CurrencySwitch
import com.andreschardong.moneymonkey.ui.overview.RealEstateSwitch
import com.andreschardong.moneymonkey.ui.theme.MoneyMonkeyTheme
import com.andreschardong.moneymonkey.ui.toneOf
import java.math.BigDecimal
import java.time.LocalDate

/**
 * How investments and cash did month by month, under advice not to read much into it. The screen is nothing but gains
 * and losses, so with [showGains] off it says that instead.
 */
@Composable
fun MonthlyScreen(
    state: LoadState<MonthlyPerformance>,
    choices: MonthlyChoices,
    showGains: Boolean,
    onReload: () -> Unit,
    onCurrencyChange: (String) -> Unit,
    onIncludeRealEstateChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!showGains) {
        Muted(
            "Gains and losses are hidden for your account, and this page shows nothing else. You can show them again on the Account page.",
            modifier.padding(24.dp),
        )
        return
    }
    LoadedBox(state, onReload, modifier) { performance ->
        val months = performance.months
        val finished = remember(months) { finishedMonths(months) }
        val newestFirst = remember(months) { months.reversed() }
        val padded = Modifier.padding(horizontal = 20.dp)

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
            item(key = "choices") {
                Column(padded, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Muted("What your investments and cash gained or lost each month, dividends included.")
                    CurrencySwitch(choices.currency, onCurrencyChange)
                    RealEstateSwitch(choices.includeRealEstate, onIncludeRealEstateChange)
                }
            }
            item(key = "advice") {
                Advice(monthlyRecord(finished, performance.totalPercent), Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp))
            }

            if (months.isEmpty()) {
                item(key = "none") {
                    Muted("Nothing to measure yet. The months start with your first purchase, transfer in or cash balance.", padded.padding(top = 20.dp))
                }
                return@LazyColumn
            }

            item(key = "facts") { Facts(performance, finished, padded.padding(top = 20.dp)) }
            item(key = "chart") {
                ReturnPerMonth(months, performance.currency, Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp))
            }
            item(key = "months") { SectionTitle("Month by month", padded.padding(top = 20.dp, bottom = 4.dp)) }
            items(newestFirst, key = { it.month.toString() }) { month ->
                MonthRow(month, performance.currency, running = month === months.last(), padded)
                HorizontalDivider(padded)
            }
            item(key = "note") {
                Text(
                    "Money added is what you put in, less what you took out. You enter cash balances yourself, so a " +
                        "change in one counts as money added or taken out, never as a gain; only a move in its " +
                        "exchange rate does. Income is the dividends and interest you recorded, less fees. The return " +
                        "is time-weighted: it follows how your money did whatever the amount held, so it can differ in " +
                        "direction from the gain in a month when a lot was added or taken out.",
                    padded.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Why this screen should not be taken seriously. [record] is the reader's own months, when there are any. */
@Composable
private fun Advice(record: String?, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Judging your investments by the month is not a good idea",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            record?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            Reason("A month is mostly noise.", "Prices move on news and mood long before a business changes.")
            Reason(
                "Looking often feels worse than it is.",
                "The more often you check, the more losses you see, and that is what pushes people to sell low and buy back high.",
            )
            Reason("Don’t trade on this page.", "A bad month is no reason to sell, and a good one is no reason to buy more.")
            Text(
                "Once or twice a year is enough to check your savings, your costs and your mix. The overview shows the longer view.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "General guidance, not personal financial advice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Reason(point: String, why: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(point) }
            append(" $why")
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun Facts(performance: MonthlyPerformance, finished: List<MonthPerformance>, modifier: Modifier = Modifier) {
    val running = performance.months.last()
    val extremes = remember(finished) { monthlyExtremes(finished) }
    FactGrid(
        buildList {
            add(Fact("${formatMonth(running.month)} so far") { MonthChange(running, performance.currency) })
            performance.totalPercent?.let { total ->
                add(Fact("Since ${sinceLabel(performance.months.first())}") { PercentChange(total) })
            }
            extremes?.let { (best, worst) ->
                add(Fact("Best month, ${formatMonth(best.month)}") { MonthReturn(best) })
                add(Fact("Worst month, ${formatMonth(worst.month)}") { MonthReturn(worst) })
            }
        },
        modifier,
    )
}

/** The chart, under the figures of the month picked on it: the running one until another is touched. */
@Composable
private fun ReturnPerMonth(months: List<MonthPerformance>, currency: String, modifier: Modifier = Modifier) {
    var picked by remember(months) { mutableStateOf(months.last()) }
    Panel(modifier, title = "Return per month") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(monthLabel(picked, running = picked === months.last()), style = MaterialTheme.typography.titleSmall)
                Small("Start value ${formatMoney(picked.startValue, currency)}")
                Small("Money added ${formatMoney(picked.netInvested, currency)}")
                Small("Income ${formatMoney(picked.income, currency)}")
                Small("End value ${formatMoney(picked.endValue, currency)}")
            }
            MonthChange(picked, currency, Alignment.End)
        }
        MonthlyChart(months, picked.month, onSelect = { date -> picked = months.first { it.month == date } })
    }
}

@Composable
private fun MonthRow(month: MonthPerformance, currency: String, running: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(monthLabel(month, running), style = MaterialTheme.typography.titleSmall)
            Small("End value ${formatMoney(month.endValue, currency)}")
        }
        MonthChange(month, currency, Alignment.End)
    }
}

/**
 * A month's return over its gain. Each is coloured by its own sign: they can point different ways in a month when a
 * lot was added or taken out.
 */
@Composable
private fun MonthChange(month: MonthPerformance, currency: String, alignment: Alignment.Horizontal = Alignment.Start) {
    Column(horizontalAlignment = alignment) {
        MonthReturn(month)
        Text(
            formatMoney(month.gain, currency, signed = true),
            style = MaterialTheme.typography.bodySmall.merge(Numeric),
            color = toneColor(toneOf(month.gain)),
        )
    }
}

@Composable
private fun MonthReturn(month: MonthPerformance) {
    month.gainPercent?.let { PercentChange(it) } ?: Muted("—")
}

/** "Oct 2026", "Dec 2026 so far", or "Oct 2026, from Oct 10" when the records start partway through it. */
internal fun monthLabel(month: MonthPerformance, running: Boolean): String = buildString {
    append(formatMonth(month.month))
    if (running) append(" so far")
    if (month.from != null && month.from != month.month) append(", from ${formatShortDay(month.from)}")
}

/** The day the records start, or only the month from a server that does not say which day. */
internal fun sinceLabel(first: MonthPerformance): String = first.from?.let(::formatDay) ?: formatMonth(first.month)

// ---- previews: the screen with made-up numbers, in Android Studio or on a device without signing in ----------

internal val sampleMonthly: MonthlyPerformance = run {
    val returns = listOf(
        "0.0121", "-0.0184", "0.0312", "0.0045", "-0.0420", "0.0268", "0.0157", "-0.0062", "0.0233", "0.0091",
        "-0.0129", "0.0384", "0.0018", "-0.0075", "0.0206", "0.0140", "-0.0311", "0.0052",
    )
    var value = BigDecimal("100000.00")
    MonthlyPerformance(
        currency = "CAD",
        totalPercent = BigDecimal("0.0967"),
        months = returns.mapIndexed { index, text ->
            val start = value
            val bought = BigDecimal(if (index % 3 == 0) "1500.00" else "0.00")
            val gain = start.multiply(BigDecimal(text)).setScale(2, java.math.RoundingMode.HALF_UP)
            value = start + bought + gain
            val month = LocalDate.of(2025, 7, 1).plusMonths(index.toLong())
            MonthPerformance(month, month.plusDays(22), start, bought, BigDecimal("84.20"), value, gain, BigDecimal(text))
        },
    )
}

@Composable
private fun PreviewScreen(performance: MonthlyPerformance, dark: Boolean = false, showGains: Boolean = true) {
    MoneyMonkeyTheme(dark = dark) {
        Surface {
            MonthlyScreen(
                state = LoadState.Loaded(performance),
                choices = MonthlyChoices("CAD", includeRealEstate = true),
                showGains = showGains,
                onReload = {},
                onCurrencyChange = {},
                onIncludeRealEstateChange = {},
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 1700)
@Composable
private fun MonthlyPreview() = PreviewScreen(sampleMonthly)

@Preview(showBackground = true, heightDp = 1700)
@Composable
private fun MonthlyDarkPreview() = PreviewScreen(sampleMonthly, dark = true)

@Preview(showBackground = true)
@Composable
private fun MonthlyFirstMonthPreview() =
    PreviewScreen(sampleMonthly.copy(months = sampleMonthly.months.take(1).map { it.copy(gainPercent = null) }, totalPercent = null))

@Preview(showBackground = true)
@Composable
private fun MonthlyEmptyPreview() = PreviewScreen(MonthlyPerformance("CAD"))

@Preview(showBackground = true)
@Composable
private fun MonthlyHiddenPreview() = PreviewScreen(sampleMonthly, showGains = false)
