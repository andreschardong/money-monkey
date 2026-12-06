package com.andreschardong.moneymonkey.ui.transaction

import com.andreschardong.moneymonkey.data.ApiJson
import com.andreschardong.moneymonkey.data.PortfolioDetail
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.FakeServer
import com.andreschardong.moneymonkey.ui.MainDispatcherRule
import com.andreschardong.moneymonkey.ui.PORTFOLIO_JSON
import com.andreschardong.moneymonkey.ui.RATES_JSON
import com.andreschardong.moneymonkey.ui.SECURITY_JSON
import com.andreschardong.moneymonkey.ui.Sent
import com.andreschardong.moneymonkey.ui.TRANSACTION_JSON
import com.andreschardong.moneymonkey.ui.until
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class TransactionFormViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private val today = LocalDate.of(2026, 12, 3)
    private val xeqt = PickedSecurity("s1", "XEQT.TO", "iShares Core Equity ETF Portfolio", "CAD", "TSX")
    private val apple = PickedSecurity("s2", "AAPL", "Apple Inc.", "USD", "NASDAQ")

    private fun form(preset: TransactionPreset? = null, editing: Transaction? = null) =
        TransactionFormViewModel(server.api, "p1", "CAD", editing, preset, today)

    @Before
    fun start() {
        server.answer("/api/portfolios/p1", PORTFOLIO_JSON)
        server.answer("/api/fx?date=2026-12-03", RATES_JSON)
        server.answer("/api/fx?date=2026-11-02", RATES_JSON.replace("1.4}", "1.38}"))
        server.answer("/api/securities/s2/price-on?date=2026-12-03", """{"securityId":"s2","requestedDate":"2026-12-03","date":"2026-12-02","close":230.1}""")
        server.answer("/api/securities/s1/price-on?date=2026-12-03", """{"securityId":"s1","requestedDate":"2026-12-03","date":"2026-12-02","close":38.42}""")
    }

    @After
    fun stop() = server.close()

    @Test
    fun `a buy in another currency gets the day's rate and the day's close`() = runTest {
        val viewModel = form(TransactionPreset(TransactionType.BUY, apple))

        val state = viewModel.state.until { it.form.fxRate.isNotEmpty() && it.form.price.isNotEmpty() && it.holdings.isNotEmpty() }

        assertEquals("1.4", state.form.fxRate)
        assertEquals("230.1", state.form.price)
        assertEquals("Close on Dec 2, 2026: US$230.10", viewModel.closeHint(state))
        assertEquals("Bank of Canada, Dec 2: 1.4000. Use your broker's rate if you have it.", viewModel.rateHint(state))
        assertEquals(listOf("CAD", "USD"), state.cashCurrencies)
    }

    @Test
    fun `a price or a rate that was typed is never replaced by a looked-up one`() = runTest {
        val viewModel = form(TransactionPreset(TransactionType.BUY, apple))
        viewModel.setPrice("225")
        viewModel.setRate("1.45")

        val state = viewModel.state.until { it.close != null && it.rates != null }

        assertEquals("225", state.form.price)
        assertEquals("1.45", state.form.fxRate)
    }

    @Test
    fun `changing the date looks the rate up again, even over a typed one`() = runTest {
        val viewModel = form(TransactionPreset(TransactionType.BUY, apple))
        viewModel.state.until { it.form.fxRate == "1.4" }
        viewModel.setRate("1.5")

        viewModel.setDate(LocalDate.of(2026, 11, 2))

        assertEquals("1.38", viewModel.state.until { it.form.fxRate.isNotEmpty() && it.form.fxRate != "1.5" }.form.fxRate)
    }

    @Test
    fun `without published rates the hint says the server will pick one`() = runTest {
        server.answer("/api/fx?date=2026-12-03", "{}", status = 500)
        val viewModel = form(TransactionPreset(TransactionType.BUY, apple))

        val state = viewModel.state.until { it.form.price.isNotEmpty() }

        assertEquals("", state.form.fxRate)
        assertEquals("Leave it empty to use the Bank of Canada rate for that day.", viewModel.rateHint(state))
    }

    @Test
    fun `a cash movement goes back to the portfolio's currency and a dividend to the security's`() = runTest {
        val viewModel = form(TransactionPreset(TransactionType.BUY, apple))

        viewModel.setType(TransactionType.DIVIDEND)
        assertEquals("USD", viewModel.state.value.form.currency)

        viewModel.setType(TransactionType.DEPOSIT)
        assertEquals("CAD", viewModel.state.value.form.currency)

        // Once a currency is chosen by hand it stays.
        viewModel.setCurrency("EUR")
        viewModel.setType(TransactionType.DIVIDEND)
        assertEquals("EUR", viewModel.state.value.form.currency)
    }

    @Test
    fun `sell all fills in every share held`() = runTest {
        val viewModel = form(TransactionPreset(TransactionType.SELL, xeqt))
        viewModel.state.until { it.held != null }

        viewModel.sellAll()

        assertEquals("26.0401", viewModel.state.value.form.quantity)
    }

    @Test
    fun `saving says what is missing before anything is sent`() = runTest {
        val viewModel = form()

        viewModel.save()

        assertEquals("Choose a stock or fund.", viewModel.state.value.error)
        assertTrue(server.sent.isEmpty())

        viewModel.setQuantity("1")
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `a new buy is posted and the form says it was recorded`() = runTest {
        server.answer("POST /api/portfolios/p1/transactions", "[$TRANSACTION_JSON]")
        val viewModel = form(TransactionPreset(TransactionType.BUY, xeqt))
        viewModel.state.until { it.form.price == "38.42" }
        viewModel.setQuantity("10")
        viewModel.setFee("4.95")

        viewModel.save()

        assertEquals("Buy recorded.", viewModel.state.until { it.done != null }.done)
        assertEquals(
            Sent("POST", "/api/portfolios/p1/transactions", """{"type":"Buy","date":"2026-12-03","securityId":"s1","quantity":10,"price":38.42,"fee":4.95}"""),
            server.sent.single(),
        )
    }

    @Test
    fun `an edited transaction is put back under its id`() = runTest {
        server.answer("PUT /api/portfolios/p1/transactions/t1", TRANSACTION_JSON)
        val recorded = ApiJson.decodeFromString(Transaction.serializer(), TRANSACTION_JSON)
        val viewModel = form(editing = recorded)
        assertTrue(viewModel.isEditing)
        assertEquals("38.42", viewModel.state.value.form.price)

        viewModel.setQuantity("12")
        viewModel.save()

        assertEquals("Transaction updated.", viewModel.state.until { it.done != null }.done)
        val sent = server.sent.single()
        assertEquals("PUT", sent.method)
        assertTrue(sent.body.contains(""""quantity":12"""))
        assertTrue(sent.body.contains(""""date":"2026-11-02""""))
    }

    @Test
    fun `a refusal stays on the form with the server's sentence`() = runTest {
        server.answer(
            "POST /api/portfolios/p1/transactions",
            """{"title":"Not enough shares","detail":"You hold 26.0401 shares of XEQT.TO on that date."}""",
            status = 400,
        )
        val viewModel = form(TransactionPreset(TransactionType.SELL, xeqt))
        viewModel.setQuantity("100")
        viewModel.setPrice("40")

        viewModel.save()

        val state = viewModel.state.until { it.error != null }
        assertEquals("You hold 26.0401 shares of XEQT.TO on that date.", state.error)
        assertNull(state.done)
    }
}

class SecurityPickerTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private val scope = CoroutineScope(Dispatchers.Main)
    private val picks = MutableStateFlow<List<PickedSecurity?>>(emptyList())
    private val picked get() = picks.value
    private val held = ApiJson.decodeFromString(PortfolioDetail.serializer(), PORTFOLIO_JSON).holdings

    private fun picker() = SecurityPicker(server.api, scope, holdings = { held }, onPick = { choice -> picks.update { it + choice } })

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    @Test
    fun `what is held is offered first and left out of the search results`() = runTest {
        server.answer(
            "/api/securities/search?q=xeq",
            """[{"symbol":"XEQT.TO","name":"iShares Core Equity ETF Portfolio","exchange":"TSX","assetType":"Etf"},
                {"symbol":"XEQT.NE","name":"iShares Core Equity ETF Portfolio","exchange":"Cboe Canada","assetType":"Etf"}]""",
        )
        val picker = picker()

        picker.showHoldings()
        assertEquals(listOf("XEQT.TO"), picker.state.value.own.map { it.symbol })

        picker.onType("xeq", picked = null)
        val state = picker.state.until { it.found.isNotEmpty() }

        assertEquals(listOf("XEQT.TO"), state.own.map { it.symbol })
        assertEquals(listOf("XEQT.NE"), state.found.map { it.symbol })
    }

    @Test
    fun `typing over a choice lets go of it`() = runTest {
        val picker = picker()
        val apple = PickedSecurity("s2", "AAPL", "Apple Inc.", "USD")

        picker.onType("AAPL", picked = apple)
        assertTrue(picked.isEmpty())

        picker.onType("AAP", picked = apple)
        assertEquals(listOf<PickedSecurity?>(null), picked)
    }

    @Test
    fun `a holding is chosen as it is, without asking the server`() = runTest {
        val picker = picker()
        picker.showHoldings()

        picker.choose(picker.state.value.own.single())

        assertEquals("s1", picked.single()?.securityId)
        assertEquals("CAD", picked.single()?.currency)
        assertTrue(server.requests.isEmpty())
        assertEquals(PickerState(), picker.state.value)
    }

    @Test
    fun `a new symbol is looked up, which gives its currency`() = runTest {
        server.answer("POST /api/securities", SECURITY_JSON)
        val picker = picker()

        picker.choose(PickerOption("AAPL", "Apple Inc.", "NASDAQ"))
        picks.until { it.isNotEmpty() }

        assertEquals(PickedSecurity("s2", "AAPL", "Apple Inc.", "USD", "NASDAQ"), picked.single())
        assertEquals(Sent("POST", "/api/securities", """{"symbol":"AAPL"}"""), server.sent.single())
    }

    @Test
    fun `a symbol the market does not know says so and keeps what was typed`() = runTest {
        server.answer("POST /api/securities", """{"title":"Unknown symbol","detail":"No quote was found for NOPE."}""", status = 404)
        val picker = picker()

        picker.choose(PickerOption("NOPE", "Nope", null))
        val state = picker.state.until { it.error != null }

        assertEquals("No quote was found for NOPE.", state.error)
        assertEquals("NOPE", state.query)
        assertTrue(picked.isEmpty())
    }
}
