package com.andreschardong.moneymonkey.ui.transaction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.R
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.components.ConfirmDialog
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Numeric
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatMoney

/** Newest first; two on the same day in the order they were entered, latest on top. */
fun newestFirst(transactions: List<Transaction>): List<Transaction> =
    transactions.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdAt })

/**
 * The transactions of a portfolio or of one holding, as items of the list they sit in: a filter box, then one
 * row each with what it was and what it came to. [onEdit] and [onDelete] are left out for someone who may only
 * look.
 */
fun LazyListScope.transactionItems(
    transactions: List<Transaction>,
    filter: String,
    onFilterChange: (String) -> Unit,
    readOnly: Boolean,
    onEdit: (Transaction) -> Unit,
    onDelete: (Transaction) -> Unit,
) {
    val shown = newestFirst(transactions.filter { matchesFilter(it, filter) })
    if (transactions.isNotEmpty()) {
        item(key = "transaction-filter") {
            OutlinedTextField(
                value = filter,
                onValueChange = onFilterChange,
                label = { Text("Filter by symbol, type or note") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                supportingText = { Text("${shown.size} of ${transactions.size}") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
    if (shown.isEmpty()) {
        item(key = "no-transactions") {
            Muted(
                if (transactions.isEmpty()) "No transactions yet." else "No transactions match the filter.",
                Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
    }
    items(shown, key = { "transaction-${it.id}" }) { transaction ->
        TransactionRow(transaction, readOnly, onEdit = { onEdit(transaction) }, onDelete = { onDelete(transaction) })
        HorizontalDivider(Modifier.padding(horizontal = 20.dp))
    }
}

@Composable
private fun TransactionRow(transaction: Transaction, readOnly: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = if (readOnly) 20.dp else 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                listOfNotNull(TransactionType.label(transaction.type), transaction.symbol).joinToString(" "),
                style = MaterialTheme.typography.titleSmall,
            )
            Small("${formatDay(transaction.date)} · ${describeTransaction(transaction)}", maxLines = 2)
            transaction.note?.let { Small(it, maxLines = 2) }
        }
        Text(
            if (transaction.total.signum() != 0) formatMoney(transaction.total, transaction.currency) else "—",
            style = MaterialTheme.typography.bodyMedium.merge(Numeric),
        )
        if (!readOnly) {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) {
                    Icon(
                        painterResource(R.drawable.ic_more_vert),
                        contentDescription = "Actions for ${TransactionType.label(transaction.type)} on ${formatDay(transaction.date)}",
                    )
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(text = { Text("Edit") }, onClick = { open = false; onEdit() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { open = false; onDelete() })
                }
            }
        }
    }
}

/** Asks before a transaction is deleted, naming it. */
@Composable
fun DeleteTransactionDialog(transaction: Transaction, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = "Delete transaction?",
        message = deleteQuestion(transaction),
        confirm = "Delete transaction",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
