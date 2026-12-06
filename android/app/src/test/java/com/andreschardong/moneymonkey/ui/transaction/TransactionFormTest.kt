package com.andreschardong.moneymonkey.ui.transaction

import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.RATES
import com.andreschardong.moneymonkey.ui.portfolio.samplePortfolio
import com.andreschardong.moneymonkey.ui.transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** The rules of the transaction form, the same as the website's dialog. */
class TransactionFormTest {
    private val today = LocalDate.of(2026, 12, 3)
    private val xeqt = PickedSecurity("s1", "XEQT.TO", "iShares Core Equity ETF Portfolio", "CAD", "TSX")
    private val apple = PickedSecurity("s2", "AAPL", "Apple Inc.", "USD", "NASDAQ")

    private fun form(type: String = TransactionType.BUY) = newForm(null, "CAD", today).copy(type = type)

    private fun request(form: TransactionForm) = (draftOf(form, "CAD") as Draft.Ready).request

    private fun missing(form: TransactionForm) = (draftOf(form, "CAD") as Draft.Missing).message

    @Test
    fun `a new form is a buy today in the portfolio's currency`() {
        val form = newForm(null, "USD", today)

        assertEquals(TransactionType.BUY, form.type)
        assertEquals(today, form.date)
        assertEquals("USD", form.currency)
        assertEquals("1", form.splitFrom)
        assertNull(form.security)
    }

    @Test
    fun `a preset fills the form it opens`() {
        val dividend = newForm(
            TransactionPreset(TransactionType.DIVIDEND, apple, LocalDate.of(2026, 11, 12), amount = BigDecimal("4.0500"), currency = "USD"),
            "CAD",
            today,
        )
        assertEquals("4.05", dividend.amount)
        assertEquals("USD", dividend.currency)
        assertEquals(LocalDate.of(2026, 11, 12), dividend.date)
        assertEquals(apple, dividend.security)

        val split = newForm(TransactionPreset(TransactionType.SPLIT, apple, splitFrom = BigDecimal.ONE, splitTo = BigDecimal("4")), "CAD", today)
        assertEquals("1", split.splitFrom)
        assertEquals("4", split.splitTo)
    }

    @Test
    fun `editing shows what was recorded, with zeros as empty fields`() {
        val form = editForm(transaction(quantity = "10", price = "38.4200", fee = "0", note = "first buy"))

        assertEquals("10", form.quantity)
        assertEquals("38.42", form.price)
        assertEquals("", form.fee)
        assertEquals("", form.amount)
        assertEquals("1", form.splitFrom)
        assertEquals("first buy", form.note)
        assertEquals("XEQT.TO", form.security?.symbol)
        assertEquals("1", form.fxRate)
    }

    @Test
    fun `a rate is asked for only when the money is in another currency`() {
        assertFalse(form().copy(security = xeqt).showFxRate("CAD"))
        assertTrue(form().copy(security = apple).showFxRate("CAD"))
        assertFalse(form(TransactionType.SPLIT).copy(security = apple).showFxRate("CAD"))
        assertTrue(form(TransactionType.DEPOSIT).copy(currency = "EUR").showFxRate("CAD"))
        // A dividend is in the currency chosen, whatever the security trades in.
        assertFalse(form(TransactionType.DIVIDEND).copy(security = apple, currency = "CAD").showFxRate("CAD"))
    }

    @Test
    fun `any pair comes from two rates to the Canadian dollar`() {
        assertEquals(BigDecimal("1.4"), rateToBase("USD", "CAD", RATES)!!.stripTrailingZeros())
        assertEquals("1.1", rateToBase("EUR", "USD", RATES)!!.toRateText())
        assertEquals("0.714286", rateToBase("CAD", "USD", RATES)!!.toRateText())
        assertNull(rateToBase("GBP", "CAD", RATES))
        assertNull(rateToBase("USD", "CAD", null))
    }

    @Test
    fun `dividends and cash offer the usual currencies, the portfolio's cash and the security's`() {
        assertEquals(listOf("CAD", "USD", "EUR", "GBP"), currencyOptions(listOf("USD", "GBP"), null))
        assertEquals(listOf("CAD", "USD", "EUR", "CHF"), currencyOptions(emptyList(), apple.copy(currency = "CHF")))
    }

    @Test
    fun `a buy needs a security, shares and a price`() {
        assertEquals("Choose a stock or fund.", missing(form()))
        assertEquals("Enter the number of shares.", missing(form().copy(security = xeqt)))
        assertEquals("Enter the number of shares.", missing(form().copy(security = xeqt, quantity = "-5", price = "10")))
        assertEquals("Enter the price per share.", missing(form().copy(security = xeqt, quantity = "5")))
    }

    @Test
    fun `a buy sends shares, price and commission, and a rate only for another currency`() {
        val buy = request(form().copy(security = apple, quantity = "1,250.5", price = "230.10", fee = "4.95", fxRate = "1.4", note = "  dip  "))

        assertEquals("s2", buy.securityId)
        assertEquals(BigDecimal("1250.5"), buy.quantity)
        assertEquals(BigDecimal("230.10"), buy.price)
        assertEquals(BigDecimal("4.95"), buy.fee)
        assertEquals(BigDecimal("1.4"), buy.fxRate)
        assertEquals("dip", buy.note)
        assertNull(buy.amount)

        val sameCurrency = request(form().copy(security = xeqt, quantity = "10", price = "38.42", fxRate = "1.4"))
        assertNull(sameCurrency.fxRate)
        assertEquals(BigDecimal.ZERO, sameCurrency.fee)
        assertNull(sameCurrency.note)
    }

    @Test
    fun `a rate left empty is left to the server`() {
        assertNull(request(form().copy(security = apple, quantity = "1", price = "230")).fxRate)
        assertNull(request(form().copy(security = apple, quantity = "1", price = "230", fxRate = "0")).fxRate)
    }

    @Test
    fun `a transfer in never carries a commission`() {
        val transfer = request(form(TransactionType.TRANSFER_IN).copy(security = xeqt, quantity = "10", price = "30", fee = "9.99"))

        assertEquals(BigDecimal.ZERO, transfer.fee)
    }

    @Test
    fun `a split needs both sides of its ratio`() {
        val split = form(TransactionType.SPLIT).copy(security = apple)

        assertEquals("Enter both sides of the split ratio.", missing(split))
        assertEquals("Enter both sides of the split ratio.", missing(split.copy(splitFrom = "0", splitTo = "4")))
        val request = request(split.copy(splitTo = "4"))
        assertEquals(BigDecimal("1"), request.splitFrom)
        assertEquals(BigDecimal("4"), request.splitTo)
        assertNull(request.quantity)
    }

    @Test
    fun `a dividend sends its amount, the tax withheld and its currency`() {
        val dividend = form(TransactionType.DIVIDEND).copy(security = apple, currency = "USD")

        assertEquals("Enter the dividend amount.", missing(dividend))
        val request = request(dividend.copy(amount = "12.30", fee = "1.85", fxRate = "1.41"))
        assertEquals(BigDecimal("12.30"), request.amount)
        assertEquals(BigDecimal("1.85"), request.fee)
        assertEquals("USD", request.currency)
        assertEquals(BigDecimal("1.41"), request.fxRate)
    }

    @Test
    fun `cash movements need no security, only an amount above zero`() {
        val deposit = form(TransactionType.DEPOSIT)

        assertEquals("Enter an amount greater than zero.", missing(deposit))
        assertEquals("Enter an amount greater than zero.", missing(deposit.copy(amount = "0")))
        val request = request(deposit.copy(amount = "500"))
        assertEquals(BigDecimal("500"), request.amount)
        assertEquals("CAD", request.currency)
        assertNull(request.securityId)
    }

    @Test
    fun `the summary says what a trade comes to, and in the portfolio's currency when it differs`() {
        val buy = form().copy(security = apple, quantity = "10", price = "230.10", fee = "4.95", fxRate = "1.4")
        assertEquals(FormSummary("Total cost", "US$2,305.95", "about $3,228.33"), summaryOf(buy, "CAD", null))

        val sale = form(TransactionType.SELL).copy(security = xeqt, quantity = "10", price = "40", fee = "5")
        assertEquals(FormSummary("Proceeds", "$395.00"), summaryOf(sale, "CAD", null))

        val transfer = form(TransactionType.TRANSFER_IN).copy(security = xeqt, quantity = "10", price = "30", fee = "5")
        assertEquals(FormSummary("Book value", "$300.00"), summaryOf(transfer, "CAD", null))

        assertNull(summaryOf(form().copy(security = xeqt, quantity = "10"), "CAD", null))
    }

    @Test
    fun `the summary of a dividend is what arrives after tax`() {
        val dividend = form(TransactionType.DIVIDEND).copy(security = apple, currency = "USD", amount = "12.30", fxRate = "1.4")

        assertEquals(FormSummary("Received", "US$12.30", "about $17.22"), summaryOf(dividend, "CAD", null))
        assertEquals(
            FormSummary("Received", "US$10.45", "after US$1.85 withheld"),
            summaryOf(dividend.copy(fee = "1.85"), "CAD", null),
        )
    }

    @Test
    fun `the summary of a split says what today's shares become`() {
        val held = samplePortfolio.holdings.first { it.symbol == "XEQT.TO" }
        val split = form(TransactionType.SPLIT).copy(security = xeqt, splitTo = "4")

        assertEquals(
            FormSummary("Ratio", "1 becomes 4", "1,250 shares today would become 5,000"),
            summaryOf(split, "CAD", held),
        )
        assertEquals(FormSummary("Ratio", "1 becomes 4"), summaryOf(split, "CAD", null))
        assertNull(summaryOf(split.copy(splitTo = ""), "CAD", held))
    }

    @Test
    fun `the summary of a cash movement is its amount`() {
        assertEquals(FormSummary("Amount", "$500.00"), summaryOf(form(TransactionType.DEPOSIT).copy(amount = "500"), "CAD", null))
        assertNull(summaryOf(form(TransactionType.FEE), "CAD", null))
    }

    @Test
    fun `each type has its own button and its own word once saved`() {
        assertEquals("Record buy" to "Buy recorded.", actionFor(TransactionType.BUY))
        assertEquals("Record sale" to "Sale recorded.", actionFor(TransactionType.SELL))
        assertEquals("Record transfer" to "Transfer recorded.", actionFor(TransactionType.TRANSFER_IN))
        for (type in TransactionType.all) assertTrue(actionFor(type).first.startsWith("Record "))
    }

    @Test
    fun `a transaction's line says what it was`() {
        assertEquals("10 at $38.42, $4.95 commission", describeTransaction(transaction(quantity = "10", price = "38.42", fee = "4.95")))
        assertEquals("10 at $38.42", describeTransaction(transaction(TransactionType.SELL, quantity = "10", price = "38.42")))
        assertEquals("5 at a cost of $30.00", describeTransaction(transaction(TransactionType.TRANSFER_IN, quantity = "5", price = "30")))
        assertEquals("1 share became 4", describeTransaction(transaction(TransactionType.SPLIT, splitFrom = "1", splitTo = "4")))
        assertEquals("3 shares became 1", describeTransaction(transaction(TransactionType.SPLIT, splitFrom = "3", splitTo = "1")))
        assertEquals("US$12.30 less US$1.85 withheld", describeTransaction(transaction(TransactionType.DIVIDEND, currency = "USD", amount = "12.30", fee = "1.85")))
        assertEquals("$61.20", describeTransaction(transaction(TransactionType.DIVIDEND, amount = "61.2")))
        assertEquals("CAD", describeTransaction(transaction(TransactionType.DEPOSIT, symbol = null, amount = "500")))
    }

    @Test
    fun `the filter looks at the symbol, the name, the type, the note and the currency`() {
        val buy = transaction(quantity = "10", price = "38.42", note = "Monthly plan")
        val transfer = transaction(TransactionType.TRANSFER_IN, symbol = "AAPL", currency = "USD")

        assertTrue(matchesFilter(buy, "  "))
        assertTrue(matchesFilter(buy, "xeqt"))
        assertTrue(matchesFilter(buy, "monthly"))
        assertTrue(matchesFilter(buy, "BUY"))
        assertTrue(matchesFilter(transfer, "transfer in"))
        assertTrue(matchesFilter(transfer, "usd"))
        assertFalse(matchesFilter(buy, "aapl"))
    }

    @Test
    fun `the question before deleting names the transaction`() {
        assertEquals(
            "The buy of XEQT.TO on Nov 2, 2026 will be removed and every total recalculated.",
            deleteQuestion(transaction()),
        )
        assertEquals(
            "The deposit on Nov 2, 2026 will be removed and every total recalculated.",
            deleteQuestion(transaction(TransactionType.DEPOSIT, symbol = null)),
        )
    }

    @Test
    fun `the list is newest first, the latest entry of a day on top`() {
        val morning = transaction(id = "a", createdAt = "2026-11-02T09:00:00+00:00")
        val evening = transaction(id = "b", createdAt = "2026-11-02T18:00:00+00:00")
        val earlier = transaction(id = "c", date = "2026-10-01")

        assertEquals(listOf("b", "a", "c"), newestFirst(listOf(earlier, morning, evening)).map { it.id })
    }
}
