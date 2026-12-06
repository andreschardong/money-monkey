package com.andreschardong.moneymonkey.ui.holding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.AssetType
import com.andreschardong.moneymonkey.data.HoldingDetail
import com.andreschardong.moneymonkey.data.PricePoint
import com.andreschardong.moneymonkey.data.Security
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.Amount
import com.andreschardong.moneymonkey.ui.components.Change
import com.andreschardong.moneymonkey.ui.components.Fact
import com.andreschardong.moneymonkey.ui.components.FactGrid
import com.andreschardong.moneymonkey.ui.components.LoadedBox
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Panel
import com.andreschardong.moneymonkey.ui.components.PercentChange
import com.andreschardong.moneymonkey.ui.components.PriceChart
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatQuantity
import com.andreschardong.moneymonkey.ui.formatWeekday
import com.andreschardong.moneymonkey.ui.formatWeight
import com.andreschardong.moneymonkey.ui.transaction.DeleteTransactionDialog
import com.andreschardong.moneymonkey.ui.transaction.transactionItems
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** One holding with its price history; [prices] is empty when that request failed. */
data class HoldingData(val detail: HoldingDetail, val prices: List<PricePoint> = emptyList())

/** One security in one portfolio: its quote and chart, the position, and every transaction in it. */
class HoldingViewModel(
    private val api: ApiClient,
    private val portfolioId: String,
    private val securityId: String,
    now: () -> Long = System::currentTimeMillis,
) : LoadingViewModel<HoldingData>(api.writes, now) {

    private val _range = MutableStateFlow("1Y")
    val range: StateFlow<String> = _range.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** Sentences to say once, such as "Transaction deleted." */
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        load()
    }

    fun setRange(range: String) {
        if (range == _range.value) return
        _range.value = range
        load()
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            if (attempt({ _messages.trySend(it) }) { api.deleteTransaction(portfolioId, transaction.id) } != null) {
                _messages.trySend("Transaction deleted.")
                load()
            }
        }
    }

    override suspend fun fetch(): HoldingData = coroutineScope {
        val range = _range.value
        val detail = async { api.holding(portfolioId, securityId) }
        val prices = async { runCatching { api.prices(securityId, range) }.getOrDefault(emptyList()) }
        HoldingData(detail.await(), prices.await())
    }
}

/** Where the buttons of the holding page lead. */
class HoldingActions(
    val onAddTransaction: (HoldingDetail) -> Unit = {},
    val onEditTransaction: (HoldingDetail, Transaction) -> Unit = { _, _ -> },
    val onDeleteTransaction: (Transaction) -> Unit = {},
    val onUpdatePrice: (Security) -> Unit = {},
    val onOpenQuote: (Security) -> Unit = {},
)

/** [canEdit] is off for a portfolio that is only shared to view. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HoldingScreen(
    state: LoadState<HoldingData>,
    range: String,
    showGains: Boolean,
    canEdit: Boolean,
    onReload: () -> Unit,
    onRangeChange: (String) -> Unit,
    actions: HoldingActions,
    modifier: Modifier = Modifier,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Transaction?>(null) }

    LoadedBox(state, onReload, modifier) { data ->
        val detail = data.detail
        val security = detail.security
        val isProperty = security.assetType == AssetType.REAL_ESTATE
        val refreshing = (state as? LoadState.Loaded)?.refreshing == true

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
            item(key = "header") {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column {
                        Text(security.name, style = MaterialTheme.typography.titleMedium)
                        Small(
                            listOfNotNull(security.exchange, security.currency, if (security.isManual) "Priced manually" else null)
                                .joinToString(" · "),
                        )
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            security.lastPrice?.let { formatPrice(it, security.currency) } ?: "—",
                            style = MaterialTheme.typography.headlineMedium.merge(Numeric),
                        )
                        if (showGains) security.dayChangePercent?.let { PercentChange(it) }
                    }
                    Small("${if (isProperty) "Valued on" else "Close on"} ${formatWeekday(security.lastPriceDate)}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canEdit) Button(onClick = { actions.onAddTransaction(detail) }) { Text("Add transaction") }
                        if (security.isManual && canEdit) {
                            OutlinedButton(onClick = { actions.onUpdatePrice(security) }) { Text(if (isProperty) "Update value" else "Update price") }
                        }
                        if (!security.isManual) TextButton(onClick = { actions.onOpenQuote(security) }) { Text("Quote and history") }
                    }
                }
            }
            item(key = "chart") {
                Panel(Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp)) {
                    PriceChart(data.prices, detail.transactions, security.currency, range, onRangeChange, loading = refreshing)
                }
            }
            item(key = "stats") { Position(detail, showGains, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) }
            item(key = "transactions") {
                SectionTitle("Transactions", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp))
            }
            transactionItems(
                transactions = detail.transactions,
                filter = filter,
                onFilterChange = { filter = it },
                readOnly = !canEdit,
                onEdit = { actions.onEditTransaction(detail, it) },
                onDelete = { deleting = it },
            )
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
}

@Composable
private fun Position(detail: HoldingDetail, showGains: Boolean, modifier: Modifier = Modifier) {
    val base = detail.baseCurrency
    val holding = detail.holding
    FactGrid(
        buildList {
            if (holding != null) {
                add(Fact("Shares") { Text(formatQuantity(holding.quantity), style = MaterialTheme.typography.bodyLarge.merge(Numeric)) })
                add(Fact("Average cost") { Text(formatPrice(holding.averageCost, holding.currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric)) })
                add(Fact("Book value") { Amount(holding.costBasis, base) })
                add(Fact("Market value") { Amount(holding.marketValue, base) })
                if (showGains) add(Fact("Unrealized gain") { Change(holding.unrealizedGain, holding.unrealizedGainPercent, base) })
                add(Fact("Share of portfolio") { Text(formatWeight(holding.weight), style = MaterialTheme.typography.bodyLarge.merge(Numeric)) })
            } else {
                add(Fact("Shares") { Muted("None held now") })
            }
            if (showGains) add(Fact("Realized gain") { Change(detail.realizedGain, null, base) })
            add(Fact("Dividends") { Amount(detail.dividends, base) })
        },
        modifier,
    )
}
