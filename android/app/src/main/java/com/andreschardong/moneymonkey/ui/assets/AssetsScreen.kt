package com.andreschardong.moneymonkey.ui.assets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.AssetCash
import com.andreschardong.moneymonkey.data.AssetHolding
import com.andreschardong.moneymonkey.data.AssetSlice
import com.andreschardong.moneymonkey.data.Assets
import com.andreschardong.moneymonkey.data.DisplayCurrency
import com.andreschardong.moneymonkey.data.RealEstateFilter
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import com.andreschardong.moneymonkey.ui.components.Amount
import com.andreschardong.moneymonkey.ui.components.Change
import com.andreschardong.moneymonkey.ui.components.Fact
import com.andreschardong.moneymonkey.ui.components.FactGrid
import com.andreschardong.moneymonkey.ui.components.HeroFigure
import com.andreschardong.moneymonkey.ui.components.LoadedBox
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Notice
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.components.Tag
import com.andreschardong.moneymonkey.ui.dayLabel
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatQuantity
import com.andreschardong.moneymonkey.ui.formatWeekday
import com.andreschardong.moneymonkey.ui.formatWeight
import com.andreschardong.moneymonkey.ui.overview.CurrencySwitch
import com.andreschardong.moneymonkey.ui.overview.RealEstateSwitch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

data class AssetsData(val assets: Assets, val today: LocalDate?)

/** What the switches at the top are set to. The overview has the same two and they move together. */
data class AssetsChoices(val currency: String, val includeRealEstate: Boolean)

/** Everything held across all portfolios, consolidated per security and per cash currency. */
class AssetsViewModel(
    private val api: ApiClient,
    private val displayCurrency: DisplayCurrency,
    private val realEstate: RealEstateFilter,
    now: () -> Long = System::currentTimeMillis,
) : LoadingViewModel<AssetsData>(api.writes, now) {

    private val _choices = MutableStateFlow(AssetsChoices(displayCurrency.code, realEstate.include))
    val choices: StateFlow<AssetsChoices> = _choices.asStateFlow()

    init {
        load()
    }

    fun setCurrency(code: String) {
        displayCurrency.code = code
        choose()
    }

    fun setIncludeRealEstate(include: Boolean) {
        realEstate.include = include
        choose()
    }

    /** The screen is back in view: follow a switch flipped on the overview, and bring old numbers up to date. */
    fun onShown() {
        if (!choose()) refreshIfStale()
    }

    private fun choose(): Boolean {
        val choices = AssetsChoices(displayCurrency.code, realEstate.include)
        if (choices == _choices.value) return false
        _choices.value = choices
        load()
        return true
    }

    override suspend fun fetch(): AssetsData {
        val (currency, includeRealEstate) = _choices.value
        return coroutineScope {
            val assets = async { api.assets(currency, excludeRealEstate = !includeRealEstate) }
            val status = async { runCatching { api.marketStatus() }.getOrNull() }
            AssetsData(assets.await(), status.await()?.today)
        }
    }
}

/** [onOpenPortfolio] takes a portfolio's id and name. */
@Composable
fun AssetsScreen(
    state: LoadState<AssetsData>,
    choices: AssetsChoices,
    showGains: Boolean,
    onReload: () -> Unit,
    onCurrencyChange: (String) -> Unit,
    onIncludeRealEstateChange: (Boolean) -> Unit,
    onOpenPortfolio: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LoadedBox(state, onReload, modifier) { data ->
        val assets = data.assets
        val currency = assets.currency
        val holdings = remember(assets) { assets.holdings.sortedByDescending { it.marketValue } }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            item(key = "summary") {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column {
                        Text(
                            if (choices.includeRealEstate) "All assets" else "All assets without real estate",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HeroFigure(assets.totalValue, currency)
                        Small(
                            "Everything you hold across ${assets.portfolioCount} " +
                                "${if (assets.portfolioCount == 1) "portfolio" else "portfolios"}, in $currency.",
                            maxLines = 2,
                        )
                    }
                    CurrencySwitch(choices.currency, onCurrencyChange)
                    RealEstateSwitch(choices.includeRealEstate, onIncludeRealEstateChange)
                    FactGrid(
                        buildList {
                            add(Fact("Holdings") { Amount(assets.holdingsValue, currency) })
                            add(Fact("Cash") { Amount(assets.cashValue, currency) })
                            if (showGains) {
                                add(Fact(dayLabel(assets.dayChangeDate, data.today)) { Change(assets.dayChange, assets.dayChangePercent, currency) })
                                add(Fact("Unrealized gain") { Change(assets.unrealizedGain, assets.unrealizedGainPercent, currency) })
                            }
                            add(Fact("Prices from") { Text(formatWeekday(assets.pricesAsOf), style = MaterialTheme.typography.bodyLarge) })
                        },
                    )
                }
            }
            items(assets.warnings) { warning ->
                Notice(warning, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
            }

            if (holdings.isEmpty() && assets.cash.isEmpty()) {
                item(key = "nothing") {
                    Muted("Nothing is held yet. Record a buy or set a cash balance in a portfolio.", Modifier.padding(20.dp))
                }
            }
            items(holdings, key = { "holding-${it.securityId}" }) { holding ->
                HoldingRow(holding, currency, showGains, onOpenPortfolio)
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }
            items(assets.cash, key = { "cash-${it.currency}" }) { cash ->
                CashRow(cash, currency, onOpenPortfolio)
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }
            if (holdings.isNotEmpty() || assets.cash.isNotEmpty()) {
                item(key = "total") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatMoney(assets.totalValue, currency), style = MaterialTheme.typography.titleMedium.merge(Numeric))
                            if (showGains) {
                                Change(assets.unrealizedGain, null, currency, alignment = Alignment.End, amountStyle = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingRow(holding: AssetHolding, currency: String, showGains: Boolean, onOpenPortfolio: (String, String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(holding.symbol, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Tag(holding.currency)
                }
                Small(holding.name)
                Small(assetDetails(holding))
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
                Small(formatWeight(holding.weight))
            }
        }
        Where(holding.portfolios, onOpenPortfolio) { formatQuantity(it.quantity) }
    }
}

@Composable
private fun CashRow(cash: AssetCash, currency: String, onOpenPortfolio: (String, String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Cash", style = MaterialTheme.typography.titleMedium)
                Tag(cash.currency)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(formatMoney(cash.value, currency), style = MaterialTheme.typography.bodyLarge.merge(Numeric))
                if (cash.currency != currency) Small(formatMoney(cash.balance, cash.currency))
                Small(formatWeight(cash.weight))
            }
        }
        Where(cash.portfolios, onOpenPortfolio) { formatMoney(it.quantity, cash.currency) }
    }
}

/** The portfolios something is held in, each with its part; tapping one opens it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Where(slices: List<AssetSlice>, onOpenPortfolio: (String, String) -> Unit, amount: (AssetSlice) -> String) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (slice in slices) {
            Row(
                Modifier
                    .clickable(onClickLabel = "Open ${slice.portfolioName}", role = Role.Button) { onOpenPortfolio(slice.portfolioId, slice.portfolioName) }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(slice.portfolioName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Small(amount(slice))
            }
        }
    }
}

/** "1,250 at $38.42, average cost $34.56", with "no price yet" in place of the price while there is none. */
internal fun assetDetails(holding: AssetHolding): String {
    val price = holding.price?.takeUnless { holding.priceMissing }
    val held = formatQuantity(holding.quantity) + if (price != null) " at ${formatPrice(price, holding.currency)}" else ", no price yet"
    return "$held, average cost ${formatPrice(holding.averageCost, holding.currency)}"
}
