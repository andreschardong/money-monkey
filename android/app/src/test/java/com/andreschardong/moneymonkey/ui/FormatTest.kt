package com.andreschardong.moneymonkey.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

class FormatTest {
    @Test
    fun `money looks like the website's`() {
        assertEquals("$150,322.62", formatMoney(BigDecimal("150322.62"), "CAD"))
        assertEquals("US$1,234.50", formatMoney(BigDecimal("1234.5"), "USD"))
        assertEquals("+$494.62", formatMoney(BigDecimal("494.62"), "CAD", signed = true))
        assertEquals("−$3,432.29", formatMoney(BigDecimal("-3432.2914"), "CAD", signed = true))
        assertEquals("$0.00", formatMoney(BigDecimal.ZERO, "CAD", signed = true))
    }

    @Test
    fun `percentages come from ratios`() {
        assertEquals("+0.33%", formatPercent(BigDecimal("0.0033")))
        assertEquals("−1.03%", formatPercent(BigDecimal("-0.0103")))
        assertEquals("+210.36%", formatPercent(BigDecimal("2.10356")))
    }

    @Test
    fun `the day change is labelled Today or with its session's date`() {
        val monday = LocalDate.of(2026, 10, 12)
        assertEquals("Today", dayLabel(monday, monday))
        assertEquals("Today", dayLabel(null, monday))
        assertEquals("Fri, Oct 9", dayLabel(LocalDate.of(2026, 10, 9), monday))
    }

    @Test
    fun `the sign is that of the amount as shown`() {
        assertEquals("$0.00", formatMoney(BigDecimal("0.004"), "CAD", signed = true))
        assertEquals("$0.00", formatMoney(BigDecimal("-0.004"), "CAD", signed = true))
        assertEquals("+$0.01", formatMoney(BigDecimal("0.005"), "CAD", signed = true))
        assertEquals("€12.00", formatMoney(BigDecimal("12"), "EUR"))
    }

    @Test
    fun `prices under a dollar keep up to four decimals`() {
        assertEquals("$38.42", formatPrice(BigDecimal("38.4199"), "CAD"))
        assertEquals("$0.0425", formatPrice(BigDecimal("0.0425"), "CAD"))
        assertEquals("$0.50", formatPrice(BigDecimal("0.5"), "CAD"))
        assertEquals("$0.00", formatPrice(BigDecimal.ZERO, "CAD"))
    }

    @Test
    fun `quantities drop trailing zeros`() {
        assertEquals("1,250", formatQuantity(BigDecimal("1250.000000")))
        assertEquals("26.0401", formatQuantity(BigDecimal("26.0401")))
        assertEquals("0.123457", formatQuantity(BigDecimal("0.1234567")))
        assertEquals("−3", formatQuantity(BigDecimal("-3")))
    }

    @Test
    fun `dates read like the website's`() {
        assertEquals("Wed, Dec 2", formatWeekday(LocalDate.of(2026, 12, 2)))
        assertEquals("—", formatWeekday(null))
        assertEquals("Dec 1, 2026", formatDay(LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun `a change under half a cent is neither a gain nor a loss`() {
        assertEquals(Tone.Gain, toneOf(BigDecimal("0.005")))
        assertEquals(Tone.Loss, toneOf(BigDecimal("-12.5")))
        assertEquals(Tone.Flat, toneOf(BigDecimal("0.0049")))
        assertEquals(Tone.Flat, toneOf(BigDecimal("-0.0049")))
        assertEquals(Tone.Flat, toneOf(BigDecimal.ZERO))
        assertEquals(Tone.Flat, toneOf(null))
    }

    @Test
    fun `rates and shares of a whole`() {
        assertEquals("1.4000", formatRate(BigDecimal("1.4")))
        assertEquals("0.714286", formatRate(BigDecimal("0.7142857143")))
        assertEquals("12.3%", formatWeight(BigDecimal("0.1234")))
        assertEquals("100.0%", formatWeight(BigDecimal.ONE))
    }

    @Test
    fun `a chart's axis has room for a few characters only`() {
        assertEquals("$950", formatCompactMoney(950.0, "CAD"))
        assertEquals("$18.4K", formatCompactMoney(18_400.0, "CAD"))
        assertEquals("$350K", formatCompactMoney(350_000.0, "CAD"))
        assertEquals("US$1.2M", formatCompactMoney(1_234_000.0, "USD"))
        assertEquals("−$2.5B", formatCompactMoney(-2_500_000_000.0, "CAD"))
        assertEquals("$0", formatCompactMoney(0.0, "CAD"))
    }

    @Test
    fun `months and the percentages on a chart's axis`() {
        assertEquals("Dec 2026", formatMonth(LocalDate.of(2026, 12, 1)))
        assertEquals("4%", formatAxisPercent(0.04, listOf(-0.02, 0.0, 0.02, 0.04)))
        assertEquals("−2%", formatAxisPercent(-0.02, listOf(-0.02, 0.0, 0.02, 0.04)))
        assertEquals("0%", formatAxisPercent(0.0, listOf(-0.02, 0.0)))
        assertEquals("0.5%", formatAxisPercent(0.005, listOf(0.0, 0.005)))
    }

    @Test
    fun `what is typed into an amount field becomes a number, and back`() {
        assertEquals(BigDecimal("1250.75"), parseDecimal(" 1,250.75 "))
        assertEquals(BigDecimal("-5"), parseDecimal("-5"))
        assertNull(parseDecimal(""))
        assertNull(parseDecimal("12a"))
        assertEquals("12.5", BigDecimal("12.5000").toFieldText())
        assertEquals("100", BigDecimal("1E+2").toFieldText())
        assertEquals("0", BigDecimal("0.000").toFieldText())
    }

    @Test
    fun `moments from the server are shown in the phone's time zone`() {
        val toronto = ZoneId.of("America/Toronto")

        assertEquals("Dec 3, 3:42 p.m.", formatWhen("2026-12-03T20:42:00+00:00", toronto))
        assertEquals("Dec 3, 3:42 p.m.", formatWhen("2026-12-03T20:42:00.1234567Z", toronto))
        assertEquals("—", formatWhen(null, toronto))
        assertEquals("—", formatWhen("yesterday", toronto))
        assertEquals("Dec 2", formatShortDay(LocalDate.of(2026, 12, 2)))
    }
}
