package com.andreschardong.moneymonkey.ui.portfolio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.R
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.CashBalance
import com.andreschardong.moneymonkey.data.CashEntry
import com.andreschardong.moneymonkey.data.PORTFOLIO_CURRENCIES
import com.andreschardong.moneymonkey.data.SetCashRequest
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.ChipChoice
import com.andreschardong.moneymonkey.ui.components.DateField
import com.andreschardong.moneymonkey.ui.components.DecimalField
import com.andreschardong.moneymonkey.ui.components.FormColumn
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.components.TextInput
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.parseDecimal
import com.andreschardong.moneymonkey.ui.toFieldText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Currencies offered besides the usual three and the ones the portfolio already has cash in. */
private val EXTRA_CURRENCIES = listOf("GBP", "CHF", "JPY", "AUD")

/** The currencies a cash balance can be entered in, the portfolio's own first. */
internal fun cashCurrencies(base: String, balances: List<CashBalance>): List<String> =
    (listOf(base) + PORTFOLIO_CURRENCIES + balances.map { it.currency } + EXTRA_CURRENCIES).distinct()

/**
 * Setting the cash in a portfolio, as it reads on a statement: one balance per currency and date. Earlier
 * balances of the chosen currency are listed underneath and can be removed.
 */
class CashViewModel(
    private val api: ApiClient,
    private val portfolioId: String,
    val baseCurrency: String,
    currency: String? = null,
    val today: LocalDate = LocalDate.now(),
) : ViewModel() {

    data class UiState(
        val currency: String,
        val balance: String = "",
        val date: LocalDate,
        val note: String = "",
        /** The latest balance in each currency, to start the field from. */
        val balances: List<CashBalance> = emptyList(),
        /** Every balance entered; null until they have loaded. */
        val entries: List<CashEntry>? = null,
        val saving: Boolean = false,
        val error: String? = null,
        val done: String? = null,
    ) {
        /** The earlier balances of the chosen currency, newest first. */
        val entriesForCurrency: List<CashEntry>
            get() = entries.orEmpty().filter { it.currency == currency }.sortedByDescending { it.date }
    }

    private val _state = MutableStateFlow(UiState(currency = currency ?: baseCurrency, date = today))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Whether the balance field still holds what was loaded rather than what was typed. */
    private var balanceTyped = false

    init {
        load()
    }

    fun setCurrency(code: String) {
        balanceTyped = false
        _state.update { it.copy(currency = code, balance = balanceOf(code, it.balances), error = null) }
    }

    fun setBalance(text: String) {
        balanceTyped = true
        _state.update { it.copy(balance = text, error = null) }
    }

    fun setDate(date: LocalDate) = _state.update { it.copy(date = date, error = null) }
    fun setNote(text: String) = _state.update { it.copy(note = text, error = null) }

    fun save() {
        val state = _state.value
        if (state.saving) return
        val balance = parseDecimal(state.balance) ?: return _state.update { it.copy(error = "Enter the balance.") }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val saved = attempt(::fail) {
                api.setCash(portfolioId, SetCashRequest(state.currency, balance, state.date, state.note.trim().ifEmpty { null }))
            }
            _state.update { it.copy(saving = false, done = saved?.let { "Cash balance saved." }) }
        }
    }

    fun remove(entry: CashEntry) {
        viewModelScope.launch {
            if (attempt(::fail) { api.deleteCash(portfolioId, entry.currency, entry.date) } != null) load()
        }
    }

    private fun load() {
        viewModelScope.launch {
            // The form works before either answer arrives; they fill in the starting balance and the history.
            runCatching { api.portfolio(portfolioId).cash }.onSuccess { balances ->
                _state.update {
                    it.copy(balances = balances, balance = if (balanceTyped) it.balance else balanceOf(it.currency, balances))
                }
            }
            val entries = runCatching { api.cashEntries(portfolioId) }.getOrDefault(emptyList())
            _state.update { it.copy(entries = entries) }
        }
    }

    private fun balanceOf(currency: String, balances: List<CashBalance>): String =
        balances.firstOrNull { it.currency == currency }?.balance?.toFieldText().orEmpty()

    private fun fail(message: String) = _state.update { it.copy(error = message) }
}

@Composable
fun CashScreen(viewModel: CashViewModel, onDone: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { state.done?.let(onDone) }

    FormColumn(action = "Save balance", onSave = viewModel::save, saving = state.saving, error = state.error, modifier = modifier) {
        Text(
            "Enter the cash in the account as it appears on your statement. Buys, sells and dividends don't change " +
                "it; you update it whenever it changes.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChipChoice(
            label = "Currency",
            options = cashCurrencies(viewModel.baseCurrency, state.balances).map { it to it },
            selected = state.currency,
            onSelect = viewModel::setCurrency,
        )
        DecimalField(state.balance, viewModel::setBalance, label = "Balance", suffix = state.currency)
        DateField(state.date, viewModel::setDate, label = "As of", max = viewModel.today)
        TextInput(state.note, viewModel::setNote, label = "Note (optional)", placeholder = "Statement of Sep 30")

        val entries = state.entriesForCurrency
        if (entries.isNotEmpty()) {
            SectionTitle("Earlier ${state.currency} balances")
            for (entry in entries) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(formatDay(entry.date), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                        entry.note?.let { Small(it) }
                    }
                    Text(formatMoney(entry.balance, entry.currency), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
                    IconButton(onClick = { viewModel.remove(entry) }) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = "Remove the balance of ${formatDay(entry.date)}")
                    }
                }
            }
        }
    }
}
