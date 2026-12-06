package com.andreschardong.moneymonkey.ui.portfolio

import com.andreschardong.moneymonkey.data.CashEntry
import com.andreschardong.moneymonkey.data.PortfolioKind
import com.andreschardong.moneymonkey.data.Share
import com.andreschardong.moneymonkey.ui.FakeServer
import com.andreschardong.moneymonkey.ui.MainDispatcherRule
import com.andreschardong.moneymonkey.ui.PORTFOLIO_JSON
import com.andreschardong.moneymonkey.ui.Sent
import com.andreschardong.moneymonkey.ui.TRANSACTION_JSON
import com.andreschardong.moneymonkey.ui.until
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** The forms that hang off a portfolio: its cash, its own details, a property, and who it is shared with. */
class FormsTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private val today = LocalDate.of(2026, 12, 3)
    private val entries = """[{"currency":"CAD","date":"2026-12-01","balance":250,"note":null},
        {"currency":"CAD","date":"2026-10-01","balance":180,"note":"statement"},
        {"currency":"USD","date":"2026-11-28","balance":75.5,"note":null}]"""

    @After
    fun stop() = server.close()

    // ---- cash --------------------------------------------------------------------------------------------

    @Test
    fun `cash can be in the portfolio's currency first, then the usual ones, what is held and a few more`() {
        assertEquals(listOf("USD", "CAD", "EUR", "GBP", "CHF", "JPY", "AUD"), cashCurrencies("USD", emptyList()))
        assertEquals("SEK", cashCurrencies("CAD", samplePortfolio.cash.map { it.copy(currency = "SEK") })[3])
    }

    @Test
    fun `the cash form starts from the latest balance and lists the earlier ones of its currency`() = runTest {
        server.answer("/api/portfolios/p1", PORTFOLIO_JSON)
        server.answer("/api/portfolios/p1/cash", entries)
        val viewModel = main.track(CashViewModel(server.api, "p1", "CAD", today = today))

        val state = viewModel.state.until { it.entries != null }

        assertEquals("CAD", state.currency)
        assertEquals("250", state.balance)
        assertEquals(today, state.date)
        assertEquals(listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 10, 1)), state.entriesForCurrency.map { it.date })

        viewModel.setCurrency("USD")
        assertEquals("75.5", viewModel.state.value.balance)
        assertEquals(1, viewModel.state.value.entriesForCurrency.size)

        viewModel.setCurrency("GBP")
        assertEquals("", viewModel.state.value.balance)
    }

    @Test
    fun `a balance typed before the portfolio loads is kept`() = runTest {
        server.answer("/api/portfolios/p1", PORTFOLIO_JSON)
        server.answer("/api/portfolios/p1/cash", entries)
        val viewModel = main.track(CashViewModel(server.api, "p1", "CAD", currency = "USD", today = today))
        viewModel.setBalance("90")

        assertEquals("90", viewModel.state.until { it.entries != null }.balance)
    }

    @Test
    fun `saving cash sends the balance as of its date`() = runTest {
        server.answer("PUT /api/portfolios/p1/cash", """{"currency":"CAD","date":"2026-12-03","balance":1250.75,"note":"statement"}""")
        val viewModel = main.track(CashViewModel(server.api, "p1", "CAD", today = today))

        viewModel.save()
        assertEquals("Enter the balance.", viewModel.state.value.error)

        viewModel.setBalance("1,250.75")
        viewModel.setNote(" statement ")
        viewModel.save()

        assertEquals("Cash balance saved.", viewModel.state.until { it.done != null }.done)
        assertEquals(
            Sent("PUT", "/api/portfolios/p1/cash", """{"currency":"CAD","balance":1250.75,"date":"2026-12-03","note":"statement"}"""),
            server.sent.single(),
        )
    }

    @Test
    fun `removing an earlier balance deletes it by currency and date and reads the list again`() = runTest {
        server.answer("/api/portfolios/p1", PORTFOLIO_JSON)
        server.answer("/api/portfolios/p1/cash", entries)
        server.answer("DELETE /api/portfolios/p1/cash/CAD/2026-10-01", "")
        val viewModel = main.track(CashViewModel(server.api, "p1", "CAD", today = today))
        viewModel.state.until { it.entries != null }

        server.answer("GET /api/portfolios/p1/cash", """[{"currency":"CAD","date":"2026-12-01","balance":250,"note":null}]""")
        viewModel.remove(CashEntry("CAD", LocalDate.of(2026, 10, 1), BigDecimal("180")))

        assertEquals(1, viewModel.state.until { it.entries?.size == 1 }.entriesForCurrency.size)
        assertEquals(Sent("DELETE", "/api/portfolios/p1/cash/CAD/2026-10-01", ""), server.sent.single())
    }

    // ---- the portfolio itself ----------------------------------------------------------------------------

    @Test
    fun `a new portfolio needs a name and is created with what was chosen`() = runTest {
        server.answer("POST /api/portfolios", SUMMARY_JSON)
        val viewModel = main.track(PortfolioFormViewModel(server.api))
        assertFalse(viewModel.isEditing)

        viewModel.save()
        assertEquals("Give the portfolio a name.", viewModel.state.value.error)

        viewModel.setName("  Home ")
        viewModel.setKind(PortfolioKind.REAL_ESTATE)
        viewModel.setCurrency("USD")
        viewModel.setCountry("US")
        viewModel.save()

        assertEquals("p2", viewModel.state.until { it.saved != null }.saved?.id)
        assertEquals(
            Sent("POST", "/api/portfolios", """{"name":"Home","baseCurrency":"USD","country":"US","kind":"RealEstate"}"""),
            server.sent.single(),
        )
    }

    @Test
    fun `editing loads the portfolio and locks its currency once it has transactions`() = runTest {
        server.answer("/api/portfolios/p1", PORTFOLIO_JSON)
        server.answer("PUT /api/portfolios/p1", SUMMARY_JSON)
        val viewModel = main.track(PortfolioFormViewModel(server.api, "p1"))

        val state = viewModel.state.until { !it.loading }
        assertEquals("TFSA", state.name)
        assertEquals("CA", state.country)
        assertEquals("Long term", state.description)
        assertTrue(state.currencyLocked)

        viewModel.setDescription("")
        viewModel.setCountry(null)
        viewModel.save()
        viewModel.state.until { it.saved != null }

        // An investment portfolio is the server's default kind, so it is left out; no description or country clears them.
        assertEquals(Sent("PUT", "/api/portfolios/p1", """{"name":"TFSA","baseCurrency":"CAD"}"""), server.sent.single())
    }

    @Test
    fun `a portfolio that will not load says why`() = runTest {
        server.answer("/api/portfolios/p1", """{"detail":"That portfolio no longer exists."}""", status = 404)

        val state = main.track(PortfolioFormViewModel(server.api, "p1")).state.until { !it.loading }

        assertEquals("That portfolio no longer exists.", state.error)
    }

    // ---- a property ---------------------------------------------------------------------------------------

    @Test
    fun `a property needs a name, a date and a price, and takes two optional amounts`() {
        val filled = PropertyForm(name = " COTTAGE ", description = " 12 Lake Road ", purchaseDate = today, purchasePrice = "400,000")

        assertNull(propertyRequest(PropertyForm()))
        assertNull(propertyRequest(filled.copy(name = " ")))
        assertNull(propertyRequest(filled.copy(purchaseDate = null)))
        assertNull(propertyRequest(filled.copy(purchasePrice = "0")))
        assertNull(propertyRequest(filled.copy(closingCosts = "-1")))
        assertNull(propertyRequest(filled.copy(currentValue = "abc")))

        val request = propertyRequest(filled.copy(closingCosts = "8500", currentValue = "450000"))!!
        assertEquals("COTTAGE", request.name)
        assertEquals("12 Lake Road", request.description)
        assertEquals(BigDecimal("400000"), request.purchasePrice)
        assertEquals(BigDecimal("8500"), request.closingCosts)
        assertEquals(BigDecimal("450000"), request.currentValue)

        val bare = propertyRequest(filled.copy(description = ""))!!
        assertNull(bare.description)
        assertNull(bare.closingCosts)
        assertNull(bare.currentValue)
    }

    @Test
    fun `adding a property posts it to the portfolio`() = runTest {
        server.answer("POST /api/portfolios/p1/properties", TRANSACTION_JSON)
        val viewModel = main.track(PropertyViewModel(server.api, "p1", "CAD", today))

        viewModel.save()
        assertTrue(viewModel.state.value.error!!.startsWith("Fill in a short name"))

        viewModel.change { it.copy(name = "COTTAGE", purchaseDate = LocalDate.of(2026, 11, 2), purchasePrice = "400000") }
        assertNull(viewModel.state.value.error)
        viewModel.save()

        assertEquals("Property added.", viewModel.state.until { it.done != null }.done)
        assertEquals(
            Sent("POST", "/api/portfolios/p1/properties", """{"name":"COTTAGE","purchaseDate":"2026-11-02","purchasePrice":400000}"""),
            server.sent.single(),
        )
    }

    // ---- sharing -----------------------------------------------------------------------------------------

    @Test
    fun `sharing adds, changes and removes people, and says when the server refuses`() = runTest {
        val alex = """{"email":"alex@example.com","canEdit":false,"createdAt":"2026-12-03T12:00:00+00:00"}"""
        server.answer("/api/portfolios/p1/shares", "[]")
        val viewModel = main.track(ShareViewModel(server.api, "p1"))
        assertEquals(emptyList<Share>(), viewModel.state.until { it.shares != null }.shares)

        // Nothing typed: nothing sent.
        viewModel.add()
        assertTrue(server.sent.isEmpty())

        server.answer("PUT /api/portfolios/p1/shares", "[$alex]")
        viewModel.setEmail(" alex@example.com ")
        viewModel.setCanEdit(true)
        viewModel.add()
        val shared = viewModel.state.until { !it.busy && it.shares?.size == 1 }
        assertEquals("", shared.email)
        assertFalse(shared.canEdit)
        assertEquals("""{"email":"alex@example.com","canEdit":true}""", server.sent.last().body)

        viewModel.setCanEdit(shared.shares!!.single(), false)
        viewModel.state.until { !it.busy }
        assertEquals("""{"email":"alex@example.com","canEdit":false}""", server.sent.last().body)

        server.answer("DELETE /api/portfolios/p1/shares?email=alex%40example.com", "[]")
        viewModel.remove(shared.shares!!.single())
        assertEquals(emptyList<Share>(), viewModel.state.until { !it.busy && it.shares?.isEmpty() == true }.shares)

        server.answer("PUT /api/portfolios/p1/shares", """{"detail":"No active account uses that email."}""", status = 404)
        viewModel.setEmail("nobody@example.com")
        viewModel.add()
        val refused = viewModel.state.until { !it.busy && it.error != null }
        assertEquals("No active account uses that email.", refused.error)
        assertEquals("nobody@example.com", refused.email)
    }

    private companion object {
        const val SUMMARY_JSON = """
            {"id":"p2","name":"Home","baseCurrency":"USD","totalValue":0,"holdingsValue":0,"cashValue":0,"dayChange":0,
             "netContributions":0,"holdingsCount":0,"transactionsCount":0,"access":"Owner","kind":"RealEstate"}
        """
    }
}
