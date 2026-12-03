package com.andreschardong.moneymonkey.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andreschardong.moneymonkey.ui.Tone
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatPercent
import com.andreschardong.moneymonkey.ui.theme.MoneyTheme
import com.andreschardong.moneymonkey.ui.toneOf
import java.math.BigDecimal

/** Digits of one width, so amounts line up under each other and don't shift as they change. */
val Numeric = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun toneColor(tone: Tone): Color = when (tone) {
    Tone.Gain -> MoneyTheme.colors.gain
    Tone.Loss -> MoneyTheme.colors.loss
    Tone.Flat -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** The one big number at the top of a screen. It shrinks rather than wraps when the amount is long. */
@Composable
fun HeroFigure(amount: BigDecimal, currency: String, modifier: Modifier = Modifier) {
    Text(
        formatMoney(amount, currency),
        modifier = modifier,
        style = MaterialTheme.typography.displaySmall.merge(Numeric),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 36.sp, stepSize = 2.sp),
    )
}

/** A small label over a value. */
class Fact(val label: String, val value: @Composable () -> Unit)

/** Facts two to a row, which is what fits a phone held upright. */
@Composable
fun FactGrid(facts: List<Fact>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (pair in facts.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (fact in pair) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            fact.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        fact.value()
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** An amount that is neither a gain nor a loss, such as net deposits. */
@Composable
fun Amount(amount: BigDecimal, currency: String, modifier: Modifier = Modifier) {
    Text(
        formatMoney(amount, currency),
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge.merge(Numeric),
        fontWeight = FontWeight.Medium,
    )
}

/**
 * A change in money, coloured by its sign, with its percentage underneath when there is one: "+$494.62" over
 * "+0.33%". [percent] is a ratio (0.0033).
 */
@Composable
fun Change(
    amount: BigDecimal,
    percent: BigDecimal?,
    currency: String,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.Start,
    amountStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val color = toneColor(toneOf(amount))
    Column(modifier, horizontalAlignment = alignment) {
        Text(
            formatMoney(amount, currency, signed = true),
            style = amountStyle.merge(Numeric),
            fontWeight = FontWeight.Medium,
            color = color,
        )
        percent?.let {
            Text(formatPercent(it), style = MaterialTheme.typography.bodySmall.merge(Numeric), color = color)
        }
    }
}

/** A percentage on its own, coloured by its sign. */
@Composable
fun PercentChange(ratio: BigDecimal, modifier: Modifier = Modifier) {
    Text(
        formatPercent(ratio),
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge.merge(Numeric),
        fontWeight = FontWeight.Medium,
        // As a percentage, so that "unchanged" means under 0.005 %, not under half a percent.
        color = toneColor(toneOf(ratio.movePointRight(2))),
    )
}

/** Greyed text where a figure would be, saying why there is none. */
@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
