package com.andreschardong.moneymonkey.ui.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.FxRates
import com.andreschardong.moneymonkey.data.Holding
import com.andreschardong.moneymonkey.data.PriceOn
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatRate
import com.andreschardong.moneymonkey.ui.formatShortDay
import com.andreschardong.moneymonkey.ui.toFieldText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Recording a transaction, or changing one ([editing]). While the form is filled in it looks two things up: the
 * day's exchange rates, to fill the rate to the portfolio's currency, and the security's close on that day, to
 * fill the price. A value the person typed is never overwritten by a looked-up one.
 */
class TransactionFormViewModel(
    private val api: ApiClient,
    private val portfolioId: String,
    val baseCurrency: String,
    private val editing: Transaction? = null,
    preset: TransactionPreset? = null,
    val today: LocalDate = LocalDate.now(),
) : ViewModel() {

    data class UiState(
        val form: TransactionForm,
        /** What the portfolio holds: offered first in the picker, and behind "Sell all". */
        val holdings: List<Holding> = emptyList(),
        val cashCurrencies: List<String> = emptyList(),
        /** The published rates, kept only while they are the rates for the form's date. */
        val rates: FxRates? = null,
        /** The close found for the chosen security, with the symbol it was found for. */
        val close: Pair<String, PriceOn>? = null,
        val saving: Boolean = false,
        val error: String? = null,
        /** Set once saved: what to say on the screen the form returns to. */
        val done: String? = null,
    ) {
        val held: Holding? get() = form.security?.let { picked -> holdings.firstOrNull { it.securityId == picked.securityId } }
    }

    val isEditing: Boolean = editing != null

    private val _state = MutableStateFlow(UiState(editing?.let(::editForm) ?: newForm(preset, baseCurrency, today)))
    val state: StateFlow<UiState> = _state.asStateFlow()

    val picker = SecurityPicker(api, viewModelScope, holdings = { _state.value.holdings }, onPick = ::setSecurity)

    private var priceEdited = isEditing
    private var rateEdited = isEditing
    private var currencyEdited = isEditing || preset?.currency != null

    /** The currency and date the rate in the field belongs to. */
    private var rateKey: String? = null
    private var ratesJob: Job? = null
    private var closeJob: Job? = null

    init {
        // The portfolio's holdings and cash currencies fill in the choices; the form works without them.
        viewModelScope.launch {
            runCatching { api.portfolio(portfolioId) }.onSuccess { detail ->
                _state.update { it.copy(holdings = detail.holdings, cashCurrencies = detail.cash.map { cash -> cash.currency }) }
            }
        }
        loadRates()
        syncRate()
        lookUpClose()
    }

    fun setType(type: String) = change { form ->
        // A deposit or a fee is usually in the portfolio's own currency.
        if (kindOf(type) == Kind.Cash && !currencyEdited) form.copy(type = type, currency = baseCurrency) else form.copy(type = type)
    }

    fun setDate(date: LocalDate) = change { it.copy(date = date) }
    fun setQuantity(text: String) = change { it.copy(quantity = text) }
    fun setFee(text: String) = change { it.copy(fee = text) }
    fun setAmount(text: String) = change { it.copy(amount = text) }
    fun setSplitFrom(text: String) = change { it.copy(splitFrom = text) }
    fun setSplitTo(text: String) = change { it.copy(splitTo = text) }
    fun setNote(text: String) = change { it.copy(note = text) }

    fun setPrice(text: String) {
        priceEdited = true
        change { it.copy(price = text) }
    }

    fun setRate(text: String) {
        rateEdited = true
        change { it.copy(fxRate = text) }
    }

    fun setCurrency(code: String) {
        currencyEdited = true
        change { it.copy(currency = code) }
    }

    /** Only offered while the security is held. */
    fun sellAll() {
        val held = _state.value.held ?: return
        change { it.copy(quantity = held.quantity.toFieldText()) }
    }

    fun save() {
        val state = _state.value
        if (state.saving) return
        val request = when (val draft = draftOf(state.form, baseCurrency)) {
            is Draft.Missing -> return _state.update { it.copy(error = draft.message) }
            is Draft.Ready -> draft.request
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val message = attempt({ message -> _state.update { it.copy(error = message) } }) {
                if (editing != null) {
                    api.updateTransaction(portfolioId, editing.id, request)
                    "Transaction updated."
                } else {
                    api.createTransaction(portfolioId, request)
                    actionFor(request.type).second
                }
            }
            _state.update { it.copy(saving = false, done = message) }
        }
    }

    /** "Close on Dec 2, 2026: $38.42", under the price, once the close for the chosen security is known. */
    fun closeHint(state: UiState): String? {
        val (symbol, found) = state.close ?: return null
        val close = found.close ?: return null
        if (symbol != state.form.security?.symbol) return null
        return "Close on ${found.date?.let(::formatDay) ?: "—"}: ${formatPrice(close, state.form.moneyCurrency(baseCurrency))}"
    }

    /** What the rate field says underneath: the published rate, when there is one for that day. */
    fun rateHint(state: UiState): String {
        val published = rateToBase(state.form.moneyCurrency(baseCurrency), baseCurrency, state.rates)
        val day = state.rates?.ratesDate
        return if (published == null || day == null) "Leave it empty to use the Bank of Canada rate for that day."
        else "Bank of Canada, ${formatShortDay(day)}: ${formatRate(published)}. Use your broker's rate if you have it."
    }

    private fun setSecurity(security: PickedSecurity?) = change { it.copy(security = security) }

    /** Applies one edit, then lets the looked-up values follow it. An error was about the old values, so it goes. */
    private fun change(edit: (TransactionForm) -> TransactionForm) {
        val before = _state.value.form
        var after = edit(before)
        // A dividend is usually paid in the security's own currency.
        val security = after.security
        if (after.kind == Kind.Dividend && security != null && !currencyEdited && (security != before.security || after.type != before.type)) {
            after = after.copy(currency = security.currency)
        }
        _state.update { it.copy(form = after, error = null, rates = if (after.date == before.date) it.rates else null) }

        if (after.date != before.date) loadRates()
        syncRate()
        if (after.security != before.security || after.date != before.date || after.kind != before.kind) lookUpClose()
    }

    /** The published rates for the form's date, for the rate field and the "about $x" under the total. */
    private fun loadRates() {
        val date = _state.value.form.date
        ratesJob?.cancel()
        ratesJob = viewModelScope.launch {
            val rates = runCatching { api.fxRates(date) }.getOrNull()
            if (date == _state.value.form.date) {
                _state.update { it.copy(rates = rates) }
                syncRate()
            }
        }
    }

    /**
     * Fills the rate unless the person typed one. A typed (or recorded) rate belongs to its currency and date:
     * when either changes, the field is emptied and filled again with the published rate for the new pair.
     */
    private fun syncRate() {
        val state = _state.value
        val form = state.form
        val currency = form.moneyCurrency(baseCurrency)
        val key = "$currency|${form.date}"
        var rate = form.fxRate
        if (rateKey != null && key != rateKey) {
            rateEdited = false
            rate = ""
        }
        rateKey = key
        if (!form.showFxRate(baseCurrency)) {
            rate = ""
        } else if (!rateEdited) {
            rateToBase(currency, baseCurrency, state.rates)?.let { rate = it.toRateText() }
        }
        if (rate != form.fxRate) _state.update { it.copy(form = it.form.copy(fxRate = rate)) }
    }

    /** That day's close for the chosen security, to fill the price unless the person typed one. */
    private fun lookUpClose() {
        val form = _state.value.form
        val security = form.security
        closeJob?.cancel()
        if (security == null || form.kind != Kind.Trade) return
        closeJob = viewModelScope.launch {
            val found = runCatching { api.priceOn(security.securityId, form.date) }.getOrNull()
            val current = _state.value.form
            if (current.security?.securityId != security.securityId || current.date != form.date) return@launch
            _state.update { it.copy(close = found?.let { price -> security.symbol to price }) }
            val close = found?.close
            if (!priceEdited && close != null) _state.update { it.copy(form = it.form.copy(price = close.toFieldText())) }
        }
    }
}
