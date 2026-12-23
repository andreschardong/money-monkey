package com.andreschardong.moneymonkey.ui.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.Access
import com.andreschardong.moneymonkey.data.Allocation
import com.andreschardong.moneymonkey.data.DISPLAY_CURRENCIES
import com.andreschardong.moneymonkey.data.History
import com.andreschardong.moneymonkey.data.HistoryPoint
import com.andreschardong.moneymonkey.data.Mover
import com.andreschardong.moneymonkey.data.Overview
import com.andreschardong.moneymonkey.data.OverviewPortfolio
import com.andreschardong.moneymonkey.data.PortfolioKind
import com.andreschardong.moneymonkey.data.countryName
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.components.AllocationBar
import com.andreschardong.moneymonkey.ui.components.Amount
import com.andreschardong.moneymonkey.ui.components.Change
import com.andreschardong.moneymonkey.ui.components.Fact
import com.andreschardong.moneymonkey.ui.components.FactGrid
import com.andreschardong.moneymonkey.ui.components.HeroFigure
import com.andreschardong.moneymonkey.ui.components.LoadedBox
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Notice
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Panel
import com.andreschardong.moneymonkey.ui.components.PercentChange
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.components.ValueChart
import com.andreschardong.moneymonkey.ui.dayLabel
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatWeekday
import com.andreschardong.moneymonkey.ui.theme.MoneyMonkeyTheme
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Everything you hold: the net worth and how it moved, its value over time, one line per portfolio, how it
 * splits by currency, type and country, and the day's biggest moves. [choices] is what the switches are set to;
 * [showGains] is off when the account hides gains and losses, which also takes away the way to the monthly returns.
 */
@Composable
fun OverviewScreen(
    state: LoadState<OverviewData>,
    choices: OverviewChoices,
    showGains: Boolean,
    onReload: () -> Unit,
    onCurrencyChange: (String) -> Unit,
    onIncludeRealEstateChange: (Boolean) -> Unit,
    onRangeChange: (String) -> Unit,
    onOpen: (OverviewPortfolio) -> Unit,
    onCreatePortfolio: () -> Unit,
    onOpenMonthly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LoadedBox(state, onReload, modifier) { data ->
        val overview = data.overview
        val refreshing = (state as? LoadState.Loaded)?.refreshing == true

        // Nothing at all yet: say what a portfolio is and offer to make the first one.
        if (overview.portfolios.isEmpty() && choices.includeRealEstate) {
            Welcome(onCreatePortfolio)
            return@LoadedBox
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            item(key = "summary") {
                Summary(overview, data.today, choices, showGains, onCurrencyChange, onIncludeRealEstateChange, Modifier.padding(horizontal = 20.dp))
            }
            items(overview.warnings) { warning ->
                Notice(warning, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
            }
            item(key = "chart") {
                Panel(Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp)) {
                    ValueChart(
                        points = data.history?.points.orEmpty(),
                        currency = overview.currency,
                        range = choices.range,
                        onRangeChange = onRangeChange,
                        loading = refreshing,
                        showGains = showGains,
                    )
                    if (showGains) TextButton(onClick = onOpenMonthly) { Text("Monthly performance") }
                }
            }

            item(key = "portfolios") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionTitle("Portfolios", Modifier.weight(1f))
                    TextButton(onClick = onCreatePortfolio) { Text("New portfolio") }
                }
            }
            if (overview.portfolios.isEmpty()) {
                item(key = "none") { Muted("None without real estate.", Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) }
            }
            items(overview.portfolios, key = { it.id }) { portfolio ->
                PortfolioRow(portfolio, overview.currency, showGains, onOpen = { onOpen(portfolio) })
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }

            item(key = "by-currency") {
                Split("By currency", "Where your money is exposed, cash included.", overview.byCurrency, overview.currency, "Nothing invested yet.")
            }
            item(key = "by-type") {
                Split("By type", "Stocks, funds and cash across all portfolios.", overview.byAssetType, overview.currency, "Nothing invested yet.")
            }
            item(key = "by-country") {
                Split(
                    "By country",
                    "Where your accounts are held, each portfolio counted whole.",
                    countrySplit(overview.byCountry),
                    overview.currency,
                    "Give a portfolio a country (Edit portfolio) to see the split.",
                )
            }
            if (showGains && overview.movers.isNotEmpty()) {
                item(key = "movers") { Movers(overview.movers) }
            }
        }
    }
}

@Composable
private fun Welcome(onCreatePortfolio: () -> Unit) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Start with a portfolio", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Create one for each account you hold, such as a TFSA, an RRSP or a US margin account. A portfolio " +
                "reports in CAD, USD or EUR and can hold cash and stocks in any currency.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onCreatePortfolio) { Text("Create portfolio") }
    }
}

@Composable
private fun Summary(
    overview: Overview,
    today: LocalDate?,
    choices: OverviewChoices,
    showGains: Boolean,
    onCurrencyChange: (String) -> Unit,
    onIncludeRealEstateChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            Text(
                if (choices.includeRealEstate) "Net worth" else "Net worth without real estate",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HeroFigure(overview.totalValue, overview.currency)
        }
        CurrencySwitch(choices.currency, onCurrencyChange)
        RealEstateSwitch(choices.includeRealEstate, onIncludeRealEstateChange)
        FactGrid(
            buildList {
                if (showGains) {
                    add(Fact(dayLabel(overview.dayChangeDate, today)) {
                        Change(overview.dayChange, overview.dayChangePercent, overview.currency)
                    })
                    add(Fact("Total return") {
                        val totalReturn = overview.totalReturn
                        if (totalReturn != null) {
                            Change(totalReturn, overview.totalReturnPercent, overview.currency)
                        } else {
                            Muted("Record deposits to track")
                        }
                    })
                }
                add(Fact("Net deposits") { Amount(overview.netContributions, overview.currency) })
                add(Fact("Prices from") { Text(formatWeekday(overview.pricesAsOf), style = MaterialTheme.typography.bodyLarge) })
            },
        )
    }
}

/** The currency everything is added up in. Shared with the assets screen. */
@Composable
fun CurrencySwitch(selected: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        DISPLAY_CURRENCIES.forEachIndexed { index, code ->
            SegmentedButton(
                selected = code == selected,
                onClick = { onChange(code) },
                shape = SegmentedButtonDefaults.itemShape(index, DISPLAY_CURRENCIES.size),
            ) { Text(code) }
        }
    }
}

/** Whether properties count. The whole row is the switch, so it is easy to hit. Shared with the assets screen. */
@Composable
fun RealEstateSwitch(include: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().toggleable(include, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Include real estate", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = include, onCheckedChange = null)
    }
}

@Composable
private fun PortfolioRow(portfolio: OverviewPortfolio, currency: String, showGains: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${portfolio.name}", role = Role.Button, onClick = onOpen)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(portfolio.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Small(portfolioDetails(portfolio))
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(formatMoney(portfolio.valueInDisplay, currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric))
            if (portfolio.baseCurrency != currency) Small(formatMoney(portfolio.value, portfolio.baseCurrency))
            if (showGains) {
                val totalReturn = portfolio.totalReturnInDisplay
                if (totalReturn != null) {
                    Change(
                        totalReturn,
                        portfolio.totalReturnPercent,
                        currency = currency,
                        alignment = Alignment.End,
                        amountStyle = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Change(
                        portfolio.dayChangeInDisplay,
                        percent = null,
                        currency = currency,
                        alignment = Alignment.End,
                        amountStyle = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun Split(title: String, caption: String, items: List<Allocation>, currency: String, empty: String) {
    Panel(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp), title = title) {
        Small(caption, maxLines = 2)
        if (items.isEmpty()) Muted(empty) else AllocationBar(items, currency)
    }
}

@Composable
private fun Movers(movers: List<Mover>) {
    Panel(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp), title = "Biggest moves") {
        Small("Last close against the one before, for everything you hold.", maxLines = 2)
        for (mover in movers) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(mover.symbol, style = MaterialTheme.typography.titleSmall)
                    Small(mover.name)
                }
                Text(formatPrice(mover.price, mover.currency), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                PercentChange(mover.dayChangePercent)
            }
        }
    }
}

/** The line under a portfolio's name: "CAD · 5 holdings", with what else sets it apart. */
internal fun portfolioDetails(portfolio: OverviewPortfolio): String = listOfNotNull(
    portfolio.baseCurrency,
    if (portfolio.kind == PortfolioKind.REAL_ESTATE) "Real estate" else null,
    if (portfolio.holdingsCount == 1) "1 holding" else "${portfolio.holdingsCount} holdings",
    portfolio.country?.let(::countryName),
    if (portfolio.access != Access.OWNER) "shared by ${portfolio.ownerEmail ?: "someone else"}" else null,
).joinToString(" · ")

/**
 * The split by country with the countries' names; empty when no portfolio has a country, so the screen can say
 * how to get one. The slice with no key is the portfolios without a country, and keeps the server's label.
 */
internal fun countrySplit(byCountry: List<Allocation>): List<Allocation> =
    if (byCountry.none { it.key.isNotEmpty() }) emptyList()
    else byCountry.map { if (it.key.isEmpty()) it else it.copy(label = countryName(it.key)) }

// ---- previews: the screen with made-up numbers, in Android Studio or on a device without signing in ----------

private fun samplePortfolio(id: String, name: String, value: String, day: String, base: String = "CAD") = OverviewPortfolio(
    id = id,
    name = name,
    baseCurrency = base,
    value = BigDecimal(value),
    valueInDisplay = BigDecimal(value),
    dayChangeInDisplay = BigDecimal(day),
    holdingsCount = 5,
    access = "Owner",
)

private fun slice(key: String, label: String, value: String, weight: String) = Allocation(key, label, BigDecimal(value), BigDecimal(weight))

internal val sampleOverview = Overview(
    currency = "CAD",
    totalValue = BigDecimal("850322.62"),
    dayChange = BigDecimal("-3432.29"),
    dayChangePercent = BigDecimal("-0.0103"),
    totalReturn = BigDecimal("44238.12"),
    totalReturnPercent = BigDecimal("0.4170"),
    netContributions = BigDecimal("106084.50"),
    cashValue = BigDecimal("6560.93"),
    pricesAsOf = LocalDate.of(2026, 12, 2),
    dayChangeDate = LocalDate.of(2026, 12, 2),
    warnings = listOf("XEQT.TO has no price since Nov 27; it is shown at its last close."),
    portfolios = listOf(
        samplePortfolio("1", "TFSA", "92110.40", "-2100.11"),
        samplePortfolio("2", "RRSP with a name long enough to be cut short", "51651.29", "-1332.18"),
        samplePortfolio("3", "US margin", "6560.93", "0.00", base = "USD").copy(holdingsCount = 1),
        samplePortfolio("4", "Home", "700000.00", "0.00").copy(kind = "RealEstate", holdingsCount = 1),
        samplePortfolio("5", "Family", "12000.00", "84.20").copy(access = "View", ownerEmail = "sam@example.com"),
    ),
    byCurrency = listOf(slice("CAD", "CAD", "790000.00", "0.93"), slice("USD", "USD", "60322.62", "0.07")),
    byAssetType = listOf(
        slice("RealEstate", "Real estate", "700000.00", "0.82"),
        slice("Etf", "ETFs", "143761.69", "0.17"),
        slice("Cash", "Cash", "6560.93", "0.01"),
    ),
    byCountry = listOf(slice("CA", "CA", "843761.69", "0.99"), slice("", "No country", "6560.93", "0.01")),
    movers = listOf(
        Mover("s1", "SHOP", "Shopify Inc.", "USD", BigDecimal("112.30"), BigDecimal("0.0412")),
        Mover("s2", "XEQT.TO", "iShares Core Equity ETF Portfolio", "CAD", BigDecimal("38.42"), BigDecimal("-0.0103")),
    ),
)

internal val sampleHistory = History(
    currency = "CAD",
    range = "1Y",
    points = (0..11).map { month ->
        HistoryPoint(
            LocalDate.of(2026, 1, 1).plusMonths(month.toLong()),
            BigDecimal(780000 + month * 6500 + (if (month % 3 == 0) -9000 else 4000)),
            BigDecimal(760000 + (month / 4) * 15000),
        )
    },
)

@Preview(showBackground = true)
@Composable
private fun OverviewPreview() {
    MoneyMonkeyTheme {
        Surface {
            OverviewScreen(
                state = LoadState.Loaded(OverviewData(sampleOverview, LocalDate.of(2026, 12, 3), sampleHistory)),
                choices = OverviewChoices("CAD", includeRealEstate = true),
                showGains = true,
                onReload = {},
                onCurrencyChange = {},
                onIncludeRealEstateChange = {},
                onRangeChange = {},
                onOpen = {},
                onCreatePortfolio = {},
                onOpenMonthly = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OverviewWithoutGainsPreview() {
    MoneyMonkeyTheme(dark = true) {
        Surface {
            OverviewScreen(
                state = LoadState.Loaded(
                    OverviewData(sampleOverview, LocalDate.of(2026, 12, 2), sampleHistory),
                    refreshError = "Money Monkey can't reach its server. Check the connection and try again.",
                ),
                choices = OverviewChoices("USD", includeRealEstate = false),
                showGains = false,
                onReload = {},
                onCurrencyChange = {},
                onIncludeRealEstateChange = {},
                onRangeChange = {},
                onOpen = {},
                onCreatePortfolio = {},
                onOpenMonthly = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OverviewEmptyPreview() {
    MoneyMonkeyTheme {
        Surface {
            OverviewScreen(
                state = LoadState.Loaded(OverviewData(sampleOverview.copy(portfolios = emptyList()), null)),
                choices = OverviewChoices("CAD", includeRealEstate = true),
                showGains = true,
                onReload = {},
                onCurrencyChange = {},
                onIncludeRealEstateChange = {},
                onRangeChange = {},
                onOpen = {},
                onCreatePortfolio = {},
                onOpenMonthly = {},
            )
        }
    }
}
