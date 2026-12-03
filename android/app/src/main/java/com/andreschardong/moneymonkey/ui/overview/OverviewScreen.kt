@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.DISPLAY_CURRENCIES
import com.andreschardong.moneymonkey.data.Overview
import com.andreschardong.moneymonkey.data.OverviewPortfolio
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.components.Amount
import com.andreschardong.moneymonkey.ui.components.Change
import com.andreschardong.moneymonkey.ui.components.Fact
import com.andreschardong.moneymonkey.ui.components.FactGrid
import com.andreschardong.moneymonkey.ui.components.HeroFigure
import com.andreschardong.moneymonkey.ui.components.LoadedBox
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Notice
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.dayLabel
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatWeekday
import com.andreschardong.moneymonkey.ui.theme.MoneyMonkeyTheme
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Everything you hold: the net worth and how it moved, then one line per portfolio. [currency] is the one picked
 * on the switch; [showGains] is off when the account hides gains and losses.
 */
@Composable
fun OverviewScreen(
    state: LoadState<OverviewData>,
    currency: String,
    showGains: Boolean,
    onReload: () -> Unit,
    onCurrencyChange: (String) -> Unit,
    onOpen: (OverviewPortfolio) -> Unit,
    modifier: Modifier = Modifier,
) {
    LoadedBox(state, onReload, modifier) { data ->
        val overview = data.overview
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            item(key = "summary") {
                Summary(overview, data.today, currency, showGains, onCurrencyChange, Modifier.padding(horizontal = 20.dp))
            }
            items(overview.warnings) { warning ->
                Notice(warning, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
            }
            item(key = "portfolios") {
                SectionTitle("Portfolios", Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 4.dp))
            }
            if (overview.portfolios.isEmpty()) {
                item(key = "none") {
                    Muted("None yet. Create a portfolio on the website and it shows up here.", Modifier.padding(20.dp))
                }
            }
            items(overview.portfolios, key = { it.id }) { portfolio ->
                PortfolioRow(portfolio, overview.currency, showGains, onOpen = { onOpen(portfolio) })
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }
        }
    }
}

@Composable
private fun Summary(
    overview: Overview,
    today: LocalDate?,
    currency: String,
    showGains: Boolean,
    onCurrencyChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            Text(
                "Net worth",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HeroFigure(overview.totalValue, overview.currency)
        }
        CurrencySwitch(currency, onCurrencyChange)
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

@Composable
private fun CurrencySwitch(selected: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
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
            Text(
                portfolioDetails(portfolio),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(formatMoney(portfolio.valueInDisplay, currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric))
            if (showGains) {
                Change(
                    portfolio.dayChangeInDisplay,
                    percent = null,
                    currency = currency,
                    alignment = Alignment.End,
                    amountStyle = MaterialTheme.typography.bodySmall,
                )
            } else if (portfolio.baseCurrency != currency) {
                Text(
                    formatMoney(portfolio.value, portfolio.baseCurrency),
                    style = MaterialTheme.typography.bodySmall.merge(Numeric),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The line under a portfolio's name: "CAD · 5 holdings", with what else sets it apart. */
internal fun portfolioDetails(portfolio: OverviewPortfolio): String = listOfNotNull(
    portfolio.baseCurrency,
    if (portfolio.kind == "RealEstate") "Real estate" else null,
    if (portfolio.holdingsCount == 1) "1 holding" else "${portfolio.holdingsCount} holdings",
    if (portfolio.access != "Owner") "shared by ${portfolio.ownerEmail ?: "someone else"}" else null,
).joinToString(" · ")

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
        samplePortfolio("5", "Family", "12000.00", "84.20").copy(access = "Viewer", ownerEmail = "sam@example.com"),
    ),
)

@Preview(showBackground = true)
@Composable
private fun OverviewPreview() {
    MoneyMonkeyTheme {
        Surface {
            OverviewScreen(
                state = LoadState.Loaded(OverviewData(sampleOverview, LocalDate.of(2026, 12, 3))),
                currency = "CAD",
                showGains = true,
                onReload = {},
                onCurrencyChange = {},
                onOpen = {},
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
                    OverviewData(sampleOverview, LocalDate.of(2026, 12, 2)),
                    refreshError = "Money Monkey can't reach its server. Check the connection and try again.",
                ),
                currency = "USD",
                showGains = false,
                onReload = {},
                onCurrencyChange = {},
                onOpen = {},
            )
        }
    }
}
