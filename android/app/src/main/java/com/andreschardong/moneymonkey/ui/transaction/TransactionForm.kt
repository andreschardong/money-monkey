package com.andreschardong.moneymonkey.ui.transaction

import com.andreschardong.moneymonkey.data.Day
import com.andreschardong.moneymonkey.data.Decimal
import com.andreschardong.moneymonkey.data.FxRates
import com.andreschardong.moneymonkey.data.Holding
import com.andreschardong.moneymonkey.data.PORTFOLIO_CURRENCIES
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.data.TransactionRequest
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.formatDay
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatPrice
import com.andreschardong.moneymonkey.ui.formatQuantity
import com.andreschardong.moneymonkey.ui.parseDecimal
import com.andreschardong.moneymonkey.ui.toFieldText
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

// The transaction form without its screen: what the fields mean, what is still missing, and what gets sent.
// Everything here is plain values in and out, the same rules as the website's transaction dialog.

/** A security chosen in the picker. */
@Serializable
data class PickedSecurity(
    val securityId: String,
    val symbol: String,
    val name: String,
    val currency: String,
    val exchange: String? = null,
)

/** Values a form opens with: a dividend the market reported, a buy of the holding on screen. */
@Serializable
data class TransactionPreset(
    val type: String = TransactionType.BUY,
    val security: PickedSecurity? = null,
    val date: Day? = null,
    val amount: Decimal? = null,
    val currency: String? = null,
    val splitFrom: Decimal? = null,
    val splitTo: Decimal? = null,
)

/** Which fields a transaction type needs. */
enum class Kind { Trade, Split, Dividend, Cash }

fun kindOf(type: String): Kind = when (type) {
    TransactionType.BUY, TransactionType.SELL, TransactionType.TRANSFER_IN -> Kind.Trade
    TransactionType.SPLIT -> Kind.Split
    TransactionType.DIVIDEND -> Kind.Dividend
    else -> Kind.Cash
}

/** What the save button says for a new transaction, and what is said once it is saved. */
fun actionFor(type: String): Pair<String, String> = when (type) {
    TransactionType.BUY -> "Record buy" to "Buy recorded."
    TransactionType.SELL -> "Record sale" to "Sale recorded."
    TransactionType.DIVIDEND -> "Record dividend" to "Dividend recorded."
    TransactionType.DEPOSIT -> "Record deposit" to "Deposit recorded."
    TransactionType.WITHDRAWAL -> "Record withdrawal" to "Withdrawal recorded."
    TransactionType.SPLIT -> "Record split" to "Split recorded."
    TransactionType.INTEREST -> "Record interest" to "Interest recorded."
    TransactionType.FEE -> "Record fee" to "Fee recorded."
    else -> "Record transfer" to "Transfer recorded."
}

/** The fields as typed. Numbers stay text until the form is saved. */
data class TransactionForm(
    val type: String,
    val date: LocalDate,
    val currency: String,
    val security: PickedSecurity? = null,
    val quantity: String = "",
    val price: String = "",
    val fee: String = "",
    val amount: String = "",
    val splitFrom: String = "1",
    val splitTo: String = "",
    val fxRate: String = "",
    val note: String = "",
) {
    val kind: Kind get() = kindOf(type)
    val needsSecurity: Boolean get() = kind != Kind.Cash

    /** The currency the money moves in: the security's for a trade, the one chosen otherwise. */
    fun moneyCurrency(base: String): String =
        if (kind == Kind.Trade || kind == Kind.Split) security?.currency ?: base else currency

    /** A rate to the portfolio's currency is only asked for when the money is in another one. */
    fun showFxRate(base: String): Boolean = kind != Kind.Split && moneyCurrency(base) != base
}

/** The form for a new transaction, opened with [preset] if there is one. */
fun newForm(preset: TransactionPreset?, base: String, today: LocalDate): TransactionForm = TransactionForm(
    type = preset?.type ?: TransactionType.BUY,
    date = preset?.date ?: today,
    currency = preset?.currency ?: base,
    security = preset?.security,
    amount = preset?.amount?.toFieldText().orEmpty(),
    splitFrom = (preset?.splitFrom ?: BigDecimal.ONE).toFieldText(),
    splitTo = preset?.splitTo?.toFieldText().orEmpty(),
)

/** The form for a recorded transaction, filled with what was recorded. A zero the server stores is an empty field. */
fun editForm(transaction: Transaction): TransactionForm {
    fun text(value: BigDecimal) = if (value.signum() == 0) "" else value.toFieldText()
    return TransactionForm(
        type = transaction.type,
        date = transaction.date,
        currency = transaction.currency,
        security = transaction.securityId?.let {
            PickedSecurity(it, transaction.symbol.orEmpty(), transaction.securityName.orEmpty(), transaction.currency)
        },
        quantity = text(transaction.quantity),
        price = if (kindOf(transaction.type) == Kind.Trade) transaction.price.toFieldText() else "",
        fee = text(transaction.fee),
        amount = text(transaction.amount),
        splitFrom = if (transaction.splitFrom.signum() == 0) "1" else transaction.splitFrom.toFieldText(),
        splitTo = text(transaction.splitTo),
        fxRate = transaction.fxRate.toFieldText(),
        note = transaction.note.orEmpty(),
    )
}

/** The currencies a dividend or a cash movement can be in: the usual three, the portfolio's cash, the security's. */
fun currencyOptions(cashCurrencies: List<String>, security: PickedSecurity?): List<String> =
    (PORTFOLIO_CURRENCIES + cashCurrencies + listOfNotNull(security?.currency)).distinct()

/**
 * Units of [base] per unit of [currency], from the day's published rates. Those are each currency's rate to the
 * Canadian dollar, so two of them give any pair.
 */
fun rateToBase(currency: String, base: String, rates: FxRates?): BigDecimal? {
    fun toCad(code: String) = rates?.rates?.firstOrNull { it.from == code }?.rate?.takeIf { it.signum() > 0 }
    val from = toCad(currency) ?: return null
    val to = toCad(base) ?: return null
    return from.divide(to, MathContext.DECIMAL64)
}

/** A published rate as it goes into the field: six decimals at most. */
fun BigDecimal.toRateText(): String = setScale(6, RoundingMode.HALF_UP).toFieldText()

/** The line above the save button that says what the transaction comes to. */
data class FormSummary(val label: String, val value: String, val extra: String? = null)

/** [held] is the holding of the chosen security, when the portfolio has one. */
fun summaryOf(form: TransactionForm, base: String, held: Holding?): FormSummary? {
    val currency = form.moneyCurrency(base)
    val rate = parseDecimal(form.fxRate)?.takeIf { it.signum() > 0 }
    fun inBase(amount: BigDecimal): String? =
        if (currency != base && rate != null) "about ${formatMoney(amount * rate, base)}" else null

    val quantity = parseDecimal(form.quantity)?.takeIf { it.signum() != 0 }
    val price = parseDecimal(form.price)
    val fee = parseDecimal(form.fee) ?: BigDecimal.ZERO
    val amount = parseDecimal(form.amount)?.takeIf { it.signum() != 0 }

    return when (form.type) {
        TransactionType.BUY -> {
            if (quantity == null || price == null) return null
            val total = quantity * price + fee
            FormSummary("Total cost", formatMoney(total, currency), inBase(total))
        }
        TransactionType.SELL -> {
            if (quantity == null || price == null) return null
            val total = quantity * price - fee
            FormSummary("Proceeds", formatMoney(total, currency), inBase(total))
        }
        TransactionType.TRANSFER_IN -> {
            if (quantity == null || price == null) return null
            val total = quantity * price
            FormSummary("Book value", formatMoney(total, currency), inBase(total))
        }
        TransactionType.DIVIDEND -> {
            if (amount == null) return null
            val net = amount - fee
            FormSummary(
                "Received",
                formatMoney(net, currency),
                if (fee.signum() != 0) "after ${formatMoney(fee, currency)} withheld" else inBase(net),
            )
        }
        TransactionType.SPLIT -> {
            val from = parseDecimal(form.splitFrom)?.takeIf { it.signum() != 0 } ?: return null
            val to = parseDecimal(form.splitTo)?.takeIf { it.signum() != 0 } ?: return null
            FormSummary(
                "Ratio",
                "${formatQuantity(from)} becomes ${formatQuantity(to)}",
                held?.let {
                    val after = (it.quantity * to).divide(from, MathContext.DECIMAL64)
                    "${formatQuantity(it.quantity)} shares today would become ${formatQuantity(after)}"
                },
            )
        }
        else -> {
            if (amount == null) return null
            FormSummary("Amount", formatMoney(amount, currency), inBase(amount))
        }
    }
}

/** What saving would send, or the first thing that still needs filling in. */
sealed interface Draft {
    data class Ready(val request: TransactionRequest) : Draft
    data class Missing(val message: String) : Draft
}

fun draftOf(form: TransactionForm, base: String): Draft {
    val note = form.note.trim().ifEmpty { null }
    // Without a rate (not loaded yet, or cleared) the server uses the Bank of Canada rate for the trade date.
    val fxRate = if (form.showFxRate(base)) parseDecimal(form.fxRate)?.takeIf { it.signum() > 0 } else null
    val security = form.security
    if (form.needsSecurity && security == null) return Draft.Missing("Choose a stock or fund.")

    val quantity = parseDecimal(form.quantity)
    val price = parseDecimal(form.price)
    val fee = parseDecimal(form.fee) ?: BigDecimal.ZERO
    val amount = parseDecimal(form.amount)

    return when (form.kind) {
        Kind.Trade -> when {
            quantity == null || quantity.signum() <= 0 -> Draft.Missing("Enter the number of shares.")
            price == null || price.signum() < 0 -> Draft.Missing("Enter the price per share.")
            else -> Draft.Ready(
                TransactionRequest(
                    type = form.type,
                    date = form.date,
                    note = note,
                    fxRate = fxRate,
                    securityId = security!!.securityId,
                    quantity = quantity,
                    price = price,
                    fee = if (form.type == TransactionType.TRANSFER_IN) BigDecimal.ZERO else fee,
                ),
            )
        }

        Kind.Split -> {
            val from = parseDecimal(form.splitFrom)
            val to = parseDecimal(form.splitTo)
            if (from == null || from.signum() <= 0 || to == null || to.signum() <= 0) {
                Draft.Missing("Enter both sides of the split ratio.")
            } else {
                Draft.Ready(
                    TransactionRequest(type = form.type, date = form.date, note = note, securityId = security!!.securityId, splitFrom = from, splitTo = to),
                )
            }
        }

        Kind.Dividend ->
            if (amount == null || amount.signum() <= 0) {
                Draft.Missing("Enter the dividend amount.")
            } else {
                Draft.Ready(
                    TransactionRequest(
                        type = form.type,
                        date = form.date,
                        note = note,
                        fxRate = fxRate,
                        securityId = security!!.securityId,
                        amount = amount,
                        fee = fee,
                        currency = form.currency,
                    ),
                )
            }

        Kind.Cash ->
            if (amount == null || amount.signum() <= 0) {
                Draft.Missing("Enter an amount greater than zero.")
            } else {
                Draft.Ready(
                    TransactionRequest(type = form.type, date = form.date, note = note, fxRate = fxRate, amount = amount, currency = form.currency),
                )
            }
    }
}

/** "0.5 shares at $34.56, $4.95 commission": the second half of a transaction's line in a list. */
fun describeTransaction(t: Transaction): String = when (t.type) {
    TransactionType.BUY, TransactionType.SELL ->
        "${formatQuantity(t.quantity)} at ${formatPrice(t.price, t.currency)}" +
            if (t.fee.signum() != 0) ", ${formatMoney(t.fee, t.currency)} commission" else ""
    TransactionType.TRANSFER_IN ->
        "${formatQuantity(t.quantity)} at a cost of ${formatPrice(t.price, t.currency)}"
    TransactionType.SPLIT ->
        "${formatQuantity(t.splitFrom)} share${if (t.splitFrom.compareTo(BigDecimal.ONE) == 0) "" else "s"} became ${formatQuantity(t.splitTo)}"
    TransactionType.DIVIDEND ->
        if (t.fee.signum() != 0) "${formatMoney(t.amount, t.currency)} less ${formatMoney(t.fee, t.currency)} withheld"
        else formatMoney(t.amount, t.currency)
    else -> t.currency
}

/** Whether a transaction matches what was typed in the filter box: its symbol, name, type, note or currency. */
fun matchesFilter(t: Transaction, query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    return listOfNotNull(t.symbol, t.securityName, TransactionType.label(t.type), t.note, t.currency)
        .any { it.lowercase().contains(q) }
}

/** "the buy of SHOP on Dec 2, 2026", for the question asked before deleting. */
fun deleteQuestion(t: Transaction): String {
    val label = TransactionType.label(t.type).lowercase()
    val what = t.symbol?.let { "$label of $it" } ?: label
    return "The $what on ${formatDay(t.date)} will be removed and every total recalculated."
}
