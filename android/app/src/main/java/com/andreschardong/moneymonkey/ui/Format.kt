package com.andreschardong.moneymonkey.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

// Numbers and dates the way the website shows them, in Canadian English.

private val locale: Locale = Locale.CANADA
private val sessionDate: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
private val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
private val dateAndTime: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", locale)

/**
 * "$1,234.56", "US$1,234.56", "€1,234.56". With [signed], gains get a "+"; losses always get a real minus sign.
 * The sign is that of the amount as shown, so a fraction of a cent is "$0.00", never "+$0.00".
 */
fun formatMoney(amount: BigDecimal, currency: String, signed: Boolean = false): String {
    val shown = amount.setScale(2, RoundingMode.HALF_UP)
    return sign(shown, signed) + currencyFormat(currency, decimals = 2).format(shown.abs())
}

/** A price per share: two decimals, or up to four for prices under a dollar. */
fun formatPrice(price: BigDecimal, currency: String): String {
    val decimals = if (price.signum() != 0 && price.abs() < BigDecimal.ONE) 4 else 2
    val shown = price.setScale(decimals, RoundingMode.HALF_UP)
    return sign(shown, signed = false) + currencyFormat(currency, decimals).format(shown.abs())
}

/** Shares: "1,250" or "0.125", up to six decimals with no trailing zeros. */
fun formatQuantity(quantity: BigDecimal): String {
    val format = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 6 }
    return sign(quantity, signed = false) + format.format(quantity.abs())
}

/** A ratio as a percentage: 0.0039 becomes "+0.39%". */
fun formatPercent(ratio: BigDecimal, signed: Boolean = true): String {
    val percent = ratio.movePointRight(2).setScale(2, RoundingMode.HALF_UP)
    return sign(percent, signed) + String.format(locale, "%,.2f%%", percent.abs())
}

/** "Today" when the day change is from today's session, otherwise its date: "Fri, Oct 9". */
fun dayLabel(session: LocalDate?, today: LocalDate?): String =
    if (session == null || today == null || session == today) "Today" else session.format(sessionDate)

/** "Fri, Oct 9", or a dash when there is no date. */
fun formatWeekday(date: LocalDate?): String = date?.format(sessionDate) ?: "—"

/** "Oct 9, 2026". */
fun formatDay(date: LocalDate): String = date.format(fullDate)

/** When numbers were read, in the phone's time zone: "Dec 3, 3:42 p.m.". [millis] counts from 1970. */
fun formatUpdated(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(millis).atZone(zone).format(dateAndTime)

/** Whether a change reads as a gain, a loss, or nothing worth colouring. */
enum class Tone { Gain, Loss, Flat }

private val halfCent = BigDecimal("0.005")

/** Changes under half a cent count as unchanged, like the website; so does a missing value. */
fun toneOf(amount: BigDecimal?): Tone = when {
    amount == null || amount.abs() < halfCent -> Tone.Flat
    amount.signum() > 0 -> Tone.Gain
    else -> Tone.Loss
}

private fun currencyFormat(currency: String, decimals: Int): NumberFormat =
    NumberFormat.getCurrencyInstance(locale).apply {
        this.currency = Currency.getInstance(currency)
        minimumFractionDigits = 2
        maximumFractionDigits = decimals
    }

private fun sign(value: BigDecimal, signed: Boolean): String = when {
    value.signum() < 0 -> "−"
    signed && value.signum() > 0 -> "+"
    else -> ""
}
