package com.andreschardong.moneymonkey.widget

import com.andreschardong.moneymonkey.data.ApiJson
import com.andreschardong.moneymonkey.ui.formatUpdated
import com.andreschardong.moneymonkey.ui.overview.sampleOverview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class WidgetStateTest {
    private val toronto = ZoneId.of("America/Toronto")
    private val readAt = ZonedDateTime.of(2026, 12, 3, 15, 42, 0, 0, toronto).toInstant().toEpochMilli()

    @Test
    fun `the widget gets the net worth and the day's move with its label`() {
        val sameDay = numbersOf(sampleOverview, today = LocalDate.of(2026, 12, 2), showGains = true, now = readAt)
        assertEquals(BigDecimal("850322.62"), sameDay.netWorth)
        assertEquals("CAD", sameDay.currency)
        assertEquals("Today", sameDay.dayLabel)
        assertEquals(BigDecimal("-3432.29"), sameDay.dayChange)
        assertEquals(BigDecimal("-0.0103"), sameDay.dayChangePercent)

        val nextMorning = numbersOf(sampleOverview, today = LocalDate.of(2026, 12, 3), showGains = true, now = readAt)
        assertEquals("Wed, Dec 2", nextMorning.dayLabel)
    }

    @Test
    fun `an account that hides gains gets the net worth alone`() {
        val numbers = numbersOf(sampleOverview, today = LocalDate.of(2026, 12, 2), showGains = false, now = readAt)

        assertEquals(BigDecimal("850322.62"), numbers.netWorth)
        assertNull(numbers.dayLabel)
        assertNull(numbers.dayChange)
        assertNull(numbers.dayChangePercent)
    }

    @Test
    fun `every state survives being stored, amounts to the cent`() {
        val numbers = numbersOf(sampleOverview, today = null, showGains = true, now = readAt)
        for (state in listOf(WidgetState.Waiting, WidgetState.SignedOut, numbers)) {
            val stored = ApiJson.encodeToString(WidgetState.serializer(), state)
            assertEquals(state, ApiJson.decodeFromString(WidgetState.serializer(), stored))
        }
    }

    @Test
    fun `the time the numbers were read is in the phone's time zone`() {
        assertEquals("Dec 3, 3:42 p.m.", formatUpdated(readAt, toronto))
        assertEquals("Dec 3, 8:42 p.m.", formatUpdated(readAt, ZoneId.of("UTC")))
    }
}
