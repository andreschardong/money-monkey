package com.andreschardong.moneymonkey.ui

import com.andreschardong.moneymonkey.auth.AuthRepository
import com.andreschardong.moneymonkey.auth.Session
import com.andreschardong.moneymonkey.data.CookieStorage
import com.andreschardong.moneymonkey.data.CorporateAction
import com.andreschardong.moneymonkey.data.DisplayCurrency
import com.andreschardong.moneymonkey.data.ImportResult
import com.andreschardong.moneymonkey.data.Passkey
import com.andreschardong.moneymonkey.data.PricePoint
import com.andreschardong.moneymonkey.data.RealEstateFilter
import com.andreschardong.moneymonkey.data.SessionCookieJar
import com.andreschardong.moneymonkey.ui.account.AccountViewModel
import com.andreschardong.moneymonkey.ui.account.ExportFile
import com.andreschardong.moneymonkey.ui.account.describeImport
import com.andreschardong.moneymonkey.ui.account.isExport
import com.andreschardong.moneymonkey.ui.assets.AssetsViewModel
import com.andreschardong.moneymonkey.ui.assets.assetDetails
import com.andreschardong.moneymonkey.ui.quotes.QuotesViewModel
import com.andreschardong.moneymonkey.ui.quotes.describeAction
import com.andreschardong.moneymonkey.ui.quotes.quoteStats
import com.andreschardong.moneymonkey.ui.quotes.recentCloses
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate

/** All assets, quotes and the account page. */
class ScreensTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()

    @After
    fun stop() = server.close()

    // ---- all assets ------------------------------------------------------------------------------------------

    private val assets = """{"currency":"CAD","portfolioCount":2,"totalValue":1500,"holdingsValue":1250,"cashValue":250,
        "dayChange":3,"costBasis":900,"unrealizedGain":350,"pricesAsOf":"2026-12-02",
        "holdings":[{"securityId":"s1","symbol":"XEQT.TO","name":"iShares Core Equity ETF Portfolio","exchange":"TSX",
          "assetType":"Etf","currency":"CAD","quantity":1250,"averageCost":34.56,"costBasis":900,"price":38.42,
          "marketValue":1250,"marketValueLocal":1250,"dayChange":3,"unrealizedGain":350,"weight":0.83,"priceMissing":false,
          "portfolios":[{"portfolioId":"p1","portfolioName":"TFSA","quantity":1250,"value":1250}]}],
        "cash":[{"currency":"CAD","balance":250,"value":250,"weight":0.17,
          "portfolios":[{"portfolioId":"p1","portfolioName":"TFSA","quantity":250,"value":250}]}]}"""

    @Test
    fun `all assets load in the chosen currency and follow the switches, here or on the overview`() = runTest {
        val currency = object : DisplayCurrency {
            override var code = "CAD"
        }
        val realEstate = object : RealEstateFilter {
            override var include = true
        }
        server.answer("/api/market/status", """{"today":"2026-12-03"}""")
        server.answer("/api/assets?currency=CAD", assets)
        server.answer("/api/assets?currency=USD", assets.replace(""""currency":"CAD","portfolioCount"""", """"currency":"USD","portfolioCount""""))
        server.answer("/api/assets?currency=USD&excludeRealEstate=true", assets.replace(""""portfolioCount":2""", """"portfolioCount":1"""))
        val viewModel = main.track(AssetsViewModel(server.api, currency, realEstate) { 0L })

        val loaded = (viewModel.state.settled() as LoadState.Loaded).value
        assertEquals(BigDecimal("1500"), loaded.assets.totalValue)
        assertEquals("TFSA", loaded.assets.holdings.single().portfolios.single().portfolioName)
        assertEquals(LocalDate.of(2026, 12, 3), loaded.today)
        assertEquals("1,250 at $38.42, average cost $34.56", assetDetails(loaded.assets.holdings.single()))
        assertEquals("1,250, no price yet, average cost $34.56", assetDetails(loaded.assets.holdings.single().copy(priceMissing = true)))

        viewModel.setCurrency("USD")
        assertEquals("USD", currency.code)
        viewModel.state.first { (it as? LoadState.Loaded)?.value?.assets?.currency == "USD" }

        // The overview's switch was flipped while this screen was away.
        realEstate.include = false
        viewModel.onShown()
        assertFalse(viewModel.choices.value.includeRealEstate)
        viewModel.state.first { (it as? LoadState.Loaded)?.value?.assets?.portfolioCount == 1 }

        viewModel.setIncludeRealEstate(true)
        assertTrue(realEstate.include)
    }

    // ---- quotes ----------------------------------------------------------------------------------------------

    private fun closes(vararg values: String) =
        values.mapIndexed { index, close -> PricePoint(LocalDate.of(2026, 11, 30).plusDays(index.toLong()), BigDecimal(close)) }

    @Test
    fun `a range is summed up by its change, its high and its low`() {
        val stats = quoteStats(closes("100", "110", "90", "105"))!!

        assertEquals(BigDecimal("5"), stats.change)
        assertEquals(0, BigDecimal("0.05").compareTo(stats.changePercent))
        assertEquals(BigDecimal("110"), stats.high.close)
        assertEquals(BigDecimal("90"), stats.low.close)
        assertEquals(LocalDate.of(2026, 11, 30), stats.first.date)
        assertEquals(4, stats.days)
        assertNull(quoteStats(closes("100")))
        assertNull(quoteStats(closes("0", "5"))!!.changePercent)
    }

    @Test
    fun `recent closes are newest first, each with its move from the day before`() {
        val recent = recentCloses(closes("100", "110", "99"), count = 2)

        assertEquals(listOf("99", "110"), recent.map { it.point.close.toPlainString() })
        assertEquals(BigDecimal("-11"), recent[0].change)
        assertEquals(0, BigDecimal("-0.1").compareTo(recent[0].changePercent))

        val all = recentCloses(closes("100", "110"))
        assertNull(all.last().change)
        assertNull(all.last().changePercent)
    }

    @Test
    fun `a split is a ratio and a dividend an amount a share`() {
        val day = LocalDate.of(2026, 6, 1)

        assertEquals("4-for-1", describeAction(CorporateAction(day, "Split", BigDecimal("4"), BigDecimal.ONE, BigDecimal.ZERO), "USD"))
        assertEquals("US$0.27 a share", describeAction(CorporateAction(day, "Dividend", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal("0.27")), "USD"))
    }

    @Test
    fun `a symbol named from elsewhere opens with its quote, closes and dividends`() = runTest {
        server.answer("POST /api/securities", SECURITY_JSON)
        server.answer("/api/securities/s2", SECURITY_JSON)
        server.answer("/api/securities/s2/prices?range=1Y", """[{"date":"2026-12-01","close":228},{"date":"2026-12-02","close":230.1}]""")
        server.answer("/api/securities/s2/prices?range=3M", """[{"date":"2026-12-02","close":230.1}]""")
        server.answer("/api/securities/s2/actions", """[{"date":"2026-11-12","kind":"Dividend","numerator":0,"denominator":0,"amount":0.27}]""")
        val viewModel = main.track(QuotesViewModel(server.api, " aapl "))

        val state = viewModel.state.until { it.security != null && !it.loading }
        assertEquals("AAPL", state.picked?.symbol)
        assertEquals("USD", state.picked?.currency)
        assertEquals(2, state.prices.size)
        assertEquals(BigDecimal("0.27"), state.actions.single().amount)
        assertNull(state.error)

        // Asked for again, it is not looked up again.
        viewModel.lookUp("AAPL")
        assertEquals(1, server.sent.size)

        viewModel.setRange("3M")
        assertEquals(1, viewModel.state.until { it.prices.size == 1 }.prices.size)
    }

    @Test
    fun `an unknown symbol and prices that will not load each say so`() = runTest {
        server.answer("POST /api/securities", """{"detail":"No quote was found for NOPE."}""", status = 404)
        val unknown = main.track(QuotesViewModel(server.api, "NOPE"))
        assertEquals("No quote was found for NOPE.", unknown.state.until { it.error != null }.error)
        assertNull(unknown.state.value.picked)

        server.answer("POST /api/securities", SECURITY_JSON)
        val unloaded = main.track(QuotesViewModel(server.api, "AAPL"))
        assertEquals(
            "The prices did not load. Check the connection and try again.",
            unloaded.state.until { it.picked != null && !it.loading && it.error != null }.error,
        )

        assertNull(main.track(QuotesViewModel(server.api)).state.value.picked)
    }

    // ---- the account -----------------------------------------------------------------------------------------

    private val passkey = """{"id":"k1","name":"Pixel phone","createdAt":"2026-12-01T12:00:00+00:00","backedUp":true}"""

    private fun me(hideGains: Boolean) = """{"signedIn":true,"email":"sam@example.com","passkeys":1,"hideGains":$hideGains}"""

    private fun account(): Pair<AccountViewModel, AuthRepository> {
        val storage = object : CookieStorage {
            var saved: Set<String> = emptySet()
            override fun load() = saved
            override fun save(cookies: Set<String>) {
                saved = cookies
            }
        }
        val auth = AuthRepository(server.api, SessionCookieJar(storage, "https://moneymonkey.example.com/".toHttpUrl()))
        return main.track(AccountViewModel(auth, server.api)) to auth
    }

    @Test
    fun `an export is recognised by its list of portfolios`() {
        assertTrue(isExport("""{"exportedAt":"2026-12-03","portfolios":[]}"""))
        assertFalse(isExport("""{"portfolios":"none"}"""))
        assertFalse(isExport("""[1,2,3]"""))
        assertFalse(isExport("Portfolio,Date,Type"))
        assertFalse(isExport(""))
    }

    @Test
    fun `an import is summed up in one sentence`() {
        assertEquals("Added 1 portfolio with 1 transaction and 1 cash balance.", describeImport(ImportResult(1, 1, 1)))
        assertEquals("Added 2 portfolios with 37 transactions and 0 cash balances.", describeImport(ImportResult(2, 37, 0)))
    }

    @Test
    fun `the account page loads the passkeys and the version`() = runTest {
        server.answer("/api/account/passkeys", "[$passkey]")
        server.answer("/api/version", """{"version":"1.6.0","commit":"abc1234"}""")
        val (viewModel, _) = account()

        val state = viewModel.state.until { it.passkeys != null && it.version != null }

        assertEquals(listOf(Passkey("k1", "Pixel phone", "2026-12-01T12:00:00+00:00", backedUp = true)), state.passkeys)
        assertEquals("1.6.0", state.version?.version)

        viewModel.onPasskeyNameChange("x".repeat(80))
        assertEquals(60, viewModel.state.value.passkeyName.length)
    }

    @Test
    fun `hiding gains is saved on the account and the session follows`() = runTest {
        server.answer("/api/account/passkeys", "[]")
        server.answer("PUT /api/account/preferences", me(hideGains = true))
        val (viewModel, auth) = account()

        viewModel.setShowGains(false)

        assertEquals("Gains and losses are hidden on every page.", viewModel.messages.first())
        assertEquals(Session.SignedIn("sam@example.com", passkeys = 1, hideGains = true), auth.session.value)
        assertEquals(Sent("PUT", "/api/account/preferences", """{"hideGains":true}"""), server.sent.single())

        server.answer("PUT /api/account/preferences", me(hideGains = false))
        viewModel.state.until { !it.savingDisplay }
        viewModel.setShowGains(true)
        assertEquals("Gains and losses are shown again.", viewModel.messages.first())
    }

    @Test
    fun `removing a passkey updates the list and the session's count`() = runTest {
        server.answer("/api/account/passkeys", "[$passkey]")
        server.answer("DELETE /api/account/passkeys/k1", "[]")
        server.answer("/api/auth/me", me(hideGains = false).replace(""""passkeys":1""", """"passkeys":0"""))
        val (viewModel, auth) = account()
        val listed = viewModel.state.until { it.passkeys != null }.passkeys!!.single()

        viewModel.removePasskey(listed)

        assertEquals("Passkey removed.", viewModel.messages.first())
        assertEquals(emptyList<Passkey>(), viewModel.state.until { !it.busy }.passkeys)
        assertEquals(0, (auth.session.value as Session.SignedIn).passkeys)
    }

    @Test
    fun `each export reads its own file and hands the text to be written`() = runTest {
        server.answer("/api/account/passkeys", "[]")
        server.answer("/api/export", """{"portfolios":[]}""")
        server.answer("/api/export/holdings.csv", "Portfolio,Symbol\nTFSA,XEQT.TO\n")
        val (viewModel, _) = account()
        val written = mutableListOf<String>()

        viewModel.export(ExportFile.Everything) { written += it }
        assertEquals("Saved money-monkey-export.json.", viewModel.messages.first())
        viewModel.state.until { it.exporting == null }

        viewModel.export(ExportFile.Holdings) { written += it }
        assertEquals("Saved money-monkey-holdings.csv.", viewModel.messages.first())
        viewModel.state.until { it.exporting == null }

        assertEquals(listOf("""{"portfolios":[]}""", "Portfolio,Symbol\nTFSA,XEQT.TO\n"), written)
    }

    @Test
    fun `a place that will not take the file says so, and the server is not blamed`() = runTest {
        server.answer("/api/account/passkeys", "[]")
        server.answer("/api/export/cash.csv", "Portfolio,Currency\n")
        val (viewModel, _) = account()

        viewModel.export(ExportFile.Cash) { throw IOException("read-only") }

        assertEquals("The file could not be saved there.", viewModel.messages.first())
    }

    @Test
    fun `importing sends an export as it is and says what was added`() = runTest {
        val file = """{"exportedAt":"2026-12-03","portfolios":[{"name":"TFSA"}]}"""
        server.answer("/api/account/passkeys", "[]")
        server.answer("POST /api/import", """{"portfolios":1,"transactions":8,"cashBalances":2,"warnings":["AAPL was looked up again."]}""")
        val (viewModel, _) = account()

        viewModel.import { file }

        assertEquals("Imported 1 portfolio.", viewModel.messages.first())
        val state = viewModel.state.until { !it.importing }
        assertEquals(ImportResult(1, 8, 2, listOf("AAPL was looked up again.")), state.importResult)
        assertNull(state.importError)
        assertEquals(Sent("POST", "/api/import", file), server.sent.single())
    }

    @Test
    fun `a file that is not an export, or cannot be read, is refused before anything is sent`() = runTest {
        server.answer("/api/account/passkeys", "[]")
        val (viewModel, _) = account()

        viewModel.import { "Portfolio,Date,Type" }
        val refused = viewModel.state.until { !it.importing && it.importError != null }
        assertTrue(refused.importError!!.startsWith("That is not a Money Monkey export."))
        assertNull(refused.importResult)

        viewModel.import { throw IOException("gone") }
        assertTrue(viewModel.state.until { !it.importing && it.importError != null }.importError!!.startsWith("That is not a Money Monkey export."))
        assertTrue(server.sent.isEmpty())
    }

    @Test
    fun `signing out everywhere ends this session too`() = runTest {
        server.answer("/api/account/passkeys", "[]")
        server.answer("POST /api/account/sign-out-everywhere", "")
        val (viewModel, auth) = account()

        viewModel.signOutEverywhere()

        assertEquals(Session.SignedOut, auth.session.first { it != Session.Unknown })
    }
}
