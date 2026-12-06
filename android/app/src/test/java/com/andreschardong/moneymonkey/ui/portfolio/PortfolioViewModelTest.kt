package com.andreschardong.moneymonkey.ui.portfolio

import com.andreschardong.moneymonkey.data.SetCashRequest
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.FakeServer
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.MainDispatcherRule
import com.andreschardong.moneymonkey.ui.PORTFOLIO_JSON
import com.andreschardong.moneymonkey.ui.SECURITY_JSON
import com.andreschardong.moneymonkey.ui.Sent
import com.andreschardong.moneymonkey.ui.TRANSACTION_JSON
import com.andreschardong.moneymonkey.ui.holding.HoldingViewModel
import com.andreschardong.moneymonkey.ui.settled
import com.andreschardong.moneymonkey.ui.transaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class PortfolioViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private var time = 0L

    private val suggestion = """{"kind":"Dividend","securityId":"s1","symbol":"XEQT.TO","name":"iShares Core Equity ETF Portfolio",
        "date":"2026-09-24","currency":"CAD","perShare":0.102,"quantity":26.0401,"amount":2.66}"""
    private val realized = """{"currency":"CAD","years":[{"year":2026,"proceeds":2140,"costBasis":1805,"gain":335,
        "dividends":61.2,"interest":0,"taxWithheld":0}],"sales":[]}"""

    private fun viewModel() = main.track(PortfolioViewModel(server.api, "p1") { time })

    @Before
    fun start() {
        server.answer("/api/market/status", """{"today":"2026-12-03"}""")
        server.answer("/api/portfolios/p1", PORTFOLIO_JSON)
        server.answer("/api/portfolios/p1/history?range=1Y", """{"currency":"CAD","range":"1Y","points":[{"date":"2026-12-02","value":1250.5,"netContributions":1000}]}""")
        server.answer("/api/portfolios/p1/history?range=3M", """{"currency":"CAD","range":"3M","points":[]}""")
        server.answer("/api/portfolios/p1/transactions", "[$TRANSACTION_JSON]")
        server.answer("/api/portfolios/p1/suggestions", "[$suggestion]")
        server.answer("/api/portfolios/p1/realized", realized)
    }

    @After
    fun stop() = server.close()

    @Test
    fun `a portfolio loads with its history, transactions, suggestions and income`() = runTest {
        val loaded = viewModel().state.settled() as LoadState.Loaded

        val portfolio = loaded.value.detail
        assertEquals("TFSA", portfolio.summary.name)
        assertEquals(BigDecimal("0.0934"), portfolio.summary.annualizedReturn)
        assertEquals(BigDecimal("26.0401"), portfolio.holdings.single().quantity)
        assertEquals(LocalDate.of(2026, 12, 1), portfolio.cash.first().asOf)
        assertEquals(LocalDate.of(2026, 12, 3), loaded.value.today)
        assertEquals("1Y", loaded.value.history?.range)
        assertEquals("t1", loaded.value.transactions.single().id)
        assertEquals(BigDecimal("2.66"), loaded.value.suggestions.single().amount)
        assertEquals(2026, loaded.value.realized?.years?.single()?.year)
    }

    @Test
    fun `the page still shows when everything but the portfolio fails`() = runTest {
        for (path in listOf("/api/market/status", "/api/portfolios/p1/history?range=1Y", "/api/portfolios/p1/transactions", "/api/portfolios/p1/suggestions", "/api/portfolios/p1/realized")) {
            server.answer(path, "{}", status = 500)
        }

        val loaded = viewModel().state.settled() as LoadState.Loaded

        assertEquals("TFSA", loaded.value.detail.summary.name)
        assertNull(loaded.value.today)
        assertNull(loaded.value.history)
        assertNull(loaded.value.realized)
        assertTrue(loaded.value.transactions.isEmpty())
        assertTrue(loaded.value.suggestions.isEmpty())
    }

    @Test
    fun `a portfolio that is gone shows why`() = runTest {
        server.answer("/api/portfolios/p1", """{"title":"Not found","detail":"That portfolio no longer exists."}""", status = 404)

        assertEquals(LoadState.Failed("That portfolio no longer exists."), viewModel().state.settled())
    }

    @Test
    fun `a refusal with no sentence says the status`() = runTest {
        server.answer("/api/portfolios/p1", "", status = 500)

        assertEquals(LoadState.Failed("The server answered 500."), viewModel().state.settled())
    }

    @Test
    fun `another range loads the chart again, the same range does not`() = runTest {
        val viewModel = viewModel()
        viewModel.state.settled()

        viewModel.setRange("1Y")
        viewModel.state.settled()
        assertEquals(1, server.requestsFor("/api/portfolios/p1"))

        viewModel.setRange("3M")
        assertEquals("3M", viewModel.range.value)
        assertEquals("3M", (viewModel.state.first { (it as? LoadState.Loaded)?.value?.history?.range == "3M" } as LoadState.Loaded).value.history?.range)
    }

    @Test
    fun `deleting a transaction says so and loads the portfolio again`() = runTest {
        server.answer("DELETE /api/portfolios/p1/transactions/t1", "")
        val viewModel = viewModel()
        val recorded = (viewModel.state.settled() as LoadState.Loaded).value.transactions.single()

        viewModel.deleteTransaction(recorded)

        assertEquals(PortfolioEvent.Message("Transaction deleted."), viewModel.events.first())
        viewModel.state.first { server.requestsFor("/api/portfolios/p1") == 2 && it is LoadState.Loaded && !it.refreshing }
    }

    @Test
    fun `a delete the server refuses says why and changes nothing`() = runTest {
        server.answer("DELETE /api/portfolios/p1/transactions/t1", """{"detail":"That would leave a sale without shares."}""", status = 400)
        val viewModel = viewModel()
        val recorded = (viewModel.state.settled() as LoadState.Loaded).value.transactions.single()

        viewModel.deleteTransaction(recorded)

        assertEquals(PortfolioEvent.Message("That would leave a sale without shares."), viewModel.events.first())
        assertEquals(1, server.requestsFor("/api/portfolios/p1"))
    }

    @Test
    fun `dismissing a suggestion names it to the server`() = runTest {
        server.answer("POST /api/portfolios/p1/suggestions/dismiss", "")
        val viewModel = viewModel()
        val offered = (viewModel.state.settled() as LoadState.Loaded).value.suggestions.single()

        viewModel.dismiss(offered)

        viewModel.state.first { server.requestsFor("/api/portfolios/p1") == 2 && it is LoadState.Loaded && !it.refreshing }
        assertEquals(
            Sent("POST", "/api/portfolios/p1/suggestions/dismiss", """{"securityId":"s1","date":"2026-09-24","kind":"Dividend"}"""),
            server.sent.single(),
        )
    }

    @Test
    fun `deleting the portfolio tells the screen to leave`() = runTest {
        server.answer("DELETE /api/portfolios/p1", "")
        val viewModel = viewModel()
        viewModel.state.settled()

        viewModel.deletePortfolio()

        assertEquals(PortfolioEvent.Deleted, viewModel.events.first())
    }

    @Test
    fun `numbers read before something was saved are read again when the screen comes back`() = runTest {
        server.answer("PUT /api/portfolios/p1/cash", """{"currency":"CAD","date":"2026-12-03","balance":10}""")
        val viewModel = viewModel()
        viewModel.state.settled()

        viewModel.refreshIfStale()
        viewModel.state.settled()
        assertEquals(1, server.requestsFor("/api/portfolios/p1"))

        // A form elsewhere in the app saves through the same client.
        server.api.setCash("p1", SetCashRequest("CAD", BigDecimal.TEN))
        viewModel.refreshIfStale()
        viewModel.state.settled()
        assertEquals(2, server.requestsFor("/api/portfolios/p1"))
    }

    // ---- what the page says --------------------------------------------------------------------------------

    @Test
    fun `a suggestion says what the market reported`() {
        assertEquals(
            "VFV.TO went ex-dividend on Nov 28, 2026: $0.37 a share on 210.5 shares is about $78.14.",
            describeSuggestion(sampleSuggestion),
        )
        val split = sampleSuggestion.copy(kind = "Split", symbol = "AAPL", splitFrom = BigDecimal.ONE, splitTo = BigDecimal("4"))
        assertEquals(
            "AAPL split 4-for-1 on Nov 28, 2026. Until the split is recorded, its value and chart are off.",
            describeSuggestion(split),
        )
    }

    @Test
    fun `recording a suggestion opens the form already filled in`() {
        val dividend = presetFor(sampleSuggestion)
        assertEquals(TransactionType.DIVIDEND, dividend.type)
        assertEquals("VFV.TO", dividend.security?.symbol)
        assertEquals(BigDecimal("78.14"), dividend.amount)
        assertEquals("CAD", dividend.currency)
        assertEquals(LocalDate.of(2026, 11, 28), dividend.date)

        val split = presetFor(sampleSuggestion.copy(kind = "Split", splitFrom = BigDecimal.ONE, splitTo = BigDecimal("4")))
        assertEquals(TransactionType.SPLIT, split.type)
        assertEquals(BigDecimal("4"), split.splitTo)
        assertNull(split.amount)
    }

    // ---- one holding ---------------------------------------------------------------------------------------

    @Test
    fun `a holding loads with its prices, and deleting one of its transactions loads it again`() = runTest {
        val holding = """{"baseCurrency":"CAD","security":$SECURITY_JSON,"holding":null,"realizedGain":12.5,"dividends":0,"transactions":[$TRANSACTION_JSON]}"""
        server.answer("/api/portfolios/p1/holdings/s2", holding)
        server.answer("/api/securities/s2/prices?range=1Y", """[{"date":"2026-12-01","close":228},{"date":"2026-12-02","close":230.1}]""")
        server.answer("DELETE /api/portfolios/p1/transactions/t1", "")
        val viewModel = main.track(HoldingViewModel(server.api, "p1", "s2") { time })

        val loaded = viewModel.state.settled() as LoadState.Loaded
        assertEquals("AAPL", loaded.value.detail.security.symbol)
        assertNull(loaded.value.detail.holding)
        assertEquals(2, loaded.value.prices.size)

        viewModel.deleteTransaction(transaction(id = "t1"))
        assertEquals("Transaction deleted.", viewModel.messages.first())
        viewModel.state.first { server.requestsFor("/api/portfolios/p1/holdings/s2") == 2 && it is LoadState.Loaded && !it.refreshing }

        viewModel.setRange("1Y")
        assertEquals(2, server.requestsFor("/api/portfolios/p1/holdings/s2"))
    }
}
