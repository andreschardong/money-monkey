package com.andreschardong.moneymonkey.ui.portfolio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.Share
import com.andreschardong.moneymonkey.ui.attempt
import com.andreschardong.moneymonkey.ui.components.ErrorText
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.TextInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Who a portfolio is shared with: adding someone by email, letting them edit or not, and removing them. */
class ShareViewModel(private val api: ApiClient, private val portfolioId: String) : ViewModel() {

    data class UiState(
        /** Null until the list has loaded. */
        val shares: List<Share>? = null,
        val email: String = "",
        val canEdit: Boolean = false,
        val busy: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val shares = attempt(::fail) { api.shares(portfolioId) }
            _state.update { it.copy(shares = shares ?: emptyList()) }
        }
    }

    fun setEmail(text: String) = _state.update { it.copy(email = text, error = null) }
    fun setCanEdit(canEdit: Boolean) = _state.update { it.copy(canEdit = canEdit) }

    fun add() {
        val state = _state.value
        val email = state.email.trim()
        if (email.isEmpty()) return
        perform {
            val shares = api.share(portfolioId, email, state.canEdit)
            _state.update { it.copy(shares = shares, email = "", canEdit = false) }
        }
    }

    fun setCanEdit(share: Share, canEdit: Boolean) = perform {
        val shares = api.share(portfolioId, share.email, canEdit)
        _state.update { it.copy(shares = shares) }
    }

    fun remove(share: Share) = perform {
        val shares = api.unshare(portfolioId, share.email)
        _state.update { it.copy(shares = shares) }
    }

    /** One change at a time: the buttons are off while it runs. */
    private fun perform(action: suspend () -> Unit) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            attempt(::fail) { action() }
            _state.update { it.copy(busy = false) }
        }
    }

    private fun fail(message: String) = _state.update { it.copy(error = message) }
}

@Composable
fun ShareScreen(viewModel: ShareViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(
        modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Only people with a Money Monkey account can be added. They sign in once with their email first; then " +
                "enter that email here. They see the portfolio exactly as you do. With editing allowed they can record " +
                "transactions and cash as well, but only you can rename, share or delete it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val shares = state.shares
        when {
            shares == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            shares.isEmpty() -> Muted("Not shared with anyone yet.")
            else -> for (share in shares) {
                Column {
                    Text(share.email, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CanEdit(share.canEdit, enabled = !state.busy, Modifier.weight(1f)) { viewModel.setCanEdit(share, it) }
                        TextButton(onClick = { viewModel.remove(share) }, enabled = !state.busy) { Text("Remove") }
                    }
                    HorizontalDivider()
                }
            }
        }

        TextInput(state.email, viewModel::setEmail, label = "Email of a Money Monkey account", keyboardType = KeyboardType.Email)
        CanEdit(state.canEdit, enabled = true, onChange = viewModel::setCanEdit)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(onClick = viewModel::add, enabled = !state.busy && state.email.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Share")
        }
        state.error?.let { ErrorText(it) }
    }
}

/** A checkbox whose whole row is the target. */
@Composable
private fun CanEdit(checked: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text("Can edit", style = MaterialTheme.typography.bodyMedium)
    }
}
