package com.andreschardong.moneymonkey.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.FxRate
import com.andreschardong.moneymonkey.data.FxRates
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.data.TransactionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.math.BigDecimal
import java.time.LocalDate

/**
 * View models launch on the main dispatcher; in a test that is one that runs at once and skips delays.
 *
 * Their work can outlast the test that started it: a load still waiting for its answer, a refresh being followed,
 * a search waiting for a pause in the typing. Left running, it would carry on during the next tests, on their
 * clock, and touch the main dispatcher just as one of them puts its own in place, which kotlinx-coroutines-test
 * reports as "Dispatchers.Main is used concurrently with setting it" against that test. So every view model a test
 * makes goes through [track], and code that takes a scope gets one from [scope]. When the test ends, after its
 * server has closed, that work is cancelled and waited for, and only then is the main dispatcher taken away: each
 * test starts with a dispatcher and a clock of its own.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    private val jobs = mutableListOf<Job>()

    /** Ends [viewModel]'s work with the test; returns it, so the call wraps where the view model is made. */
    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { jobs += it.viewModelScope.coroutineContext.job }

    /** A scope on the main dispatcher whose work ends with the test. */
    fun scope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { jobs += it.coroutineContext.job }

    override fun starting(description: Description) = Dispatchers.setMain(UnconfinedTestDispatcher())

    override fun finished(description: Description) {
        jobs.forEach { it.cancel() }
        // The server is closed by now, so a request still under way fails at once instead of being answered.
        val ended = runBlocking { withTimeoutOrNull(10_000) { jobs.joinAll() } }
        jobs.clear()
        // Work that is still running keeps the main dispatcher it may yet reach for, and this failure is the one
        // reported rather than a clash with that work over taking the dispatcher away.
        check(ended != null) { "Work started by ${description.methodName} was still running 10 seconds after it ended." }
        Dispatchers.resetMain()
    }
}

// What the server sends, as it sends it: enums as words, amounts as plain numbers, absent values as null.

const val PORTFOLIO_JSON = """
    {"summary":{"id":"p1","name":"TFSA","baseCurrency":"CAD","description":"Long term","totalValue":1250.5,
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
     "cash":[{"currency":"CAD","balance":250,"asOf":"2026-12-01","fxRate":1,"value":250},
             {"currency":"USD","balance":75.5,"asOf":"2026-11-28","fxRate":1.4,"value":105.7}],
     "warnings":[]}
"""

/** A buy of ten shares, as the transactions list sends it. */
const val TRANSACTION_JSON = """
    {"id":"t1","type":"Buy","date":"2026-11-02","securityId":"s1","symbol":"XEQT.TO",
     "securityName":"iShares Core Equity ETF Portfolio","currency":"CAD","quantity":10,"price":38.42,"amount":0,
     "fee":4.95,"fxRate":1,"splitFrom":0,"splitTo":0,"note":null,"total":389.15,"createdAt":"2026-11-02T15:00:00+00:00"}
"""

const val SECURITY_JSON = """
    {"id":"s2","symbol":"AAPL","name":"Apple Inc.","currency":"USD","exchange":"NASDAQ","assetType":"Stock",
     "priceSource":"Yahoo","lastPrice":230.1,"lastPriceDate":"2026-12-02","previousClose":228,
     "dayChangePercent":0.0092,"lastRefreshAt":null,"lastRefreshError":null,"inUse":true}
"""

const val MANUAL_SECURITY_JSON = """
    {"id":"s9","symbol":"GIC-2027","name":"EQ Bank GIC","currency":"CAD","exchange":null,"assetType":"Other",
     "priceSource":"Manual","lastPrice":100,"lastPriceDate":"2026-12-01","inUse":false}
"""

/** The Bank of Canada's rates as the API sends them: each currency to the Canadian dollar, the dollar itself included. */
val RATES = FxRates(
    date = LocalDate.of(2026, 12, 3),
    ratesDate = LocalDate.of(2026, 12, 2),
    rates = listOf(
        FxRate("CAD", "CAD", BigDecimal.ONE),
        FxRate("USD", "CAD", BigDecimal("1.4000")),
        FxRate("EUR", "CAD", BigDecimal("1.5400")),
    ),
)

const val RATES_JSON = """
    {"date":"2026-12-03","ratesDate":"2026-12-02","rates":[{"from":"CAD","to":"CAD","rate":1},
     {"from":"USD","to":"CAD","rate":1.4},{"from":"EUR","to":"CAD","rate":1.54}]}
"""

/** A transaction with only what a test cares about filled in. */
fun transaction(
    type: String = TransactionType.BUY,
    date: String = "2026-11-02",
    symbol: String? = "XEQT.TO",
    currency: String = "CAD",
    quantity: String = "0",
    price: String = "0",
    amount: String = "0",
    fee: String = "0",
    splitFrom: String = "0",
    splitTo: String = "0",
    note: String? = null,
    id: String = "t-$type-$date",
    createdAt: String = "${date}T12:00:00+00:00",
) = Transaction(
    id = id,
    type = type,
    date = LocalDate.parse(date),
    securityId = symbol?.let { "id-$it" },
    symbol = symbol,
    securityName = symbol?.let { "$it Inc." },
    currency = currency,
    quantity = BigDecimal(quantity),
    price = BigDecimal(price),
    amount = BigDecimal(amount),
    fee = BigDecimal(fee),
    fxRate = BigDecimal.ONE,
    splitFrom = BigDecimal(splitFrom),
    splitTo = BigDecimal(splitTo),
    note = note,
    total = BigDecimal(quantity) * BigDecimal(price) + BigDecimal(amount),
    createdAt = createdAt,
)
