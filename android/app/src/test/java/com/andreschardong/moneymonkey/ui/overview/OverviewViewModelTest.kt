package com.andreschardong.moneymonkey.ui.overview

import com.andreschardong.moneymonkey.data.DisplayCurrency
import com.andreschardong.moneymonkey.data.RealEstateFilter
import com.andreschardong.moneymonkey.ui.FakeServer
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.MainDispatcherRule
import com.andreschardong.moneymonkey.ui.settled
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class OverviewViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private val remembered = object : DisplayCurrency {
        override var code = "CAD"
    }
    private val realEstate = object : RealEstateFilter {
        override var include = true
    }
    private var time = 0L

    private fun overview(currency: String, total: String) =
        """{"currency":"$currency","totalValue":$total,"dayChange":-12.5,"netContributions":100,"cashValue":5,"portfolios":[]}"""

    private val history = """{"currency":"CAD","range":"1Y","points":[{"date":"2026-12-02","value":1500.25,"netContributions":100}]}"""

    private fun viewModel() = main.track(OverviewViewModel(server.api, remembered, realEstate) { time })

    @Before
    fun start() {
        server.answer("/api/overview?currency=CAD", overview("CAD", "1500.25"))
        server.answer("/api/overview?currency=USD", overview("USD", "1100.75"))
        server.answer("/api/overview?currency=CAD&excludeRealEstate=true", overview("CAD", "900"))
        server.answer("/api/overview/history?currency=CAD&range=1Y", history)
        server.answer("/api/overview/history?currency=CAD&range=3M", history.replace("1Y", "3M"))
        server.answer("/api/market/status", """{"today":"2026-12-03"}""")
    }

    @After
    fun stop() = server.close()

    @Test
    fun `the overview loads in the remembered currency, with the market's date`() = runTest {
        remembered.code = "USD"

        val loaded = viewModel().state.settled() as LoadState.Loaded

        assertEquals(BigDecimal("1100.75"), loaded.value.overview.totalValue)
        assertEquals(LocalDate.of(2026, 12, 3), loaded.value.today)
        // The chart is extra: without an answer for it the numbers still show.
        assertNull(loaded.value.history)
    }

    @Test
    fun `the chart comes with the overview and follows the range picked`() = runTest {
        val viewModel = viewModel()
        assertEquals("1Y", (viewModel.state.settled() as LoadState.Loaded).value.history?.range)

        viewModel.setRange("3M")

        assertEquals("3M", viewModel.choices.value.range)
        viewModel.state.first { (it as? LoadState.Loaded)?.value?.history?.range == "3M" }
    }

    @Test
    fun `leaving real estate out loads the overview without it and remembers the choice`() = runTest {
        val viewModel = viewModel()
        viewModel.state.settled()

        viewModel.setIncludeRealEstate(false)

        assertFalse(realEstate.include)
        viewModel.state.first { (it as? LoadState.Loaded)?.value?.overview?.totalValue == BigDecimal("900") }
    }

    @Test
    fun `coming back follows a switch flipped on another screen`() = runTest {
        val viewModel = viewModel()
        viewModel.state.settled()

        // Nothing changed and the numbers are fresh: nothing is asked.
        viewModel.onShown()
        viewModel.state.settled()
        assertEquals(1, server.requestsFor("/api/overview?currency=CAD"))

        remembered.code = "USD"
        viewModel.onShown()

        assertEquals("USD", viewModel.choices.value.currency)
        viewModel.state.first { (it as? LoadState.Loaded)?.value?.overview?.currency == "USD" }
    }

    @Test
    fun `the overview still shows when the market's date does not load`() = runTest {
        server.answer("/api/market/status", "{}", status = 500)

        val loaded = viewModel().state.settled() as LoadState.Loaded

        assertEquals(BigDecimal("1500.25"), loaded.value.overview.totalValue)
        assertNull(loaded.value.today)
    }

    @Test
    fun `picking a currency loads the overview in it and remembers the choice`() = runTest {
        val viewModel = viewModel()
        viewModel.state.settled()

        viewModel.setCurrency("USD")

        assertEquals("USD", viewModel.choices.value.currency)
        assertEquals("USD", (viewModel.state.settled() as LoadState.Loaded).value.overview.currency)
        assertEquals("USD", remembered.code)
    }

    @Test
    fun `picking the currency already shown loads nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.state.settled()

        viewModel.setCurrency("CAD")

        viewModel.state.settled()
        assertEquals(1, server.requestsFor("/api/overview?currency=CAD"))
    }

    @Test
    fun `a first load the server refuses shows the server's sentence`() = runTest {
        server.answer("/api/overview?currency=CAD", """{"title":"Busy","detail":"Prices are being refreshed."}""", status = 503)

        assertEquals(LoadState.Failed("Prices are being refreshed."), viewModel().state.settled())
    }

    @Test
    fun `a reload that fails keeps the numbers and says so`() = runTest {
        val viewModel = viewModel()
        viewModel.state.settled()
        server.dropConnection("/api/overview?currency=CAD")

        viewModel.load()

        val shown = viewModel.state.settled() as LoadState.Loaded
        assertEquals(BigDecimal("1500.25"), shown.value.overview.totalValue)
        assertTrue(shown.refreshError!!.startsWith("Money Monkey can't reach its server"))
    }

    @Test
    fun `numbers are loaded again only once they are five minutes old`() = runTest {
        val viewModel = viewModel()
        viewModel.state.settled()

        time += 4 * 60 * 1000
        viewModel.refreshIfStale()
        viewModel.state.settled()
        assertEquals(1, server.requestsFor("/api/overview?currency=CAD"))

        time += 60 * 1000
        viewModel.refreshIfStale()
        viewModel.state.settled()
        assertEquals(2, server.requestsFor("/api/overview?currency=CAD"))
    }
}
