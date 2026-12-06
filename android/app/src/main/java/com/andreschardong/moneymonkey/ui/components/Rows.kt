package com.andreschardong.moneymonkey.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.data.Allocation
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatWeight

/** The second line of a row: smaller and greyer than what it sits under. */
@Composable
fun Small(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall.merge(Numeric),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A short word in a quiet box beside a name: a currency code, "Real estate". */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraSmall) {
        Text(
            text,
            Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A white card that sets a section apart from the grey page, like the panels of the website. */
@Composable
fun Panel(modifier: Modifier = Modifier, title: String? = null, content: @Composable () -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            title?.let { SectionTitle(it) }
            content()
        }
    }
}

/** The colours that tell the slices of a split apart, in order. They hold up in both themes. */
private val sliceColors = listOf(
    Color(0xFF1B5F9C), Color(0xFFB07A1F), Color(0xFF137A4B), Color(0xFF8A4FB5),
    Color(0xFFC2553D), Color(0xFF3C8D99), Color(0xFF6B7A86),
)

/** A whole cut into its parts: one bar, then each part with its share and its amount. */
@Composable
fun AllocationBar(items: List<Allocation>, currency: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The list underneath says the same thing in words, so the bar itself is skipped by screen readers.
        Canvas(Modifier.fillMaxWidth().height(12.dp).clip(MaterialTheme.shapes.extraSmall).clearAndSetSemantics {}) {
            var x = 0f
            items.forEachIndexed { index, item ->
                val width = (item.weight.toFloat().coerceIn(0f, 1f)) * size.width
                drawRect(sliceColors[index % sliceColors.size], Offset(x, 0f), Size(width, size.height))
                x += width
            }
        }
        items.forEachIndexed { index, item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(sliceColors[index % sliceColors.size]))
                Text(item.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatWeight(item.weight), style = MaterialTheme.typography.bodyMedium.merge(Numeric), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatMoney(item.value, currency), style = MaterialTheme.typography.bodyMedium.merge(Numeric))
            }
        }
    }
}
