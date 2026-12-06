package com.andreschardong.moneymonkey.ui.portfolio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.R
import com.andreschardong.moneymonkey.data.Access
import com.andreschardong.moneymonkey.data.AssetType
import com.andreschardong.moneymonkey.data.CashBalance
import com.andreschardong.moneymonkey.data.Holding
import com.andreschardong.moneymonkey.data.IncomeYear
import com.andreschardong.moneymonkey.data.PortfolioDetail
import com.andreschardong.moneymonkey.data.PortfolioSummary
import com.andreschardong.moneymonkey.data.RealizedGain
import com.andreschardong.moneymonkey.data.RealizedReport
import com.andreschardong.moneymonkey.data.Suggestion
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.data.countryName
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.components.Amount
import com.andreschardong.moneymonkey.ui.components.Change
import com.andreschardong.moneymonkey.ui.components.ConfirmDialog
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
import com.andreschardong.moneymonkey.ui.components.toneColor
import com.andreschardong.moneymonkey.ui.dayLabel
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatQuantity
import com.andreschardong.moneymonkey.ui.formatRate
import com.andreschardong.moneymonkey.ui.overview.sampleHistory
import com.andreschardong.moneymonkey.ui.theme.MoneyMonkeyTheme
import com.andreschardong.moneymonkey.ui.toneOf
import com.andreschardong.moneymonkey.ui.transaction.DeleteTransactionDialog
import com.andreschardong.moneymonkey.ui.transaction.PickedSecurity
import com.andreschardong.moneymonkey.ui.transaction.TransactionPreset
import com.andreschardong.moneymonkey.ui.transaction.transactionItems
import java.math.BigDecimal
import java.time.LocalDate

/** Where the buttons of the portfolio page lead. The screen itself only shows and asks. */
class PortfolioActions(
    val onAddTransaction: (TransactionPreset?) -> Unit = {},
    val onEditTransaction: (Transaction) -> Unit = {},
    val onDeleteTransaction: (Transaction) -> Unit = {},
    /** With a currency to open the cash form on it. */
    val onCash: (String?) -> Unit = {},
    val onAddProperty: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onEditPortfolio: () -> Unit = {},
    val onDeletePortfolio: () -> Unit = {},
    val onOpenHolding: (Holding) -> Unit = {},
    val onDismissSuggestion: (Suggestion) -> Unit = {},
)

/**
 * One portfolio, in its own currency: what it is worth and how it moved, things to check, its value over time,
 * then its holdings, transactions and income in three tabs. [showGains] is off when the account hides gains and
 * losses. Someone it is only shared with to view sees no buttons that change it.
 */
@Composable
fun PortfolioScreen(
    state: LoadState<PortfolioData>,
    range: String,
    showGains: Boolean,
    onReload: () -> Unit,
    onRangeChange: (String) -> Unit,
    actions: PortfolioActions,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Transaction?>(null) }
    var deletingPortfolio by remember { mutableStateOf(false) }

    LoadedBox(state, onReload, modifier) { data ->
        val detail = data.detail
        val summary = detail.summary
        val currency = summary.baseCurrency
        val canEdit = summary.canEdit
        val holdings = remember(detail) { detail.holdings.sortedByDescending { it.marketValue } }
        val refreshing = (state as? LoadState.Loaded)?.refreshing == true

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
            item(key = "summary") {
                Summary(summary, data.today, showGains, actions, onDelete = { deletingPortfolio = true }, Modifier.padding(start = 20.dp, end = 8.dp))
            }
            if (canEdit) {
                item(key = "actions") { Actions(summary, actions, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) }
            }

            items(data.suggestions, key = { "suggestion-${it.kind}-${it.securityId}-${it.date}" }) { suggestion ->
                SuggestionNotice(suggestion, canEdit, actions, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
            }
            items(detail.warnings) { warning ->
                Notice(warning, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
            }

            item(key = "chart") {
                Panel(Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp)) {
                    ValueChart(data.history?.points.orEmpty(), currency, range, onRangeChange, loading = refreshing, showGains = showGains)
                }
            }
            item(key = "stats") { Stats(detail, showGains, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) }

            item(key = "tabs") {
                PrimaryTabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 20.dp)) {
                    Tab(tab == 0, onClick = { tab = 0 }, text = { Text("Holdings (${detail.holdings.size})") })
                    Tab(tab == 1, onClick = { tab = 1 }, text = { Text("Transactions (${data.transactions.size})") })
                    Tab(tab == 2, onClick = { tab = 2 }, text = { Text(if (showGains) "Income, gains" else "Income") })
                }
            }
            when (tab) {
                0 -> holdingItems(detail, holdings, showGains, canEdit, actions)
                1 -> transactionItems(
                    transactions = data.transactions,
                    filter = filter,
                    onFilterChange = { filter = it },
                    readOnly = !canEdit,
                    onEdit = actions.onEditTransaction,
                    onDelete = { deleting = it },
                )
                else -> incomeItems(data.realized, showGains)
            }
        }
    }

    deleting?.let { transaction ->
        DeleteTransactionDialog(
            transaction,
            onConfirm = {
                deleting = null
                actions.onDeleteTransaction(transaction)
            },
            onDismiss = { deleting = null },
        )
    }
    val summary = (state as? LoadState.Loaded)?.value?.detail?.summary
    if (deletingPortfolio && summary != null) {
        val count = summary.transactionsCount
        ConfirmDialog(
            title = "Delete ${summary.name}?",
            message = "This removes the portfolio and its $count transaction${if (count == 1) "" else "s"}. It cannot be undone.",
            confirm = "Delete portfolio",
            onConfirm = {
                deletingPortfolio = false
                actions.onDeletePortfolio()
            },
            onDismiss = { deletingPortfolio = false },
        )
    }
}

@Composable
private fun Summary(
    summary: PortfolioSummary,
    today: LocalDate?,
    showGains: Boolean,
    actions: PortfolioActions,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currency = summary.baseCurrency
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    summaryDetails(summary),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (summary.isOwner) OwnerMenu(actions, onDelete)
            }
            summary.description?.let { Small(it, Modifier.padding(end = 12.dp), maxLines = 3) }
            HeroFigure(summary.totalValue, currency)
            if (summary.isOwner && summary.sharedWith > 0) {
                TextButton(onClick = actions.onShare, contentPadding = PaddingValues(0.dp)) {
                    Text("Shared with ${summary.sharedWith} ${if (summary.sharedWith == 1) "person" else "people"}")
                }
            }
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
            Modifier.padding(end = 12.dp),
        )
    }
}

/** What only the owner may do: share, rename, delete. */
@Composable
private fun OwnerMenu(actions: PortfolioActions, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Portfolio options")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Share…") }, onClick = { open = false; actions.onShare() })
            DropdownMenuItem(text = { Text("Edit portfolio") }, onClick = { open = false; actions.onEditPortfolio() })
            DropdownMenuItem(text = { Text("Delete portfolio") }, onClick = { open = false; onDelete() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(summary: PortfolioSummary, actions: PortfolioActions, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (summary.isRealEstate) {
            Button(onClick = actions.onAddProperty) { Text("Add property") }
            OutlinedButton(onClick = { actions.onAddTransaction(null) }) { Text("Add transaction") }
        } else {
            Button(onClick = { actions.onAddTransaction(null) }) { Text("Add transaction") }
        }
        OutlinedButton(onClick = { actions.onCash(null) }) { Text("Cash") }
    }
}

@Composable
private fun SuggestionNotice(suggestion: Suggestion, canEdit: Boolean, actions: PortfolioActions, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = if (canEdit) 2.dp else 10.dp)) {
            Text(describeSuggestion(suggestion), style = MaterialTheme.typography.bodyMedium)
            if (canEdit) {
                Row {
                    TextButton(onClick = { actions.onAddTransaction(presetFor(suggestion)) }) {
                        Text(if (suggestion.kind == "Split") "Record split" else "Record dividend")
                    }
                    TextButton(onClick = { actions.onDismissSuggestion(suggestion) }) { Text("Dismiss") }
                }
            }
        }
    }
}

@Composable
private fun Stats(detail: PortfolioDetail, showGains: Boolean, modifier: Modifier = Modifier) {
    val currency = detail.summary.baseCurrency
    FactGrid(
        buildList {
            add(Fact("Book value") { Amount(detail.costBasis, currency) })
            if (showGains) {
                add(Fact("Unrealized gain") { Change(detail.unrealizedGain, null, currency) })
                add(Fact("Realized gain") { Change(detail.realizedGain, null, currency) })
            }
            add(Fact("Dividends and interest") { Amount(detail.dividends + detail.interest, currency) })
            add(Fact("Cash") { Amount(detail.summary.cashValue, currency) })
            add(Fact("Fees paid") { Amount(detail.fees, currency) })
        },
        modifier,
    )
}

private fun LazyListScope.holdingItems(
    detail: PortfolioDetail,
    holdings: List<Holding>,
    showGains: Boolean,
    canEdit: Boolean,
    actions: PortfolioActions,
) {
    val summary = detail.summary
    val currency = summary.baseCurrency

    if (holdings.isEmpty() && detail.cash.isEmpty()) {
        item(key = "nothing-held") {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Muted(
                    if (summary.isRealEstate) {
                        "No properties yet. Add one with what you paid and what it is worth now, and enter any cash in the account."
                    } else {
                        "No holdings yet. Record a buy, or a transfer in for shares you already own, and enter the cash in the account."
                    },
                )
                if (canEdit) {
                    Row {
                        if (summary.isRealEstate) {
                            TextButton(onClick = actions.onAddProperty) { Text("Add a property") }
                        } else {
                            TextButton(onClick = { actions.onAddTransaction(null) }) { Text("Add a transaction") }
                        }
                        TextButton(onClick = { actions.onCash(null) }) { Text("Set cash balance") }
                    }
                }
            }
        }
        return
    }

    items(holdings, key = { "holding-${it.securityId}" }) { holding ->
        HoldingRow(holding, currency, showGains, onOpen = { actions.onOpenHolding(holding) })
        HorizontalDivider(Modifier.padding(horizontal = 20.dp))
    }
    items(detail.cash, key = { "cash-${it.currency}" }) { cash ->
        CashRow(cash, currency, onEdit = if (canEdit) ({ actions.onCash(cash.currency) }) else null)
        HorizontalDivider(Modifier.padding(horizontal = 20.dp))
    }
    if (detail.cash.isEmpty()) {
        item(key = "no-cash") {
            Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Muted("Cash not entered yet.", Modifier.weight(1f))
                if (canEdit) TextButton(onClick = { actions.onCash(null) }) { Text("Set cash balance") }
            }
        }
    }
    item(key = "total") {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Column(horizontalAlignment = Alignment.End) {
                Text(formatMoney(summary.totalValue, currency), style = MaterialTheme.typography.titleMedium.merge(Numeric))
                if (showGains) {
                    Change(detail.unrealizedGain, null, currency, alignment = Alignment.End, amountStyle = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun HoldingRow(holding: Holding, currency: String, showGains: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${holding.symbol}", role = Role.Button, onClick = onOpen)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(holding.symbol, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Small(holding.name)
            Small(holdingDetails(holding))
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(formatMoney(holding.marketValue, currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric))
            if (holding.currency != currency) Small(formatMoney(holding.marketValueLocal, holding.currency))
            if (showGains) {
                Change(
                    holding.unrealizedGain,
                    holding.unrealizedGainPercent,
                    currency,
                    alignment = Alignment.End,
                    amountStyle = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun CashRow(cash: CashBalance, currency: String, onEdit: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cash ${cash.currency}", style = MaterialTheme.typography.titleMedium)
                onEdit?.let { TextButton(onClick = it) { Text("Edit") } }
            }
            Small("as of ${formatDay(cash.asOf)}")
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                formatMoney(cash.value, currency),
                style = MaterialTheme.typography.bodyLarge.merge(Numeric),
                color = if (cash.balance.signum() < 0) toneColor(toneOf(cash.balance)) else MaterialTheme.colorScheme.onSurface,
            )
            if (cash.currency != currency) Small("${formatMoney(cash.balance, cash.currency)} × ${formatRate(cash.fxRate)}")
        }
    }
}

private fun LazyListScope.incomeItems(report: RealizedReport?, showGains: Boolean) {
    if (report == null || report.years.isEmpty()) {
        item(key = "no-income") {
            Muted("Sales, dividends and interest will be summarized here by year.", Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
        }
        return
    }
    item(key = "by-year") {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("By year")
            if (showGains) {
                Small(
                    "Gains use the adjusted cost base (average cost) in ${report.currency}, converted at each trade's exchange rate.",
                    maxLines = 3,
                )
            }
        }
    }
    items(report.years.sortedByDescending { it.year }, key = { "year-${it.year}" }) { year ->
        YearRow(year, report.currency, showGains)
        HorizontalDivider(Modifier.padding(horizontal = 20.dp))
    }
    if (report.sales.isNotEmpty()) {
        item(key = "sales") { SectionTitle("Sales", Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp)) }
        items(report.sales.sortedByDescending { it.date }, key = { "sale-${it.transactionId}" }) { sale ->
            SaleRow(sale, report.currency, showGains)
            HorizontalDivider(Modifier.padding(horizontal = 20.dp))
        }
    }
}

@Composable
private fun YearRow(year: IncomeYear, currency: String, showGains: Boolean) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(year.year.toString(), style = MaterialTheme.typography.titleMedium.merge(Numeric))
        FactGrid(
            buildList {
                if (showGains) add(Fact("Realized gain") { Change(year.gain, null, currency) })
                add(Fact("Dividends") { Amount(year.dividends, currency) })
                add(Fact("Interest") { Amount(year.interest, currency) })
                add(Fact("Tax withheld") { Amount(year.taxWithheld, currency) })
                add(Fact("Proceeds") { Amount(year.proceeds, currency) })
                add(Fact("Book value sold") { Amount(year.costBasis, currency) })
            },
        )
    }
}

@Composable
private fun SaleRow(sale: RealizedGain, currency: String, showGains: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(sale.symbol, style = MaterialTheme.typography.titleSmall)
            Small("${formatDay(sale.date)} · ${formatQuantity(sale.quantity)} shares")
            Small("Book value ${formatMoney(sale.costBasis, currency)}")
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(formatMoney(sale.proceeds, currency), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
            if (showGains) Change(sale.gain, null, currency, alignment = Alignment.End, amountStyle = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The line over the portfolio's value: its currency and what else sets it apart. */
internal fun summaryDetails(summary: PortfolioSummary): String = listOfNotNull(
    summary.baseCurrency,
    if (summary.isRealEstate) "Real estate" else null,
    summary.country?.let(::countryName),
    when (summary.access) {
        Access.OWNER -> null
        Access.EDIT -> "shared by ${summary.ownerEmail ?: "someone else"}, you can record transactions and cash"
        else -> "shared by ${summary.ownerEmail ?: "someone else"}, to view"
    },
).joinToString(" · ")

/** "12 shares at $34.56"; a property is one unit, so it just says so. */
internal fun holdingDetails(holding: Holding): String = when {
    holding.assetType == AssetType.REAL_ESTATE && holding.quantity.compareTo(BigDecimal.ONE) == 0 -> "Property"
    holding.priceMissing -> "${shares(holding.quantity)}, no price yet: shown at cost"
    else -> "${shares(holding.quantity)} at ${formatPrice(holding.price ?: holding.averageCost, holding.currency)}"
}

private fun shares(quantity: BigDecimal): String =
    formatQuantity(quantity) + if (quantity.compareTo(BigDecimal.ONE) == 0) " share" else " shares"

/** What a split or dividend the market reported says on the page. */
internal fun describeSuggestion(s: Suggestion): String =
    if (s.kind == "Split") {
        "${s.symbol} split ${formatQuantity(s.splitTo ?: BigDecimal.ONE)}-for-${formatQuantity(s.splitFrom ?: BigDecimal.ONE)} on " +
            "${formatDay(s.date)}. Until the split is recorded, its value and chart are off."
    } else {
        "${s.symbol} went ex-dividend on ${formatDay(s.date)}: ${formatMoney(s.perShare ?: BigDecimal.ZERO, s.currency)} a share on " +
            "${formatQuantity(s.quantity ?: BigDecimal.ZERO)} shares is about ${formatMoney(s.amount ?: BigDecimal.ZERO, s.currency)}."
    }

/** The transaction form opened to record a suggestion, already filled in. */
internal fun presetFor(s: Suggestion): TransactionPreset {
    val security = PickedSecurity(s.securityId, s.symbol, s.name, s.currency)
    return if (s.kind == "Split") {
        TransactionPreset(TransactionType.SPLIT, security, s.date, splitFrom = s.splitFrom ?: BigDecimal.ONE, splitTo = s.splitTo ?: BigDecimal.ONE)
    } else {
        TransactionPreset(TransactionType.DIVIDEND, security, s.date, amount = s.amount, currency = s.currency)
    }
}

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

internal val sampleSuggestion = Suggestion(
    kind = "Dividend",
    securityId = "VFV.TO",
    symbol = "VFV.TO",
    name = "Vanguard S&P 500 Index ETF",
    date = LocalDate.of(2026, 11, 28),
    currency = "CAD",
    perShare = BigDecimal("0.3712"),
    quantity = BigDecimal("210.5"),
    amount = BigDecimal("78.14"),
)

@Preview(showBackground = true)
@Composable
private fun PortfolioPreview() {
    MoneyMonkeyTheme {
        Surface {
            PortfolioScreen(
                state = LoadState.Loaded(
                    PortfolioData(samplePortfolio, LocalDate.of(2026, 12, 3), sampleHistory, suggestions = listOf(sampleSuggestion)),
                ),
                range = "1Y",
                showGains = true,
                onReload = {},
                onRangeChange = {},
                actions = PortfolioActions(),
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
                range = "1Y",
                showGains = false,
                onReload = {},
                onRangeChange = {},
                actions = PortfolioActions(),
            )
        }
    }
}
