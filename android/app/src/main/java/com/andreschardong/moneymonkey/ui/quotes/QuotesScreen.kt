package com.andreschardong.moneymonkey.ui.quotes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.AssetType
import com.andreschardong.moneymonkey.data.CorporateAction
import com.andreschardong.moneymonkey.data.PricePoint
import com.andreschardong.moneymonkey.data.Security
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.Change
import com.andreschardong.moneymonkey.ui.components.ErrorText
import com.andreschardong.moneymonkey.ui.components.Fact
import com.andreschardong.moneymonkey.ui.components.FactGrid
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Panel
import com.andreschardong.moneymonkey.ui.components.PercentChange
import com.andreschardong.moneymonkey.ui.components.PriceChart
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatQuantity
import com.andreschardong.moneymonkey.ui.formatShortDay
import com.andreschardong.moneymonkey.ui.formatWeekday
import com.andreschardong.moneymonkey.ui.transaction.PickedSecurity
import com.andreschardong.moneymonkey.ui.transaction.SecurityPicker
import com.andreschardong.moneymonkey.ui.transaction.SecurityPickerField
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.MathContext

/** How the price moved over the range on screen. */
data class QuoteStats(
    val first: PricePoint,
    val last: PricePoint,
    val high: PricePoint,
    val low: PricePoint,
    val change: BigDecimal,
    val changePercent: BigDecimal?,
    val days: Int,
)

/** Null until there are two closes to compare. */
fun quoteStats(points: List<PricePoint>): QuoteStats? {
    if (points.size < 2) return null
    val first = points.first()
    val last = points.last()
    return QuoteStats(
        first = first,
        last = last,
        high = points.maxBy { it.close },
        low = points.minBy { it.close },
        change = last.close - first.close,
        changePercent = if (first.close.signum() > 0) (last.close - first.close).divide(first.close, MathContext.DECIMAL64) else null,
        days = points.size,
    )
}

/** A close with its move from the close before. */
data class RecentClose(val point: PricePoint, val change: BigDecimal?, val changePercent: BigDecimal?)

/** The latest [count] closes, newest first. */
fun recentCloses(points: List<PricePoint>, count: Int = 15): List<RecentClose> =
    points.indices.reversed().take(count).map { index ->
        val previous = points.getOrNull(index - 1)
        val change = previous?.let { points[index].close - it.close }
        RecentClose(
            points[index],
            change,
            if (previous != null && previous.close.signum() > 0) change!!.divide(previous.close, MathContext.DECIMAL64) else null,
        )
    }

/** "4-for-1", or the dividend a share. */
fun describeAction(action: CorporateAction, currency: String): String =
    if (action.kind == "Split") "${formatQuantity(action.numerator)}-for-${formatQuantity(action.denominator)}"
    else "${formatPrice(action.amount, currency)} a share"

/** Looking up any stock, ETF or fund: its last close, its history, and its dividends and splits. */
class QuotesViewModel(private val api: ApiClient, symbol: String? = null) : ViewModel() {

    data class UiState(
        val picked: PickedSecurity? = null,
        val security: Security? = null,
        val prices: List<PricePoint> = emptyList(),
        val actions: List<CorporateAction> = emptyList(),
        val range: String = "1Y",
        val loading: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val picker = SecurityPicker(api, viewModelScope, holdings = { emptyList() }, onPick = ::pick)

    private var loadJob: Job? = null

    init {
        symbol?.trim()?.takeIf { it.isNotEmpty() }?.let(::lookUp)
    }

    fun setRange(range: String) {
        if (range == _state.value.range) return
        _state.update { it.copy(range = range) }
        load()
    }

    /** Opens the quote of a symbol named from elsewhere in the app, such as a holding's page. */
    fun lookUp(symbol: String) {
        if (symbol.equals(_state.value.picked?.symbol, ignoreCase = true)) return
        viewModelScope.launch {
            _state.update { it.copy(error = null, loading = true) }
            val security = attempt({ message -> _state.update { it.copy(error = message, loading = false) } }) { api.resolveSecurity(symbol) }
            if (security != null) pick(PickedSecurity(security.id, security.symbol, security.name, security.currency, security.exchange))
        }
    }

    private fun pick(picked: PickedSecurity?) {
        // Another security's numbers must not stay under the new name.
        _state.update { it.copy(picked = picked, security = null, prices = emptyList(), actions = emptyList(), error = null) }
        load()
    }

    private fun load() {
        val picked = _state.value.picked
        val range = _state.value.range
        loadJob?.cancel()
        if (picked == null) return _state.update { it.copy(loading = false) }
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            coroutineScope {
                val security = async { runCatching { api.security(picked.securityId) }.getOrNull() }
                val prices = async { runCatching { api.prices(picked.securityId, range) }.getOrNull() }
                val actions = async { runCatching { api.corporateActions(picked.securityId) }.getOrNull() }
                val loadedPrices = prices.await()
                _state.update {
                    it.copy(
                        security = security.await() ?: it.security,
                        prices = loadedPrices ?: it.prices,
                        actions = actions.await() ?: it.actions,
                        loading = false,
                        error = if (loadedPrices == null) "The prices did not load. Check the connection and try again." else null,
                    )
                }
            }
        }
    }
}

@Composable
fun QuotesScreen(viewModel: QuotesViewModel, showGains: Boolean, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker by viewModel.picker.state.collectAsStateWithLifecycle()
    val picked = state.picked

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Small(
                "Look up any stock, ETF or fund on the exchanges Money Monkey follows. Closes load on demand and keep " +
                    "updating with the daily refresh.",
                maxLines = 4,
            )
            SecurityPickerField(
                state = picker,
                picked = picked,
                onType = { viewModel.picker.onType(it, picked) },
                onChoose = viewModel.picker::choose,
                onFocus = {},
                label = "Symbol or company",
            )
            state.error?.let { ErrorText(it) }
        }

        if (picked == null) {
            if (state.error == null) {
                Muted("Search for a symbol to see its quote and history, e.g. SHOP.TO, AAPL or SAP.DE.", Modifier.padding(horizontal = 20.dp))
            }
            return@Column
        }

        state.security?.let { security ->
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(security.symbol, style = MaterialTheme.typography.headlineSmall)
                Text(security.name, style = MaterialTheme.typography.bodyLarge)
                Small(
                    listOfNotNull(
                        security.exchange,
                        security.currency,
                        if (security.isManual) "Priced manually" else AssetType.label(security.assetType),
                    ).joinToString(" · "),
                )
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        security.lastPrice?.let { formatPrice(it, security.currency) } ?: "—",
                        style = MaterialTheme.typography.headlineMedium.merge(Numeric),
                    )
                    if (showGains) security.dayChangePercent?.let { PercentChange(it) }
                }
                Small("Close on ${formatWeekday(security.lastPriceDate)}")
            }
        }

        Panel(Modifier.padding(horizontal = 12.dp)) {
            PriceChart(state.prices, emptyList(), picked.currency, state.range, viewModel::setRange, loading = state.loading)
            remember(state.prices) { quoteStats(state.prices) }?.let { stats ->
                FactGrid(
                    buildList {
                        if (showGains) add(Fact("Change over the range") { Change(stats.change, stats.changePercent, picked.currency) })
                        add(Fact("High") { PriceOnDay(stats.high, picked.currency) })
                        add(Fact("Low") { PriceOnDay(stats.low, picked.currency) })
                        add(Fact("From") { PriceOnDay(stats.first, picked.currency) })
                        add(Fact("Closes") { Text(stats.days.toString(), style = MaterialTheme.typography.bodyLarge.merge(Numeric)) })
                    },
                )
            }
        }

        Panel(Modifier.padding(horizontal = 12.dp), title = "Recent closes") {
            val recent = remember(state.prices) { recentCloses(state.prices) }
            if (recent.isEmpty()) Muted("No closes loaded yet.")
            for (row in recent) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(formatDay(row.point.date), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                    Text(formatPrice(row.point.close, picked.currency), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                    if (showGains && row.change != null) {
                        Change(row.change, row.changePercent, picked.currency, alignment = Alignment.End, amountStyle = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
            }
        }

        Panel(Modifier.padding(horizontal = 12.dp), title = "Dividends and splits") {
            val actions = remember(state.actions) { state.actions.sortedByDescending { it.date } }
            if (actions.isEmpty()) Muted("None on record for the history loaded so far. Choose a longer range to load more.")
            for (action in actions) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(formatDay(action.date), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                    Text(if (action.kind == "Split") "Split" else "Dividend", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(describeAction(action, picked.currency), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun PriceOnDay(point: PricePoint, currency: String) {
    Column {
        Text(formatPrice(point.close, currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric))
        Small(formatShortDay(point.date))
    }
}
