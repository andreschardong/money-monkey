package com.andreschardong.moneymonkey.ui.monthly

import com.andreschardong.moneymonkey.data.DisplayCurrency
import com.andreschardong.moneymonkey.data.MonthPerformance
import com.andreschardong.moneymonkey.data.RealEstateFilter
import com.andreschardong.moneymonkey.ui.FakeServer
import com.andreschardong.moneymonkey.ui.LoadState
import com.andreschardong.moneymonkey.ui.MainDispatcherRule
import com.andreschardong.moneymonkey.ui.components.barAt
import com.andreschardong.moneymonkey.ui.components.barScale
import com.andreschardong.moneymonkey.ui.settled
import kotlinx.coroutines.flow.first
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

/** The monthly performance: what is asked of the server, what the advice says, and where the bars land. */
class MonthlyTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private val currency = object : DisplayCurrency {
        override var code = "CAD"
    }
    private val realEstate = object : RealEstateFilter {
        override var include = true
    }

    @After
    fun stop() = server.close()

    private fun performance(currency: String, total: String) = """{"currency":"$currency","totalPercent":$total,"months":[
        {"month":"2026-11-01","from":"2026-11-10","asOf":"2026-11-30","startValue":0,"netInvested":1000,"income":0,"endValue":980,"gain":-20,"gainPercent":-0.02},
        {"month":"2026-12-01","asOf":"2026-12-23","startValue":980,"netInvested":0,"income":4.2,"endValue":980,"gain":4.2,"gainPercent":null}]}"""

    private fun months(vararg returns: String?) = returns.mapIndexed { index, value ->
        val month = LocalDate.of(2026, 1, 1).plusMonths(index.toLong())
        val zero = BigDecimal.ZERO
        MonthPerformance(month, month.plusDays(27), zero, zero, zero, zero, zero, value?.let(::BigDecimal))
    }

    @Test
    fun `the months load as the server sends them and follow the switches`() = runTest {
        server.answer("/api/overview/monthly?currency=CAD", performance("CAD", "0.05"))
        server.answer("/api/overview/monthly?currency=USD", performance("USD", "0.04"))
        server.answer("/api/overview/monthly?currency=USD&excludeRealEstate=true", performance("USD", "0.03"))
        val viewModel = main.track(MonthlyViewModel(server.api, currency, realEstate) { 0L })

        val loaded = (viewModel.state.settled() as LoadState.Loaded).value
        assertEquals(BigDecimal("0.05"), loaded.totalPercent)
        assertEquals(LocalDate.of(2026, 11, 1), loaded.months.first().month)
        assertEquals(LocalDate.of(2026, 11, 10), loaded.months.first().from)
        assertNull(loaded.months.last().from)
        assertEquals(BigDecimal("-0.02"), loaded.months.first().gainPercent)
        assertEquals(BigDecimal("4.2"), loaded.months.last().income)
        assertNull(loaded.months.last().gainPercent)

        viewModel.setCurrency("USD")
        assertEquals("USD", currency.code)
        viewModel.state.first { (it as? LoadState.Loaded)?.value?.totalPercent == BigDecimal("0.04") }

        viewModel.setIncludeRealEstate(false)
        assertFalse(realEstate.include)
        assertEquals(MonthlyChoices("USD", includeRealEstate = false), viewModel.choices.value)
        viewModel.state.first { (it as? LoadState.Loaded)?.value?.totalPercent == BigDecimal("0.03") }

        // Picking what is already picked asks for nothing.
        val asked = server.requests.size
        viewModel.setCurrency("USD")
        viewModel.state.settled()
        assertEquals(asked, server.requests.size)
    }

    @Test
    fun `the advice counts the finished months and sets them against the whole stretch`() {
        val finished = finishedMonths(months("0.01", "-0.02", "0.03", null, "-0.5"))

        assertEquals(4, finished.size)
        assertEquals(
            "1 of your 3 finished months ended down, yet your investments returned +12.00% over the whole stretch.",
            monthlyRecord(finished, BigDecimal("0.12")),
        )
        assertEquals("1 of your 3 finished months ended down. That says very little about the next one.", monthlyRecord(finished, BigDecimal("-0.12")))
        assertEquals("0 of your 1 finished month ended down. That says very little about the next one.", monthlyRecord(months("0.01"), BigDecimal("0.12")))
        assertNull(monthlyRecord(emptyList(), null))
        assertNull(monthlyRecord(months(null), null))
    }

    @Test
    fun `the best and the worst month need two to tell apart`() {
        val extremes = monthlyExtremes(months("0.01", "-0.02", null, "0.03"))!!

        assertEquals(BigDecimal("0.03"), extremes.best.gainPercent)
        assertEquals(BigDecimal("-0.02"), extremes.worst.gainPercent)
        assertNull(monthlyExtremes(months("0.01", null)))
    }

    @Test
    fun `bars grow from zero, between round steps`() {
        val mixed = barScale(listOf(0.03, -0.042))
        assertEquals(listOf(-4, -2, 0, 2), mixed.steps.map { Math.round(it * 100).toInt() })
        assertTrue(mixed.y(0.03, 100f) > 0f)
        assertTrue(mixed.y(-0.042, 100f) < 100f)

        // Whatever the size of the moves, there are lines beside zero to read the bars by, and not too many.
        for (size in listOf(0.0004, 0.003, 0.012, 0.038, 0.042, 0.07, 0.11, 0.26, 0.9, 3.0)) {
            for (values in listOf(listOf(size, -size), listOf(size, -size / 3), listOf(size), listOf(-size))) {
                assertTrue("$values: ${barScale(values).steps}", barScale(values).steps.size in 3..7)
            }
        }

        // Only gains: zero is the floor. Only losses: it is the ceiling.
        assertEquals(100f, barScale(listOf(0.03, 0.01)).y(0.0, 100f), 0.01f)
        assertEquals(0f, barScale(listOf(-0.03)).y(0.0, 100f), 0.01f)

        // Nothing moved, or nothing was measured: there is still a zero line to draw.
        assertEquals(50f, barScale(listOf(0.0)).y(0.0, 100f), 0.01f)
        assertTrue(0.0 in barScale(emptyList()).steps)
    }

    @Test
    fun `a month that starts partway through says from which day`() {
        val month = months("0.01").single()
        val partial = month.copy(from = LocalDate.of(2026, 1, 10))

        // A server before 1.8 does not say which day the records start.
        assertEquals("Jan 2026", monthLabel(month, running = false))
        assertEquals("Jan 2026", sinceLabel(month))
        assertEquals("Jan 2026 so far", monthLabel(month.copy(from = month.month), running = true))
        assertEquals("Jan 2026, from Jan 10", monthLabel(partial, running = false))
        assertEquals("Jan 2026 so far, from Jan 10", monthLabel(partial, running = true))
        assertEquals("Jan 10, 2026", sinceLabel(partial))
    }

    @Test
    fun `a touch picks the month whose slot it is in`() {
        assertEquals(0, barAt(-30f, 120f, 12))
        assertEquals(0, barAt(9f, 120f, 12))
        assertEquals(1, barAt(10f, 120f, 12))
        assertEquals(11, barAt(400f, 120f, 12))
        assertEquals(0, barAt(5f, 0f, 12))
    }
}
