package com.andreschardong.moneymonkey.ui.market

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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.R
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.AssetType
import com.andreschardong.moneymonkey.data.FxRates
import com.andreschardong.moneymonkey.data.MarketStatus
import com.andreschardong.moneymonkey.data.Security
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.Fact
import com.andreschardong.moneymonkey.ui.components.FactGrid
import com.andreschardong.moneymonkey.ui.components.LoadedBox
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Panel
import com.andreschardong.moneymonkey.ui.components.PercentChange
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatRate
import com.andreschardong.moneymonkey.ui.formatShortDay
import com.andreschardong.moneymonkey.ui.formatWeekday
import com.andreschardong.moneymonkey.ui.formatWhen
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.MathContext

/** [fx] is null when the exchange rates did not load; [securities] is empty then too. */
data class MarketData(val status: MarketStatus, val fx: FxRates? = null, val securities: List<Security> = emptyList())

/** One line of the exchange-rate table: a pair and the same pair the other way round. */
data class RateRow(val pair: String, val rate: BigDecimal, val inverse: String, val inverseRate: BigDecimal)

/** The rates against the Canadian dollar, plus the euro against the US dollar, which neither side publishes here. */
fun rateRows(fx: FxRates?): List<RateRow> {
    val rates = fx?.rates.orEmpty().filter { it.rate.signum() > 0 }
    fun inverse(rate: BigDecimal) = BigDecimal.ONE.divide(rate, MathContext.DECIMAL64)
    val rows = rates.filter { it.from != "CAD" }
        .map { RateRow("${it.from} to CAD", it.rate, "CAD to ${it.from}", inverse(it.rate)) }
        .toMutableList()
    val usd = rates.firstOrNull { it.from == "USD" }?.rate
    val eur = rates.firstOrNull { it.from == "EUR" }?.rate
    if (usd != null && eur != null) {
        rows += RateRow("EUR to USD", eur.divide(usd, MathContext.DECIMAL64), "USD to EUR", usd.divide(eur, MathContext.DECIMAL64))
    }
    return rows
}

/** What the last refresh came to, in two or three words. */
fun refreshStatusText(status: MarketStatus): String = when {
    status.lastRun == null -> "Never refreshed"
    status.running || status.lastRun.status == "Running" -> "Running now"
    status.lastRun.status == "Succeeded" -> "Up to date"
    status.lastRun.status == "PartiallySucceeded" -> "Some quotes failed"
    else -> "Failed"
}

/** Where a security's price comes from, as the table says it. */
fun priceSourceText(security: Security): String = when {
    security.lastRefreshError != null -> "Failed"
    security.isManual -> "Manual"
    else -> "Yahoo"
}

/** Quotes and exchange rates: when they were last read, reading them again, and the securities priced by hand. */
class MarketViewModel(
    private val api: ApiClient,
    now: () -> Long = System::currentTimeMillis,
    private val pollMs: Long = 1500,
) : LoadingViewModel<MarketData>(api.writes, now) {

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var polling: Job? = null

    init {
        load()
    }

    /** Asks the server to read quotes and rates now, then follows the run until it ends. */
    fun refresh() {
        viewModelScope.launch {
            val started = attempt({ _messages.trySend(it) }) { api.refreshMarket() }
            if (started != null) _messages.trySend("Refreshing quotes and exchange rates.")
            // The run has started by the time the server answers: show it as running without waiting to be told.
            show { it.copy(status = it.status.copy(running = started != null || it.status.running)) }
            follow()
        }
    }

    /** While a refresh runs, asks for its status every second and a half; when it ends, loads what it changed. */
    private fun follow() {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            while (true) {
                delay(pollMs)
                val status = runCatching { api.marketStatus() }.getOrNull() ?: continue
                if (!status.running) break
                show { it.copy(status = status) }
            }
            load()
        }
    }

    override suspend fun fetch(): MarketData = coroutineScope {
        val status = async { api.marketStatus() }
        val fx = async { runCatching { api.fxRates() }.getOrNull() }
        val securities = async { runCatching { api.securities() }.getOrDefault(emptyList()) }
        MarketData(status.await(), fx.await(), securities.await()).also {
            // A refresh started somewhere else (the schedule, the website) is followed too.
            if (it.status.running) follow()
        }
    }
}

@Composable
fun MarketScreen(
    state: LoadState<MarketData>,
    showGains: Boolean,
    onReload: () -> Unit,
    onRefresh: () -> Unit,
    onAddManual: () -> Unit,
    onUpdatePrice: (Security) -> Unit,
    onOpenQuote: (Security) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLog by rememberSaveable { mutableStateOf(false) }

    LoadedBox(state, onReload, modifier) { data ->
        val status = data.status
        val rates = remember(data.fx) { rateRows(data.fx) }
        val securities = remember(data.securities) { data.securities.sortedBy { it.symbol } }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            item(key = "header") {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Small(
                        "Quotes come from Yahoo Finance and exchange rates from the Bank of Canada, once each weekday after " +
                            "the markets close. A refresh missed while the server was off runs as soon as it starts.",
                        maxLines = 5,
                    )
                    Button(onClick = onRefresh, enabled = !status.running) {
                        Icon(painterResource(R.drawable.ic_sync), contentDescription = null)
                        Text(if (status.running) "Refreshing…" else "Refresh now", Modifier.padding(start = 8.dp))
                    }
                    FactGrid(
                        listOf(
                            Fact("Last refresh") {
                                Column {
                                    Text(refreshStatusText(status), style = MaterialTheme.typography.bodyLarge)
                                    status.lastRun?.let { Small(formatWhen(it.finishedAt ?: it.startedAt)) }
                                }
                            },
                            Fact("Next scheduled") {
                                Text(
                                    if (status.schedulerEnabled) formatWhen(status.nextScheduledRun) else "Scheduler off",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            },
                            Fact("Latest close") { Text(formatWeekday(status.pricesAsOf), style = MaterialTheme.typography.bodyLarge) },
                            Fact("Latest exchange rate") { Text(formatWeekday(status.fxAsOf), style = MaterialTheme.typography.bodyLarge) },
                            Fact("Backup source") {
                                Text(if (status.fallbackConfigured) "Alpha Vantage key set" else "None", style = MaterialTheme.typography.bodyLarge)
                            },
                        ),
                    )
                    status.lastRun?.log?.takeIf { it.isNotBlank() }?.let { log ->
                        TextButton(onClick = { showLog = !showLog }, contentPadding = PaddingValues(0.dp)) {
                            Text(if (showLog) "Hide what the last refresh did" else "What the last refresh did")
                        }
                        if (showLog) {
                            Text(
                                log.trim(),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "rates") {
                Panel(Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp), title = "Exchange rates") {
                    data.fx?.ratesDate?.let {
                        Small("Published ${formatWeekday(it)}. Purchases use the rate of their own trade date.", maxLines = 2)
                    }
                    if (rates.isEmpty()) Muted("No exchange rates yet. Refresh to load them.")
                    for (row in rates) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(row.pair, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(formatRate(row.rate), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Small(row.inverse, Modifier.weight(1f))
                            Small(formatRate(row.inverseRate))
                        }
                        HorizontalDivider()
                    }
                }
            }

            item(key = "manual") {
                Panel(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp), title = "Without a quote?") {
                    Small("GICs, private funds and some mutual funds have no market quote. Add them with a price you update yourself.", maxLines = 3)
                    OutlinedButton(onClick = onAddManual) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                        Text("Add manually priced security", Modifier.padding(start = 8.dp))
                    }
                }
            }

            item(key = "securities") {
                SectionTitle("Securities", Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp))
            }
            if (securities.isEmpty()) {
                item(key = "no-securities") {
                    Muted("Securities appear here once you trade them.", Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
            items(securities, key = { it.id }) { security ->
                SecurityRow(security, showGains, onOpenQuote = { onOpenQuote(security) }, onUpdatePrice = { onUpdatePrice(security) })
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }
        }
    }
}

@Composable
private fun SecurityRow(security: Security, showGains: Boolean, onOpenQuote: () -> Unit, onUpdatePrice: () -> Unit) {
    // A security priced by hand has no market history to look up; its row offers the new price instead.
    val open = if (security.isManual) Modifier else Modifier.clickable(onClickLabel = "Quote of ${security.symbol}", role = Role.Button, onClick = onOpenQuote)
    Row(
        Modifier.fillMaxWidth().then(open).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                security.symbol,
                style = MaterialTheme.typography.titleMedium,
                color = if (security.inUse) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Small(security.name)
            Small(
                listOfNotNull(security.exchange, priceSourceText(security), security.lastPriceDate?.let(::formatShortDay)).joinToString(" · "),
            )
            security.lastRefreshError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                security.lastPrice?.let { formatPrice(it, security.currency) } ?: "—",
                style = MaterialTheme.typography.bodyLarge.merge(Numeric),
            )
            if (showGains) security.dayChangePercent?.let { PercentChange(it) }
            if (security.isManual) TextButton(onClick = onUpdatePrice, contentPadding = PaddingValues(0.dp)) {
                Text(if (security.assetType == AssetType.REAL_ESTATE) "Update value" else "Update price")
            }
        }
    }
}
