package com.andreschardong.moneymonkey.ui.portfolio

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.CashBalance
import com.andreschardong.moneymonkey.data.Holding
import com.andreschardong.moneymonkey.data.PortfolioDetail
import com.andreschardong.moneymonkey.data.PortfolioSummary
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
import com.andreschardong.moneymonkey.ui.components.PercentChange
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.dayLabel
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatQuantity
import com.andreschardong.moneymonkey.ui.theme.MoneyMonkeyTheme
import java.math.BigDecimal
import java.time.LocalDate

/**
 * One portfolio, in its own currency: what it is worth and how it moved, then its holdings, largest first, and
 * its cash. [showGains] is off when the account hides gains and losses.
 */
@Composable
fun PortfolioScreen(
    state: LoadState<PortfolioData>,
    showGains: Boolean,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LoadedBox(state, onReload, modifier) { data ->
        val detail = data.detail
        val currency = detail.summary.baseCurrency
        val holdings = remember(detail) { detail.holdings.sortedByDescending { it.marketValue } }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            item(key = "summary") {
                Summary(detail.summary, data.today, showGains, Modifier.padding(horizontal = 20.dp))
            }
            items(detail.warnings) { warning ->
                Notice(warning, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
            }

            item(key = "holdings") {
                SectionTitle("Holdings", Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 4.dp))
            }
            if (holdings.isEmpty()) {
                item(key = "no-holdings") { Muted("None yet.", Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) }
            }
            items(holdings, key = { it.securityId }) { holding ->
                HoldingRow(holding, currency, showGains)
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }

            item(key = "cash") {
                SectionTitle("Cash", Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 4.dp))
            }
            if (detail.cash.isEmpty()) {
                item(key = "no-cash") { Muted("Not entered yet.", Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) }
            }
            items(detail.cash, key = { "cash-${it.currency}" }) { cash ->
                CashRow(cash, currency)
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }
        }
    }
}

@Composable
private fun Summary(summary: PortfolioSummary, today: LocalDate?, showGains: Boolean, modifier: Modifier = Modifier) {
    val currency = summary.baseCurrency
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            Text(
                summaryDetails(summary),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            HeroFigure(summary.totalValue, currency)
        }
        FactGrid(
            buildList {
                if (showGains) {
                    add(Fact(dayLabel(summary.dayChangeDate, today)) {
                        Change(summary.dayChange, summary.dayChangePercent, currency)
                    })
                    add(Fact("Total return") {
                        val totalReturn = summary.totalReturn
                        if (totalReturn != null) {
                            Change(totalReturn, summary.totalReturnPercent, currency)
                        } else {
                            Muted("Record a deposit to track")
                        }
                    })
                    summary.annualizedReturn?.let { perYear ->
                        add(Fact("Per year, money-weighted") { PercentChange(perYear) })
                    }
                }
                add(Fact("Net deposits") { Amount(summary.netContributions, currency) })
            },
        )
    }
}

@Composable
private fun HoldingRow(holding: Holding, currency: String, showGains: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(holding.symbol, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Small(holding.name)
            Small(holdingDetails(holding))
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(formatMoney(holding.marketValue, currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric))
            if (showGains) {
                Change(
                    holding.unrealizedGain,
                    holding.unrealizedGainPercent,
                    currency,
                    alignment = Alignment.End,
                    amountStyle = MaterialTheme.typography.bodySmall,
                )
            } else if (holding.currency != currency) {
                Small(formatMoney(holding.marketValueLocal, holding.currency))
            }
        }
    }
}

@Composable
private fun CashRow(cash: CashBalance, currency: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(cash.currency, style = MaterialTheme.typography.titleMedium)
            Small("as of ${formatDay(cash.asOf)}")
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(formatMoney(cash.value, currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric))
            if (cash.currency != currency) Small(formatMoney(cash.balance, cash.currency))
        }
    }
}

@Composable
private fun Small(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.merge(Numeric),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The line over the portfolio's value: its currency and what else sets it apart. */
internal fun summaryDetails(summary: PortfolioSummary): String = listOfNotNull(
    summary.baseCurrency,
    if (summary.kind == "RealEstate") "Real estate" else null,
    if (summary.access != "Owner") "shared by ${summary.ownerEmail ?: "someone else"}" else null,
).joinToString(" · ")

/** "12 shares at $34.56"; a property is one unit, so it just says so. */
internal fun holdingDetails(holding: Holding): String = when {
    holding.assetType == "RealEstate" && holding.quantity.compareTo(BigDecimal.ONE) == 0 -> "Property"
    holding.priceMissing -> "${shares(holding.quantity)}, no price yet: shown at cost"
    else -> "${shares(holding.quantity)} at ${formatPrice(holding.price ?: holding.averageCost, holding.currency)}"
}

private fun shares(quantity: BigDecimal): String =
    formatQuantity(quantity) + if (quantity.compareTo(BigDecimal.ONE) == 0) " share" else " shares"

// ---- previews: the screen with made-up numbers, in Android Studio or on a device without signing in ----------

private fun sampleHolding(symbol: String, name: String, quantity: String, price: String, gain: String, currency: String = "CAD") =
    Holding(
        securityId = symbol,
        symbol = symbol,
        name = name,
        assetType = "Etf",
        currency = currency,
        quantity = BigDecimal(quantity),
        averageCost = BigDecimal(price),
        costBasis = BigDecimal(quantity) * BigDecimal(price),
        price = BigDecimal(price),
        marketValue = BigDecimal(quantity) * BigDecimal(price),
        marketValueLocal = BigDecimal(quantity) * BigDecimal(price),
        dayChange = BigDecimal.ZERO,
        unrealizedGain = BigDecimal(gain),
        unrealizedGainPercent = BigDecimal("0.0812"),
        realizedGain = BigDecimal.ZERO,
        dividends = BigDecimal.ZERO,
        weight = BigDecimal("0.25"),
        fxRate = BigDecimal.ONE,
    )

internal val samplePortfolio = PortfolioDetail(
    summary = PortfolioSummary(
        id = "1",
        name = "TFSA",
        baseCurrency = "CAD",
        totalValue = BigDecimal("92110.40"),
        holdingsValue = BigDecimal("85549.47"),
        cashValue = BigDecimal("6560.93"),
        dayChange = BigDecimal("-2100.11"),
        dayChangePercent = BigDecimal("-0.0223"),
        totalReturn = BigDecimal("14238.12"),
        totalReturnPercent = BigDecimal("0.1828"),
        annualizedReturn = BigDecimal("0.0934"),
        netContributions = BigDecimal("77872.28"),
        holdingsCount = 4,
        transactionsCount = 37,
        access = "Owner",
        dayChangeDate = LocalDate.of(2026, 12, 2),
    ),
    costBasis = BigDecimal("71311.35"),
    unrealizedGain = BigDecimal("14238.12"),
    realizedGain = BigDecimal.ZERO,
    dividends = BigDecimal.ZERO,
    interest = BigDecimal.ZERO,
    fees = BigDecimal.ZERO,
    taxWithheld = BigDecimal.ZERO,
    holdings = listOf(
        sampleHolding("XEQT.TO", "iShares Core Equity ETF Portfolio", "1250", "38.42", "6120.55"),
        sampleHolding("VFV.TO", "Vanguard S&P 500 Index ETF", "210.5", "151.07", "8540.10"),
        sampleHolding("SHOP", "Shopify Inc. Class A Subordinate Voting Shares", "1", "112.30", "-422.53", currency = "USD"),
        sampleHolding("PENNY.V", "A penny stock with no price yet", "4000", "0.0425", "0").copy(priceMissing = true),
    ),
    cash = listOf(
        CashBalance("CAD", BigDecimal("5200.00"), LocalDate.of(2026, 12, 1), BigDecimal.ONE, BigDecimal("5200.00")),
        CashBalance("USD", BigDecimal("975.00"), LocalDate.of(2026, 11, 28), BigDecimal("1.3958"), BigDecimal("1360.93")),
    ),
)

@Preview(showBackground = true)
@Composable
private fun PortfolioPreview() {
    MoneyMonkeyTheme {
        Surface {
            PortfolioScreen(
                state = LoadState.Loaded(PortfolioData(samplePortfolio, LocalDate.of(2026, 12, 3))),
                showGains = true,
                onReload = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PortfolioWithoutGainsPreview() {
    MoneyMonkeyTheme(dark = true) {
        Surface {
            PortfolioScreen(
                state = LoadState.Loaded(PortfolioData(samplePortfolio, LocalDate.of(2026, 12, 2)), refreshing = true),
                showGains = false,
                onReload = {},
            )
        }
    }
}
