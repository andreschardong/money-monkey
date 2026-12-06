package com.andreschardong.moneymonkey.ui.transaction

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.components.ChipChoice
import com.andreschardong.moneymonkey.ui.components.DateField
import com.andreschardong.moneymonkey.ui.components.DecimalField
import com.andreschardong.moneymonkey.ui.components.FormColumn
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.components.TextInput
import com.andreschardong.moneymonkey.ui.formatQuantity

/** The form for a buy, a sale, a dividend and the rest: the type decides which fields it shows. */
@Composable
fun TransactionFormScreen(viewModel: TransactionFormViewModel, onDone: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker by viewModel.picker.state.collectAsStateWithLifecycle()
    val form = state.form
    val base = viewModel.baseCurrency
    val currency = form.moneyCurrency(base)

    LaunchedEffect(state.done) { state.done?.let(onDone) }

    FormColumn(
        action = if (viewModel.isEditing) "Save changes" else actionFor(form.type).first,
        onSave = viewModel::save,
        saving = state.saving,
        error = state.error,
        modifier = modifier,
    ) {
        ChipChoice(
            label = "Transaction type",
            options = TransactionType.all.map { it to TransactionType.label(it) },
            selected = form.type,
            onSelect = viewModel::setType,
        )

        if (form.needsSecurity) {
            SecurityPickerField(
                state = picker,
                picked = form.security,
                onType = { viewModel.picker.onType(it, form.security) },
                onChoose = viewModel.picker::choose,
                onFocus = viewModel.picker::showHoldings,
            )
            val held = state.held
            if (form.type == TransactionType.SELL && held != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("You hold ${formatQuantity(held.quantity)} shares.", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = viewModel::sellAll) { Text("Sell all") }
                }
            }
        }

        DateField(form.date, viewModel::setDate, label = "Date", max = viewModel.today)

        when (form.kind) {
            Kind.Trade -> {
                DecimalField(form.quantity, viewModel::setQuantity, label = "Shares")
                DecimalField(
                    form.price,
                    viewModel::setPrice,
                    label = if (form.type == TransactionType.TRANSFER_IN) "Cost per share" else "Price per share",
                    suffix = currency,
                    hint = viewModel.closeHint(state),
                )
                if (form.type != TransactionType.TRANSFER_IN) {
                    DecimalField(form.fee, viewModel::setFee, label = "Commission", suffix = currency, placeholder = "0")
                }
            }

            Kind.Split -> {
                DecimalField(form.splitFrom, viewModel::setSplitFrom, label = "Shares before")
                DecimalField(
                    form.splitTo,
                    viewModel::setSplitTo,
                    label = "Shares after",
                    hint = "A 4-for-1 split is 1 then 4; a 1-for-10 consolidation is 10 then 1.",
                )
            }

            Kind.Dividend -> {
                DecimalField(form.amount, viewModel::setAmount, label = "Dividend received", hint = "Before any tax withheld")
                DecimalField(form.fee, viewModel::setFee, label = "Tax withheld", placeholder = "0", hint = "e.g. 15% on US dividends")
                CurrencyChoice("Paid in", state, viewModel)
            }

            Kind.Cash -> {
                DecimalField(
                    form.amount,
                    viewModel::setAmount,
                    label = "Amount",
                    hint = if (form.type == TransactionType.DEPOSIT || form.type == TransactionType.WITHDRAWAL) {
                        "Money you put in or took out, for your return figures. It doesn't change the cash balance, " +
                            "which you set on the portfolio page."
                    } else {
                        null
                    },
                )
                CurrencyChoice("Currency", state, viewModel)
            }
        }

        if (form.showFxRate(base)) {
            DecimalField(form.fxRate, viewModel::setRate, label = "$currency to $base rate", hint = viewModel.rateHint(state))
        }

        TextInput(form.note, viewModel::setNote, label = "Note (optional)", maxLength = 500)

        summaryOf(form, base, state.held)?.let { summary ->
            Column {
                Small(summary.label)
                Text(summary.value, style = MaterialTheme.typography.titleLarge.merge(Numeric))
                summary.extra?.let { Small(it, maxLines = 2) }
            }
        }
    }
}

@Composable
private fun CurrencyChoice(label: String, state: TransactionFormViewModel.UiState, viewModel: TransactionFormViewModel) {
    ChipChoice(
        label = label,
        options = currencyOptions(state.cashCurrencies, state.form.security).map { it to it },
        selected = state.form.currency,
        onSelect = viewModel::setCurrency,
    )
}
