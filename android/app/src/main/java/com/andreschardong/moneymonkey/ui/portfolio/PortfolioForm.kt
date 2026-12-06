package com.andreschardong.moneymonkey.ui.portfolio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.ApiException
import com.andreschardong.moneymonkey.data.COUNTRIES
import com.andreschardong.moneymonkey.data.PORTFOLIO_CURRENCIES
import com.andreschardong.moneymonkey.data.PortfolioKind
import com.andreschardong.moneymonkey.data.PortfolioRequest
import com.andreschardong.moneymonkey.data.PortfolioSummary
import com.andreschardong.moneymonkey.data.countryName
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.ChipChoice
import com.andreschardong.moneymonkey.ui.components.FormColumn
import com.andreschardong.moneymonkey.ui.components.TextInput
import com.andreschardong.moneymonkey.ui.failureMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** Creating a portfolio, or renaming and re-describing one ([portfolioId]). */
class PortfolioFormViewModel(private val api: ApiClient, private val portfolioId: String? = null) : ViewModel() {

    data class UiState(
        /** While the portfolio being edited is read. */
        val loading: Boolean = false,
        val name: String = "",
        val baseCurrency: String = "CAD",
        val kind: String = PortfolioKind.INVESTMENT,
        val country: String? = null,
        val description: String = "",
        /** The currency is fixed once transactions are recorded. */
        val currencyLocked: Boolean = false,
        val saving: Boolean = false,
        val error: String? = null,
        /** Set once saved: the portfolio as the server now has it. */
        val saved: PortfolioSummary? = null,
    )

    val isEditing: Boolean = portfolioId != null

    private val _state = MutableStateFlow(UiState(loading = isEditing))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        if (portfolioId != null) {
            viewModelScope.launch {
                try {
                    val summary = api.portfolio(portfolioId).summary
                    _state.update {
                        it.copy(
                            loading = false,
                            name = summary.name,
                            baseCurrency = summary.baseCurrency,
                            kind = summary.kind,
                            country = summary.country,
                            description = summary.description.orEmpty(),
                            currencyLocked = summary.transactionsCount > 0,
                        )
                    }
                } catch (e: ApiException) {
                    _state.update { it.copy(loading = false, error = failureMessage(e)) }
                } catch (e: IOException) {
                    _state.update { it.copy(loading = false, error = failureMessage(e)) }
                }
            }
        }
    }

    fun setName(text: String) = _state.update { it.copy(name = text, error = null) }
    fun setCurrency(code: String) = _state.update { it.copy(baseCurrency = code, error = null) }
    fun setKind(kind: String) = _state.update { it.copy(kind = kind, error = null) }
    fun setCountry(code: String?) = _state.update { it.copy(country = code, error = null) }
    fun setDescription(text: String) = _state.update { it.copy(description = text, error = null) }

    fun save() {
        val state = _state.value
        if (state.saving || state.loading) return
        if (state.name.isBlank()) return _state.update { it.copy(error = "Give the portfolio a name.") }
        val request = PortfolioRequest(
            name = state.name.trim(),
            baseCurrency = state.baseCurrency,
            description = state.description.trim().ifEmpty { null },
            country = state.country,
            kind = state.kind,
        )
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val saved = attempt({ message -> _state.update { it.copy(error = message) } }) {
                if (portfolioId != null) api.updatePortfolio(portfolioId, request) else api.createPortfolio(request)
            }
            _state.update { it.copy(saving = false, saved = saved) }
        }
    }
}

@Composable
fun PortfolioFormScreen(viewModel: PortfolioFormViewModel, onSaved: (PortfolioSummary) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { state.saved?.let(onSaved) }

    if (state.loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    FormColumn(
        action = if (viewModel.isEditing) "Save changes" else "Create portfolio",
        onSave = viewModel::save,
        saving = state.saving,
        error = state.error,
        modifier = modifier,
    ) {
        TextInput(state.name, viewModel::setName, label = "Name", maxLength = 100, placeholder = "TFSA, RRSP, US margin…")
        ChipChoice(
            label = "Account type",
            options = listOf(PortfolioKind.INVESTMENT to "Investment", PortfolioKind.REAL_ESTATE to "Real estate"),
            selected = state.kind,
            onSelect = viewModel::setKind,
            hint = "Real estate holds the properties you own: add each one with Add property, then update its value " +
                "now and then. The overview counts it by default and can leave it out.",
        )
        ChipChoice(
            label = "Currency",
            options = PORTFOLIO_CURRENCIES.map { it to it },
            selected = state.baseCurrency,
            onSelect = viewModel::setCurrency,
            enabled = !state.currencyLocked,
            hint = if (state.currencyLocked) {
                "The currency is fixed once transactions are recorded."
            } else {
                "Totals, book value and gains are reported in this currency. The portfolio can still hold cash and " +
                    "stocks in other currencies."
            },
        )
        CountryField(state.country, viewModel::setCountry)
        TextInput(state.description, viewModel::setDescription, label = "Description (optional)", maxLength = 500, singleLine = false)
    }
}

/** The country a portfolio is held in, chosen from a list that narrows as you type. */
@Composable
private fun CountryField(code: String?, onChange: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val presses = remember { MutableInteractionSource() }
    LaunchedEffect(presses) {
        presses.interactions.collect { if (it is PressInteraction.Release) open = true }
    }

    OutlinedTextField(
        value = code?.let(::countryName) ?: "None",
        onValueChange = {},
        label = { Text("Country (optional)") },
        supportingText = { Text("Where the account is held. The overview sums your portfolios by country.") },
        readOnly = true,
        singleLine = true,
        interactionSource = presses,
        modifier = Modifier.fillMaxWidth(),
    )

    if (open) {
        var filter by remember { mutableStateOf("") }
        val matches = remember(filter) {
            val typed = filter.trim().lowercase()
            COUNTRIES.filter { (countryCode, name) -> typed.isEmpty() || name.lowercase().contains(typed) || countryCode.lowercase() == typed }
        }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Country") },
            text = {
                Column {
                    OutlinedTextField(filter, { filter = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        item(key = "none") {
                            CountryOption("None", selected = code == null) {
                                onChange(null)
                                open = false
                            }
                        }
                        items(matches, key = { it.first }) { (countryCode, name) ->
                            CountryOption(name, selected = countryCode == code) {
                                onChange(countryCode)
                                open = false
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CountryOption(name: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        name,
        Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).padding(vertical = 12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyLarge,
    )
}
