package com.andreschardong.moneymonkey.ui.components

import com.andreschardong.moneymonkey.data.HistoryPoint
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** The arithmetic behind the charts: where a point lands, which point a finger is on, and what splits do to old prices. */
class ChartsTest {
    private fun day(text: String) = LocalDate.parse(text)

    private fun points(vararg values: Pair<String, Double>) = values.map { ChartPoint(day(it.first), it.second) }

    @Test
    fun `the scale spans the days and leaves air above and below the values`() {
        val scale = chartScale(points("2026-01-01" to 100.0, "2026-01-11" to 200.0, "2026-01-06" to 150.0))!!

        assertEquals(day("2026-01-01").toEpochDay(), scale.firstDay)
        assertEquals(day("2026-01-11").toEpochDay(), scale.lastDay)
        assertEquals(92.0, scale.low, 1e-9)
        assertEquals(208.0, scale.high, 1e-9)

        // Left to right by date; up the screen (towards zero) by value.
        assertEquals(0f, scale.x(day("2026-01-01"), 500f))
        assertEquals(250f, scale.x(day("2026-01-06"), 500f))
        assertEquals(500f, scale.x(day("2026-01-11"), 500f))
        assertTrue(scale.y(200.0, 300f) < scale.y(100.0, 300f))
        assertEquals(150f, scale.y(150.0, 300f), 0.01f)
    }

    @Test
    fun `a flat line gets a band around it, and nothing gets no scale`() {
        val flat = chartScale(points("2026-01-01" to 500.0, "2026-01-02" to 500.0))!!

        assertEquals(490.0, flat.low, 1e-9)
        assertEquals(510.0, flat.high, 1e-9)
        assertEquals(1.0, chartScale(points("2026-01-01" to 0.0))!!.high, 1e-9)
        assertNull(chartScale(emptyList()))
    }

    @Test
    fun `a single day sits in the middle and a touch maps back to a day`() {
        val one = chartScale(points("2026-01-01" to 10.0))!!
        assertEquals(250f, one.x(day("2026-01-01"), 500f))

        val scale = chartScale(points("2026-01-01" to 1.0, "2026-01-11" to 2.0))!!
        assertEquals(day("2026-01-01").toEpochDay(), scale.dayAt(-40f, 500f))
        assertEquals(day("2026-01-06").toEpochDay(), scale.dayAt(250f, 500f))
        assertEquals(day("2026-01-11").toEpochDay(), scale.dayAt(900f, 500f))
        assertEquals(scale.firstDay, scale.dayAt(10f, 0f))
    }

    @Test
    fun `a touch picks the nearest point, across weekends too`() {
        val week = points("2026-01-02" to 1.0, "2026-01-05" to 2.0, "2026-01-06" to 3.0)
        fun nearest(text: String) = nearestPoint(week, day(text).toEpochDay())

        assertEquals(0, nearest("2025-12-01"))
        assertEquals(0, nearest("2026-01-03"))
        assertEquals(1, nearest("2026-01-04"))
        assertEquals(1, nearest("2026-01-05"))
        assertEquals(2, nearest("2026-02-01"))
    }

    @Test
    fun `the table lists the month ends and the latest day, newest first`() {
        fun point(date: String, value: Int, deposits: Int = 0) = HistoryPoint(day(date), BigDecimal(value), BigDecimal(deposits))
        val history = listOf(point("2026-10-30", 1), point("2026-11-02", 2), point("2026-11-30", 3), point("2026-12-01", 4), point("2026-12-02", 5))

        assertEquals(listOf("2026-12-02", "2026-11-30", "2026-10-30"), monthEnds(history).map { it.date.toString() })
        assertTrue(monthEnds(emptyList()).isEmpty())

        assertFalse(hasContributions(history))
        assertTrue(hasContributions(history + point("2026-12-03", 6, deposits = 100)))
    }

    @Test
    fun `old prices are restated for every split that came after them`() {
        val history = listOf(
            transaction(TransactionType.BUY, date = "2020-03-02", quantity = "10", price = "400"),
            transaction(TransactionType.SPLIT, date = "2020-08-31", splitFrom = "1", splitTo = "4"),
            transaction(TransactionType.SELL, date = "2021-01-04", quantity = "8", price = "130"),
            transaction(TransactionType.SPLIT, date = "2022-06-01", splitFrom = "1", splitTo = "2"),
            transaction(TransactionType.DIVIDEND, date = "2022-07-01", amount = "5"),
            transaction(TransactionType.TRANSFER_IN, date = "2023-01-03", quantity = "1", price = "70"),
        )

        assertEquals(0, BigDecimal("8").compareTo(splitFactorAfter(day("2020-03-02"), history)))
        assertEquals(0, BigDecimal("2").compareTo(splitFactorAfter(day("2020-08-31"), history)))
        assertEquals(0, BigDecimal.ONE.compareTo(splitFactorAfter(day("2022-06-01"), history)))

        val trades = chartTrades(history)
        assertEquals(listOf(TransactionType.BUY, TransactionType.SELL, TransactionType.TRANSFER_IN), trades.map { it.transaction.type })
        assertEquals(listOf("50", "65", "70"), trades.map { it.chartPrice.stripTrailingZeros().toPlainString() })
    }

    @Test
    fun `the day under the finger says what was traded`() {
        assertEquals("Bought 10 at $38.42", describeTrade(transaction(TransactionType.BUY, quantity = "10", price = "38.42")))
        assertEquals("Sold 2.5 at US$230.10", describeTrade(transaction(TransactionType.SELL, currency = "USD", quantity = "2.5", price = "230.1")))
        assertEquals("Transferred in 1 at $70.00", describeTrade(transaction(TransactionType.TRANSFER_IN, quantity = "1", price = "70")))
    }
}
