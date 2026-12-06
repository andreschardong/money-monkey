package com.andreschardong.moneymonkey.ui.transaction

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.R
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.Holding
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.ErrorText
import com.andreschardong.moneymonkey.ui.components.SectionTitle
import com.andreschardong.moneymonkey.ui.components.Small
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One line the picker offers. [securityId] and [currency] are known for something already held. */
data class PickerOption(
    val symbol: String,
    val name: String,
    val exchange: String?,
    val securityId: String? = null,
    val currency: String? = null,
)

/** What the picker shows: the text typed, the holdings and search results that match it, and its progress. */
data class PickerState(
    val query: String = "",
    val own: List<PickerOption> = emptyList(),
    val found: List<PickerOption> = emptyList(),
    val resolving: Boolean = false,
    val error: String? = null,
)

/**
 * Finding a security: the portfolio's own holdings first, then a search across the exchanges Money Monkey
 * follows. Choosing something new looks it up, which also stores its currency and recent prices on the server.
 * It lives in a view model: [scope] is that view model's, [holdings] what it currently holds, and [onPick] is
 * told the choice, or null when the text no longer names one.
 */
class SecurityPicker(
    private val api: ApiClient,
    private val scope: CoroutineScope,
    private val holdings: () -> List<Holding>,
    private val onPick: (PickedSecurity?) -> Unit,
    private val debounceMs: Long = 250,
) {
    private val _state = MutableStateFlow(PickerState())
    val state: StateFlow<PickerState> = _state.asStateFlow()

    private var search: Job? = null
    private var lookup: Job? = null

    /** The holdings to offer before anything is typed. */
    fun showHoldings() = _state.update { it.copy(own = ownOptions(it.query)) }

    /** [picked] is the current choice: typing anything but its symbol lets go of it. */
    fun onType(text: String, picked: PickedSecurity?) {
        _state.update { it.copy(query = text, error = null, own = ownOptions(text), found = emptyList()) }
        if (picked != null && text != picked.symbol) onPick(null)

        search?.cancel()
        val query = text.trim()
        if (query.isEmpty()) return
        search = scope.launch {
            // Wait for a pause in the typing, so each letter is not a request.
            delay(debounceMs)
            val matches = runCatching { api.searchSecurities(query) }.getOrDefault(emptyList())
            val own = _state.value.own.map { it.symbol }.toSet()
            _state.update { state ->
                state.copy(found = matches.filter { it.symbol !in own }.map { PickerOption(it.symbol, it.name, it.exchange) })
            }
        }
    }

    fun choose(option: PickerOption) {
        search?.cancel()
        lookup?.cancel()
        _state.update { PickerState() }
        if (option.securityId != null && option.currency != null) {
            onPick(PickedSecurity(option.securityId, option.symbol, option.name, option.currency, option.exchange))
            return
        }
        // New to Money Monkey: look it up, which also stores its currency and recent prices.
        lookup = scope.launch {
            _state.update { it.copy(resolving = true) }
            val security = attempt({ message -> _state.update { PickerState(query = option.symbol, error = message) } }) {
                api.resolveSecurity(option.symbol)
            }
            if (security != null) {
                _state.update { PickerState() }
                onPick(PickedSecurity(security.id, security.symbol, security.name, security.currency, security.exchange))
            }
        }
    }

    private fun ownOptions(text: String): List<PickerOption> {
        val query = text.trim().lowercase()
        return holdings()
            .filter { query.isEmpty() || it.symbol.lowercase().contains(query) || it.name.lowercase().contains(query) }
            .map { PickerOption(it.symbol, it.name, it.exchange, it.securityId, it.currency) }
    }
}

/**
 * The field of the picker with its suggestions underneath. They are part of the page rather than a floating
 * menu, so the keyboard never covers them and the form scrolls as usual.
 */
@Composable
fun SecurityPickerField(
    state: PickerState,
    picked: PickedSecurity?,
    onType: (String) -> Unit,
    onChoose: (PickerOption) -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Stock or fund",
) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = state.query.ifEmpty { picked?.symbol.orEmpty() },
            onValueChange = onType,
            label = { Text(label) },
            placeholder = { Text("Symbol or company, e.g. SHOP.TO or Apple") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = if (state.resolving) {
                { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }
            } else {
                null
            },
            supportingText = picked?.let {
                { Text("${it.name}${it.exchange?.let { exchange -> " on $exchange" }.orEmpty()}, priced in ${it.currency}") }
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            },
        )
        state.error?.let { ErrorText(it) }

        val showOptions = focused && (picked == null || state.query.isNotEmpty())
        if (showOptions && (state.own.isNotEmpty() || state.found.isNotEmpty())) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.small, shadowElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Options("Your holdings", state.own.take(8)) { onChoose(it); focus.clearFocus() }
                    Options("Search results", state.found.take(8)) { onChoose(it); focus.clearFocus() }
                }
            }
        }
    }
}

@Composable
private fun Options(title: String, options: List<PickerOption>, onChoose: (PickerOption) -> Unit) {
    if (options.isEmpty()) return
    SectionTitle(title, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
    for (option in options) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onChoose(option) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(option.symbol, style = MaterialTheme.typography.titleSmall)
            Text(
                option.name,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            option.exchange?.let { Small(it) }
        }
    }
}
