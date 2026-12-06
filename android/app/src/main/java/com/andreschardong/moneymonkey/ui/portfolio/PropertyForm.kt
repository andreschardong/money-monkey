package com.andreschardong.moneymonkey.ui.portfolio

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
import com.andreschardong.moneymonkey.data.PropertyRequest
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.DateField
import com.andreschardong.moneymonkey.ui.components.DecimalField
import com.andreschardong.moneymonkey.ui.components.FormColumn
import com.andreschardong.moneymonkey.ui.components.TextInput
import com.andreschardong.moneymonkey.ui.parseDecimal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate

/** The fields of the property form, as typed. */
data class PropertyForm(
    val name: String = "",
    val description: String = "",
    val purchaseDate: LocalDate? = null,
    val purchasePrice: String = "",
    val closingCosts: String = "",
    val currentValue: String = "",
)

private val cent = BigDecimal("0.01")

/** What adding the property would send, or null while something required is missing or out of range. */
internal fun propertyRequest(form: PropertyForm): PropertyRequest? {
    val price = parseDecimal(form.purchasePrice)?.takeIf { it >= cent } ?: return null
    val date = form.purchaseDate ?: return null
    if (form.name.isBlank()) return null
    // The two optional amounts may be left empty, but not typed wrong.
    val costs = if (form.closingCosts.isBlank()) null else parseDecimal(form.closingCosts)?.takeIf { it.signum() >= 0 } ?: return null
    val value = if (form.currentValue.isBlank()) null else parseDecimal(form.currentValue)?.takeIf { it >= cent } ?: return null
    return PropertyRequest(form.name.trim(), form.description.trim().ifEmpty { null }, date, price, costs, value)
}

/** Adding a property to a real-estate portfolio: what was paid, and what it is worth now. */
class PropertyViewModel(
    private val api: ApiClient,
    private val portfolioId: String,
    val baseCurrency: String,
    val today: LocalDate = LocalDate.now(),
) : ViewModel() {

    data class UiState(val form: PropertyForm = PropertyForm(), val saving: Boolean = false, val error: String? = null, val done: String? = null)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun change(edit: (PropertyForm) -> PropertyForm) = _state.update { it.copy(form = edit(it.form), error = null) }

    fun save() {
        val state = _state.value
        if (state.saving) return
        val request = propertyRequest(state.form)
            ?: return _state.update { it.copy(error = "Fill in a short name, the purchase date and a purchase price greater than zero.") }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val added = attempt({ message -> _state.update { it.copy(error = message) } }) { api.addProperty(portfolioId, request) }
            _state.update { it.copy(saving = false, done = added?.let { "Property added." }) }
        }
    }
}

@Composable
fun PropertyScreen(viewModel: PropertyViewModel, onDone: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form = state.form
    val currency = viewModel.baseCurrency
    LaunchedEffect(state.done) { state.done?.let(onDone) }

    FormColumn(action = "Add property", onSave = viewModel::save, saving = state.saving, error = state.error, modifier = modifier) {
        Text(
            "Enter what you paid and what the property is worth now. You can update its value any time from its page.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextInput(form.name, { text -> viewModel.change { it.copy(name = text) } }, label = "Short name", maxLength = 32, placeholder = "Cottage", hint = "Shown in lists, like a ticker")
        DateField(form.purchaseDate, { date -> viewModel.change { it.copy(purchaseDate = date) } }, label = "Purchase date", max = viewModel.today)
        TextInput(form.description, { text -> viewModel.change { it.copy(description = text) } }, label = "Address or description (optional)", placeholder = "12 Lake Road, Muskoka")
        DecimalField(form.purchasePrice, { text -> viewModel.change { it.copy(purchasePrice = text) } }, label = "Purchase price", suffix = currency)
        DecimalField(form.closingCosts, { text -> viewModel.change { it.copy(closingCosts = text) } }, label = "Closing costs (optional)", suffix = currency, placeholder = "0", hint = "Land transfer tax, legal fees")
        DecimalField(
            form.currentValue,
            { text -> viewModel.change { it.copy(currentValue = text) } },
            label = "Value today (optional)",
            suffix = currency,
            hint = "An appraisal or a recent sale nearby. Left empty, the purchase price is used.",
        )
    }
}
