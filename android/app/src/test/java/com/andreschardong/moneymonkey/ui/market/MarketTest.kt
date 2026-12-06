package com.andreschardong.moneymonkey.ui.market

import com.andreschardong.moneymonkey.data.ApiJson
import com.andreschardong.moneymonkey.data.MarketStatus
import com.andreschardong.moneymonkey.data.RefreshRun
import com.andreschardong.moneymonkey.data.Security
import com.andreschardong.moneymonkey.ui.FakeServer
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.MANUAL_SECURITY_JSON
import com.andreschardong.moneymonkey.ui.MainDispatcherRule
import com.andreschardong.moneymonkey.ui.RATES
import com.andreschardong.moneymonkey.ui.RATES_JSON
import com.andreschardong.moneymonkey.ui.SECURITY_JSON
import com.andreschardong.moneymonkey.ui.Sent
import com.andreschardong.moneymonkey.ui.formatRate
import com.andreschardong.moneymonkey.ui.settled
import com.andreschardong.moneymonkey.ui.until
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class MarketTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private val today = LocalDate.of(2026, 12, 3)

    private fun status(running: Boolean, run: String? = "Succeeded") =
        MarketStatus(today, running = running, lastRun = run?.let { RefreshRun(1, "2026-12-03T12:00:00+00:00", trigger = "Manual", status = it) })

    private fun statusJson(running: Boolean) =
        """{"today":"2026-12-03","pricesAsOf":"2026-12-02","fxAsOf":"2026-12-02","running":$running,"schedulerEnabled":true,
            "lastRun":{"id":7,"startedAt":"2026-12-03T12:00:00+00:00","trigger":"Manual","status":"${if (running) "Running" else "Succeeded"}"}}"""

    @After
    fun stop() = server.close()

    @Test
    fun `the table gives each rate with its inverse, and the euro against the US dollar`() {
        val rows = rateRows(RATES)

        assertEquals(listOf("USD to CAD", "EUR to CAD", "EUR to USD"), rows.map { it.pair })
        assertEquals(listOf("CAD to USD", "CAD to EUR", "USD to EUR"), rows.map { it.inverse })
        assertEquals(listOf("1.4000", "1.5400", "1.1000"), rows.map { formatRate(it.rate) })
        assertEquals(listOf("0.714286", "0.649351", "0.909091"), rows.map { formatRate(it.inverseRate) })
        assertTrue(rateRows(null).isEmpty())
        // Without both of them there is no cross to show.
        assertEquals(listOf("USD to CAD"), rateRows(RATES.copy(rates = RATES.rates.filter { it.from != "EUR" })).map { it.pair })
    }

    @Test
    fun `the last refresh is summed up in a few words`() {
        assertEquals("Never refreshed", refreshStatusText(status(running = false, run = null)))
        assertEquals("Running now", refreshStatusText(status(running = true)))
        assertEquals("Up to date", refreshStatusText(status(running = false)))
        assertEquals("Some quotes failed", refreshStatusText(status(running = false, run = "PartiallySucceeded")))
        assertEquals("Failed", refreshStatusText(status(running = false, run = "Failed")))
    }

    @Test
    fun `a security's source is the market, the person, or a failure`() {
        val apple = ApiJson.decodeFromString(Security.serializer(), SECURITY_JSON)
        val gic = ApiJson.decodeFromString(Security.serializer(), MANUAL_SECURITY_JSON)

        assertEquals("Yahoo", priceSourceText(apple))
        assertEquals("Manual", priceSourceText(gic))
        assertEquals("Failed", priceSourceText(apple.copy(lastRefreshError = "No quote")))
        assertTrue(gic.isManual)
        assertFalse(apple.isManual)
    }

    @Test
    fun `the page loads the status, the rates and the securities, and stands without the last two`() = runTest {
        server.answer("/api/market/status", statusJson(running = false))
        server.answer("/api/fx", RATES_JSON)
        server.answer("/api/securities", "[$SECURITY_JSON,$MANUAL_SECURITY_JSON]")

        val loaded = (main.track(MarketViewModel(server.api)).state.settled() as LoadState.Loaded).value
        assertEquals(LocalDate.of(2026, 12, 2), loaded.status.pricesAsOf)
        assertEquals(3, loaded.fx?.rates?.size)
        assertEquals(listOf("AAPL", "GIC-2027"), loaded.securities.map { it.symbol })

        server.answer("/api/fx", "{}", status = 500)
        server.answer("/api/securities", "{}", status = 500)
        val bare = (main.track(MarketViewModel(server.api)).state.settled() as LoadState.Loaded).value
        assertNull(bare.fx)
        assertTrue(bare.securities.isEmpty())
    }

    @Test
    fun `refreshing asks the server, follows the run and loads what it changed`() = runTest {
        server.answer("/api/market/status", statusJson(running = false))
        server.answer("/api/fx", RATES_JSON)
        server.answer("/api/securities", "[]")
        server.answer("POST /api/market/refresh", "")
        val viewModel = main.track(MarketViewModel(server.api, pollMs = 5))
        viewModel.state.settled()

        // The run ends as soon as it is asked about, and by then there is a security to show.
        server.answer("/api/securities", "[$SECURITY_JSON]")
        viewModel.refresh()

        assertEquals("Refreshing quotes and exchange rates.", viewModel.messages.first())
        val after = viewModel.state.first { (it as? LoadState.Loaded)?.value?.securities?.size == 1 } as LoadState.Loaded
        assertFalse(after.value.status.running)
        assertEquals(Sent("POST", "/api/market/refresh", ""), server.sent.single())
    }

    @Test
    fun `a refresh that is refused says why`() = runTest {
        server.answer("/api/market/status", statusJson(running = false))
        server.answer("POST /api/market/refresh", "\"A refresh is already running.\"", status = 409)
        val viewModel = main.track(MarketViewModel(server.api, pollMs = 5))
        viewModel.state.settled()

        viewModel.refresh()

        assertEquals("A refresh is already running.", viewModel.messages.first())
    }

    // ---- prices entered by hand ----------------------------------------------------------------------------

    @Test
    fun `the form is titled by what it does`() {
        val gic = ApiJson.decodeFromString(Security.serializer(), MANUAL_SECURITY_JSON)

        assertEquals("Add a manually priced security", priceFormTitle(null))
        assertEquals("Update price of GIC-2027", priceFormTitle(gic))
        assertEquals("Update value of COTTAGE", priceFormTitle(gic.copy(symbol = "COTTAGE", assetType = "RealEstate")))
    }

    @Test
    fun `a new security needs a code, a name and a price`() = runTest {
        server.answer("POST /api/securities/manual", MANUAL_SECURITY_JSON)
        val viewModel = main.track(PriceFormViewModel(server.api, today = today))

        viewModel.save()
        assertEquals("Fill in the code, name and a price greater than zero.", viewModel.state.value.error)

        viewModel.change { it.copy(symbol = " GIC-2027 ", name = "EQ Bank GIC", assetType = "Other", price = "100") }
        assertNull(viewModel.state.value.error)
        viewModel.save()

        assertEquals("Security added. Find it by its code when you add a transaction.", viewModel.state.until { it.done != null }.done)
        assertEquals(
            Sent("POST", "/api/securities/manual", """{"symbol":"GIC-2027","name":"EQ Bank GIC","currency":"CAD","assetType":"Other","price":100,"date":"2026-12-03"}"""),
            server.sent.single(),
        )
    }

    @Test
    fun `a new price starts from the last one and is saved as of its date`() = runTest {
        server.answer("POST /api/securities/s9/prices", "")
        val gic = ApiJson.decodeFromString(Security.serializer(), MANUAL_SECURITY_JSON)
        val viewModel = main.track(PriceFormViewModel(server.api, gic, today))
        assertEquals("100", viewModel.state.value.price)
        assertFalse(viewModel.isProperty)

        viewModel.change { it.copy(price = "0") }
        viewModel.save()
        assertEquals("Enter a price greater than zero.", viewModel.state.value.error)

        viewModel.change { it.copy(price = "101.25", date = LocalDate.of(2026, 12, 1)) }
        viewModel.save()

        assertEquals("Price of GIC-2027 saved.", viewModel.state.until { it.done != null }.done)
        assertEquals(Sent("POST", "/api/securities/s9/prices", """{"date":"2026-12-01","close":101.25}"""), server.sent.single())
    }

    @Test
    fun `a property has a value rather than a price`() = runTest {
        server.answer("POST /api/securities/s9/prices", "")
        val cottage = ApiJson.decodeFromString(Security.serializer(), MANUAL_SECURITY_JSON).copy(assetType = "RealEstate")
        val viewModel = main.track(PriceFormViewModel(server.api, cottage, today))
        assertTrue(viewModel.isProperty)

        viewModel.change { it.copy(price = "") }
        viewModel.save()
        assertEquals("Enter a value greater than zero.", viewModel.state.value.error)

        viewModel.change { it.copy(price = "465000") }
        viewModel.save()
        assertEquals("Value saved.", viewModel.state.until { it.done != null }.done)
    }
}
