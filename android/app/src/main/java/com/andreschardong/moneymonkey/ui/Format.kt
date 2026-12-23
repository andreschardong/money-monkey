package com.andreschardong.moneymonkey.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

// Numbers and dates the way the website shows them, in Canadian English.

private val locale: Locale = Locale.CANADA
private val sessionDate: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
private val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
private val shortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", locale)
private val monthOnly: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy", locale)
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

/** "Oct 2026". */
fun formatMonth(date: LocalDate): String = date.format(monthOnly)

/** When numbers were read, in the phone's time zone: "Dec 3, 3:42 p.m.". [millis] counts from 1970. */
fun formatUpdated(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(millis).atZone(zone).format(dateAndTime)

/** "Oct 9": a date where the year is clear from what is around it. */
fun formatShortDay(date: LocalDate): String = date.format(shortDate)

/** A moment the server sends ("2026-12-03T20:42:00+00:00") in the phone's time zone, or a dash. */
fun formatWhen(timestamp: String?, zone: ZoneId = ZoneId.systemDefault()): String =
    timestamp?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
        ?.let { formatUpdated(it, zone) }
        ?: "—"

/** An exchange rate: four to six decimals, "1.3958". */
fun formatRate(rate: BigDecimal): String =
    NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 4
        maximumFractionDigits = 6
    }.format(rate)

/** A share of a whole, with no sign: 0.1234 becomes "12.3%". */
fun formatWeight(ratio: BigDecimal): String =
    String.format(locale, "%,.1f%%", ratio.movePointRight(2).setScale(1, RoundingMode.HALF_UP))

/** A ratio on a chart's axis among its [steps]: "4%", or "0.5%" when the steps are finer than whole percents. */
fun formatAxisPercent(ratio: Double, steps: List<Double>): String {
    val whole = steps.all { kotlin.math.abs(it * 100 - Math.round(it * 100)) < 1e-6 }
    val percent = BigDecimal(ratio * 100).setScale(if (whole) 0 else 1, RoundingMode.HALF_UP)
    return sign(percent, signed = false) + percent.abs().toPlainString() + "%"
}

/** Money for a chart's axis, where room is short: "$1.2M", "$350K", "$950". */
fun formatCompactMoney(amount: Double, currency: String): String {
    val magnitude = kotlin.math.abs(amount)
    val (scaled, unit) = when {
        magnitude >= 1e9 -> amount / 1e9 to "B"
        magnitude >= 1e6 -> amount / 1e6 to "M"
        magnitude >= 1e3 -> amount / 1e3 to "K"
        else -> amount to ""
    }
    val digits = if (unit.isEmpty() || kotlin.math.abs(scaled) >= 100) 0 else 1
    val number = BigDecimal(scaled).setScale(digits, RoundingMode.HALF_UP)
    val symbol = currencyFormat(currency, 0).apply { maximumFractionDigits = 0; minimumFractionDigits = 0 }
        .format(0).replace("0", "")
    return sign(number, signed = false) + symbol + number.abs().stripTrailingZeros().toPlainString() + unit
}

/**
 * What someone typed into an amount field, as a number: spaces and thousands commas are dropped. Null when the
 * field is empty or is not a number.
 */
fun parseDecimal(text: String): BigDecimal? =
    text.replace(" ", "").replace(",", "").takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()

/** A number for an amount field: plain digits, no trailing zeros ("12.5", not "12.5000" or "1.25E+1"). */
fun BigDecimal.toFieldText(): String = if (signum() == 0) "0" else stripTrailingZeros().toPlainString()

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
