package com.andreschardong.moneymonkey.ui.portfolio

import com.andreschardong.moneymonkey.ui.FakeServer
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.settled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class PortfolioViewModelTest {
    private val server = FakeServer()

    // The fields the server always sends, as it sends them: enums as words, a yearly return as a plain number.
    private val detail = """
        {"summary":{"id":"p1","name":"TFSA","baseCurrency":"CAD","description":null,"totalValue":1250.5,
          "holdingsValue":1000.5,"cashValue":250,"dayChange":-3.25,"dayChangePercent":-0.0026,"totalReturn":null,
          "totalReturnPercent":null,"annualizedReturn":0.0934,"netContributions":1000,"holdingsCount":1,
          "transactionsCount":2,"pricesAsOf":"2026-12-02","firstTransactionDate":"2025-01-15","access":"Owner",
          "ownerEmail":null,"sharedWith":0,"dayChangeDate":"2026-12-02","country":"CA","kind":"Investment"},
         "costBasis":900,"unrealizedGain":100.5,"unrealizedGainPercent":0.1117,"realizedGain":0,"dividends":0,
         "interest":0,"fees":0,"taxWithheld":0,
         "holdings":[{"securityId":"s1","symbol":"XEQT.TO","name":"iShares Core Equity ETF Portfolio","exchange":"TSX",
           "assetType":"Etf","currency":"CAD","quantity":26.0401,"averageCost":34.5621,"costBasis":900,"price":38.42,
           "priceDate":"2026-12-02","previousClose":38.5,"dayChangePercent":-0.0021,"marketValue":1000.5,
           "marketValueLocal":1000.5,"dayChange":-2.08,"unrealizedGain":100.5,"unrealizedGainPercent":0.1117,
           "realizedGain":0,"dividends":0,"weight":0.8,"fxRate":1,"priceMissing":false}],
         "cash":[{"currency":"CAD","balance":250,"asOf":"2026-12-01","fxRate":1,"value":250}],
         "warnings":[]}
    """.trimIndent()

    @Before
    fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server.answer("/api/market/status", """{"today":"2026-12-03"}""")
    }

    @After
    fun stop() {
        Dispatchers.resetMain()
        server.close()
    }

    @Test
    fun `a portfolio loads by its id, with holdings and cash`() = runTest {
        server.answer("/api/portfolios/p1", detail)

        val loaded = PortfolioViewModel(server.repository, "p1").state.settled() as LoadState.Loaded

        val portfolio = loaded.value.detail
        assertEquals("TFSA", portfolio.summary.name)
        assertEquals(BigDecimal("0.0934"), portfolio.summary.annualizedReturn)
        assertEquals(BigDecimal("26.0401"), portfolio.holdings.single().quantity)
        assertEquals(LocalDate.of(2026, 12, 1), portfolio.cash.single().asOf)
        assertEquals(LocalDate.of(2026, 12, 3), loaded.value.today)
    }

    @Test
    fun `a portfolio that is gone shows why`() = runTest {
        server.answer("/api/portfolios/p1", """{"title":"Not found","detail":"That portfolio no longer exists."}""", status = 404)

        assertEquals(LoadState.Failed("That portfolio no longer exists."), PortfolioViewModel(server.repository, "p1").state.settled())
    }

    @Test
    fun `a refusal with no sentence says the status`() = runTest {
        server.answer("/api/portfolios/p1", "", status = 500)

        assertEquals(LoadState.Failed("The server answered 500."), PortfolioViewModel(server.repository, "p1").state.settled())
    }
}
