package com.andreschardong.moneymonkey.ui.market

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.AssetType
import com.andreschardong.moneymonkey.data.ManualSecurityRequest
import com.andreschardong.moneymonkey.data.Security
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.ChipChoice
import com.andreschardong.moneymonkey.ui.components.DateField
import com.andreschardong.moneymonkey.ui.components.DecimalField
import com.andreschardong.moneymonkey.ui.components.FormColumn
import com.andreschardong.moneymonkey.ui.components.TextInput
import com.andreschardong.moneymonkey.ui.parseDecimal
import com.andreschardong.moneymonkey.ui.toFieldText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The currencies a security priced by hand can be in. */
private val MANUAL_CURRENCIES = listOf("CAD", "USD", "EUR", "GBP", "CHF", "JPY", "AUD")

private val MANUAL_TYPES = listOf(
    "Fund" to "Fund",
    "Stock" to "Stock",
    "Etf" to "ETF",
    "Crypto" to "Crypto",
    "Other" to "Other (GIC, bond, private)",
)

/** "Update value of COTTAGE" for a property, "Update price of GIC-2027" otherwise, or the title for a new one. */
fun priceFormTitle(security: Security?): String = when {
    security == null -> "Add a manually priced security"
    security.assetType == AssetType.REAL_ESTATE -> "Update value of ${security.symbol}"
    else -> "Update price of ${security.symbol}"
}

/**
 * Something with no market quote (a GIC, a private fund, a property): adding one with its first price, or giving
 * [security] a new price as of a date.
 */
class PriceFormViewModel(
    private val api: ApiClient,
    val security: Security? = null,
    val today: LocalDate = LocalDate.now(),
) : ViewModel() {

    data class UiState(
        val symbol: String = "",
        val name: String = "",
        val currency: String = "CAD",
        val assetType: String = "Fund",
        val price: String = "",
        val date: LocalDate,
        val saving: Boolean = false,
        val error: String? = null,
        val done: String? = null,
    )

    /** A property has a value; everything else has a price per unit. */
    val isProperty: Boolean = security?.assetType == AssetType.REAL_ESTATE
    private val word = if (isProperty) "value" else "price"

    private val _state = MutableStateFlow(UiState(price = security?.lastPrice?.toFieldText().orEmpty(), date = today))
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun change(edit: (UiState) -> UiState) = _state.update { edit(it).copy(error = null) }

    fun save() {
        val state = _state.value
        if (state.saving) return
        val price = parseDecimal(state.price)?.takeIf { it.signum() > 0 }
        val complete = price != null && (security != null || (state.symbol.isNotBlank() && state.name.isNotBlank()))
        if (!complete) {
            return _state.update {
                it.copy(error = if (security != null) "Enter a $word greater than zero." else "Fill in the code, name and a price greater than zero.")
            }
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val message = attempt({ message -> _state.update { it.copy(error = message) } }) {
                if (security != null) {
                    api.setPrice(security.id, state.date, price!!)
                    if (isProperty) "Value saved." else "Price of ${security.symbol} saved."
                } else {
                    api.createManualSecurity(
                        ManualSecurityRequest(state.symbol.trim(), state.name.trim(), state.currency, state.assetType, price, state.date),
                    )
                    "Security added. Find it by its code when you add a transaction."
                }
            }
            _state.update { it.copy(saving = false, done = message) }
        }
    }
}

@Composable
fun PriceFormScreen(viewModel: PriceFormViewModel, onDone: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val security = viewModel.security
    LaunchedEffect(state.done) { state.done?.let(onDone) }

    FormColumn(
        action = when {
            security == null -> "Add security"
            viewModel.isProperty -> "Save value"
            else -> "Save price"
        },
        onSave = viewModel::save,
        saving = state.saving,
        error = state.error,
        modifier = modifier,
    ) {
        if (security == null) {
            Text(
                "Use this for holdings without a market quote. You update the price yourself.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextInput(state.symbol, { text -> viewModel.change { it.copy(symbol = text) } }, label = "Short name or code", maxLength = 32, placeholder = "GIC-2027")
            ChipChoice("Type", MANUAL_TYPES, state.assetType, { type -> viewModel.change { it.copy(assetType = type) } })
            TextInput(state.name, { text -> viewModel.change { it.copy(name = text) } }, label = "Name", placeholder = "EQ Bank 2-year GIC")
            ChipChoice("Currency", MANUAL_CURRENCIES.map { it to it }, state.currency, { code -> viewModel.change { it.copy(currency = code) } })
        }
        DecimalField(
            state.price,
            { text -> viewModel.change { it.copy(price = text) } },
            label = if (viewModel.isProperty) "Value" else "Price per unit",
            suffix = security?.currency ?: state.currency,
        )
        DateField(state.date, { date -> viewModel.change { it.copy(date = date) } }, label = "As of", max = viewModel.today)
    }
}
